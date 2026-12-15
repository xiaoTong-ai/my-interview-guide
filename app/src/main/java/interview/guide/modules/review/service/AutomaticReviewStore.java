package interview.guide.modules.review.service;

import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.practice.repository.QuestionBookPreferenceRepository;
import interview.guide.modules.review.model.ReviewEvaluationEntity;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AutomaticReviewStore {
  private final InterviewSessionRepository texts;
  private final VoiceInterviewSessionRepository voices;
  private final QuestionBookPreferenceRepository preferences;
  private final ReviewSources sources;
  private final ReviewEvaluationRepository reviews;
  private final ObjectMapper mapper;

  // 与面试记录一起加锁、提交，重启或多实例扫描不会重复创建逐题评估。
  @Transactional
  public void prepare(String kind, String id, String owner) {
    sources.requireParent(kind, id, owner, true);
    var preference = preferences.findById(owner).orElse(null);
    if (preference == null || !preference.isAutoCollect()) return;
    boolean prepared = "TEXT".equals(kind) ? texts.findBySessionId(id).orElseThrow(ReviewSources::notFound).isAutoReviewPrepared()
        : voices.findById(ReviewSources.voiceId(id)).orElseThrow(ReviewSources::notFound).isAutoReviewPrepared();
    if (prepared) return;
    var completedAt = "TEXT".equals(kind) ? texts.findBySessionId(id).orElseThrow(ReviewSources::notFound).getCompletedAt()
        : voices.findById(ReviewSources.voiceId(id)).orElseThrow(ReviewSources::notFound).getEndTime();
    if (preference.getEnabledAt() == null || completedAt == null) return;
    // 会话时间采用本地时间，最终边界在应用时区核对，避免数据库时区转换误收历史题。
    if (completedAt.isBefore(LocalDateTime.ofInstant(preference.getEnabledAt(), ZoneId.systemDefault()))) {
      if ("TEXT".equals(kind)) texts.findBySessionId(id).orElseThrow(ReviewSources::notFound).markAutoReviewPrepared();
      else voices.findById(ReviewSources.voiceId(id)).orElseThrow(ReviewSources::notFound).markAutoReviewPrepared();
      return;
    }
    var versions = "TEXT".equals(kind) ? reviews.findByTextSessionIdOrderByCreatedAtDesc(id)
        : reviews.findByVoiceSessionIdOrderByCreatedAtDesc(ReviewSources.voiceId(id));
    var existing = versions.stream().map(row -> row.getQuestionKey()).collect(Collectors.toSet());
    var pending = new ArrayList<ReviewEvaluationEntity>();
    for (var question : sources.questions(kind, id, owner)) {
      if (existing.contains(question.key()) || question.question() == null || question.question().isBlank()
          || question.answer() == null || question.answer().isBlank()) continue;
      var row = new ReviewEvaluationEntity();
      row.setId(UUID.randomUUID().toString());
      row.setOwnerId(owner);
      row.setTextSessionId("TEXT".equals(kind) ? id : null);
      row.setVoiceSessionId("VOICE".equals(kind) ? ReviewSources.voiceId(id) : null);
      row.setQuestionKey(question.key());
      row.setVersion(1);
      row.setRequestId(UUID.randomUUID().toString());
      row.setStatus("PENDING");
      row.setQuestionJson(mapper.writeValueAsString(question));
      row.setEvaluatedAnswer(question.answer());
      row.setKnowledgeBaseIdsJson("[]");
      row.setRuleVersion("S4-evidence-v1");
      row.setCreatedAt(Instant.now());
      pending.add(row);
    }
    reviews.saveAll(pending);
    if ("TEXT".equals(kind)) texts.findBySessionId(id).orElseThrow(ReviewSources::notFound).markAutoReviewPrepared();
    else voices.findById(ReviewSources.voiceId(id)).orElseThrow(ReviewSources::notFound).markAutoReviewPrepared();
  }
}
