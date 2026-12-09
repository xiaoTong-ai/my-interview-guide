package interview.guide.modules.voiceinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.voiceinterview.config.RecordingProperties;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceClipRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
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
import org.springframework.context.annotation.Import;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = VoiceRecordingIntegrationTest.Config.class,
    properties = "spring.datasource.url=jdbc:h2:mem:s2-recordings;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
@DisplayName("S2 原始轮次与录音归档集成测试")
class VoiceRecordingIntegrationTest {
  @Test
  @DisplayName("动态回答被进度拒绝时保留真实录音，但不标记为正式提交")
  void rejectedSubmissionIsNotOfficial() {
    String id = sessionId.toString();
    service.recognized(id, "原始识别文字");
    long turnId = service.prepareUser(id, "准备提交的回答");
    assertThat(turns.findById(turnId).orElseThrow().getStatus()).isEqualTo("PENDING_SUBMISSION");
    service.confirmUser(turnId, false);
    var turn = turns.findById(turnId).orElseThrow();
    assertThat(turn.getStatus()).isEqualTo("INTERRUPTED");
    assertThat(turn.getOriginalText()).isEqualTo("原始识别文字");
    assertThat(turn.getCaptureError()).contains("未被面试进度接受");
  }

  @Test
  @DisplayName("动态最后一题提交后即使面试立即结束，正式提交状态仍正确保存")
  void acceptedSubmissionSurvivesEndBoundary() {
    String id = sessionId.toString();
    service.recognized(id, "最后的回答");
    long turnId = service.prepareUser(id, "最后的回答");
    service.interrupt(id);
    var parent = sessions.findById(sessionId).orElseThrow();
    parent.setEndTime(LocalDateTime.now()); sessions.save(parent);
    service.confirmUser(turnId, true);
    assertThat(turns.findById(turnId).orElseThrow().getStatus()).isEqualTo("SUBMITTED");
  }
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan(basePackageClasses = VoiceTurnEntity.class)
  @EnableJpaRepositories(basePackageClasses = VoiceTurnRepository.class)
  @Import({RecordingProperties.class, RecordingStore.class, VoiceRecordingService.class,
      RecordingBoundaryListener.class})
  static class Config {
    @Bean RecordingStorage storage() { return mock(RecordingStorage.class); }
  }

  @Autowired VoiceRecordingService service;
  @Autowired RecordingStore store;
  @Autowired RecordingProperties properties;
  @Autowired VoiceInterviewSessionRepository sessions;
  @Autowired VoiceTurnRepository turns;
  @Autowired VoiceClipRepository clips;
  @Autowired RecordingStorage storage;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired ApplicationEventPublisher events;
  @TempDir Path directory;
  private Long sessionId;
  private final Map<String, byte[]> objects = new HashMap<>();

  @BeforeEach
  void setup() throws Exception {
    clips.deleteAll();
    turns.deleteAll();
    sessions.deleteAll();
    reset(storage);
    properties.setStagingDirectory(directory.toString());
    properties.setMaxSessionBytes(200 * 1024 * 1024L);
    properties.setSegmentSeconds(5);
    properties.setMaxAttempts(3);
    identity("owner-a");
    sessionId = sessions.saveAndFlush(VoiceInterviewSessionEntity.builder()
        .roleType("java-backend").currentPhase(VoiceInterviewSessionEntity.InterviewPhase.TECH)
        .build()).getId();
    doAnswer(call -> {
      objects.put(call.getArgument(0), Files.readAllBytes(call.getArgument(1, Path.class)));
      return null;
    }).when(storage).upload(anyString(), any(Path.class));
    when(storage.download(anyString())).thenAnswer(call -> objects.get(call.getArgument(0)));
  }

  @AfterEach
  void cleanup() {
    service.interrupt(sessionId.toString());
    RequestContextHolder.resetRequestAttributes();
  }

