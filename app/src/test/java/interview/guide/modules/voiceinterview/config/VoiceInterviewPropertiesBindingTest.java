package interview.guide.modules.voiceinterview.config;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

class VoiceInterviewPropertiesBindingTest {
  @Test
  @DisplayName("阶段配置使用完整属性名称绑定非默认值，并保留未覆盖的默认值")
  void bindsPhaseOverrides() {
    var source = new MapConfigurationPropertySource(Map.of(
        "app.voice-interview.phase.tech.min-duration", "11",
        "app.voice-interview.phase.tech.max-questions", "12"));
    var config = new Binder(source).bind("app.voice-interview",
        Bindable.of(VoiceInterviewProperties.class)).get();
    assertThat(config.getPhase().getTech().getMinDuration()).isEqualTo(11);
    assertThat(config.getPhase().getTech().getMaxQuestions()).isEqualTo(12);
    assertThat(config.getPhase().getTech().getSuggestedDuration()).isEqualTo(10);
    assertThat(config.getPhase().getIntro().getMinDuration()).isEqualTo(3);
  }
}
