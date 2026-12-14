package interview.guide.modules.avatar.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.avatar.model.AvatarDTO.Catalog;
import interview.guide.modules.avatar.model.AvatarDTO.Option;
import interview.guide.modules.avatar.model.AvatarDTO.Settings;
import interview.guide.modules.voiceinterview.config.VoiceInterviewProperties;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AvatarCatalog {
  private final AvatarProperties properties;
  private final VoiceInterviewProperties voiceProperties;

  public Catalog read() {
    var characters = properties.getCharacters().stream()
        .filter(id -> List.of("nova", "atlas").contains(id)).distinct()
        .map(id -> new Option(id, "nova".equals(id) ? "星澜 · 专业亲和" : "远山 · 沉稳严谨")).toList();
    var voices = new ArrayList<Option>();
    voices.add(new Option("default", "平台默认音色"));
    var allowed = voiceProperties.getTtsProvider() == VoiceInterviewProperties.TtsProvider.DEEPSEEK
        ? properties.getDeepseekVoices() : properties.getDashscopeVoices();
    allowed.stream().filter(id -> id.matches("[a-zA-Z0-9_-]{1,64}") && !"default".equals(id))
        .distinct().map(id -> new Option(id, id)).forEach(voices::add);
    return new Catalog(properties.isEnabled(), characters, voices);
  }

  public Settings validate(Settings settings) {
    if (settings == null) return Settings.defaults();
    var catalog = read();
    if (settings.enabled() && !catalog.enabled()) throw bad("数字人暂不可用");
    if (catalog.characters().stream().noneMatch(o -> o.id().equals(settings.character()))
        || catalog.voices().stream().noneMatch(o -> o.id().equals(settings.voice()))) {
      throw bad("形象或音色不可用，请重新选择");
    }
    return settings;
  }

  private static BusinessException bad(String message) {
    return new BusinessException(ErrorCode.BAD_REQUEST, message);
  }
}
