package interview.guide.modules.resume.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.modules.resume.model.ResumeRevisionEntity;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse.RewriteSuggestionDTO;
import interview.guide.modules.resume.repository.ResumeRepository;
import interview.guide.modules.resume.repository.ResumeRevisionRepository;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.ArrayList;
import java.util.UUID;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse.RewriteTaskDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ResumeRevisionStore {
  private final ResumeRepository resumes;
  private final ResumeRevisionRepository revisions;
  private final ObjectMapper mapper;
  private final ResumeRewriteProperties rewriteProperties;

  public void requireOwner(Long id) {
    var resume = resumes.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    if (!Objects.equals(resume.getOwnerId(), CurrentUser.require().id())) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "无权访问此简历");
    }
  }

  @Transactional
  public ResumeWorkbenchResponse create(Long id, ResumeContentDTO content) {
    resumes.findByIdForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    requireOwner(id);
    var existing = revisions.findFirstByResumeIdOrderByRevisionDesc(id);
    return response(existing.orElseGet(() -> insert(id, 1, content, "blue", List.of())));
  }

  @Transactional
  public ResumeWorkbenchResponse save(Long id, ResumeDraftRequest request) {
    resumes.findByIdForUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.RESUME_NOT_FOUND));
    requireOwner(id);
    request = new ResumeDraftRequest(request.baseRevision(), request.content().normalized(), request.template(), request.accepted());
    var latest = latestEntity(id);
    if (latest.getRevision() != request.baseRevision()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "草稿已在其他窗口更新，请先复制当前修改，再重新加载最新版本");
    }
    String accepted = mapper.writeValueAsString(request.accepted());
    if (latest.getContentJson().equals(mapper.writeValueAsString(request.content()))
        && latest.getTemplate().equals(request.template()) && latest.getAcceptedJson().equals(accepted)) {
      return response(latest);
    }
    return response(insert(id, latest.getRevision() + 1, request.content(), request.template(), request.accepted()));
  }

  @Transactional(readOnly = true)
  public ResumeWorkbenchResponse get(Long id, Integer revision) {
    requireOwner(id);
    return response(revision == null ? latestEntity(id) : revisions.findByResumeIdAndRevision(id, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在")));
  }

  @Transactional(readOnly = true)
  public List<ResumeWorkbenchResponse> history(Long id) {
    requireOwner(id);
    return revisions.findByResumeIdOrderByRevisionDesc(id).stream().map(this::response).toList();
  }

  @Transactional
  public Long prepare(Long resumeId, int revision) {
    requireOwner(resumeId);
    var found = revisions.findByResumeIdAndRevision(resumeId, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在"));
    var entity = revisions.lockById(found.getId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本已删除"));
    if ((entity.getStatus().equals("PENDING") || entity.getStatus().equals("PROCESSING"))
        && entity.getTaskUpdatedAt() != null && entity.getTaskUpdatedAt().isAfter(LocalDateTime.now().minusMinutes(10))) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "该版本正在分析，请稍后查看；超过十分钟可重试");
    }
    entity.setStatus("PENDING"); entity.setAttemptId(null); entity.setError(null);
    entity.setTaskUpdatedAt(LocalDateTime.now());
    return entity.getId();
  }

  @Transactional
  public boolean claim(Long id, String token) {
    var found = revisions.lockById(id);
    if (found.isEmpty()) return false;
    var entity = found.get();
    if (!resumes.existsById(entity.getResumeId())) return false;
    boolean stale = entity.getTaskUpdatedAt() == null || entity.getTaskUpdatedAt().isBefore(LocalDateTime.now().minusMinutes(5));
    if (!entity.getStatus().equals("PENDING") && !(entity.getStatus().equals("PROCESSING") && stale)) return false;
    entity.setStatus("PROCESSING"); entity.setAttemptId(token); entity.setTaskUpdatedAt(LocalDateTime.now());
    return true;
  }

  @Transactional(readOnly = true)
  public Optional<ResumeWorkbenchResponse> task(Long id) {
    return revisions.findById(id).filter(r -> resumes.existsById(r.getResumeId())).map(this::response);
  }

  @Transactional
  public boolean finish(Long id, String token, String status, ResumeAnalysisResponse analysis,
      List<RewriteSuggestionDTO> suggestions, String error) {
    var found = revisions.lockById(id);
    if (found.isEmpty()) return false;
    var entity = found.get();
    if (!Objects.equals(entity.getAttemptId(), token)) return false;
    entity.setStatus(status); entity.setAttemptId(null); entity.setError(error);
    entity.setTaskUpdatedAt(LocalDateTime.now());
    if (analysis != null) {
      entity.setAnalysisJson(mapper.writeValueAsString(analysis));
      // 新报告具有新的建议集合，不能混入旧报告尚在生成的候选。
      entity.setRewriteToken(null); entity.setRewriteStatus("IDLE");
      entity.setRewriteIndex(null); entity.setRewriteError(null);
    }
    if (suggestions != null) entity.setSuggestionsJson(mapper.writeValueAsString(suggestions));
    return true;
  }

  @Transactional
  public void queueFailed(Long id) {
    revisions.lockById(id).ifPresent(entity -> {
      if (entity.getStatus().equals("PENDING")) {
        entity.setStatus("FAILED");
        entity.setError("分析任务入队失败，请重试");
        entity.setTaskUpdatedAt(LocalDateTime.now());
      }
    });
  }

  @Transactional
  public ResumeWorkbenchResponse seedOriginalAnalysis(Long id, int revision, ResumeAnalysisResponse analysis) {
    requireOwner(id);
    var row = revisions.findByResumeIdAndRevision(id, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在"));
    var entity = revisions.lockById(row.getId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    // 初始化只引用原稿的分析，不触发新一轮评分或改写。
    if (entity.getStatus().equals("IDLE") && entity.getAnalysisJson() == null && analysis != null
        && mapper.readValue(entity.getContentJson(), ResumeContentDTO.class).text().equals(analysis.originalText())) {
      entity.setAnalysisJson(mapper.writeValueAsString(analysis));
      entity.setSuggestionsJson("[]");
      entity.setStatus("COMPLETED");
    }
    return response(entity);
  }

  @Transactional
  public ResumeWorkbenchResponse saveRewrites(Long id, int revision, ResumeAnalysisResponse expected,
      List<RewriteSuggestionDTO> suggestions) {
    requireOwner(id);
    var row = revisions.findByResumeIdAndRevision(id, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在"));
    var entity = revisions.lockById(row.getId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (!Objects.equals(entity.getAnalysisJson(), mapper.writeValueAsString(expected))
        || !entity.getStatus().equals("COMPLETED")) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "分析已更新，请重新生成改写");
    }
    entity.setSuggestionsJson(mapper.writeValueAsString(suggestions));
    return response(entity);
  }

  public record RewriteJobDTO(Long id, String token, int index, Long contentId, String analysisJson) {
    public RewriteJobDTO(Long id, String token, int index) { this(id, token, index, null, null); }
  }
  public record RewriteInputDTO(ResumeContentDTO content, ResumeAnalysisResponse analysis) {}
  @Transactional(readOnly = true)
  public Optional<RewriteInputDTO> rewriteInput(RewriteJobDTO task) {
    var source = revisions.findById(task.id());
    var target = task.contentId() == null ? source : revisions.findById(task.contentId());
    if (source.isEmpty() || target.isEmpty()
        || !Objects.equals(source.get().getResumeId(), target.get().getResumeId())
        || !resumes.existsById(source.get().getResumeId())) return Optional.empty();
    String analysis = task.analysisJson() == null ? source.get().getAnalysisJson() : task.analysisJson();
    return Optional.of(new RewriteInputDTO(mapper.readValue(target.get().getContentJson(), ResumeContentDTO.class),
        mapper.readValue(analysis, ResumeAnalysisResponse.class)));
  }
  @Transactional
  public RewriteJobDTO prepareRewrite(Long id, int revision, int index, int contentRevision,
      ResumeAnalysisResponse.Suggestion expectedAdvice) {
    requireOwner(id);
    var found = revisions.findByResumeIdAndRevision(id, revision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "版本不存在"));
    var row = revisions.lockById(found.getId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    if (row.getAnalysisJson() == null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请先完成一次简历分析");
    }
    var target = revisions.findByResumeIdAndRevision(id, contentRevision)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "编辑版本不存在"));
    var analysis = mapper.readValue(row.getAnalysisJson(), ResumeAnalysisResponse.class);
    if (index < 0 || analysis.suggestions() == null || index >= analysis.suggestions().size()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "该建议不存在");
    }
    if (expectedAdvice != null && !expectedAdvice.equals(analysis.suggestions().get(index))) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "分析建议已更新，请确认新的建议后生成改写，无需再次分析");
    }
    if (rewriteActive(row)) throw new BusinessException(ErrorCode.BAD_REQUEST, "已有改写任务正在生成，请稍后查看");
    String token = UUID.randomUUID().toString();
    row.setRewriteStatus("PENDING"); row.setRewriteIndex(index); row.setRewriteToken(token);
    row.setRewriteStartedAt(LocalDateTime.now()); row.setRewriteError(null);
    return new RewriteJobDTO(row.getId(), token, index, target.getId(), row.getAnalysisJson());
  }
  @Transactional
  public boolean claimRewrite(RewriteJobDTO task) {
    var found = revisions.lockById(task.id());
    if (found.isEmpty()) return false;
    var row = found.get();
    if (!resumes.existsById(row.getResumeId()) || !Objects.equals(task.token(), row.getRewriteToken())
        || !row.getRewriteStatus().equals("PENDING") || !rewriteActive(row)) return false;
    row.setRewriteStatus("PROCESSING"); return true;
  }
  @Transactional
  public void finishRewrite(RewriteJobDTO task, RewriteSuggestionDTO suggestion, String error) {
    var found = revisions.lockById(task.id());
    if (found.isEmpty()) return;
    var row = found.get();
    if (!Objects.equals(task.token(), row.getRewriteToken())) return;
    if (task.analysisJson() != null && !task.analysisJson().equals(row.getAnalysisJson())) return;
    if (error != null || !rewriteActive(row)) {
      row.setRewriteStatus("FAILED");
      String message = error == null ? "生成超时，请重试或自行编辑" : error;
      row.setRewriteError(message.substring(0, Math.min(500, message.length())));
    } else {
      var list = row.getSuggestionsJson() == null ? new ArrayList<RewriteSuggestionDTO>()
          : new ArrayList<>(mapper.readValue(row.getSuggestionsJson(), new TypeReference<List<RewriteSuggestionDTO>>() {}));
      list.removeIf(item -> Objects.equals(item.suggestionIndex(), task.index()));
      list.add(suggestion); row.setSuggestionsJson(mapper.writeValueAsString(list));
      row.setRewriteStatus("COMPLETED"); row.setRewriteError(null);
    }
    row.setRewriteToken(null);
  }
  private boolean rewriteActive(ResumeRevisionEntity row) {
    return (row.getRewriteStatus().equals("PENDING") || row.getRewriteStatus().equals("PROCESSING"))
        && row.getRewriteStartedAt() != null
        && row.getRewriteStartedAt().isAfter(LocalDateTime.now().minusSeconds(Math.max(10, rewriteProperties.getTimeoutSeconds())));
  }
  private RewriteTaskDTO rewriteTask(ResumeRevisionEntity row) {
    boolean expired = (row.getRewriteStatus().equals("PENDING") || row.getRewriteStatus().equals("PROCESSING")) && !rewriteActive(row);
    return new RewriteTaskDTO(expired ? "FAILED" : row.getRewriteStatus(), row.getRewriteIndex(),
        expired ? "生成超时，请重试或自行编辑" : row.getRewriteError(), row.getRewriteStartedAt(), row.getRewriteStartedAt() == null ? null
            : row.getRewriteStartedAt().plusSeconds(Math.max(10, rewriteProperties.getTimeoutSeconds()))
                .atZone(ZoneId.systemDefault()).toInstant().toString());
  }

  private ResumeRevisionEntity latestEntity(Long id) {
    return revisions.findFirstByResumeIdOrderByRevisionDesc(id)
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "尚未创建编辑草稿"));
  }
  private ResumeRevisionEntity insert(Long id, int version, ResumeContentDTO content, String template, List<String> accepted) {
    var entity = new ResumeRevisionEntity();
    entity.setResumeId(id); entity.setRevision(version); entity.setTemplate(template);
    entity.setContentJson(mapper.writeValueAsString(content)); entity.setAcceptedJson(mapper.writeValueAsString(accepted));
    try {
      entity.setContentHash(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(entity.getContentJson().getBytes(StandardCharsets.UTF_8))));
    } catch (NoSuchAlgorithmException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "生成内容摘要失败", e);
    }
    return revisions.save(entity);
  }
  private ResumeWorkbenchResponse response(ResumeRevisionEntity entity) {
    return new ResumeWorkbenchResponse(entity.getResumeId(), entity.getId(), entity.getRevision(), entity.getContentHash(),
        mapper.readValue(entity.getContentJson(), ResumeContentDTO.class), entity.getTemplate(),
        mapper.readValue(entity.getAcceptedJson(), new TypeReference<List<String>>() {}), entity.getCreatedAt(),
        entity.getStatus(), entity.getError(), entity.getAnalysisJson() == null ? null : mapper.readValue(entity.getAnalysisJson(), ResumeAnalysisResponse.class),
        entity.getSuggestionsJson() == null ? List.of() : mapper.readValue(entity.getSuggestionsJson(), new TypeReference<List<RewriteSuggestionDTO>>() {}), rewriteTask(entity));
  }
}
