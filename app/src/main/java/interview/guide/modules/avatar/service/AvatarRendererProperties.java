package interview.guide.modules.avatar.service;

import java.util.Map;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("app.avatar.renderer")
public class AvatarRendererProperties {
  private boolean enabled;
  private String baseUrl = "http://127.0.0.1:8000";
  private String model = "quicktalk";
  private Map<String, String> avatars = Map.of("nova", "interview-nova", "atlas", "interview-atlas");
  private int maxSessions = 2;
  private int maxSessionsPerUser = 1;
  private int timeoutSeconds = 15;
  private int leaseSeconds = 120;
}
