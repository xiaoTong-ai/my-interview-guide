package interview.guide.modules.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.dynamicinterview.model.DynamicQuestionEntity;
import interview.guide.modules.dynamicinterview.model.DynamicSessionEntity;
import interview.guide.modules.dynamicinterview.repository.DynamicQuestionRepository;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.video.model.VideoDTO.ReserveRequest;
import interview.guide.modules.video.repository.VideoSegmentRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@SpringBootTest(classes = VideoStoreTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:video-store;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class VideoStoreTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({VideoStore.class, VideoService.class, VideoWorker.class, VideoProperties.class})
  static class Config { @Bean RecordingStorage storage() { return mock(RecordingStorage.class); } }
  @Autowired VideoStore store;
  @Autowired VideoService service;
  @Autowired VideoWorker worker;
  @Autowired VideoProperties properties;
  @Autowired VideoSegmentRepository segments;
  @Autowired VoiceInterviewSessionRepository voices;
  @Autowired DynamicSessionRepository dynamics;
  @Autowired DynamicQuestionRepository questions;
  @Autowired RecordingStorage storage;
  @Autowired ApplicationEventPublisher events;
  @Autowired PlatformTransactionManager transactions;
  @TempDir Path directory;
  private Long session;
  private String question;
  @BeforeEach void setup() {
    segments.deleteAll(); questions.deleteAll(); dynamics.deleteAll(); voices.deleteAll();
    user("alice"); properties.setStagingDirectory(directory.toString());
    properties.setMaxSegmentBytes(16 * 1024 * 1024); properties.setMaxSessionBytes(512 * 1024 * 1024);
    var parent = VoiceInterviewSessionEntity.builder().roleType("java").mediaMode("VIDEO")
        .currentPhase(VoiceInterviewSessionEntity.InterviewPhase.TECH).build();
    session = voices.save(parent).getId();
    var dynamic = new DynamicSessionEntity(); dynamic.setId("dynamic"); dynamic.setVoiceSessionId(session); dynamics.save(dynamic);
    var q = new DynamicQuestionEntity(); q.setId(UUID.randomUUID().toString()); q.setSessionId("dynamic"); q.setQuestion("解释缓存一致性");
    question = questions.save(q).getId();
  }
  @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
  private void user(String id) {
    var request = new MockHttpServletRequest(); request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(id, id, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
  private ReserveRequest request(String id) { return new ReserveRequest(id, question, 0, true, 1000, 64, "a".repeat(64)); }
  private String reserve() { String id = UUID.randomUUID().toString(); store.reserve(session, "alice", request(id)); return id; }

  @Test @DisplayName("重复登记片段幂等，不能借同一编号覆盖回答或跨账号访问")
  void ownershipAndIdempotency() {
    String id = reserve(); assertThat(store.reserve(session, "alice", request(id))).isEqualTo(id);
    assertThat(segments.count()).isEqualTo(1);
    assertThatThrownBy(() -> store.reserve(session, "alice", new ReserveRequest(id, question, 0, true, 2000, 64, "a".repeat(64)))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.require(session, id, "bob")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> store.reserve(session, "bob", request(UUID.randomUUID().toString()))).isInstanceOf(BusinessException.class);
    user("bob"); assertThatThrownBy(() -> service.timeline(session)).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("视频问题必须属于该面试，不能伪造外部问题")
  void foreignQuestion() {
    var other = new DynamicQuestionEntity(); other.setId(UUID.randomUUID().toString()); other.setSessionId("other"); other.setQuestion("其他账号的问题"); questions.save(other);
    assertThatThrownBy(() -> store.reserve(session, "alice", new ReserveRequest(UUID.randomUUID().toString(), other.getId(), 0, true, 1000, 64, "a".repeat(64)))).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("会话锁内限制累计容量，超限不新增记录")
  void quotas() {
    properties.setMaxSessionBytes(100); reserve();
    assertThatThrownBy(this::reserve).isInstanceOf(BusinessException.class).hasMessageContaining("容量");
    assertThat(segments.count()).isEqualTo(1);
  }
  @Test @DisplayName("删除期间迟到上传不能恢复访问，后续继续清理")
  void lateUploadAfterDelete() {
    String id = reserve(); store.staged(session, id, "alice"); var work = store.claim(id);
    var parent = voices.findById(session).orElseThrow(); parent.setEndTime(LocalDateTime.now()); voices.save(parent);
    store.delete(session, "alice");
    assertThat(store.claim(id)).isNull();
    assertThat(segments.findById(id).orElseThrow().getTaskToken()).isEqualTo(work.getTaskToken());
    store.result(id, work.getTaskToken(), false, true);
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("DELETE_PENDING");
    assertThatThrownBy(() -> store.require(session, id, "alice")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(this::reserve).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("租约过期后的旧任务令牌不能覆盖新结果")
  void staleToken() {
    String id = reserve(); store.staged(session, id, "alice"); var old = store.claim(id);
    var row = segments.findById(id).orElseThrow(); row.setLeaseUntil(Instant.now().minusSeconds(1)); segments.save(row);
    var current = store.claim(id); store.result(id, old.getTaskToken(), false, true);
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("PENDING");
    store.result(id, current.getTaskToken(), false, true);
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("SAVED");
  }
  @Test @DisplayName("删除面试事务同步撤销视频，片段保留为清理任务")
  void sessionDeletionEvent() {
    String id = reserve();
    new TransactionTemplate(transactions).executeWithoutResult(status -> {
      voices.deleteById(session); events.publishEvent(new VoiceSessionBoundary(session, "DELETE"));
    });
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("DELETE_PENDING");
    worker.scan(); assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("DELETED");
  }
  @Test @DisplayName("保留期过期后清理视频且禁止新上传，文字问题仍保留")
  void retention() {
    String id = reserve(); var row = segments.findById(id).orElseThrow(); row.setCreatedAt(Instant.now().minusSeconds(31 * 86400L)); segments.save(row);
    worker.scan(); assertThat(voices.findById(session).orElseThrow().isVideoMediaDeleted()).isTrue();
    assertThat(questions.findById(question)).isPresent(); assertThatThrownBy(this::reserve).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("真实暂存文件归档使用视频类型，确认后删除暂存副本")
  void stageAndArchive() throws Exception {
    byte[] bytes = new byte[64]; bytes[0] = 0x1a; bytes[1] = 0x45; bytes[2] = (byte) 0xdf; bytes[3] = (byte) 0xa3;
    System.arraycopy("webm".getBytes(), 0, bytes, 8, 4);
    System.arraycopy("V_VP8 A_OPUS".getBytes(), 0, bytes, 16, 12);
    String id = UUID.randomUUID().toString(), hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    store.reserve(session, "alice", new ReserveRequest(id, question, 0, false, 1000, 64, hash));
    service.upload(session, id, new MockMultipartFile("file", "answer.webm", "video/webm", bytes));
    assertThat(Files.isRegularFile(service.path(id))).isTrue(); worker.scan();
    var row = segments.findById(id).orElseThrow();
    assertThat(row.getStatus()).isEqualTo("SAVED"); verify(storage).upload(VideoService.key(row), service.path(id), "video/webm");
    assertThat(Files.exists(service.path(id))).isFalse();
  }
  @Test @DisplayName("无效容器或错误摘要不能伪造已保存视频")
  void invalidMedia() {
    String id = reserve();
    assertThatThrownBy(() -> service.upload(session, id, new MockMultipartFile("file", new byte[64]))).isInstanceOf(BusinessException.class);
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("AWAITING_UPLOAD");
  }
  @Test @DisplayName("面试未结束不能删除视频，视频失败不修改问题和回答")
  void failureKeepsText() {
    String id = reserve(); assertThatThrownBy(() -> store.delete(session, "alice")).isInstanceOf(BusinessException.class);
    store.staged(session, id, "alice"); var task = store.claim(id); store.result(id, task.getTaskToken(), false, false);
    assertThat(segments.findById(id).orElseThrow().getStatus()).isEqualTo("FAILED");
    assertThat(questions.findById(question).orElseThrow().getQuestion()).isEqualTo("解释缓存一致性");
    assertThatThrownBy(() -> service.retry(session, id)).hasMessageContaining("未保存画面无法恢复");
  }
}
