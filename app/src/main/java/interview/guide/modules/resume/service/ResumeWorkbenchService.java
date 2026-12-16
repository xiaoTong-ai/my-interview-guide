package interview.guide.modules.resume.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.export.OriginalResumeLayoutExporter;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
import interview.guide.infrastructure.file.FileStorageService;
import interview.guide.modules.resume.listener.ResumeDraftProducer;
import interview.guide.modules.resume.listener.ResumeRewriteProducer;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.interview.model.ResumeAnalysisResponse.Suggestion;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ResumeWorkbenchService {
  private final ResumeRevisionStore store;
  private final ResumePersistenceService persistence;
  private final ResumeRewriteProducer rewriteProducer;
  private final ResumeDraftProducer producer;
  private final FileStorageService storage;
  private final OriginalResumeLayoutExporter layoutExporter;
  private final ResumePdfTextRecovery textRecovery;
  private final ResumeDocumentExportService documentExporter;

  public ResumeWorkbenchResponse open(Long id) {
    store.requireOwner(id);
    var history = store.history(id);
    if (!history.isEmpty()) return history.getFirst();
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    if (resume.getResumeText() == null || resume.getResumeText().isBlank()) {
      throw new BusinessException(ErrorCode.RESUME_PARSE_FAILED, "原稿尚未解析完成，请先返回详情确认解析状态");
    }
    var result = store.create(id, ResumeContentDTO.fromOriginal(resume.getResumeText()));
    var analysis = persistence.getLatestAnalysisAsDTO(id).orElse(null);
    return store.seedOriginalAnalysis(id, result.revision(), analysis);
  }
  public ResumeWorkbenchResponse fromOriginal(Long id, int baseRevision) {
    store.requireOwner(id);
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    if (resume.getResumeText() == null || resume.getResumeText().isBlank()) {
      throw new BusinessException(ErrorCode.RESUME_PARSE_FAILED, "原稿暂无可用文本");
    }
    var result = store.save(id, new ResumeDraftRequest(
        baseRevision, ResumeContentDTO.fromOriginal(resume.getResumeText()), "blue", List.of()));
    return store.seedOriginalAnalysis(id, result.revision(), persistence.getLatestAnalysisAsDTO(id).orElse(null));
  }
  public ResumeWorkbenchResponse save(Long id, ResumeDraftRequest request) {
    return store.save(id, request);
  }
  public ResumeWorkbenchResponse rewrite(Long id, int revision, int index) {
    return rewrite(id, revision, index, revision, null);
  }
  public ResumeWorkbenchResponse rewrite(Long id, int revision, int index, int contentRevision, Suggestion expectedAdvice) {
    var task = store.prepareRewrite(id, revision, index, contentRevision, expectedAdvice);
    if (!rewriteProducer.send(task)) {
      throw new BusinessException(ErrorCode.RESUME_ANALYSIS_FAILED, "改写任务入队失败，请稍后重试");
    }
    return store.get(id, revision);
  }
  public record OriginalFileDTO(byte[] bytes, String contentType, String filename) {}
  public OriginalFileDTO original(Long id) {
    store.requireOwner(id);
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    if (!resume.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "当前文件不能直接预览 PDF，请使用原文内容预览");
    }
    if (resume.getStorageKey() == null || resume.getStorageKey().isBlank()) {
      throw new BusinessException(ErrorCode.STORAGE_DOWNLOAD_FAILED, "原文件不可用");
    }
    return new OriginalFileDTO(storage.downloadFile(resume.getStorageKey()), resume.getContentType(), resume.getOriginalFilename());
  }
  public byte[] exportBytes(Long id, int revision, String format) {
    var snapshot = store.get(id, revision);
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    if (resume.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
      if ("docx".equals(format)) return documentExporter.wordFromOriginal(snapshot.content(), original(id).bytes());
      if (!"pdf".equals(format)) throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 PDF 和 DOCX");
      snapshot.content().validateExport();
      return renderOriginal(id, snapshot.content());
    }
    throw new BusinessException(ErrorCode.BAD_REQUEST, "当前原稿格式暂不支持保留模板导出，请使用 PDF 原稿");
  }
  public byte[] preview(Long id, ResumeContentDTO content) {
    return renderOriginal(id, content);
  }

  private byte[] renderOriginal(Long id, ResumeContentDTO content) {
    var file = original(id);
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    String source = textRecovery.recover(file.bytes(), file.filename(), resume.getResumeText());
    String correctedTarget = textRecovery.recover(file.bytes(), file.filename(), content.text());
    if (source.equals(correctedTarget)) return file.bytes();
    return layoutExporter.export(file.bytes(), content.layout() == null
        ? ResumeContentDTO.fromOriginal(correctedTarget) : content);
  }

  public ResumeWorkbenchResponse repairText(Long id, int baseRevision) {
    var snapshot = store.get(id, baseRevision);
    var resume = persistence.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    String source = resume.getResumeText();
    String repaired = textRecovery.recover(original(id).bytes(), resume.getOriginalFilename(), source);
    if (source.equals(repaired)) throw new BusinessException(ErrorCode.RESUME_PARSE_FAILED,
        "原文件字体暂未提供可验证的数字映射，请对照原稿校正文字");
    String current = snapshot.content().text();
    if (current.equals(source)) current = repaired;
    else {
      for (int i = 0; i < source.length(); i++) {
        if (source.charAt(i) != '\uFFFD' || repaired.charAt(i) == '\uFFFD') continue;
        int from = Math.max(0, i - 16), to = Math.min(source.length(), i + 17);
        String before = source.substring(from, to);
        if (current.indexOf(before) >= 0 && current.indexOf(before) == current.lastIndexOf(before))
          current = current.replace(before, repaired.substring(from, to));
      }
    }
    var result = store.save(id, new ResumeDraftRequest(baseRevision,
        ResumeContentDTO.fromOriginal(current), snapshot.template(), snapshot.accepted()));
    persistence.updateResumeText(id, repaired);
    return result;
  }

  public void analyze(Long id, int revision) {
    var taskId = store.prepare(id, revision);
    if (!producer.send(taskId, 0)) {
      throw new BusinessException(ErrorCode.RESUME_ANALYSIS_FAILED, "分析任务入队失败，草稿已保留，请稍后重试");
    }
  }
}