  private void identity(String id) {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(id, id, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  private void answer() {
    service.appendUser(sessionId.toString(), new byte[32000]);
    service.recognized(sessionId.toString(), "原始转写");
    service.submitUser(sessionId.toString(), "校正后的正式回答");
  }

  private void end() {
    var session = sessions.findById(sessionId).orElseThrow();
    session.setEndTime(LocalDateTime.now());
    sessions.saveAndFlush(session);
  }

  @Test
  @DisplayName("过期播报不能结束新问题录音，被替换的旧播报标记中断")
  void stalePlaybackCannotCloseNewTurn() {
    String id = sessionId.toString();
    service.beginAi(id);
    long old = service.currentAiTurn(id);
    service.aiText(id, "旧问题", true);
    service.beginAi(id);
    long current = service.currentAiTurn(id);
    service.aiText(id, "新问题", true);
    service.finishAiIfMatches(id, old, true);
    assertThat(service.currentAiTurn(id)).isEqualTo(current);
    assertThat(turns.findById(old).orElseThrow().getStatus()).isEqualTo("INTERRUPTED");
    service.finishAiIfMatches(id, current, true);
    assertThat(service.currentAiTurn(id)).isZero();
    assertThat(turns.findById(current).orElseThrow().getStatus()).isEqualTo("GENERATED");
  }

  @Test
  @DisplayName("保存主问题和十秒录音的两个分段，原始转写与提交文本独立，归档可重入")
  void archiveAndReplay() {
    String id = sessionId.toString();
    service.beginAi(id);
    service.aiText(id, "请说明事务隔离级别", true);
    service.aiAudio(id, VoiceRecordingService.wav(new byte[48000], 24000));
    service.finishAi(id, true);
    service.appendUser(id, new byte[320000]);
    service.recognized(id, "原始回答");
    service.submitUser(id, "校正回答");
    var before = service.timeline(sessionId);
    assertThat(before.turns()).hasSize(2);
    var user = before.turns().getLast();
    assertThat(user.parentTurnId()).isEqualTo(before.turns().getFirst().id());
    assertThat(user.originalText()).isEqualTo("原始回答");
    assertThat(user.submittedText()).isEqualTo("校正回答");
    assertThat(user.clips()).hasSize(2).allSatisfy(c -> assertThat(c.durationMs()).isEqualTo(5000));
    service.archivePending();
    service.archivePending();
    assertThat(service.timeline(sessionId).turns()).allSatisfy(t ->
        assertThat(t.archiveStatus()).isEqualTo("SAVED"));
    var wav = service.audio(sessionId, user.clips().getFirst().id());
    assertThat(wav).hasSize(160044);
    assertThat(ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).getInt(24)).isEqualTo(16000);
    verify(storage, times(3)).upload(anyString(), any(Path.class));
  }

  @Test
  @DisplayName("归档失败保留文字与源文件，最多自动重试三次且允许手动重试")
  void retryFailedArchive() {
    answer();
    doThrow(new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "模拟存储故障"))
        .when(storage).upload(anyString(), any(Path.class));
    service.archivePending();
    service.archivePending();
    service.archivePending();
    var user = service.timeline(sessionId).turns().getFirst();
    assertThat(user.archiveStatus()).isEqualTo("FAILED");
    assertThat(user.submittedText()).isEqualTo("校正后的正式回答");
    assertThat(user.clips().getFirst().retryable()).isTrue();
    doNothing().when(storage).upload(anyString(), any(Path.class));
    service.retry(sessionId, user.clips().getFirst().id());
    service.archivePending();
    assertThat(service.timeline(sessionId).turns().getFirst().archiveStatus()).isEqualTo("SAVED");
    verify(storage, times(4)).upload(anyString(), any(Path.class));
  }

