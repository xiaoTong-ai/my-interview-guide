package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReviewSpeechTest {
  @Test @DisplayName("整段语速仅使用已保存音频时长，不把墙上时间或有效发声时长混用")
  void rateUsesArchivedAudio() {
    var result = ReviewSpeech.calculate("一二三四五六七八九十", 120000L, 10000L);
    assertThat(result.charactersPerMinute()).isEqualTo(60.0);
    assertThat(result.answerDurationMs()).isEqualTo(120000);
    assertThat(result.activeSpeechMs()).isNull();
    assertThat(result.pauseCount()).isNull();
    assertThat(result.fillerCount()).isNull();
  }

  @Test @DisplayName("没有完整录音时不可计算语速，常用连接词不直接归为口头禅")
  void missingTimingIsNotZero() {
    var result = ReviewSpeech.calculate("然后我处理请求，然后返回结果。嗯，使用索引。", 20000L, null);
    assertThat(result.charactersPerMinute()).isNull();
    assertThat(result.observedFillers()).extracting(item -> item.text()).containsExactly("嗯");
    assertThat(result.note()).contains("不可评估");
  }

  @Test @DisplayName("重复表达保留真实片段及出现次数")
  void detectsRepeatedText() {
    var result = ReviewSpeech.repetitions("我使用数据库索引。其他方法仍可比较。我使用数据库索引。");
    assertThat(result).hasSize(1);
    assertThat(result.getFirst().text()).isEqualTo("我使用数据库索引。");
    assertThat(result.getFirst().occurrences()).isEqualTo(2);
  }
}
