package interview.guide.common.security;

import java.time.Duration;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.auth")
public class AuthProperties {
  private Duration sessionTtl = Duration.ofHours(12);
  private boolean secureCookie = false;
  private String adminUsername;
  private String adminPassword;
}

