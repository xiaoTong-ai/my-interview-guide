package interview.guide.modules.avatar.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.avatar.model.AvatarDTO.Settings;
import interview.guide.modules.voiceinterview.service.InterviewSpeechSynthesizer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AvatarVoicePreview {
  private final AvatarCatalog catalog;
  private final InterviewSpeechSynthesizer speech;

  public String synthesize(String character) {
    var settings = catalog.validate(new Settings(true, character, "default"));
    String name = "atlas".equals(character) ? "远山" : "星澜";
    byte[] pcm = speech.synthesize("你好，我是" + name + "，很高兴担任本次模拟面试的面试官。", settings.voice());
    if (pcm == null || pcm.length == 0 || pcm.length % 2 != 0) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "音色试听暂不可用，请重试");
    }
    var wav = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
    wav.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcm.length);
    wav.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
    wav.putShort((short) 1).putShort((short) 1).putInt(24000).putInt(48000);
    wav.putShort((short) 2).putShort((short) 16);
    wav.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcm.length).put(pcm);
    return Base64.getEncoder().encodeToString(wav.array());
  }
}
