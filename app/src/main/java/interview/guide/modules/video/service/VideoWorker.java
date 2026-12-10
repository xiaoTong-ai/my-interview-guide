package interview.guide.modules.video.service;

import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.video.repository.VideoSegmentRepository;
import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
import java.nio.file.Files;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
@RequiredArgsConstructor
@Slf4j
public class VideoWorker implements DisposableBean {
  private final VideoStore store;
  private final VideoService videos;
  private final VideoSegmentRepository segments;
  private final RecordingStorage storage;
  private final VideoProperties properties;
  private final AtomicBoolean running = new AtomicBoolean();
  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(1), task -> { var thread = new Thread(task, "video-archive"); thread.setDaemon(true); return thread; });

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void boundary(VoiceSessionBoundary event) {
    if ("DELETE".equals(event.action())) store.retire(event.sessionId());
  }

  @Scheduled(fixedDelayString = "${app.video.scan-ms:3000}")
  public void schedule() {
    if (!running.compareAndSet(false, true)) return;
    try { executor.execute(() -> { try { scan(); } catch (Exception e) { log.error("视频任务扫描失败", e); } finally { running.set(false); } }); }
    catch (RejectedExecutionException e) { running.set(false); log.debug("视频归档执行器已关闭", e); }
  }

  public void scan() {
    segments.expired(Instant.now().minus(Math.max(1, properties.getRetentionDays()), ChronoUnit.DAYS), PageRequest.of(0, 20)).forEach(store::expire);
    for (String id : segments.due(Instant.now(), PageRequest.of(0, 20))) {
      var work = store.claim(id);
      if (work == null) continue;
      boolean deleting = "DELETE_PENDING".equals(work.getStatus());
      try {
        if (deleting) storage.delete(VideoService.key(work));
        else storage.upload(VideoService.key(work), videos.path(id), "video/webm");
        store.result(id, work.getTaskToken(), deleting, true);
        Files.deleteIfExists(videos.path(id));
      } catch (Exception e) {
        log.warn("视频归档处理失败: {}", id, e);
        store.result(id, work.getTaskToken(), deleting, false);
      }
    }
    cleanupStaging();
  }

  private void cleanupStaging() {
    var root = videos.path("00000000-0000-0000-0000-000000000000").getParent();
    if (!Files.isDirectory(root)) return;
    try (var files = Files.list(root)) {
      var old = files.filter(Files::isRegularFile).filter(file -> {
        try { return Files.getLastModifiedTime(file).toInstant().isBefore(Instant.now().minusSeconds(3600)); }
        catch (IOException e) { log.warn("读取视频暂存时间失败", e); return false; }
      }).limit(100).toList();
      var ids = old.stream().map(file -> file.getFileName().toString()).filter(name -> name.matches("[0-9a-f-]{36}\\.webm"))
          .map(name -> name.substring(0, 36)).toList();
      var keep = segments.findAllById(ids).stream().filter(row -> !List.of("SAVED", "DELETED").contains(row.getStatus()))
          .map(row -> row.getId()).collect(Collectors.toSet());
      for (var file : old) {
        String name = file.getFileName().toString();
        if (name.matches("video-.*\\.tmp") || name.matches("[0-9a-f-]{36}\\.webm") && !keep.contains(name.substring(0, 36))) Files.deleteIfExists(file);
      }
    } catch (IOException e) { log.warn("清理视频暂存文件失败", e); }
  }
  @Override public void destroy() throws InterruptedException { executor.shutdown(); if (!executor.awaitTermination(10, TimeUnit.SECONDS)) executor.shutdownNow(); }
}
