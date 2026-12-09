package interview.guide.modules.voiceinterview.service;

import interview.guide.common.evaluation.EvaluationReport;
import interview.guide.modules.voiceinterview.model.VoiceInterviewEvaluationEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewEvaluationRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 评分模型在事务外运行；保存时锁定原会话，保证重试幂等及删除后不再写入。 */
@Service
@RequiredArgsConstructor
public class VoiceEvaluationStore {
  private final VoiceInterviewSessionRepository sessions;
  private final VoiceInterviewEvaluationRepository evaluations;
  private final ObjectMapper mapper;

  @Transactional
  public void save(Long sessionId, EvaluationReport report) {
    var session = sessions.findByIdForUpdate(sessionId).orElse(null);
    if (session == null) return;
    var entity = evaluations.findBySessionId(sessionId)
        .orElseGet(() -> VoiceInterviewEvaluationEntity.builder().sessionId(sessionId).build());
    entity.setOverallScore(report == null ? null : report.overallScore());
    entity.setOverallFeedback(report == null ? "本次语音面试未形成有效对话记录，暂无可评估内容。" : report.overallFeedback());
    entity.setQuestionEvaluationsJson(report == null ? "[]" : mapper.writeValueAsString(report.questionDetails()));
    entity.setStrengthsJson(report == null ? "[]" : mapper.writeValueAsString(report.strengths()));
    entity.setImprovementsJson(report == null ? "[\"请先完成至少一轮有效问答后再生成评估。\"]"
        : mapper.writeValueAsString(report.improvements()));
    entity.setReferenceAnswersJson(report == null ? "[]" : mapper.writeValueAsString(report.referenceAnswers()));
    entity.setInterviewerRole(session.getRoleType());
    entity.setInterviewDate(session.getStartTime());
    evaluations.save(entity);
  }
}
