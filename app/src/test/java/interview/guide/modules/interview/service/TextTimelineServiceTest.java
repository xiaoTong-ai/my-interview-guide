package interview.guide.modules.interview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("S2 文字面试原始记录")
class TextTimelineServiceTest {
  private final InterviewSessionRepository sessions = mock(InterviewSessionRepository.class);
  private final InterviewAnswerRepository answers = mock(InterviewAnswerRepository.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private final TextTimelineService service = new TextTimelineService(sessions, answers, mapper);
  private InterviewSessionEntity session;

  @BeforeEach
  void setup() {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity("owner", "user", "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    session = new InterviewSessionEntity();
    session.setId(1L);
    session.setSessionId("text-1");
    session.setCurrentQuestionIndex(2);
    ReflectionTestUtils.setField(session, "ownerId", "owner");
    when(sessions.findBySessionId("text-1")).thenReturn(Optional.of(session));
  }

  @AfterEach
  void cleanup() { RequestContextHolder.resetRequestAttributes(); }

  @Test
  @DisplayName("保留预生成主问题和追问关系，区分已提交、已跳过、未作答，不依赖评估成功")
  void submittedSkippedAndUnanswered() {
    session.setQuestionsJson(mapper.writeValueAsString(List.of(
        InterviewQuestionDTO.create(0, "主问题", "JAVA", "Java"),
        InterviewQuestionDTO.create(1, "追问", "JAVA", "Java", null, true, 0),
        InterviewQuestionDTO.create(2, "未作答的问题", "JAVA", "Java"))));
    var answer = new InterviewAnswerEntity();
    answer.setQuestionIndex(0);
    answer.setUserAnswer("正式回答");
    answer.setAnsweredAt(LocalDateTime.now());
    var skipped = new InterviewAnswerEntity();
    skipped.setQuestionIndex(1);
    skipped.setUserAnswer("");
    var evaluatedEmpty = new InterviewAnswerEntity();
    evaluatedEmpty.setQuestionIndex(2);
    evaluatedEmpty.setAnsweredAt(LocalDateTime.now());
    when(answers.findBySessionIdOrderByQuestionIndex(1L)).thenReturn(List.of(answer, skipped, evaluatedEmpty));
    var result = service.timeline("text-1");
    assertThat(result.questions()).extracting(q -> q.status())
        .containsExactly("SUBMITTED", "SKIPPED", "UNANSWERED");
    assertThat(result.questions().getFirst().answer()).isEqualTo("正式回答");
    assertThat(result.questions().get(1).parentQuestionIndex()).isZero();
    assertThat(result.questions().getFirst().submittedAt()).isEqualTo(answer.getAnsweredAt());
    assertThat(result.questions().getLast().submittedAt()).isNull();
  }

  @Test
  @DisplayName("跨账号读取在查询回答之前被拒绝")
  void rejectsOtherOwner() {
    ReflectionTestUtils.setField(session, "ownerId", "other-owner");
    assertThatThrownBy(() -> service.timeline("text-1")).isInstanceOf(BusinessException.class);
    verifyNoInteractions(answers);
  }
}
