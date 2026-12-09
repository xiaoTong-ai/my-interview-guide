package interview.guide.modules.interview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.model.TextTimelineResponse;
import interview.guide.modules.interview.model.TextTimelineResponse.QuestionResponse;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class TextTimelineService {
  private final InterviewSessionRepository sessions;
  private final InterviewAnswerRepository answers;
  private final ObjectMapper mapper;

  @Transactional(readOnly = true)
  public TextTimelineResponse timeline(String sessionId) {
    var session = sessions.findBySessionId(sessionId).orElseThrow(() ->
        new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问"));
    if (!CurrentUser.require().id().equals(session.getOwnerId())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
    }
    var submitted = answers.findBySessionIdOrderByQuestionIndex(session.getId()).stream()
        .collect(Collectors.toMap(InterviewAnswerEntity::getQuestionIndex, Function.identity()));
    try {
      List<InterviewQuestionDTO> questions = mapper.readValue(session.getQuestionsJson(),
          new TypeReference<List<InterviewQuestionDTO>>() {});
      return new TextTimelineResponse(sessionId,
          "方向：" + session.getSkillId() + "；难度：" + session.getDifficulty()
              + "；模型：" + session.getLlmProvider(), questions.stream().map(question -> {
            var answer = submitted.get(question.questionIndex());
            String content = answer == null ? null : answer.getUserAnswer();
            // 评估可能为未作答题创建空答案行，不能将其创建时间误作用户提交时间。
            String status = content == null ? "UNANSWERED" : content.isBlank() ? "SKIPPED" : "SUBMITTED";
            return new QuestionResponse(question.questionIndex(), question.parentQuestionIndex(),
                question.isFollowUp(), question.question(), content, status,
                content == null ? null : answer.getAnsweredAt());
          }).toList());
    } catch (JacksonException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "历史题目记录读取失败", e);
    }
  }
}
