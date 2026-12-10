package interview.guide.modules.practice.service;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;

@Data
@Component
@Validated
@ConfigurationProperties("app.practice")
public class PracticeProperties {
  private String stagingDirectory = "./data/practice-staging";
  @Min(30) @Max(600)
  private int maxAudioSeconds = 300;
  @Min(15) @Max(120)
  private int asrTimeoutSeconds = 60;
  @Min(180) @Max(900)
  private int leaseSeconds = 300;
  @Min(1) @Max(100)
  private int maxOpenDrafts = 20;
}
