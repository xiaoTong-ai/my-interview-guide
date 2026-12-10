package interview.guide.modules.practice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import interview.guide.modules.voiceinterview.service.QwenAsrService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PracticeTranscriberTest {
  @Test @DisplayName("只有正式转写被保存，结束识别后得到的末句不会丢失")
  @SuppressWarnings("unchecked")
  void receivesFinalTranscript() throws InterruptedException {
    var asr = mock(QwenAsrService.class); var finalCallback = new AtomicReference<Consumer<String>>();
    doAnswer(call -> { finalCallback.set(call.getArgument(1)); ((Runnable) call.getArgument(3)).run(); return null; })
        .when(asr).startTranscription(anyString(), any(), isNull(), any(), any());
    doAnswer(call -> { finalCallback.get().accept("最终识别的回答"); return null; }).when(asr).stopTranscription(anyString());
    var service = new PracticeTranscriber(asr, new PracticeProperties());
    try {
      var result = service.transcribe("attempt", PracticeEvidenceTest.wav(32000));
      assertThat(result.complete()).isTrue(); assertThat(result.text()).isEqualTo("最终识别的回答");
    } finally { service.destroy(); }
  }

  @Test @DisplayName("识别服务拒绝连接时返回明确失败，不伪造文字")
  void reportsFailure() throws InterruptedException {
    var asr = mock(QwenAsrService.class);
    doAnswer(call -> { Consumer<Throwable> error = call.getArgument(4); error.accept(new IllegalStateException("ASR不可用")); return null; })
        .when(asr).startTranscription(anyString(), any(), isNull(), any(), any());
    var service = new PracticeTranscriber(asr, new PracticeProperties());
    try {
      var result = service.transcribe("attempt", PracticeEvidenceTest.wav(32000));
      assertThat(result.complete()).isFalse(); assertThat(result.text()).isEmpty(); assertThat(result.error()).contains("录音仍保留");
    } finally { service.destroy(); }
  }
}
