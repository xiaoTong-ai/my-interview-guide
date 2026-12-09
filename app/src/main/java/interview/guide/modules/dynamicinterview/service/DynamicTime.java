package interview.guide.modules.dynamicinterview.service;

import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class DynamicTime {
  public Instant now() { return Instant.now(); }
}
