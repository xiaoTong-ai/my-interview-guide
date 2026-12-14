package interview.guide.modules.avatar.service;

import java.util.List;
import java.util.Map;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties("app.avatar")
public class AvatarProperties {
  private boolean enabled = true;
  private List<String> characters = List.of("nova", "atlas");
  // Operators only publish provider voices whose availability and usage rights they have checked.
  private List<String> dashscopeVoices = List.of();
  private List<String> deepseekVoices = List.of();
  private Map<String, String> dashscopeCharacterVoices = Map.of("nova", "Cherry", "atlas", "Ethan");
  private Map<String, String> deepseekCharacterVoices = Map.of("nova", "stella", "atlas", "tide");
  private int maxEventsPerSession = 4000;
}
