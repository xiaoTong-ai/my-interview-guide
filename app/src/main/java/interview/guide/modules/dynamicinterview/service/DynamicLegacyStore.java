package interview.guide.modules.dynamicinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.model.AsyncTaskStatus;
import interview.guide.modules.dynamicinterview.model.DynamicQuestionEntity;
import interview.guide.modules.dynamicinterview.model.DynamicSessionEntity;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.resume.repository.ResumeRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewMessageEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewMessageRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 与动态账本在同一短事务中同步现有文字历史与评分输入。 */
@Service
@RequiredArgsConstructor
public class DynamicLegacyStore {
  private final InterviewSessionRepository sessions;
  private final InterviewAnswerRepository answers;
  private final ResumeRepository resumes;
  private final ObjectMapper mapper;
  private final VoiceInterviewMessageRepository voiceMessages;
  private final VoiceInterviewSessionRepository voiceSessions;

  @Transactional
  public void createText(String id, String skillId, String difficulty, String provider,
      Long resumeId) {
    var session = new InterviewSessionEntity();
    session.setSessionId(id);
    session.setSkillId(skillId);
    session.setDifficulty(difficulty);
    session.setLlmProvider(provider);
    session.setSourceType("DYNAMIC");
    session.setStatus(InterviewSessionEntity.SessionStatus.IN_PROGRESS);
    session.setTotalQuestions(0);
    session.setCurrentQuestionIndex(0);
    session.setQuestionsJson("[]");
    if (resumeId != null) session.setResume(resumes.findById(resumeId).orElseThrow(() ->
        new BusinessException(ErrorCode.NOT_FOUND, "简历不存在或不可访问")));
    sessions.save(session);
  }

  @Transactional
  public void answer(DynamicSessionEntity dynamic, DynamicQuestionEntity question) {
    if (dynamic.getTextSessionId() == null) {
      return;
    }
    var session = sessions.findBySessionIdForUpdate(dynamic.getTextSessionId()).orElseThrow(() ->
        new BusinessException(ErrorCode.NOT_FOUND, "面试记录不存在或不可访问"));
    var answer = new InterviewAnswerEntity();
    answer.setSession(session);
    answer.setQuestionIndex(question.getSequenceNum());
    answer.setQuestion(question.getQuestion());
    answer.setCategory(question.getCategory());
    answer.setUserAnswer(question.getAnswer());
    answers.save(answer);
    session.setCurrentQuestionIndex(question.getSequenceNum() + 1);
  }

  @Transactional
  public void sync(DynamicSessionEntity dynamic, List<DynamicQuestionEntity> asked,
      List<InterviewQuestionDTO> plan) {
    if (dynamic.getTextSessionId() == null) {
      var parent = voiceSessions.findByIdForUpdate(dynamic.getVoiceSessionId()).orElseThrow(() ->
          new BusinessException(ErrorCode.NOT_FOUND, "语音面试不存在或不可访问"));
      var existing = voiceMessages.findBySessionIdOrderBySequenceNumAsc(parent.getId()).stream()
          .collect(Collectors.toMap(VoiceInterviewMessageEntity::getSequenceNum, item -> item));
      var mirrored = asked.stream().map(question -> {
        var message = existing.get(question.getSequenceNum());
        if (message == null) message = VoiceInterviewMessageEntity.builder()
            .sessionId(parent.getId()).messageType("DIALOGUE").phase(parent.getCurrentPhase())
            .sequenceNum(question.getSequenceNum()).aiGeneratedText(question.getQuestion()).build();
        message.setUserRecognizedText(question.getAnswer());
        return message;
      }).toList();
      voiceMessages.saveAll(mirrored);
      return;
    }
    var session = sessions.findBySessionIdForUpdate(dynamic.getTextSessionId()).orElseThrow(() ->
        new BusinessException(ErrorCode.NOT_FOUND, "面试记录不存在或不可访问"));
    Map<String, Integer> positions = asked.stream().collect(Collectors.toMap(
        DynamicQuestionEntity::getId, DynamicQuestionEntity::getSequenceNum));
    var questions = asked.stream().map(item -> {
      var seed = plan.get(item.getMainIndex());
      boolean follow = item.getFollowUpRound() > 0;
      return new InterviewQuestionDTO(item.getSequenceNum(), item.getQuestion(), seed.type(),
          item.getCategory(), seed.topicSummary(), item.getAnswer(), null, null, follow,
          follow ? positions.get(item.getRootQuestionId()) : null,
          follow ? null : seed.referenceAnswer(), follow ? null : seed.keyPoints(),
          follow ? null : seed.scoringRubric(), seed.sourceContext());
    }).toList();
    session.setQuestionsJson(mapper.writeValueAsString(questions));
    session.setTotalQuestions(questions.size());
    if ("COMPLETED".equals(dynamic.getState())) {
      session.setCurrentQuestionIndex(questions.size());
      session.setStatus(InterviewSessionEntity.SessionStatus.COMPLETED);
      session.setEvaluateStatus(AsyncTaskStatus.PENDING);
      session.setCompletedAt(LocalDateTime.now());
    }
  }
}
