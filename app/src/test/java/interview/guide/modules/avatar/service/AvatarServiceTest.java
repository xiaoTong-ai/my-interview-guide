package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackRequest;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackStatus;
import interview.guide.modules.avatar.model.AvatarDTO.Settings;
import interview.guide.modules.avatar.repository.AvatarPlaybackRepository;
import interview.guide.modules.voiceinterview.config.VoiceInterviewProperties;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@SpringBootTest(classes = AvatarServiceTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:avatar-store;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class AvatarServiceTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({AvatarService.class, AvatarCatalog.class, AvatarProperties.class, VoiceInterviewProperties.class})
  static class Config {}
  @Autowired AvatarService service;
  @Autowired AvatarCatalog catalog;
  @Autowired AvatarProperties properties;
  @Autowired VoiceInterviewProperties voiceProperties;
  @Autowired VoiceInterviewSessionRepository sessions;
  @Autowired VoiceTurnRepository turns;
  @Autowired AvatarPlaybackRepository events;
  @Autowired ApplicationEventPublisher publisher;
  @Autowired PlatformTransactionManager transactions;
  private Long session;
  private Long turn;

  @BeforeEach void setup() {
    events.deleteAll(); turns.deleteAll(); sessions.deleteAll(); user("alice");
    properties.setEnabled(true); properties.setCharacters(List.of("nova", "atlas"));
    properties.setDashscopeVoices(List.of("Cherry")); properties.setDeepseekVoices(List.of("stella"));
    properties.setMaxEventsPerSession(4000); voiceProperties.setTtsProvider(VoiceInterviewProperties.TtsProvider.DASHSCOPE);
    session = sessions.save(VoiceInterviewSessionEntity.builder().roleType("java")
        .avatarEnabled(true).avatarVoice("Cherry").build()).getId();
    var row = new VoiceTurnEntity(); row.setSessionId(session); row.setSpeaker("AI"); row.setOriginalText("解释事务隔离");
    turn = turns.save(row).getId();
  }
  @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }
  private void user(String id) {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(id, id, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
  private PlaybackRequest event(PlaybackStatus status) {
    return new PlaybackRequest(UUID.randomUUID().toString(), UUID.randomUUID().toString(), turn, status, 0, 100);
  }
  @Test @DisplayName("形象与音色按当前供应商白名单校验且不暴露密钥")
  void catalogValidation() {
    assertThat(catalog.validate(new Settings(true, "atlas", "Cherry")).character()).isEqualTo("atlas");
    assertThatThrownBy(() -> catalog.validate(new Settings(true, "other", "Cherry"))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> catalog.validate(new Settings(true, "nova", "stella"))).isInstanceOf(BusinessException.class);
    voiceProperties.setTtsProvider(VoiceInterviewProperties.TtsProvider.DEEPSEEK);
    assertThat(catalog.read().voices()).extracting(o -> o.id()).contains("stella").doesNotContain("Cherry");
  }
  @Test @DisplayName("形象强制匹配供应商音色，默认音色与客户端旧值不能覆盖绑定")
  void characterVoiceBinding() {
    assertThat(catalog.validate(new Settings(true, "nova", "default")).voice()).isEqualTo("Cherry");
    assertThat(catalog.validate(new Settings(true, "atlas", "Cherry")).voice()).isEqualTo("Ethan");
    assertThat(catalog.read().characters()).extracting(o -> o.voice()).containsExactly("Cherry", "Ethan");
    voiceProperties.setTtsProvider(VoiceInterviewProperties.TtsProvider.DEEPSEEK);
    assertThat(catalog.validate(new Settings(true, "atlas", "default")).voice()).isEqualTo("tide");
    assertThat(catalog.validate(new Settings(true, "nova", "default")).voice()).isEqualTo("stella");
  }
  @Test @DisplayName("开场后不能切换到另一形象的配套音色")
  void settingsPersist() {
    assertThatThrownBy(() -> service.update(session, new Settings(true, "atlas", "Cherry"))).isInstanceOf(BusinessException.class);
    assertThat(service.read(session).voice()).isEqualTo("Cherry");
    assertThat(service.update(session, new Settings(true, "nova", "default")).voice()).isEqualTo("Cherry");
  }
  @Test @DisplayName("管理员关闭功能或撤下形象后用户仍能关闭数字人")
  void disablingAlwaysWorks() {
    properties.setEnabled(false); properties.setCharacters(List.of()); properties.setDashscopeVoices(List.of());
    assertThat(service.update(session, new Settings(false, "nova", "Cherry")).enabled()).isFalse();
  }
  @Test @DisplayName("跨账号不能读取配置、修改、记录播放或查询事件")
  void ownership() {
    user("bob");
    assertThatThrownBy(() -> service.read(session)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.update(session, Settings.defaults())).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.record(session, event(PlaybackStatus.STARTED))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.timeline(session)).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("事件幂等重试不重复写入且同编号不能覆盖不同播放内容")
  void idempotency() {
    var request = event(PlaybackStatus.INTERRUPTED); service.record(session, request); service.record(session, request);
    assertThat(service.timeline(session)).hasSize(1);
    assertThat(service.timeline(session).getFirst().text()).isEqualTo("解释事务隔离");
    var conflict = new PlaybackRequest(request.id(), request.attemptId(), turn, PlaybackStatus.COMPLETED, 0, 100);
    assertThatThrownBy(() -> service.record(session, conflict)).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("不能为其他会话或用户作答轮次伪造面试官事件")
  void turnOwnership() {
    var other = sessions.save(VoiceInterviewSessionEntity.builder().roleType("java").build());
    var row = turns.findById(turn).orElseThrow(); row.setSessionId(other.getId()); turns.save(row);
    assertThatThrownBy(() -> service.record(session, event(PlaybackStatus.STARTED))).isInstanceOf(BusinessException.class);
    row.setSessionId(session); row.setSpeaker("USER"); turns.save(row);
    assertThatThrownBy(() -> service.record(session, event(PlaybackStatus.STARTED))).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("达到容量后拒绝新增但允许相同事件幂等重试")
  void capacity() {
    properties.setMaxEventsPerSession(1);
    var request = event(PlaybackStatus.STARTED); service.record(session, request); service.record(session, request);
    assertThatThrownBy(() -> service.record(session, event(PlaybackStatus.COMPLETED))).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("删除面试清理播放事件且迟到事件不能恢复记录")
  void deletion() {
    service.record(session, event(PlaybackStatus.STARTED));
    new TransactionTemplate(transactions).executeWithoutResult(tx -> {
      publisher.publishEvent(new VoiceSessionBoundary(session, "DELETE")); sessions.deleteById(session);
    });
    assertThat(events.count()).isZero();
    assertThatThrownBy(() -> service.record(session, event(PlaybackStatus.COMPLETED))).isInstanceOf(BusinessException.class);
  }
}
