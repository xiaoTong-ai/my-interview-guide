package interview.guide.modules.review.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.EvaluateRequest;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.model.ReviewEvaluationEntity;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ReviewStore {
  private final ReviewEvaluationRepository evaluations;
  private final ReviewSources sources;
  private final ObjectMapper mapper;

  @Transactional
  public String create(String kind, String sessionId, String key, String owner, EvaluateRequest request) {
    sources.requireParent(kind, sessionId, owner, true);
    var question = sources.questions(kind, sessionId, owner).stream().filter(q -> q.key().equals(key))
        .findFirst().orElseThrow(ReviewSources::notFound);
    if (question.answer() == null || question.answer().isBlank() || question.question() == null
        || question.question().isBlank()) throw bad("本题没有可核验的正式问答，不能评分");
    String answer = question.answer();
    boolean corrected = request.correctedTranscript() != null;
    if (corrected) {
      if (!"VOICE".equals(kind)) throw bad("仅语音转写支持校正重评，文字重练将在题本阶段提供");
      answer = request.correctedTranscript().trim();
      if (answer.isBlank()) throw bad("校正后的转写不能为空");
    }
    var ids = request.knowledgeBaseIds() == null ? List.<Long>of() : request.knowledgeBaseIds().stream().distinct().sorted().toList();
    var previous = evaluations.findByOwnerIdAndRequestId(owner, request.requestId());
    if (previous.isPresent()) {
      var existing = previous.get();
      if (!Objects.equals(existing.getQuestionKey(), key) || !existing.getEvaluatedAnswer().equals(answer)
          || !Objects.equals(existing.getTextSessionId(), "TEXT".equals(kind) ? sessionId : null)
          || !Objects.equals(existing.getVoiceSessionId(), "VOICE".equals(kind) ? ReviewSources.voiceId(sessionId) : null)
          || !existing.getKnowledgeBaseIdsJson().equals(mapper.writeValueAsString(ids))
          || existing.isCorrected() != corrected) throw bad("同一请求编号不能用于不同的重评内容");
      return existing.getId();
    }
    var row = new ReviewEvaluationEntity();
    row.setId(UUID.randomUUID().toString());
    row.setOwnerId(owner);
    row.setTextSessionId("TEXT".equals(kind) ? sessionId : null);
    row.setVoiceSessionId("VOICE".equals(kind) ? ReviewSources.voiceId(sessionId) : null);
    row.setQuestionKey(key);
    row.setVersion(versions(kind, sessionId).stream().filter(e -> e.getQuestionKey().equals(key))
        .mapToInt(ReviewEvaluationEntity::getVersion).max().orElse(0) + 1);
    row.setRequestId(request.requestId());
    row.setStatus("PENDING");
    row.setQuestionJson(mapper.writeValueAsString(question));
    row.setEvaluatedAnswer(answer);
    row.setCorrected(corrected);
    row.setKnowledgeBaseIdsJson(mapper.writeValueAsString(ids));
    row.setRuleVersion("S4-evidence-v1");
    row.setCreatedAt(Instant.now());
    evaluations.save(row);
    return row.getId();
  }

  public List<ReviewEvaluationEntity> versions(String kind, String id) {
    return "TEXT".equals(kind) ? evaluations.findByTextSessionIdOrderByCreatedAtDesc(id)
        : evaluations.findByVoiceSessionIdOrderByCreatedAtDesc(ReviewSources.voiceId(id));
  }

  @Transactional
  public ReviewEvaluationEntity claim(String id) {
    var row = evaluations.lockById(id).orElse(null);
    if (row == null || !("PENDING".equals(row.getStatus()) || "PROCESSING".equals(row.getStatus())
        && row.getLeaseUntil() != null && row.getLeaseUntil().isBefore(Instant.now()))) return null;
    requireLive(row);
    row.setStatus("PROCESSING");
    row.setTaskToken(UUID.randomUUID().toString());
    row.setLeaseUntil(Instant.now().plusSeconds(300));
    return row;
  }

  @Transactional
  public void save(String id, String token, String provider, String model, Analysis result, String error) {
    var row = evaluations.lockById(id).orElse(null);
    if (row == null || !"PROCESSING".equals(row.getStatus()) || !Objects.equals(token, row.getTaskToken())) return;
    requireLive(row);
    row.setProvider(provider);
    row.setModel(model);
    row.setResultJson(result == null ? null : mapper.writeValueAsString(result));
    row.setStatus(result == null ? "FAILED" : "COMPLETE".equals(result.contentStatus())
        && !"FAILED".equals(result.materialsStatus()) && !"FAILED".equals(result.speech().status())
        ? "COMPLETED" : "PARTIAL");
    row.setError(error);
    row.setTaskToken(null);
    row.setLeaseUntil(null);
  }

  public Version response(ReviewEvaluationEntity row, Analysis analysis) {
    return new Version(row.getId(), row.getQuestionKey(), row.getVersion(), row.getStatus(),
        row.getEvaluatedAnswer(), row.isCorrected(), row.getProvider(), row.getModel(), row.getRuleVersion(),
        row.getCreatedAt(), row.getError(), analysis);
  }

  public void requireLive(ReviewEvaluationEntity row) {
    sources.requireParent(row.getTextSessionId() != null ? "TEXT" : "VOICE",
        row.getTextSessionId() != null ? row.getTextSessionId() : row.getVoiceSessionId().toString(), row.getOwnerId(), false);
  }

  private static BusinessException bad(String message) {
    return new BusinessException(ErrorCode.BAD_REQUEST, message);
  }
}
