package interview.guide.modules.practice.service;

import interview.guide.common.log.ErrorLogSanitizer;
import interview.guide.modules.voiceinterview.service.QwenAsrService;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class PracticeTranscriber implements DisposableBean {
  private final QwenAsrService asr;
  private final PracticeProperties properties;
  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(4), runnable -> {
        var thread = new Thread(runnable, "practice-asr"); thread.setDaemon(true); return thread;
      });
  public record Transcript(String text, boolean complete, String error) {}

  public Transcript transcribe(String attemptId, byte[] wav) {
    String id = "practice-" + attemptId + "-" + UUID.randomUUID();
    var segments = new ConcurrentLinkedQueue<String>();
    var failure = new AtomicReference<Throwable>();
    var ready = new CountDownLatch(1);
    var future = executor.submit(() -> {
      try {
        asr.startTranscription(id, segments::add, null, ready::countDown, error -> { failure.set(error); ready.countDown(); });
        if (!ready.await(10, TimeUnit.SECONDS) || failure.get() != null) return false;
        for (int offset = 44; offset < wav.length; offset += 6400) {
          if (Thread.currentThread().isInterrupted()) return false;
          asr.sendAudio(id, Arrays.copyOfRange(wav, offset, Math.min(offset + 6400, wav.length)));
        }
        // 复用现有 ASR 的结束协议，等待正式转写；不将临时字幕当作最终识别。
        asr.stopTranscription(id);
        return failure.get() == null;
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt(); return false;
      } catch (RuntimeException e) {
        log.warn("单题录音识别失败: {}", attemptId, ErrorLogSanitizer.forLogging(e)); return false;
      } finally { if (asr.hasActiveSession(id)) asr.stopTranscription(id); }
    });
    boolean complete = false;
    try { complete = future.get(Math.clamp(properties.getAsrTimeoutSeconds(), 15, 120), TimeUnit.SECONDS); }
    catch (InterruptedException e) { future.cancel(true); Thread.currentThread().interrupt(); }
    catch (Exception e) { future.cancel(true); log.warn("单题转写未完成: {}", attemptId, ErrorLogSanitizer.forLogging(e)); }
    String text = String.join(" ", segments).trim();
    if (text.length() > 20000) return new Transcript(text.substring(0, 20000), false, "转写超过20000字，已保留实际范围，请核对");
    boolean valid = complete && !text.isBlank();
    return new Transcript(text, valid, valid ? null : "语音识别未完整完成，请核对已有转写或手动填写；录音仍保留");
  }

  @Override public void destroy() throws InterruptedException {
    executor.shutdownNow(); executor.awaitTermination(5, TimeUnit.SECONDS);
  }
}
