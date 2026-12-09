package interview.guide.modules.dynamicinterview.service;

import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class DynamicEventListener {
  private final DynamicLifecycleService lifecycle;
  @TransactionalEventListener
  public void changed(DynamicChanged event) { lifecycle.changed(event); }
  @TransactionalEventListener
  public void voice(VoiceSessionBoundary event) { lifecycle.voiceBoundary(event); }
}
