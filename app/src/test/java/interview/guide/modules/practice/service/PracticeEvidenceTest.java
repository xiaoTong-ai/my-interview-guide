package interview.guide.modules.practice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import interview.guide.common.exception.BusinessException;
import interview.guide.modules.practice.model.PracticeDTO.Comparison;
import interview.guide.modules.practice.model.PracticeDTO.ComparisonPoint;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PracticeEvidenceTest {
  @TempDir Path directory;

  static byte[] wav(int pcmBytes) {
    var buffer = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN);
    buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcmBytes).put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
    buffer.putShort((short) 1).putShort((short) 1).putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16);
    buffer.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcmBytes);
    return buffer.array();
  }

  @Test @DisplayName("只接受有界的16kHz单声道PCM，伪造文件头不能被当作真实录音")
  void validatesAudio() {
    var properties = new PracticeProperties(); properties.setMaxAudioSeconds(30); properties.setStagingDirectory(directory.toString());
    var files = new PracticeAudioFiles(properties);
    assertThat(files.validate(wav(32000)).durationMs()).isEqualTo(1000);
    var wrongRate = wav(32000); ByteBuffer.wrap(wrongRate).order(ByteOrder.LITTLE_ENDIAN).putInt(24, 44100);
    assertThatThrownBy(() -> files.validate(wrongRate)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> files.validate(wav(31 * 32000))).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> files.validate(new byte[30])).isInstanceOf(BusinessException.class);
    String id = UUID.randomUUID().toString(); files.write(id, wav(32000));
    assertThat(files.path(id)).exists(); files.delete(id); assertThat(files.path(id)).doesNotExist();
    assertThatThrownBy(() -> files.path("../secret")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test @DisplayName("练习对比只接受已有薄弱点和真实引用，不能伪造进步或重复计数")
  void comparisonMustHaveEvidence() {
    var findings = List.of(new Finding("关键点遗漏", "", "失败补偿", "说明重试"));
    var good = new Comparison(List.of(new ComparisonPoint("失败补偿", "", "通过重试补偿")), List.of(), "补齐处理方式");
    assertThat(PracticeComparison.validate(good, "使用缓存", "通过重试补偿", findings)).isEqualTo(good);
    for (Comparison bad : List.of(
        new Comparison(List.of(new ComparisonPoint("未提供的维度", "", "通过重试补偿")), List.of(), "错误"),
        new Comparison(List.of(new ComparisonPoint("失败补偿", "", "不存在的引用")), List.of(), "错误"),
        new Comparison(List.of(new ComparisonPoint("失败补偿", "", "通过重试补偿")), List.of(new ComparisonPoint("失败补偿", "", "")), "重复"))) {
      assertThatThrownBy(() -> PracticeComparison.validate(bad, "使用缓存", "通过重试补偿", findings)).isInstanceOf(BusinessException.class);
    }
  }
}
