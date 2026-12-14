package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import interview.guide.common.exception.BusinessException;
import interview.guide.modules.voiceinterview.config.VoiceInterviewProperties;
import interview.guide.modules.voiceinterview.service.InterviewSpeechSynthesizer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AvatarVoicePreviewTest {
  @Test @DisplayName("试听与正式会话使用相同的形象音色并返回可播放的WAV")
  void matchingVoiceAndWave() {
    var catalog = new AvatarCatalog(new AvatarProperties(), new VoiceInterviewProperties());
    var speech = mock(InterviewSpeechSynthesizer.class);
    String text = "你好，我是远山，很高兴担任本次模拟面试的面试官。";
    when(speech.synthesize(text, "Ethan")).thenReturn(new byte[] {1, 0, 2, 0});
    var preview = new AvatarVoicePreview(catalog, speech);
    var bytes = Base64.getDecoder().decode(preview.synthesize("atlas"));
    assertThat(bytes).startsWith((byte) 'R', (byte) 'I', (byte) 'F', (byte) 'F');
    assertThat(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(40)).isEqualTo(4);
    verify(speech).synthesize(text, "Ethan");
  }

  @Test @DisplayName("合成空音频时返回明确失败而非成功试听")
  void unavailableAudio() {
    var preview = new AvatarVoicePreview(
        new AvatarCatalog(new AvatarProperties(), new VoiceInterviewProperties()),
        mock(InterviewSpeechSynthesizer.class));
    assertThatThrownBy(() -> preview.synthesize("nova")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> preview.synthesize("unknown")).isInstanceOf(BusinessException.class);
  }
}
