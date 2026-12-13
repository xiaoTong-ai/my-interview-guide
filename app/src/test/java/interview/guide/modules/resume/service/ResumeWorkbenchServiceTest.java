package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
import interview.guide.infrastructure.export.OriginalResumeLayoutExporter;
import interview.guide.infrastructure.file.FileStorageService;
import interview.guide.modules.resume.listener.ResumeDraftProducer;
import interview.guide.modules.resume.listener.ResumeRewriteProducer;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.resume.model.ResumeEntity;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@DisplayName("简历初始化保真与原稿导出")
class ResumeWorkbenchServiceTest {
  @Mock ResumeRevisionStore store;
  @Mock ResumePersistenceService persistence;
  @Mock ResumeRewriteProducer rewriteProducer;
  @Mock ResumeDraftProducer producer;
  @Mock FileStorageService storage;
  @Mock ResumeDocumentExportService exporter;
  @Mock OriginalResumeLayoutExporter layoutExporter;
  ResumeWorkbenchService service;
  final String source = "XX  \r\n手机 xxx\n\n专业技能\n熟悉 Java\n";
  @BeforeEach void setup() {
    service = new ResumeWorkbenchService(store, persistence, rewriteProducer, producer, storage, layoutExporter, new ResumePdfTextRecovery(), exporter);
  }
  private ResumeEntity original() {
    var entity = new ResumeEntity(); entity.setId(1L); entity.setOriginalFilename("简历.pdf");
    entity.setResumeText(source); entity.setStorageKey("private/resume.pdf"); return entity;
  }
  @Test @DisplayName("初始正文逐字保留空白与换行，且不添加空字段标题")
  void exactContent() {
    var content = ResumeContentDTO.fromOriginal(source);
    assertThat(content.text()).isEqualTo(source);
    assertThat(content.role()).isEmpty(); assertThat(content.name()).isEmpty();
    var mapper = JsonMapper.builder().build();
    assertThat(mapper.readValue(mapper.writeValueAsString(content), ResumeContentDTO.class).text()).isEqualTo(source);
    var legacy = mapper.readValue("{\"name\":\"原姓名\",\"role\":\"\",\"contact\":\"\",\"summary\":\"\",\"skills\":\"\",\"experience\":\"\",\"education\":\"\",\"other\":\"\"}", ResumeContentDTO.class);
    assertThat(legacy.documentText()).isNull();
  }
  @Test @DisplayName("创建只复制原文和已有分析，禁止初始化调用模型")
  void openWithoutAi() {
    when(store.history(1L)).thenReturn(List.of()); when(persistence.findById(1L)).thenReturn(Optional.of(original()));
    var snapshot = mock(ResumeWorkbenchResponse.class); when(snapshot.revision()).thenReturn(1);
    when(store.create(eq(1L), any())).thenReturn(snapshot);
    var analysis = new ResumeAnalysisResponse(62, null, "原结论", List.of(),
        List.of(new ResumeAnalysisResponse.Suggestion("项目", "高", "原问题", "原建议")), source);
    when(persistence.getLatestAnalysisAsDTO(1L)).thenReturn(Optional.of(analysis));
    when(store.seedOriginalAnalysis(1L, 1, analysis)).thenReturn(snapshot);
    assertThat(service.open(1L)).isSameAs(snapshot);
    verify(store).create(1L, ResumeContentDTO.fromOriginal(source));
    verify(store).seedOriginalAnalysis(1L, 1, analysis);
    verifyNoInteractions(rewriteProducer, producer);
  }
  @Test @DisplayName("未修改简历导出 PDF 必须直接返回原始字节")
  void originalPdfBytes() {
    var snapshot = mock(ResumeWorkbenchResponse.class);
    when(snapshot.content()).thenReturn(ResumeContentDTO.fromOriginal(source));
    when(store.get(1L, 1)).thenReturn(snapshot); when(persistence.findById(1L)).thenReturn(Optional.of(original()));
    byte[] bytes = {37, 80, 68, 70, 1, 2, 3}; when(storage.downloadFile("private/resume.pdf")).thenReturn(bytes);
    assertThat(service.exportBytes(1L, 1, "pdf")).isSameAs(bytes);
    verifyNoInteractions(exporter, rewriteProducer);
  }
  @Test @DisplayName("编辑过的正文必须导出对应版本，不返回旧原稿")
  void changedPdfBytes() {
    var snapshot = mock(ResumeWorkbenchResponse.class);
    var edited = ResumeContentDTO.fromOriginal(source + "本人修改");
    when(snapshot.content()).thenReturn(edited);
    when(store.get(1L, 2)).thenReturn(snapshot); when(persistence.findById(1L)).thenReturn(Optional.of(original()));
    byte[] original = {1, 2}; byte[] bytes = {3, 4};
    when(storage.downloadFile("private/resume.pdf")).thenReturn(original);
    when(layoutExporter.export(original, edited)).thenReturn(bytes);
    assertThat(service.exportBytes(1L, 2, "pdf")).isSameAs(bytes);
    verifyNoInteractions(exporter);
  }  @Test @DisplayName("保存草稿不依赖 PDF 定点替字宽度，完整保留新增模块和长文本")
  void saveDoesNotDependOnFixedPdfWidth() {
    var edited = ResumeContentDTO.fromOriginal(source + "新增文字".repeat(100));
    var request = new ResumeDraftRequest(1, edited, "blue", List.of());
    var response = mock(ResumeWorkbenchResponse.class);
    when(store.save(1L, request)).thenReturn(response);
    assertThat(service.save(1L, request)).isSameAs(response);
    verifyNoInteractions(storage, layoutExporter);
  }
  @Test @DisplayName("修复旧稿乱码保留用户已有修改与采纳状态，新增版本保留历史")
  void repairExistingDraft() {
    var recovery = mock(ResumePdfTextRecovery.class);
    var service = new ResumeWorkbenchService(store, persistence, rewriteProducer, producer, storage, layoutExporter, recovery, exporter);
    var entity = original(); String broken = "英语 CET-�\n项目经历\n原项目";
    String repaired = broken.replace("�", "4"); entity.setResumeText(broken);
    when(persistence.findById(1L)).thenReturn(Optional.of(entity));
    byte[] bytes = {1}; when(storage.downloadFile("private/resume.pdf")).thenReturn(bytes);
    when(recovery.recover(bytes, "简历.pdf", broken)).thenReturn(repaired);
    var snapshot = mock(ResumeWorkbenchResponse.class);
    when(store.get(1L, 2)).thenReturn(snapshot);
    when(snapshot.content()).thenReturn(ResumeContentDTO.fromOriginal("自行修改的简介\n" + broken));
    when(snapshot.template()).thenReturn("blue"); when(snapshot.accepted()).thenReturn(List.of("accepted"));
    when(store.save(eq(1L), any())).thenAnswer(invocation -> {
      ResumeDraftRequest request = invocation.getArgument(1);
      assertThat(request.content().text()).isEqualTo("自行修改的简介\n" + repaired);
      assertThat(request.accepted()).containsExactly("accepted"); return snapshot;
    });
    assertThat(service.repairText(1L, 2)).isSameAs(snapshot);
    verify(persistence).updateResumeText(1L, repaired);
  }

}
