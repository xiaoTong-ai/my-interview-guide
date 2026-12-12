package interview.guide.modules.voiceinterview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import org.redisson.api.RedissonClient;
import org.redisson.api.RBucket;

import interview.guide.common.model.AsyncTaskStatus;
import interview.guide.modules.voiceinterview.listener.VoiceEvaluateStreamProducer;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionStatus;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewEvaluationRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewMessageRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VoiceSessionPresentationTest {
  @Mock VoiceInterviewSessionRepository sessionRepository;
  @Mock VoiceInterviewMessageRepository messageRepository;
  @Mock VoiceInterviewEvaluationRepository evaluationRepository;
  @Mock VoiceEvaluateStreamProducer voiceEvaluateStreamProducer;
  @Mock RedissonClient redissonClient;
  @Mock RBucket<VoiceInterviewSessionEntity> bucket;
  @InjectMocks VoiceInterviewService service;

  @Test
  @DisplayName("未作答会话不返回历史占位分数，存续时间不冒充录音作答时长")
  void unanswered() {
    var session =
        VoiceInterviewSessionEntity.builder()
            .id(10L)
            .userId("alice")
            .status(VoiceInterviewSessionStatus.COMPLETED)
            .currentPhase(VoiceInterviewSessionEntity.InterviewPhase.COMPLETED)
            .evaluateStatus(AsyncTaskStatus.COMPLETED)
            .actualDuration(174648)
            .build();
    when(sessionRepository.findByUserIdOrderByUpdatedAtDesc("alice")).thenReturn(List.of(session));
    var score = mock(VoiceInterviewEvaluationRepository.SessionScore.class);
    when(score.getSessionId()).thenReturn(10L);
    when(score.getOverallScore()).thenReturn(0);
    when(evaluationRepository.findScoresBySessionIds(List.of(10L))).thenReturn(List.of(score));
    var result = service.getAllSessions("alice", null).getFirst();
    assertThat(result.getAnsweredCount()).isZero();
    assertThat(result.getOverallScore()).isNull();
    assertThat(result.getRecordedAnswerSeconds()).isNull();
    assertThat(result.getActualDuration()).isEqualTo(174648);
    var answered = mock(VoiceInterviewMessageRepository.SessionActivity.class);
    when(answered.getSessionId()).thenReturn(10L);
    when(answered.getAnsweredCount()).thenReturn(1L);
    when(messageRepository.answeredBySessionIds(List.of(10L))).thenReturn(List.of(answered));
    assertThat(service.getAllSessions("alice", null).getFirst().getOverallScore()).isZero();
  }

  @Test
  @DisplayName("重复结束不会延长时间或重新触发评估")
  void repeatedEnd() {
    var end = LocalDateTime.now().minusDays(2);
    var session =
        VoiceInterviewSessionEntity.builder().id(10L).endTime(end).actualDuration(20).build();
    when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    when(redissonClient.<VoiceInterviewSessionEntity>getBucket("voice:interview:session:10")).thenReturn(bucket);
    service.endSession("10");
    assertThat(session.getEndTime()).isEqualTo(end);
    assertThat(session.getActualDuration()).isEqualTo(20);
    verifyNoInteractions(voiceEvaluateStreamProducer);
  }
}
