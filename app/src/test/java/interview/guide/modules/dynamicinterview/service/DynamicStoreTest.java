package interview.guide.modules.dynamicinterview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import interview.guide.common.exception.BusinessException;
import interview.guide.modules.voiceinterview.service.InterviewOpening;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Action;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.AnswerRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.ControlRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.CreateRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Kind;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Style;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.voiceinterview.service.VoiceInterviewService;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewMessageRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(classes = DynamicStoreTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:dynamic-state;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class DynamicStoreTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({DynamicStore.class, DynamicLegacyStore.class})
  static class Config {
    @Bean ObjectMapper mapper() { return new ObjectMapper(); }
    @Bean DynamicTime clock() { return mock(DynamicTime.class); }
    @Bean DynamicProperties properties() { return new DynamicProperties(); }
    @Bean VoiceInterviewService voice() { return mock(VoiceInterviewService.class); }
  }
  @Autowired DynamicStore store;
  @Autowired DynamicTime clock;
  @Autowired DynamicProperties properties;
  @Autowired InterviewAnswerRepository answers;
  @Autowired InterviewSessionRepository texts;
  @Autowired DynamicSessionRepository sessions;
  @Autowired VoiceInterviewSessionRepository voices;
  @Autowired VoiceInterviewMessageRepository messages;
  private String id;
  private final Instant start = Instant.parse("2026-12-09T01:00:00Z");

  @BeforeEach void setup() {
    asUser("alice");
    properties.setDisconnectSeconds(20);
    properties.setDecisionLeaseSeconds(120);
    properties.setAnswerGraceSeconds(60);
    when(clock.now()).thenReturn(start);
    id = "dyn-" + UUID.randomUUID().toString().substring(0, 28);
    store.create(id, new CreateRequest(id, Kind.TEXT, "java-backend", "mid", "test", null,
        3, 1, 2, Style.STANDARD, null, null), List.of(
        InterviewQuestionDTO.create(0, "介绍你的项目", "PROJECT", "项目"),
        InterviewQuestionDTO.create(1, "解释事务隔离", "MYSQL", "数据库"),
        InterviewQuestionDTO.create(2, "解释缓存设计", "REDIS", "缓存")), null);
  }
  @Test @DisplayName("语音视频首题为自我介绍且恢复读取不会重复插入")
  void introductionIsPersistedAsFirstQuestion() {
    String voicePlanId = "dyn-" + UUID.randomUUID().toString().substring(0, 28);
    var plan = InterviewOpening.prepend(List.of(
        InterviewQuestionDTO.create(0, "解释事务隔离", "MYSQL", "数据库"),
        InterviewQuestionDTO.create(1, "解释缓存设计", "REDIS", "缓存")), 3);
    store.create(voicePlanId, new CreateRequest(voicePlanId, Kind.VOICE, "backend", "mid", "test", null,
        3, 1, 2, Style.STANDARD, null, null), plan, null);
    var first = store.read(voicePlanId, "alice");
    assertThat(first.questions()).hasSize(1);
    assertThat(first.questions().getFirst().question()).contains("自我介绍");
    assertThat(store.read(voicePlanId, "alice").currentQuestionId()).isEqualTo(first.currentQuestionId());
  }

  @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
  private void asUser(String owner) {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(owner, owner, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
  private DynamicSessionResponse read() { return store.read(id, "alice"); }
  private AnswerRequest answerRequest(String text) {
    var state = read();
    return new AnswerRequest(state.currentQuestionId(), UUID.randomUUID().toString(), state.revision(), text);
  }
  private DynamicStore.DecisionWork submit() {
    store.submit(id, "alice", answerRequest("我使用 Redis 缓存，并设计了异步重试队列"));
    return store.claim(id);
  }
  private void control(Action action, Style style) {
    store.control(id, "alice", new ControlRequest(UUID.randomUUID().toString(), read().revision(), action, style));
  }
  private DynamicDecisionModel.Decision follow() {
    return new DynamicDecisionModel.Decision("FOLLOW_UP", "异步重试如何保证幂等？", "异步重试队列", "回答提到重试，需确认一致性处理", "PRINCIPLE");
  }

  @Test @DisplayName("动态追问保留实际原文、触发问题、根主问题，并严格限制每题两轮")
  void evidenceAndLimits() {
    String root = read().currentQuestionId();
    store.apply(submit(), follow());
    var second = read().questions().get(1);
    assertThat(second.rootQuestionId()).isEqualTo(root);
    assertThat(second.triggerQuestionId()).isEqualTo(root);
    assertThat(second.evidence()).isEqualTo("异步重试队列");
    store.apply(submit(), follow());
    store.apply(submit(), follow());
    var state = read();
    assertThat(state.mainNumber()).isEqualTo(2);
    assertThat(state.questions()).hasSize(4);
    assertThat(state.questions().getLast().followUpRound()).isZero();
    assertThat(answers.findBySession_SessionIdOrderByQuestionIndex(id)).hasSize(3);
  }

  @Test @DisplayName("同一回答并发重试只落库一次且拒绝覆盖已提交回答")
  void concurrentIdempotency() throws Exception {
    var request = answerRequest("使用 Redis 缓存");
    try (var executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2))) {
      var first = executor.submit(() -> store.submit(id, "alice", request));
      var second = executor.submit(() -> store.submit(id, "alice", request));
      first.get(15, TimeUnit.SECONDS);
      second.get(15, TimeUnit.SECONDS);
    }
    assertThat(read().questions().getFirst().answer()).isEqualTo("使用 Redis 缓存");
    assertThat(answers.findBySession_SessionIdOrderByQuestionIndex(id)).hasSize(1);
    assertThatThrownBy(() -> store.submit(id, "alice", new AnswerRequest(request.questionId(), request.requestId(), 0, "更改原回答")))
        .isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("切换风格让旧决策失效，新决策使用新风格且不丢失回答")
  void styleInvalidatesOldWork() {
    var old = submit();
    control(Action.STYLE, Style.CHALLENGING);
    store.apply(old, follow());
    assertThat(read().questions()).hasSize(1);
    var replacement = store.claim(id);
    assertThat(replacement.style()).isEqualTo("CHALLENGING");
    store.apply(replacement, follow());
    assertThat(read().questions().getLast().style()).isEqualTo("CHALLENGING");
  }

  @Test @DisplayName("换题和结束后迟到的模型结果不能新增问题")
  void lateResult() {
    var work = submit();
    control(Action.SKIP, null);
    store.apply(work, follow());
    assertThat(read().questions()).hasSize(2);
    var next = submit();
    control(Action.END, null);
    store.apply(next, follow());
    assertThat(read().state()).isEqualTo("COMPLETED");
    assertThat(read().questions()).hasSize(2);
    assertThat(texts.findBySessionId(id).orElseThrow().getTotalQuestions()).isEqualTo(2);
  }

  @Test @DisplayName("暂停期间不扣有效时间，恢复后从剩余时间继续")
  void pauseClock() {
    when(clock.now()).thenReturn(start.plusSeconds(10));
    control(Action.PAUSE, null);
    when(clock.now()).thenReturn(start.plusSeconds(3600));
    assertThat(read().remainingSeconds()).isEqualTo(50);
    control(Action.RESUME, null);
    when(clock.now()).thenReturn(start.plusSeconds(3605));
    assertThat(read().remainingSeconds()).isEqualTo(45);
  }

  @Test @DisplayName("断线按最后心跳停止计时，页面读取不会恢复计时")
  void disconnectedClock() {
    when(clock.now()).thenReturn(start.plusSeconds(10));
    store.heartbeat(id, "alice");
    when(clock.now()).thenReturn(start.plusSeconds(40));
    assertThat(read().state()).isEqualTo("PAUSED");
    assertThat(read().remainingSeconds()).isEqualTo(50);
    when(clock.now()).thenReturn(start.plusSeconds(400));
    assertThat(read().remainingSeconds()).isEqualTo(50);
  }

  private void reachDeadline() {
    for (int second : List.of(15, 30, 45, 59)) {
      when(clock.now()).thenReturn(start.plusSeconds(second));
      store.heartbeat(id, "alice");
    }
    when(clock.now()).thenReturn(start.plusSeconds(60));
  }
  @Test @DisplayName("到时进入宽限，仍允许当前题提交且直接交卷")
  void deadlineAnswer() {
    var request = answerRequest("到时提交当前答案");
    reachDeadline();
    store.submit(id, "alice", request);
    assertThat(read().state()).isEqualTo("COMPLETED");
    assertThat(read().questions()).hasSize(1);
    assertThat(read().questions().getFirst().answer()).isEqualTo("到时提交当前答案");
  }
  @Test @DisplayName("宽限期换题直接结束，不能在到时后继续出题")
  void noQuestionsAfterDeadline() {
    reachDeadline();
    assertThat(read().state()).isEqualTo("GRACE");
    control(Action.SKIP, null);
    assertThat(read().state()).isEqualTo("COMPLETED");
    assertThat(read().questions()).hasSize(1);
  }
  @Test @DisplayName("宽限结束自动交卷，已过期回答不被写入")
  void graceExpires() {
    reachDeadline();
    read();
    when(clock.now()).thenReturn(start.plusSeconds(121));
    assertThat(read().state()).isEqualTo("COMPLETED");
    assertThatThrownBy(() -> store.submit(id, "alice", answerRequest("迟到的答案"))).isInstanceOf(BusinessException.class);
    assertThat(read().questions().getFirst().answer()).isNull();
  }
  @Test @DisplayName("模型失败可重试，原回答与已消耗轮数保持不变")
  void failedRetry() {
    var work = submit();
    store.fail(work);
    assertThat(read().state()).isEqualTo("FAILED");
    control(Action.RETRY, null);
    var retried = store.claim(id);
    assertThat(retried.answer()).isEqualTo(work.answer());
    assertThat(retried.token()).isNotEqualTo(work.token());
    store.apply(work, follow());
    assertThat(read().questions()).hasSize(1);
    store.apply(retried, follow());
    assertThat(read().questions()).hasSize(2);
  }
  @Test @DisplayName("模型不得捏造回答依据或未经用户明确要求提前结束")
  void fabricatedEvidence() {
    store.apply(submit(), new DynamicDecisionModel.Decision("FOLLOW_UP", "解释服务网格", "未提到的内容", "原因", "DETAIL"));
    assertThat(read().mainNumber()).isEqualTo(2);
    store.apply(submit(), new DynamicDecisionModel.Decision("END", "", "", "模型建议结束", ""));
    assertThat(read().state()).isEqualTo("ACTIVE");
    assertThat(read().mainNumber()).isEqualTo(3);
  }
  @Test @DisplayName("读取、提交、操作与心跳都拒绝其他账号；删除原记录后任务不能复活")
  void ownershipAndDeletion() {
    var request = answerRequest("回答");
    assertThatThrownBy(() -> store.read(id, "bob")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.submit(id, "bob", request)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.control(id, "bob", new ControlRequest("other", 0, Action.END, null))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.heartbeat(id, "bob")).isInstanceOf(BusinessException.class);
    var work = submit();
    texts.delete(texts.findBySessionId(id).orElseThrow());
    store.apply(work, follow());
    assertThat(texts.findBySessionId(id)).isEmpty();
    assertThatThrownBy(this::read).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("错误的问题编号或过期版本不能把回答写入下一题")
  void staleSubmission() {
    var old = answerRequest("旧题回答");
    control(Action.SKIP, null);
    assertThatThrownBy(() -> store.submit(id, "alice", old)).isInstanceOf(BusinessException.class);
    var next = answerRequest("新题回答");
    control(Action.STYLE, Style.GUIDED);
    assertThatThrownBy(() -> store.submit(id, "alice", next)).isInstanceOf(BusinessException.class);
    assertThat(answers.findBySession_SessionIdOrderByQuestionIndex(id)).isEmpty();
  }

  @Test @DisplayName("同一换题操作重试只推进一次，重复播报不消耗题数")
  void controlIdempotency() {
    var command = new ControlRequest("skip-once", read().revision(), Action.SKIP, null);
    store.control(id, "alice", command);
    store.control(id, "alice", command);
    assertThat(read().mainNumber()).isEqualTo(2);
    control(Action.REPEAT, null);
    assertThat(read().questions()).hasSize(2);
  }

  @Test @DisplayName("任务租约过期后可重新生成，旧租约的迟到结果不能发布")
  void leaseExpiry() {
    properties.setDecisionLeaseSeconds(10);
    var old = submit();
    when(clock.now()).thenReturn(start.plusSeconds(11));
    assertThat(read().state()).isEqualTo("FAILED");
    control(Action.RETRY, null);
    var replacement = store.claim(id);
    store.apply(old, follow());
    assertThat(read().questions()).hasSize(1);
    store.apply(replacement, follow());
    assertThat(read().questions()).hasSize(2);
  }

  @Test @DisplayName("语音共用动态规则并按问题顺序同步历史，重复播报不产生评分题目")
  void voiceParity() {
    var voice = voices.saveAndFlush(VoiceInterviewSessionEntity.builder().roleType("java-backend")
        .currentPhase(VoiceInterviewSessionEntity.InterviewPhase.TECH).build());
    id = "dyn-voice-" + UUID.randomUUID().toString().substring(0, 20);
    store.create(id, new CreateRequest(id, Kind.VOICE, "java-backend", "mid", "test", null,
        3, 1, 2, Style.GUIDED, null, null), List.of(
        InterviewQuestionDTO.create(0, "介绍项目", "PROJECT", "项目"),
        InterviewQuestionDTO.create(1, "解释事务", "MYSQL", "数据库")), voice.getId());
    var work = submit();
    store.apply(work, follow());
    control(Action.REPEAT, null);
    var history = messages.findBySessionIdOrderBySequenceNumAsc(voice.getId());
    assertThat(history).hasSize(2);
    assertThat(history.getFirst().getAiGeneratedText()).isEqualTo("介绍项目");
    assertThat(history.getFirst().getUserRecognizedText()).isEqualTo(work.answer());
    assertThat(history.getLast().getUserRecognizedText()).isNull();
    assertThat(read().voiceSessionId()).isEqualTo(voice.getId());
    assertThat(read().questions().getLast().followUpRound()).isEqualTo(1);
  }
}
