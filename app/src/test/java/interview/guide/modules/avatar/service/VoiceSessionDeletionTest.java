package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.avatar.model.AvatarPlaybackEntity;
import interview.guide.modules.avatar.repository.AvatarPlaybackRepository;
import interview.guide.modules.video.service.VideoProperties;
import interview.guide.modules.video.service.VideoService;
import interview.guide.modules.video.service.VideoStore;
import interview.guide.modules.video.service.VideoWorker;
import interview.guide.modules.voiceinterview.config.RecordingProperties;
import interview.guide.modules.voiceinterview.listener.VoiceEvaluateStreamProducer;
import interview.guide.modules.voiceinterview.model.VoiceInterviewEvaluationEntity;
import interview.guide.modules.voiceinterview.model.VoiceInterviewMessageEntity;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionStatus;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewEvaluationRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewMessageRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import interview.guide.modules.voiceinterview.service.RecordingStore;
import interview.guide.modules.voiceinterview.service.VoiceInterviewService;
import java.time.LocalDateTime;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
    classes = VoiceSessionDeletionTest.Config.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:voice-delete-regression;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class VoiceSessionDeletionTest {
  @Configuration
  @Import({
    AvatarServiceTest.Config.class,
    VoiceInterviewService.class,
    RecordingStore.class,
    RecordingProperties.class,
    VideoStore.class,
    VideoService.class,
    VideoWorker.class,
    VideoProperties.class
  })
  static class Config {
    @Bean
    RedissonClient redissonClient() {
      var client = mock(RedissonClient.class);
      RBucket<Object> bucket = mock();
      when(client.getBucket(anyString())).thenReturn(bucket);
      return client;
    }

    @Bean
    LlmProviderRegistry models() {
      return mock(LlmProviderRegistry.class);
    }

    @Bean
    VoiceEvaluateStreamProducer producer() {
      return mock(VoiceEvaluateStreamProducer.class);
    }

    @Bean
    RecordingStorage storage() {
      return mock(RecordingStorage.class);
    }
  }

  @Autowired VoiceInterviewService service;
  @Autowired VoiceInterviewSessionRepository sessions;
  @Autowired VoiceInterviewMessageRepository messages;
  @Autowired VoiceInterviewEvaluationRepository evaluations;
  @Autowired VoiceTurnRepository turns;
  @Autowired AvatarPlaybackRepository events;
  @Autowired DataSource dataSource;

  @Test
  @DisplayName("未作答视频面试带播放事件与数据库级联外键时可完整提交删除")
  void unansweredVideoWithPlayback() {
    // Hibernate 自动建表不会生成 Long 外键，显式补上真实迁移中的 ON DELETE CASCADE。
    new JdbcTemplate(dataSource)
        .execute(
            "ALTER TABLE avatar_playback_events ADD CONSTRAINT IF NOT EXISTS fk_delete_test FOREIGN"
                + " KEY(session_id) REFERENCES voice_interview_sessions(id) ON DELETE CASCADE");
    var parent =
        sessions.save(
            VoiceInterviewSessionEntity.builder()
                .roleType("java-backend")
                .userId("alice")
                .mediaMode("VIDEO")
                .avatarEnabled(true)
                .status(VoiceInterviewSessionStatus.COMPLETED)
                .endTime(LocalDateTime.now())
                .build());
    var turn = new VoiceTurnEntity();
    turn.setSessionId(parent.getId());
    turn.setSpeaker("AI");
    turn.setOriginalText("请介绍自己");
    turn = turns.save(turn);
    var event = new AvatarPlaybackEntity();
    event.setId(UUID.randomUUID().toString());
    event.setSessionId(parent.getId());
    event.setTurnId(turn.getId());
    event.setAttemptId(UUID.randomUUID().toString());
    event.setStatus("STARTED");
    events.save(event);
    messages.save(
        VoiceInterviewMessageEntity.builder()
            .sessionId(parent.getId())
            .messageType("AI_SPEECH")
            .aiGeneratedText("请介绍自己")
            .build());
    evaluations.save(
        VoiceInterviewEvaluationEntity.builder().sessionId(parent.getId()).overallScore(0).build());
    service.deleteSession(parent.getId());
    assertThat(sessions.existsById(parent.getId())).isFalse();
    assertThat(events.countBySessionId(parent.getId())).isZero();
    assertThat(messages.countBySessionId(parent.getId())).isZero();
    assertThat(evaluations.findBySessionId(parent.getId())).isEmpty();
    assertThat(turns.findById(turn.getId()).orElseThrow().getOriginalText()).isNull();
  }

  @Test
  @DisplayName("没有播放事件或作答内容的视频会话也能删除，其他会话保留")
  void unansweredVideoWithoutPlayback() {
    var parent =
        sessions.save(
            VoiceInterviewSessionEntity.builder()
                .roleType("java-backend")
                .userId("alice")
                .mediaMode("VIDEO")
                .build());
    var other =
        sessions.save(
            VoiceInterviewSessionEntity.builder()
                .roleType("java-backend")
                .userId("bob")
                .mediaMode("VIDEO")
                .build());
    service.deleteSession(parent.getId());
    assertThat(sessions.existsById(parent.getId())).isFalse();
    assertThat(sessions.existsById(other.getId())).isTrue();
  }
}
