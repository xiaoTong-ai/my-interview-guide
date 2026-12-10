package interview.guide.modules.video.service;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.video")
public class VideoProperties {
  private String stagingDirectory = "./data/video-staging";
  private long maxSegmentBytes = 16 * 1024 * 1024;
  private long maxSessionBytes = 512 * 1024 * 1024;
  private int retentionDays = 30;
  private int maxSegments = 1200;
}
