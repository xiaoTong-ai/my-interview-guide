package interview.guide.modules.practice.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.practice.model.PracticeDTO.CollectRequest;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceRequest;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceResponse;
import interview.guide.modules.practice.model.PracticeDTO.UpdateRequest;
import interview.guide.modules.practice.model.QuestionBookEntity;
import interview.guide.modules.practice.model.QuestionBookPreferenceEntity;
import interview.guide.modules.practice.repository.PracticeAttemptRepository;
import interview.guide.modules.practice.repository.QuestionBookPreferenceRepository;
import interview.guide.modules.practice.repository.QuestionBookRepository;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.model.ReviewEvaluationEntity;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import interview.guide.modules.review.service.ReviewSources;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class QuestionBookStore {
  public static final Set<String> REASONS = Set.of("概念错误", "关键点遗漏", "缺少项目证据", "表达不完整", "逻辑不清", "答非所问");
  private final QuestionBookRepository entries;
  private final QuestionBookPreferenceRepository preferences;
  private final PracticeAttemptRepository attempts;
  private final ReviewEvaluationRepository reviews;
  private final ReviewSources sources;
  private final ObjectMapper mapper;

  @Transactional
  public String collectAlgorithm(
      String problemId, String title, String description, String tags, String owner) {
    String source = "ALG:" + problemId;
    var old = entries.findByOwnerIdAndSourceKey(owner, source);
    if (old.isPresent() && !old.get().isDeleted()) return old.get().getId();
    var row = old.orElseGet(QuestionBookEntity::new);
    row.setId(old.isPresent() ? row.getId() : UUID.randomUUID().toString());
    row.setOwnerId(owner);
    row.setSourceKey(source);
    row.setSourceKind("ALGORITHM");
    row.setQuestionKey(problemId);
    row.setQuestionText(title);
    row.setQuestionType("ALGORITHM");
    row.setFavorite(true);
    row.setDeleted(false);
    row.setMastery("TODO");
    row.setReasonsJson("[]");
    row.setTopicsJson(mapper.writeValueAsString(List.of(tags.split("[,，]")).stream()
        .map(String::trim).filter(t -> !t.isEmpty()).limit(10).toList()));
    row.setQuestionJson(mapper.writeValueAsString(new Question(
        problemId, 0, null, description, null, null, "算法编程", null, null, null, null)));
    row.setContextJson("[]");
    row.setCreatedAt(Instant.now());
    row.setUpdatedAt(Instant.now());
    entries.save(row);
    return row.getId();
  }

  @Transactional
  public String collect(CollectRequest request, String owner, boolean automatic) {
    sources.requireParent(request.kind(), request.sessionId(), owner, true);
    var all = sources.questions(request.kind(), request.sessionId(), owner);
    var question = all.stream().filter(q -> q.key().equals(request.questionKey())).findFirst().orElseThrow(ReviewSources::notFound);
    if (question.question() == null || question.question().isBlank()) throw bad("原记录没有可靠的题目内容，暂不能收录");
    ReviewEvaluationEntity evaluation = request.evaluationId() == null ? null
        : reviews.findById(request.evaluationId()).orElseThrow(ReviewSources::notFound);
    if (evaluation != null && (!owner.equals(evaluation.getOwnerId())
        || !question.key().equals(evaluation.getQuestionKey())
        || !Objects.equals(evaluation.getTextSessionId(), "TEXT".equals(request.kind()) ? request.sessionId() : null)
        || !Objects.equals(evaluation.getVoiceSessionId(), "VOICE".equals(request.kind()) ? ReviewSources.voiceId(request.sessionId()) : null))) {
      throw ReviewSources.notFound();
    }
    Analysis analysis = evaluation == null || evaluation.getResultJson() == null ? null
        : mapper.readValue(evaluation.getResultJson(), Analysis.class);
    boolean reliable = reliable(evaluation, analysis);
    if (automatic) {
      var pref = preferences.findById(owner).orElse(null);
      if (!reliable || pref == null || !pref.isAutoCollect() || pref.getEnabledAt() == null
          || evaluation.getCreatedAt().isBefore(pref.getEnabledAt())
          || analysis.content().score() >= pref.getScoreThreshold() || analysis.content().weaknesses().isEmpty()) return null;
    }
    String key = sourceKey(owner, request.kind(), request.sessionId(), request.questionKey());
    var old = entries.findByOwnerIdAndSourceKey(owner, key).orElse(null);
    if (old != null) old = entries.lockById(old.getId()).orElseThrow(ReviewSources::notFound);
    if (old != null && old.isDeleted()) {
      if (automatic) return null;
      // 用户主动重新收藏创建新快照，不恢复已经移除的练习或媒体。
      old.setSourceKey(UUID.randomUUID().toString());
      entries.saveAndFlush(old);
      old = null;
    }
    var row = old == null ? new QuestionBookEntity() : old;
    if (old == null) {
      row.setId(UUID.randomUUID().toString()); row.setOwnerId(owner); row.setSourceKey(key);
      row.setSourceKind(request.kind()); row.setQuestionKey(question.key());
      row.setTextSessionId("TEXT".equals(request.kind()) ? request.sessionId() : null);
      row.setVoiceSessionId("VOICE".equals(request.kind()) ? ReviewSources.voiceId(request.sessionId()) : null);
      row.setQuestionJson(mapper.writeValueAsString(question)); row.setQuestionText(question.question());
      String root = question.parentKey() == null ? question.key() : question.parentKey();
      row.setContextJson(mapper.writeValueAsString(all.stream().filter(q -> q.key().equals(root) || root.equals(q.parentKey())).toList()));
      row.setQuestionType(inferType(question)); row.setMastery("TODO");
      row.setReasonsJson("[]"); row.setTopicsJson(mapper.writeValueAsString(question.category() == null
          || question.category().isBlank() ? List.of() : List.of(question.category().substring(0, Math.min(32, question.category().length())))));
      row.setCreatedAt(Instant.now());
    }
    row.setFavorite(row.isFavorite() || !automatic);
    row.setAutomatic(row.isAutomatic() || automatic);
    if (reliable && row.getBaselineJson() == null) {
      var version = new Version(evaluation.getId(), question.key(), evaluation.getVersion(), evaluation.getStatus(),
          evaluation.getEvaluatedAnswer(), evaluation.isCorrected(), evaluation.getProvider(), evaluation.getModel(),
          evaluation.getRuleVersion(), evaluation.getCreatedAt(), evaluation.getError(), analysis);
      row.setBaselineJson(mapper.writeValueAsString(version));
      if (!row.isClassificationEdited()) row.setReasonsJson(mapper.writeValueAsString(analysis.content().weaknesses()
          .stream().map(f -> f.category()).filter(REASONS::contains).distinct().toList()));
    }
    row.setUpdatedAt(Instant.now()); entries.save(row);
    return row.getId();
  }

  @Transactional
  public void update(String id, String owner, UpdateRequest request) {
    var row = require(id, owner, true);
    var reasons = tags(request.reasons(), 6);
    if (reasons.stream().anyMatch(tag -> !REASONS.contains(tag))) throw bad("薄弱原因不在支持范围内");
    row.setFavorite(request.favorite()); row.setMastery(request.mastery().name());
    row.setQuestionType(request.questionType().name()); row.setReasonsJson(mapper.writeValueAsString(reasons));
    row.setTopicsJson(mapper.writeValueAsString(tags(request.topics(), 10)));
    row.setClassificationEdited(true); row.setUpdatedAt(Instant.now());
  }

  @Transactional
  public void remove(String id, String owner) {
    var row = require(id, owner, true);
    row.setDeleted(true); row.setUpdatedAt(Instant.now());
    attempts.cancelEntry(id);
  }

  @Transactional
  public PreferenceResponse preference(String owner, PreferenceRequest request) {
    var row = preferences.findById(owner).orElseGet(QuestionBookPreferenceEntity::new);
    row.setOwnerId(owner);
    if (request.autoCollect() && !row.isAutoCollect()) row.setEnabledAt(Instant.now());
    row.setAutoCollect(request.autoCollect()); row.setScoreThreshold(request.scoreThreshold());
    preferences.save(row);
    return new PreferenceResponse(row.isAutoCollect(), row.getScoreThreshold(), row.getEnabledAt());
  }

  @Transactional
  public void handled(String id) { reviews.findById(id).ifPresent(r -> r.setCollectionHandled(true)); }

  public QuestionBookEntity require(String id, String owner, boolean lock) {
    var row = (lock ? entries.lockById(id) : entries.findById(id)).orElseThrow(ReviewSources::notFound);
    if (row.isDeleted() || !row.getOwnerId().equals(owner)) throw ReviewSources.notFound();
    return row;
  }

  public static boolean reliable(ReviewEvaluationEntity row, Analysis analysis) {
    return row != null && List.of("COMPLETED", "PARTIAL").contains(row.getStatus()) && analysis != null
        && "COMPLETE".equals(analysis.contentStatus()) && analysis.content() != null && analysis.content().score() != null;
  }

  private static List<String> tags(List<String> values, int max) {
    if (values == null) return List.of();
    if (values.size() > max || values.stream().anyMatch(v -> v == null || v.isBlank() || v.trim().length() > 32
        || v.chars().anyMatch(Character::isISOControl))) throw bad("标签不能为空，每个标签最多32字");
    return values.stream().map(String::trim).distinct().toList();
  }

  private static String inferType(Question q) {
    String category = Objects.toString(q.category(), "");
    if (category.contains("项目")) return "PROJECT";
    if (category.contains("系统设计")) return "SYSTEM_DESIGN";
    if (category.contains("HR") || category.contains("行为")) return "BEHAVIOR";
    if (category.contains("场景")) return "SCENARIO";
    if (category.contains("算法") || category.contains("编程")) return "ALGORITHM";
    return "BASIC";
  }

  private static String sourceKey(String owner, String kind, String id, String key) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest((owner + "\n" + kind + "\n" + id + "\n" + key).getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "无法计算题目来源标识", e);
    }
  }

  private static BusinessException bad(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
}
