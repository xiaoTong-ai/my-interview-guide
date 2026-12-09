package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.evaluation.EvaluationReport;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.review.model.ReviewDTO.EvaluateRequest;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewEvaluationRepository;
import interview.guide.modules.voiceinterview.service.VoiceEvaluationStore;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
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

@SpringBootTest(classes = ReviewStoreTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:review-store;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class ReviewStoreTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({ReviewStore.class, ReviewSources.class, VoiceEvaluationStore.class})
  static class Config {
    @Bean ObjectMapper mapper() { return new ObjectMapper(); }
  }
  @Autowired ReviewStore store;
  @Autowired ReviewSources sources;
  @Autowired ReviewEvaluationRepository evaluations;
  @Autowired InterviewSessionRepository sessions;
  @Autowired InterviewAnswerRepository answers;
  @Autowired VoiceInterviewSessionRepository voices;
  @Autowired VoiceTurnRepository turns;
  @Autowired VoiceEvaluationStore voiceEvaluationStore;
  @Autowired VoiceInterviewEvaluationRepository voiceEvaluations;
  @Autowired ObjectMapper mapper;
  private String id;
  private InterviewSessionEntity parent;

  @BeforeEach void setup() {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity("alice", "alice", "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    id = UUID.randomUUID().toString();
    parent = new InterviewSessionEntity();
    parent.setSessionId(id);
    parent.setQuestionsJson(mapper.writeValueAsString(List.of(
        InterviewQuestionDTO.create(0, "说明索引原理", "MYSQL", "数据库"),
        InterviewQuestionDTO.create(1, "说明缓存原理", "REDIS", "缓存"))));
    parent.setTotalQuestions(2);
    parent.setOverallScore(72);
    parent = sessions.save(parent);
    var answer = new InterviewAnswerEntity();
    answer.setSession(parent); answer.setQuestionIndex(0); answer.setQuestion("说明索引原理");
    answer.setUserAnswer("使用 B+ 树"); answer.setScore(72);
    answers.save(answer);
  }
  @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
  private EvaluateRequest request(String requestId) { return new EvaluateRequest(requestId, null, List.of()); }

  @Test @DisplayName("重试同一请求不会新增版本，新请求追加版本且原始回答与总分不变")
  void idempotencyAndVersions() {
    String first = store.create("TEXT", id, "0", "alice", request("request-" + id));
    assertThat(store.create("TEXT", id, "0", "alice", request("request-" + id))).isEqualTo(first);
    store.create("TEXT", id, "0", "alice", request("another-" + id));
    assertThat(store.versions("TEXT", id)).extracting(e -> e.getVersion()).containsExactly(2, 1);
    assertThat(sessions.findBySessionId(id).orElseThrow().getOverallScore()).isEqualTo(72);
    assertThat(answers.findBySessionIdOrderByQuestionIndex(parent.getId()).getFirst().getUserAnswer()).isEqualTo("使用 B+ 树");
  }

  @Test @DisplayName("跨账号读取、提交重评与错误种类地址均不泄露资源")
  void ownership() {
    assertThatThrownBy(() -> sources.questions("TEXT", id, "bob")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.create("TEXT", id, "0", "bob", request(id))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> sources.questions("INVALID", id, "alice")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> sources.questions("VOICE", "not-a-number", "alice")).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("未作答题不能评分，文字回答不能被转写校正接口覆盖")
  void rejectsMissingAndTextCorrection() {
    assertThatThrownBy(() -> store.create("TEXT", id, "1", "alice", request(id))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.create("TEXT", id, "0", "alice", new EvaluateRequest(id, "新回答", List.of())))
        .isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("语音校正只保存新版本，原始转写和提交文字保持不变")
  void voiceCorrectionIsSnapshot() {
    var voice = VoiceInterviewSessionEntity.builder().userId("alice").skillId("ai-agent-dev")
        .roleType("ai-agent-dev").startTime(LocalDateTime.now()).build();
    voice = voices.save(voice);
    var ai = new VoiceTurnEntity(); ai.setSessionId(voice.getId()); ai.setSpeaker("AI");
    ai.setSequenceNum(0); ai.setSubmittedText("介绍 Agent 结构"); ai = turns.save(ai);
    var user = new VoiceTurnEntity(); user.setSessionId(voice.getId()); user.setSpeaker("USER");
    user.setSequenceNum(1); user.setParentTurnId(ai.getId()); user.setOriginalText("我用挨gent");
    user.setSubmittedText("我用挨gent"); user.setStatus("SUBMITTED"); user = turns.save(user);
    String result = store.create("VOICE", voice.getId().toString(), user.getId().toString(), "alice",
        new EvaluateRequest(id, "我用 Agent", List.of()));
    assertThat(evaluations.findById(result).orElseThrow().getEvaluatedAnswer()).isEqualTo("我用 Agent");
    assertThat(turns.findById(user.getId()).orElseThrow().getOriginalText()).isEqualTo("我用挨gent");
    assertThat(turns.findById(user.getId()).orElseThrow().getSubmittedText()).isEqualTo("我用挨gent");
  }

  @Test @DisplayName("旧租约的迟到结果不能覆盖重新认领的任务，失败不改原分数")
  void staleTaskCannotOverwrite() {
    String result = store.create("TEXT", id, "0", "alice", request(id));
    var old = store.claim(result);
    var expired = evaluations.findById(result).orElseThrow();
    expired.setLeaseUntil(Instant.now().minusSeconds(1)); evaluations.save(expired);
    var current = store.claim(result);
    store.save(result, old.getTaskToken(), "old", "old", null, "old");
    assertThat(evaluations.findById(result).orElseThrow().getStatus()).isEqualTo("PROCESSING");
    store.save(result, current.getTaskToken(), "test", "test", null, "服务失败");
    assertThat(evaluations.findById(result).orElseThrow().getStatus()).isEqualTo("FAILED");
    assertThat(sessions.findBySessionId(id).orElseThrow().getOverallScore()).isEqualTo(72);
  }

  @Test @DisplayName("语音评估重试更新同一报告，删除会话后迟到保存不再插入")
  void voiceEvaluationRetryAndDeletion() {
    var voice = voices.save(VoiceInterviewSessionEntity.builder().roleType("ai-agent-dev")
        .startTime(LocalDateTime.now()).build());
    var report = new EvaluationReport(voice.getId().toString(), 1, 70, List.of(), List.of(),
        "已评估", List.of(), List.of(), List.of());
    voiceEvaluationStore.save(voice.getId(), report);
    Long originalId = voiceEvaluations.findBySessionId(voice.getId()).orElseThrow().getId();
    voiceEvaluationStore.save(voice.getId(), report);
    assertThat(voiceEvaluations.findBySessionId(voice.getId()).orElseThrow().getId()).isEqualTo(originalId);
    voices.deleteById(voice.getId());
    voiceEvaluationStore.save(voice.getId(), report);
    assertThat(voiceEvaluations.findBySessionId(voice.getId()).orElseThrow().getId()).isEqualTo(originalId);
  }
}