  @Test
  @DisplayName("其他账号无法查询、播放、重试或删除本账号录音")
  void ownership() {
    answer();
    service.archivePending();
    String clip = service.timeline(sessionId).turns().getFirst().clips().getFirst().id();
    identity("owner-b");
    assertThatThrownBy(() -> service.timeline(sessionId)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.audio(sessionId, clip)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.retry(sessionId, clip)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.deleteMedia(sessionId)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("仅删除媒体立即禁止回放，后台清理对象但保留文本")
  void deleteMedia() {
    answer();
    service.archivePending();
    String clip = service.timeline(sessionId).turns().getFirst().clips().getFirst().id();
    end();
    service.deleteMedia(sessionId);
    assertThatThrownBy(() -> service.audio(sessionId, clip)).isInstanceOf(BusinessException.class);
    service.archivePending();
    var user = service.timeline(sessionId).turns().getFirst();
    assertThat(user.archiveStatus()).isEqualTo("DELETED");
    assertThat(user.submittedText()).isEqualTo("校正后的正式回答");
    verify(storage).delete(anyString());
  }

  @Test
  @DisplayName("断线保留不足一个分段的录音与未提交转写，不能伪装成已提交回答")
  void interruptedAnswer() {
    service.appendUser(sessionId.toString(), new byte[16000]);
    service.recognized(sessionId.toString(), "说到一半的内容");
    service.interrupt(sessionId.toString());
    service.archivePending();
    var turn = service.timeline(sessionId).turns().getFirst();
    assertThat(turn.status()).isEqualTo("INTERRUPTED");
    assertThat(turn.originalText()).isEqualTo("说到一半的内容");
    assertThat(turn.submittedText()).isNull();
    assertThat(turn.clips().getFirst().durationMs()).isEqualTo(500);
  }

  @Test
  @DisplayName("删除时仍在上传的任务不会恢复录音，上传结束后进入清理队列")
  void deleteDuringUpload() {
    answer();
    var clip = clips.findBySessionIdOrderByCreatedAtAsc(sessionId).getFirst();
    assertThat(store.claim(clip.getId()).getStatus()).isEqualTo("UPLOADING");
    end();
    service.deleteMedia(sessionId);
    assertThat(store.claim(clip.getId())).isNull();
    store.uploaded(clip.getId());
    assertThat(clips.findById(clip.getId()).orElseThrow().getStatus()).isEqualTo("DELETE_PENDING");
    service.archivePending();
    assertThat(clips.findById(clip.getId()).orElseThrow().getStatus()).isEqualTo("DELETED");
  }

  @Test
  @DisplayName("整场删除后迟到任务不归档，文本与暂存对象最终清除")
  void deleteSessionWithPendingMedia() {
    answer();
    var clip = clips.findBySessionIdOrderByCreatedAtAsc(sessionId).getFirst();
    store.deleteSessionData(sessionId);
    sessions.deleteById(sessionId);
    service.archivePending();
    assertThat(turns.findBySessionIdOrderBySequenceNumAsc(sessionId)).isEmpty();
    assertThat(clips.findBySessionIdOrderByCreatedAtAsc(sessionId)).isEmpty();
    assertThat(Files.exists(service.stagingPath(clip.getId()))).isFalse();
  }

  @Test
  @DisplayName("容量不足标记部分录音缺失但不丢失正式回答")
  void quotaFailurePreservesText() {
    properties.setMaxSessionBytes(100);
    answer();
    var turn = service.timeline(sessionId).turns().getFirst();
    assertThat(turn.archiveStatus()).isEqualTo("FAILED");
    assertThat(turn.submittedText()).isEqualTo("校正后的正式回答");
    assertThat(turn.error()).isNotBlank();
  }

  @Test
  @DisplayName("结束后恢复未封口轮次，旧会话没有录音时返回兼容标识")
  void recoverAndLegacy() {
    assertThat(service.timeline(sessionId).legacy()).isTrue();
    store.begin(sessionId, "USER");
    end();
    store.recoverInterrupted();
    assertThat(service.timeline(sessionId).turns().getFirst().status()).isEqualTo("INTERRUPTED");
  }

  @Test
  @DisplayName("暂停事务提交后封口录音，回调中的独立元数据事务实际提交")
  void committedPauseFlushesMedia() {
    service.appendUser(sessionId.toString(), new byte[16000]);
    service.recognized(sessionId.toString(), "暂停前的原始转写");
    new TransactionTemplate(transactionManager).executeWithoutResult(transaction ->
        events.publishEvent(new VoiceSessionBoundary(sessionId, "PAUSE")));
    var turn = service.timeline(sessionId).turns().getFirst();
    assertThat(turn.status()).isEqualTo("INTERRUPTED");
    assertThat(turn.clips()).hasSize(1);
    service.archivePending();
    assertThat(service.timeline(sessionId).turns().getFirst().archiveStatus()).isEqualTo("SAVED");
  }

  @Test
  @DisplayName("转写更新与删除并发时，删除标记不能被迟到的实体更新覆盖")
  void concurrentTranscriptAndDeletion() throws Exception {
    answer();
    end();
    Long turnId = turns.findBySessionIdOrderBySequenceNumAsc(sessionId).getFirst().getId();
    var locked = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var deleting = new CountDownLatch(1);
    var executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2));
    try {
      var write = CompletableFuture.runAsync(() -> new TransactionTemplate(transactionManager)
          .executeWithoutResult(transaction -> {
            turns.lockById(turnId).orElseThrow();
            locked.countDown();
            try {
              if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("未释放写入锁");
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
              throw new AssertionError(e);
            }
            store.text(turnId, "更新后的原始转写", null);
          }), executor);
      assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
      var delete = CompletableFuture.runAsync(() -> {
        deleting.countDown();
        store.deleteMedia(sessionId);
      }, executor);
      assertThat(deleting.await(5, TimeUnit.SECONDS)).isTrue();
      release.countDown();
      write.get(5, TimeUnit.SECONDS);
      delete.get(5, TimeUnit.SECONDS);
      var turn = turns.findById(turnId).orElseThrow();
      assertThat(turn.isMediaDeleted()).isTrue();
      assertThat(turn.getOriginalText()).isEqualTo("更新后的原始转写");
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }
}
