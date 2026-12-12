package interview.guide.modules.algorithm.service;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("app.algorithm")
public class AlgorithmProperties {
  private boolean enabled;
  private String judgeUrl = "http://127.0.0.1:8091";
  private String judgeToken = "";
}
