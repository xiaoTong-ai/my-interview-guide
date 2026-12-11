package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.avatar.repository.AvatarRenderRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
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

@SpringBootTest(classes = AvatarRendererTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:avatar-renderer;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class AvatarRendererTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({AvatarRenderStore.class, AvatarRendererService.class, AvatarRendererProperties.class})
  static class Config {
    @Bean OpenTalkingClient client() { return mock(OpenTalkingClient.class); }
    @Bean RedisService redis() { return mock(RedisService.class); }
  }
  @Autowired AvatarRendererService service;
  @Autowired AvatarRenderStore store;
  @Autowired AvatarRendererProperties properties;
  @Autowired AvatarRenderRepository renders;
  @Autowired VoiceInterviewSessionRepository sessions;
  @Autowired VoiceTurnRepository turns;
  @Autowired OpenTalkingClient client;
  @Autowired RedisService redis;
  private Long session, turn;
  private final String remote = UUID.randomUUID().toString();
  @BeforeEach void setup() {
    renders.deleteAll(); turns.deleteAll(); sessions.deleteAll(); user("alice"); reset(client, redis);
    properties.setEnabled(true); properties.setMaxSessions(2); properties.setMaxSessionsPerUser(1);
    session = sessions.save(VoiceInterviewSessionEntity.builder().roleType("java").avatarEnabled(true).build()).getId();
    var ai = new VoiceTurnEntity(); ai.setSessionId(session); ai.setSpeaker("AI"); turn = turns.save(ai).getId();
    when(client.create(anyString())).thenReturn(remote);
    when(redis.executeWithLock(anyString(), anyLong(), anyLong(), any(), any())).thenAnswer(call -> {
      RedisService.LockedOperation<?> op = call.getArgument(4); return op.execute();
    });
  }
  @AfterEach void clear() { RequestContextHolder.resetRequestAttributes(); }
  private void user(String owner) {
    var request = new MockHttpServletRequest(); request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(owner, owner, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
  private byte[] wav() {
    var bytes = new byte[48]; var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    b.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(40).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
        .putInt(16).putShort((short) 1).putShort((short) 1).putInt(24000).putInt(48000).putShort((short) 2).putShort((short) 16)
        .put("data".getBytes(StandardCharsets.US_ASCII)).putInt(4).putInt(1); return bytes;
  }
  @Test @DisplayName("连接绑定当前账号与会话，只暴露本地连接编号")
  void ownedSession() {
    String id = service.open(session);
    assertThat(id).isNotEqualTo(remote);
    assertThat(renders.findById(id).orElseThrow().getRemoteId()).isEqualTo(remote);
    user("bob");
    assertThatThrownBy(() -> service.ice(session, id)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.close(session, id)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.audio(session, id, turn, UUID.randomUUID().toString(), wav())).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("每账号连接配额阻止重复创建，关闭后释放容量")
  void capacity() {
    String id = service.open(session);
    assertThatThrownBy(() -> service.open(session)).isInstanceOf(BusinessException.class);
    service.close(session, id); verify(client).close(remote);
    assertThat(service.open(session)).isNotBlank();
  }
  @Test @DisplayName("平台容量在不同账号间共享，不因更换账号绕过")
  void globalCapacity() {
    properties.setMaxSessions(1); service.open(session); user("bob");
    Long second = sessions.save(VoiceInterviewSessionEntity.builder().roleType("java").avatarEnabled(true).build()).getId();
    assertThatThrownBy(() -> service.open(second)).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("本场关闭数字人后仍能释放已建立的真人连接")
  void closeDisabledAvatar() {
    String id = service.open(session); var parent = sessions.findById(session).orElseThrow();
    parent.setAvatarEnabled(false); sessions.save(parent);
    service.close(session, id); assertThat(renders.findById(id).orElseThrow().getStatus()).isEqualTo("CLOSED");
  }
  @Test @DisplayName("本场音频直驱幂等，不接受其他会话或用户作答音频")
  void audioOwnershipAndIdempotency() {
    String id = service.open(session), command = UUID.randomUUID().toString(); byte[] wave = wav();
    service.audio(session, id, turn, command, wave); service.audio(session, id, turn, command, wave);
    verify(client).audio(remote, wave);
    var user = new VoiceTurnEntity(); user.setSessionId(session); user.setSpeaker("USER"); Long other = turns.save(user).getId();
    assertThatThrownBy(() -> service.audio(session, id, other, UUID.randomUUID().toString(), wave)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.audio(session, id, turn, UUID.randomUUID().toString(), new byte[100])).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("人物渲染失败可重试同一命令，原问答不会被改写")
  void upstreamFailure() {
    String id = service.open(session), command = UUID.randomUUID().toString(); byte[] wave = wav();
    doThrow(new IllegalStateException("upstream unavailable")).when(client).audio(remote, wave);
    assertThatThrownBy(() -> service.audio(session, id, turn, command, wave)).isInstanceOf(BusinessException.class);
    assertThat(renders.findById(id).orElseThrow().getCommandId()).isNull();
    assertThat(turns.findById(turn).orElseThrow().getSpeaker()).isEqualTo("AI");
  }
  @Test @DisplayName("上游创建抛出业务异常时立即释放预留配额并保留原错误")
  void createBusinessFailureReleasesCapacity() {
    properties.setMaxSessions(1);
    var failure = new BusinessException(ErrorCode.BAD_REQUEST, "OpenTalking 服务地址配置无效");
    when(client.create(anyString())).thenThrow(failure);
    assertThatThrownBy(() -> service.open(session)).isSameAs(failure);
    assertThat(renders.countByStatusNot("CLOSED")).isZero();
    doReturn(remote).when(client).create(anyString());
    assertThat(service.open(session)).isNotBlank();
  }
  @Test @DisplayName("断线租约过期或父会话删除后清理真人服务，失败保留任务重试")
  void cleanupAfterDeletion() {
    String id = service.open(session); sessions.deleteById(session);
    doThrow(new IllegalStateException("offline")).when(client).close(remote);
    service.cleanup(); assertThat(renders.findById(id).orElseThrow().getStatus()).isEqualTo("CLOSING");
    reset(client); service.cleanup(); assertThat(renders.findById(id).orElseThrow().getStatus()).isEqualTo("CLOSED");
  }
  @Test @DisplayName("关闭或删除期间迟到的创建结果只能进入清理，不恢复访问")
  void lateCreation() {
    var row = store.reserve(session); store.close(row.getId());
    assertThat(store.activate(row.getId(), remote)).isFalse();
    assertThatThrownBy(() -> store.access(session, row.getId())).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("租约过期拒绝访问且可以由后台释放远端连接")
  void expiredLease() {
    String id = service.open(session); var row = renders.findById(id).orElseThrow(); row.setLeaseUntil(Instant.now().minusSeconds(1)); renders.save(row);
    assertThatThrownBy(() -> service.heartbeat(session, id)).isInstanceOf(BusinessException.class);
    service.cleanup(); assertThat(renders.findById(id).orElseThrow().getStatus()).isEqualTo("CLOSED");
  }
}
