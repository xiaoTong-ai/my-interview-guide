package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
import interview.guide.infrastructure.file.FileStorageService;
import interview.guide.modules.resume.listener.ResumeDraftProducer;
import interview.guide.modules.resume.listener.ResumeRewriteProducer;
import interview.guide.modules.resume.model.ResumeContentDTO;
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
  ResumeWorkbenchService service;
  final String source = "XX  \r\n手机 xxx\n\n专业技能\n熟悉 Java\n";
  @BeforeEach void setup() {
    service = new ResumeWorkbenchService(store, persistence, rewriteProducer, producer, storage, exporter);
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
    when(snapshot.template()).thenReturn("blue"); when(snapshot.content()).thenReturn(ResumeContentDTO.fromOriginal(source));
    when(store.get(1L, 1)).thenReturn(snapshot); when(persistence.findById(1L)).thenReturn(Optional.of(original()));
    byte[] bytes = {37, 80, 68, 70, 1, 2, 3}; when(storage.downloadFile("private/resume.pdf")).thenReturn(bytes);
    assertThat(service.exportBytes(1L, 1, "pdf")).isSameAs(bytes);
    verifyNoInteractions(exporter, rewriteProducer);
  }
  @Test @DisplayName("编辑过的正文必须导出对应版本，不返回旧原稿")
  void changedPdfBytes() {
    var snapshot = mock(ResumeWorkbenchResponse.class);
    var edited = ResumeContentDTO.fromOriginal(source + "本人修改");
    when(snapshot.template()).thenReturn("blue"); when(snapshot.content()).thenReturn(edited);
    when(store.get(1L, 2)).thenReturn(snapshot); when(persistence.findById(1L)).thenReturn(Optional.of(original()));
    byte[] bytes = {1, 2}; when(exporter.export(edited, "blue", "pdf")).thenReturn(bytes);
    assertThat(service.exportBytes(1L, 2, "pdf")).isSameAs(bytes);
    verifyNoInteractions(storage);
  }
}
