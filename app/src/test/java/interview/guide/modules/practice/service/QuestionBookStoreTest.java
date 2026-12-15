package interview.guide.modules.practice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.reset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.llmprovider.service.LlmProviderConfigService;
import interview.guide.modules.llmprovider.dto.ProviderDTO;
import interview.guide.modules.interview.model.InterviewAnswerEntity;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import interview.guide.modules.interview.repository.InterviewAnswerRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.practice.model.PracticeDTO.CollectRequest;
import interview.guide.modules.practice.model.PracticeDTO.CreateAttemptRequest;
import interview.guide.modules.practice.model.PracticeDTO.Mode;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceRequest;
import interview.guide.modules.practice.model.PracticeDTO.SubmitRequest;
import interview.guide.modules.practice.model.PracticeDTO.UpdateRequest;
import interview.guide.modules.practice.model.PracticeDTO.Mastery;
import interview.guide.modules.practice.model.PracticeDTO.QuestionType;
import interview.guide.modules.practice.repository.PracticeAttemptRepository;
import interview.guide.modules.practice.repository.QuestionBookPreferenceRepository;
import interview.guide.modules.practice.repository.QuestionBookRepository;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import interview.guide.modules.review.model.ReviewDTO.Speech;
import interview.guide.modules.review.model.ReviewEvaluationEntity;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import interview.guide.modules.review.service.ReviewSources;
import interview.guide.modules.review.service.AutomaticReviewStore;
import java.time.LocalDateTime;
import interview.guide.modules.practice.repository.AutomaticReviewRepository;
import interview.guide.modules.review.service.ReviewMaterials;
import interview.guide.modules.review.service.ReviewModel;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(classes = QuestionBookStoreTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:question-book;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class QuestionBookStoreTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({QuestionBookStore.class, PracticeStore.class, PracticeProperties.class, ReviewSources.class, PracticeViews.class,
      AutomaticReviewStore.class, QuestionBookService.class, PracticeWorkService.class, PracticeAudioFiles.class, PracticeService.class})
  static class Config {
    @Bean ObjectMapper mapper() { return new ObjectMapper(); }
    @Bean ReviewMaterials materials() { return mock(ReviewMaterials.class); }
    @Bean ReviewModel model() { return mock(ReviewModel.class); }
    @Bean RecordingStorage storage() { return mock(RecordingStorage.class); }
    @Bean PracticeTranscriber transcriber() { return mock(PracticeTranscriber.class); }
    @Bean PracticeComparison comparison() { return mock(PracticeComparison.class); }
    @Bean LlmProviderConfigService providers() { return mock(LlmProviderConfigService.class); }
  }
  @Autowired AutomaticReviewStore automaticReviews;
  @Autowired AutomaticReviewRepository automaticCandidates;
  @Autowired QuestionBookStore books;
  @Autowired PracticeStore practice;
  @Autowired QuestionBookRepository entries;
  @Autowired PracticeAttemptRepository attempts;
  @Autowired QuestionBookPreferenceRepository preferences;
  @Autowired ReviewEvaluationRepository reviews;
  @Autowired InterviewSessionRepository texts;
  @Autowired InterviewAnswerRepository answers;
  @Autowired ObjectMapper mapper;
  @Autowired QuestionBookService service;
  @Autowired PracticeService practiceService;
  @Autowired PracticeWorkService worker;
  @Autowired PracticeProperties properties;
  @Autowired ReviewModel model;
  @Autowired LlmProviderConfigService providers;
  @Autowired PracticeTranscriber transcriber;
  @TempDir Path directory;
  private String sessionId;
  private InterviewSessionEntity parent;

  @BeforeEach void setup() {
    attempts.deleteAll(); entries.deleteAll(); preferences.deleteAll(); reviews.deleteAll(); answers.deleteAll(); texts.deleteAll();
    asUser("alice"); sessionId = UUID.randomUUID().toString();
    properties.setStagingDirectory(directory.toString()); reset(model, providers, transcriber);
    parent = new InterviewSessionEntity(); parent.setSessionId(sessionId); parent.setOverallScore(72); parent.setTotalQuestions(2);
    parent.setLlmProvider("test");
    parent.setQuestionsJson(mapper.writeValueAsString(List.of(InterviewQuestionDTO.create(0, "解释缓存与数据库一致性", "REDIS", "缓存"),
        InterviewQuestionDTO.create(1, "失败时如何补偿", "REDIS", "缓存", "一致性", true, 0))));
    parent = texts.save(parent);
    var answer = new InterviewAnswerEntity(); answer.setSession(parent); answer.setQuestionIndex(0);
    answer.setQuestion("解释缓存与数据库一致性"); answer.setUserAnswer("我使用 Redis 缓存"); answer.setScore(72); answers.save(answer);
  }
  @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
  private void asUser(String owner) {
    var request = new MockHttpServletRequest(); request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(owner, owner, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
  private CollectRequest collectRequest(String evaluation) { return new CollectRequest("TEXT", sessionId, "0", evaluation); }
  private String collect() { return books.collect(collectRequest(null), "alice", false); }
  private Analysis analysis(Integer score) {
    return new Analysis(score == null ? "FAILED" : "COMPLETE", score == null ? null : new Assessment(score, "补充一致性", List.of(),
        List.of(new Finding("关键点遗漏", "", "数据库一致性", "补充失败重试方案"))),
        new Speech("UNAVAILABLE", "无音频", null, null, null, null, null, null, List.of(), List.of()), "NOT_SELECTED", List.of(), "未选择资料");
  }
  private String review(Integer score) {
    var row = new ReviewEvaluationEntity(); row.setId(UUID.randomUUID().toString()); row.setOwnerId("alice"); row.setTextSessionId(sessionId);
    row.setQuestionKey("0"); row.setVersion(reviews.findByTextSessionIdOrderByCreatedAtDesc(sessionId).size() + 1); row.setRequestId(UUID.randomUUID().toString()); row.setStatus("PARTIAL");
    row.setQuestionJson("{}"); row.setEvaluatedAnswer("我使用 Redis 缓存"); row.setKnowledgeBaseIdsJson("[]");
    row.setCreatedAt(Instant.now().plusMillis(5)); row.setRuleVersion("S4-evidence-v1"); row.setProvider("test"); row.setModel("test-model");
    row.setResultJson(mapper.writeValueAsString(analysis(score))); reviews.save(row); return row.getId();
  }
  private String draft(String entry, Mode mode) { return practice.create(entry, "alice", new CreateAttemptRequest(UUID.randomUUID().toString(), mode)); }

  @Test @DisplayName("重复收藏只产生一个条目，问题组与原回答形成独立快照")
  void collectIsIdempotent() {
    String entry = collect(); assertThat(collect()).isEqualTo(entry);
    var row = entries.findById(entry).orElseThrow();
    assertThat(row.isFavorite()).isTrue(); assertThat(row.isAutomatic()).isFalse();
    assertThat(row.getContextJson()).contains("失败时如何补偿");
    assertThat(row.getQuestionJson()).contains("我使用 Redis 缓存");
    assertThat(row.getReasonsJson()).isEqualTo("[]");
  }

  @Test @DisplayName("没有可靠题目文字的旧记录不能收录，避免生成无题评分")
  void rejectsEmptyQuestion() {
    parent.setQuestionsJson(mapper.writeValueAsString(List.of(InterviewQuestionDTO.create(0, "", "LEGACY", "旧记录"))));
    texts.save(parent);
    assertThatThrownBy(this::collect).isInstanceOf(BusinessException.class).hasMessageContaining("没有可靠的题目内容");
  }

  @Test @DisplayName("跨账号题目收录、修改、删除与练习访问均拒绝")
  void ownership() {
    String entry = collect(), attempt = draft(entry, Mode.TEXT);
    assertThatThrownBy(() -> books.collect(collectRequest(null), "bob", false)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> books.require(entry, "bob", false)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> books.remove(entry, "bob")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> practice.require(attempt, "bob", false)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> practice.submit(attempt, "bob", new SubmitRequest("其他回答", List.of()))).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("自动收录默认关闭，开启后只接收阈值以下且证据有效的复盘")
  void automaticGates() {
    String low = review(59);
    var earlier = reviews.findById(low).orElseThrow(); earlier.setCreatedAt(Instant.now().minusSeconds(60)); reviews.save(earlier);
    assertThat(books.collect(collectRequest(low), "alice", true)).isNull();
    books.preference("alice", new PreferenceRequest(true, 60));
    assertThat(books.collect(collectRequest(low), "alice", true)).isNull();
    String high = review(60);
    assertThat(books.collect(collectRequest(high), "alice", true)).isNull();
    String failed = review(null);
    assertThat(books.collect(collectRequest(failed), "alice", true)).isNull();
    String eligible = review(55);
    String entry = books.collect(collectRequest(eligible), "alice", true);
    assertThat(entries.findById(entry).orElseThrow().isAutomatic()).isTrue();
    assertThat(entries.findById(entry).orElseThrow().isFavorite()).isFalse();
    assertThat(reviews.collectionCandidates(PageRequest.of(0, 10))).contains(eligible);
  }

  @Test @DisplayName("新完成面试自动补齐评估，重复扫描不重复创建，未作答题不评分")
  void preparesMissingEvaluationsOnce() {
    books.preference("alice", new PreferenceRequest(true, 60));
    parent.setStatus(InterviewSessionEntity.SessionStatus.COMPLETED);
    parent.setCompletedAt(LocalDateTime.now().plusSeconds(1));
    texts.save(parent);
    assertThat(automaticCandidates.textCandidates(PageRequest.of(0, 10))).hasSize(1);
    automaticReviews.prepare("TEXT", sessionId, "alice");
    automaticReviews.prepare("TEXT", sessionId, "alice");
    var prepared = reviews.findByTextSessionIdOrderByCreatedAtDesc(sessionId);
    assertThat(prepared).hasSize(1);
    assertThat(prepared.getFirst().getQuestionKey()).isEqualTo("0");
    assertThat(prepared.getFirst().getStatus()).isEqualTo("PENDING");
    assertThat(automaticCandidates.textCandidates(PageRequest.of(0, 10))).isEmpty();
  }

  @Test @DisplayName("历史完成面试不自动补评，新面试已有逐题评估时复用")
  void reusesEvaluationAndExcludesHistory() {
    parent.setStatus(InterviewSessionEntity.SessionStatus.COMPLETED);
    parent.setCompletedAt(LocalDateTime.now().minusDays(1));
    texts.save(parent);
    books.preference("alice", new PreferenceRequest(true, 60));
    assertThat(automaticCandidates.textCandidates(PageRequest.of(0, 10))).isEmpty();
    parent.setCompletedAt(LocalDateTime.now().plusSeconds(1));
    texts.save(parent);
    review(50);
    automaticReviews.prepare("TEXT", sessionId, "alice");
    assertThat(reviews.findByTextSessionIdOrderByCreatedAtDesc(sessionId)).hasSize(1);
  }

  @Test @DisplayName("有效低分没有薄弱原因时仍自动收录")
  void lowScoreWithoutFindings() {
    books.preference("alice", new PreferenceRequest(true, 60));
    String id = review(50);
    var row = reviews.findById(id).orElseThrow();
    var a = analysis(50);
    row.setResultJson(mapper.writeValueAsString(new Analysis(a.contentStatus(),
        new Assessment(50, "回答不完整", List.of(), List.of()), a.speech(), a.materialsStatus(), a.sources(), a.materialsNote())));
    reviews.save(row);
    assertThat(books.collect(collectRequest(id), "alice", true)).isNotNull();
  }

  @Test @DisplayName("已移除题目不被后台重新加入，主动重新收藏不恢复旧练习")
  void removedItemsStayRemoved() {
    books.preference("alice", new PreferenceRequest(true, 60));
    String evaluation = review(55); String entry = books.collect(collectRequest(evaluation), "alice", true);
    String attempt = draft(entry, Mode.TEXT); books.remove(entry, "alice");
    assertThat(books.collect(collectRequest(evaluation), "alice", true)).isNull();
    String renewed = books.collect(collectRequest(null), "alice", false);
    assertThat(renewed).isNotEqualTo(entry);
    assertThatThrownBy(() -> practice.require(attempt, "alice", false)).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("练习创建和提交可幂等重试，重复请求不增加次数且不覆盖原面试")
  void attemptsAreIndependentAndIdempotent() {
    String entry = collect(); var request = new CreateAttemptRequest("same-request", Mode.TEXT);
    String id = practice.create(entry, "alice", request); assertThat(practice.create(entry, "alice", request)).isEqualTo(id);
    var submit = new SubmitRequest("先更新数据库，再删除缓存", List.of());
    practice.submit(id, "alice", submit); practice.submit(id, "alice", submit);
    assertThat(entries.findById(entry).orElseThrow().getPracticeCount()).isEqualTo(1);
    assertThatThrownBy(() -> practice.submit(id, "alice", new SubmitRequest("覆盖旧回答", List.of()))).isInstanceOf(BusinessException.class);
    assertThat(texts.findBySessionId(sessionId).orElseThrow().getOverallScore()).isEqualTo(72);
    assertThat(answers.findBySessionIdOrderByQuestionIndex(parent.getId()).getFirst().getUserAnswer()).isEqualTo("我使用 Redis 缓存");
  }

  @Test @DisplayName("语音录音未保存不能提交，确认文字与原始识别文本分别保留")
  void voiceEvidenceAndCorrection() {
    String id = draft(collect(), Mode.VOICE);
    assertThatThrownBy(() -> practice.submit(id, "alice", new SubmitRequest("回答", List.of()))).isInstanceOf(BusinessException.class);
    practice.attachAudio(id, "alice", UUID.randomUUID().toString(), "hash", 32044, 1000);
    var upload = practice.claim(id); practice.mediaResult(id, upload.getTaskToken(), true, null, null);
    var asr = practice.claim(id); practice.mediaResult(id, asr.getTaskToken(), true, "原始识别文字", null);
    practice.submit(id, "alice", new SubmitRequest("用户核对后的文字", List.of()));
    var row = attempts.findById(id).orElseThrow();
    assertThat(row.getOriginalTranscript()).isEqualTo("原始识别文字"); assertThat(row.getAnswer()).isEqualTo("用户核对后的文字");
  }

  @Test @DisplayName("旧租约结果不能覆盖新任务，高分不会自动将题目标为已掌握")
  void leaseAndMastery() {
    String entry = collect(), id = draft(entry, Mode.TEXT);
    practice.submit(id, "alice", new SubmitRequest("新回答", List.of())); var old = practice.claim(id);
    var expired = attempts.findById(id).orElseThrow(); expired.setLeaseUntil(Instant.now().minusSeconds(1)); attempts.save(expired);
    var current = practice.claim(id);
    practice.evaluationResult(id, old.getTaskToken(), "test", "model", analysis(10), "NOT_AVAILABLE", null, null);
    assertThat(attempts.findById(id).orElseThrow().getAnalysisJson()).isNull();
    practice.evaluationResult(id, current.getTaskToken(), "test", "model", analysis(95), "NOT_AVAILABLE", null, null);
    assertThat(entries.findById(entry).orElseThrow().getMastery()).isEqualTo("IN_PROGRESS");
    assertThat(entries.findById(entry).orElseThrow().getLatestScore()).isEqualTo(95);
  }

  @Test @DisplayName("移除正在上传的练习后，迟到上传不能恢复访问且会进入音频清理")
  void deletionDuringUpload() {
    String entry = collect(), id = draft(entry, Mode.VOICE);
    practice.attachAudio(id, "alice", UUID.randomUUID().toString(), "hash", 32044, 1000);
    var task = practice.claim(id); books.remove(entry, "alice");
    practice.mediaResult(id, task.getTaskToken(), true, null, null);
    assertThat(attempts.findById(id).orElseThrow().getAudioStatus()).isEqualTo("DELETE_PENDING");
    var row = attempts.findById(id).orElseThrow(); row.setLeaseUntil(Instant.now().minusSeconds(1)); attempts.save(row);
    var cleanup = practice.claim(id); assertThat(cleanup.getTaskKind()).isEqualTo("DELETE");
    practice.mediaResult(id, cleanup.getTaskToken(), true, null, null);
    assertThat(attempts.findById(id).orElseThrow().getAudioStatus()).isEqualTo("DELETED");
    assertThatThrownBy(() -> practice.require(id, "alice", false)).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("题本列表按归属、类型、原因及主题筛选，搜索通配符按字面处理")
  void listFiltersAndOwnership() {
    String entry = collect();
    books.update(entry, "alice", new UpdateRequest(false, Mastery.MASTERED, QuestionType.PROJECT, List.of("概念错误"), List.of("Redis")));
    var result = service.list("缓存", QuestionType.PROJECT, Mastery.MASTERED, "概念错误", "redis", false, false, 0, 20);
    assertThat(result.total()).isEqualTo(1);
    assertThat(result.items().getFirst().favorite()).isFalse();
    assertThat(service.list("%", null, null, null, null, false, false, 0, 20).total()).isZero();
    asUser("bob");
    assertThat(service.list(null, null, null, null, null, false, false, 0, 20).total()).isZero();
    assertThatThrownBy(() -> service.detail(entry)).isInstanceOf(BusinessException.class);
  }

  @Test @DisplayName("录音上传失败后不占用后台待处理队列，重试后重新进入队列")
  void failedUploadDoesNotStarveQueue() {
    String id = draft(collect(), Mode.VOICE);
    practice.attachAudio(id, "alice", UUID.randomUUID().toString(), "hash", 32044, 1000);
    var task = practice.claim(id); practice.mediaResult(id, task.getTaskToken(), false, null, "上传失败");
    assertThat(attempts.due(Instant.now(), PageRequest.of(0, 20))).doesNotContain(id);
    practice.retry(id, "alice");
    assertThat(attempts.due(Instant.now(), PageRequest.of(0, 20))).contains(id);
  }

  @Test @DisplayName("较早练习的迟到评分不能覆盖最近一次得分与用户确认的掌握状态")
  void lateGradePreservesLatestAndUserEdits() {
    String entry = collect(), first = draft(entry, Mode.TEXT), latest = draft(entry, Mode.TEXT);
    practice.submit(first, "alice", new SubmitRequest("首次回答", List.of())); var firstWork = practice.claim(first);
    practice.submit(latest, "alice", new SubmitRequest("最新回答", List.of())); var latestWork = practice.claim(latest);
    books.update(entry, "alice", new UpdateRequest(true, Mastery.MASTERED, QuestionType.BASIC, List.of(), List.of("自定义主题")));
    practice.evaluationResult(latest, latestWork.getTaskToken(), "test", "model", analysis(90), "NOT_AVAILABLE", null, null);
    practice.evaluationResult(first, firstWork.getTaskToken(), "test", "model", analysis(40), "NOT_AVAILABLE", null, null);
    var row = entries.findById(entry).orElseThrow();
    assertThat(row.getPracticeCount()).isEqualTo(2); assertThat(row.getLatestScore()).isEqualTo(90);
    assertThat(row.getMastery()).isEqualTo("MASTERED"); assertThat(row.getTopicsJson()).contains("自定义主题");
  }

  @Test @DisplayName("真实后台任务串联录音暂存、归档、转写、提交与评估，原记录不变")
  void voiceWorkflow() throws InterruptedException {
    when(providers.getProvider("test")).thenReturn(ProviderDTO.builder().id("test").model("model").build());
    when(model.evaluate(any(), anyString(), anyString(), anyString())).thenReturn(analysis(90).content());
    when(transcriber.transcribe(anyString(), any())).thenReturn(new PracticeTranscriber.Transcript("实际语音转写", true, null));
    String entry = collect();
    var created = practiceService.create(entry, new CreateAttemptRequest("voice-flow", Mode.VOICE));
    practiceService.upload(created.id(), PracticeEvidenceTest.wav(32000));
    await(() -> "SAVED".equals(attempts.findById(created.id()).orElseThrow().getAudioStatus()));
    await(() -> { worker.scan(); return "COMPLETED".equals(attempts.findById(created.id()).orElseThrow().getAsrStatus()); });
    practiceService.submit(created.id(), new SubmitRequest("核对后的文字回答", List.of()));
    await(() -> "COMPLETED".equals(attempts.findById(created.id()).orElseThrow().getStatus()));
    var result = practiceService.get(created.id());
    assertThat(result.originalTranscript()).isEqualTo("实际语音转写");
    assertThat(result.answer()).isEqualTo("核对后的文字回答"); assertThat(result.analysis().content().score()).isEqualTo(90);
    assertThat(texts.findBySessionId(sessionId).orElseThrow().getOverallScore()).isEqualTo(72);
  }

  @Test @DisplayName("后台模型失败时保留回答，不生成零分，也不改变掌握状态")
  void modelFailureKeepsAnswer() throws InterruptedException {
    when(providers.getProvider("test")).thenReturn(ProviderDTO.builder().id("test").model("model").build());
    when(model.evaluate(any(), anyString(), anyString(), anyString())).thenThrow(new BusinessException(ErrorCode.INTERVIEW_EVALUATION_FAILED, "模拟服务失败"));
    String entry = collect(); var created = practiceService.create(entry, new CreateAttemptRequest("failed-flow", Mode.TEXT));
    practiceService.submit(created.id(), new SubmitRequest("保存这段回答", List.of()));
    await(() -> "PARTIAL".equals(attempts.findById(created.id()).orElseThrow().getStatus()));
    var result = practiceService.get(created.id());
    assertThat(result.answer()).isEqualTo("保存这段回答"); assertThat(result.analysis().content()).isNull();
    assertThat(entries.findById(entry).orElseThrow().getLatestScore()).isNull();
    assertThat(entries.findById(entry).orElseThrow().getMastery()).isEqualTo("IN_PROGRESS");
  }

  private void await(BooleanSupplier condition) throws InterruptedException {
    long deadline = System.nanoTime() + 8_000_000_000L;
    while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(30);
    assertThat(condition.getAsBoolean()).isTrue();
  }
}
