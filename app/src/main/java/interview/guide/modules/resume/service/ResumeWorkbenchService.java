package interview.guide.modules.resume.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.resume.listener.ResumeDraftProducer;
import interview.guide.modules.resume.listener.ResumeRewriteProducer;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.infrastructure.file.FileStorageService;
import java.util.List;
import java.util.Locale;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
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
  private final ResumeDocumentExportService exporter;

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
  public ResumeWorkbenchResponse rewrite(Long id, int revision, int index) {
    var task = store.prepareRewrite(id, revision, index);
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
    if ("pdf".equals(format) && "blue".equals(snapshot.template())
        && resume.getOriginalFilename().toLowerCase(Locale.ROOT).endsWith(".pdf")
        && resume.getResumeText().equals(snapshot.content().documentText())) {
      return original(id).bytes();
    }
    return exporter.export(snapshot.content(), snapshot.template(), format);
  }

  public void analyze(Long id, int revision) {
    var taskId = store.prepare(id, revision);
    if (!producer.send(taskId, 0)) {
      throw new BusinessException(ErrorCode.RESUME_ANALYSIS_FAILED, "分析任务入队失败，草稿已保留，请稍后重试");
    }
  }
}
