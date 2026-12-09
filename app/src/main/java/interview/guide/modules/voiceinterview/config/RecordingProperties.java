package interview.guide.modules.voiceinterview.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("app.voice-recording")
public class RecordingProperties {
  private String stagingDirectory = "./data/voice-staging";
  private int segmentSeconds = 5;
  private long maxSessionBytes = 200 * 1024 * 1024L;
  private int maxAttempts = 3;
}
