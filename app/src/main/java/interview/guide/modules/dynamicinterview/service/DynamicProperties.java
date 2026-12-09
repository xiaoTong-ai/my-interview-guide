package interview.guide.modules.dynamicinterview.service;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("app.dynamic-interview")
public class DynamicProperties {
  private int answerGraceSeconds = 60;
  private int decisionLeaseSeconds = 120;
  private double duplicateSimilarity = 0.78;
  private int disconnectSeconds = 20;
}
