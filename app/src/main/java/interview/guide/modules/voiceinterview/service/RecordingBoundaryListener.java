package interview.guide.modules.voiceinterview.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class RecordingBoundaryListener {
  private final VoiceRecordingService recordings;

  @TransactionalEventListener
  public void onBoundary(VoiceSessionBoundary event) {
    if (!"RESUME".equals(event.action())) recordings.flushCommittedBoundary(event.sessionId());
  }
}
