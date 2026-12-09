package interview.guide.modules.dynamicinterview.service;

import interview.guide.infrastructure.redis.InterviewSessionCache;
import interview.guide.modules.interview.listener.EvaluateStreamProducer;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionStatus;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.service.VoiceInterviewService;
import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class DynamicLifecycleService {
  private final InterviewSessionCache cache;
  private final EvaluateStreamProducer evaluation;
  private final VoiceInterviewService voice;
  private final VoiceInterviewSessionRepository voiceSessions;
  private final DynamicInterviewService dynamic;

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void changed(DynamicChanged event) {
    if (event.voiceSessionId() == null) {
      try { cache.invalidateProgress(event.sessionId()); }
      catch (RuntimeException e) { log.error("动态面试缓存失效失败: {}", event.sessionId(), e); }
      if ("COMPLETED".equals(event.state()) && event.questionId() == null) {
        evaluation.sendEvaluateTask(event.sessionId());
      }
      return;
    }
    voiceSessions.findById(event.voiceSessionId()).ifPresent(parent -> {
      if ("COMPLETED".equals(event.state()) && parent.getEndTime() == null) {
        voice.endSession(parent.getId().toString());
      } else if ("PAUSED".equals(event.state()) && parent.getStatus() == VoiceInterviewSessionStatus.IN_PROGRESS) {
        voice.pauseSession(parent.getId().toString(), "dynamic_pause");
      } else if (Set.of("ACTIVE", "DECIDING", "FAILED").contains(event.state())
          && parent.getStatus() == VoiceInterviewSessionStatus.PAUSED) {
        voice.resumeSession(parent.getId().toString());
      }
    });
  }

  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void voiceBoundary(VoiceSessionBoundary event) {
    if ("DELETE".equals(event.action())) return;
    if ("END".equals(event.action())) dynamic.systemControl(event.sessionId(), "END");
    else if ("PAUSE".equals(event.action()) || "RESUME".equals(event.action())) {
      dynamic.systemControl(event.sessionId(), event.action());
    }
  }
}
