package interview.guide.modules.avatar.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.avatar.repository.AvatarRenderRepository;
import jakarta.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
@RequiredArgsConstructor
@Slf4j
public class AvatarRendererService {
  private final AvatarRenderStore store;
  private final AvatarRenderRepository renders;
  private final AvatarRendererProperties properties;
  private final OpenTalkingClient client;
  private final RedisService redis;
  private final ThreadPoolExecutor cleanupPool = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(1), runnable -> { var t = new Thread(runnable, "avatar-cleanup"); t.setDaemon(true); return t; });
  private final Map<String, InputStream> streams = new ConcurrentHashMap<>();
  private final ThreadPoolExecutor streamPool = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(4), runnable -> { var t = new Thread(runnable, "avatar-events"); t.setDaemon(true); return t; });

  public record Info(boolean enabled, String model, String message) {}
  public Info info(Long session) {
    var parent = store.parent(session);
    boolean available = properties.isEnabled() && properties.getAvatars().containsKey(parent.getAvatarCharacter());
    return new Info(available, properties.getModel(), available ? "可连接 OpenTalking 视频数字人" : "真人视频服务尚未启用，当前使用本地数字人");
  }
  public String open(Long session) {
    var parent = store.parent(session);
    if (!info(session).enabled()) throw bad("请先配置并启动 OpenTalking 服务");
    return redis.executeWithLock("avatar:renderer:capacity", 5, 60, TimeUnit.SECONDS, () -> {
      var row = store.reserve(session);
      try {
        String remote = client.create(properties.getAvatars().get(parent.getAvatarCharacter()));
        if (!store.activate(row.getId(), remote)) {
          destroy(row.getId()); throw bad("本场数字人连接已取消");
        }
        return row.getId();
      } catch (Exception error) {
        // Preserve known remote IDs for persistent cleanup; unknown IDs never become accessible.
        if (renders.findById(row.getId()).map(r -> r.getRemoteId() == null).orElse(true)) store.closed(row.getId());
        else store.close(row.getId());
        if (error instanceof BusinessException business) throw business;
        log.warn("OpenTalking 创建连接失败: session={}", session, error);
        throw bad("真人数字人连接失败，请确认 OpenTalking 和模型已就绪；可继续本地面试");
      }
    });
  }
  public Map<?, ?> ice(Long session, String id) { store.access(session, id); return guarded(client::ice); }
  public OpenTalkingClient.Answer offer(Long session, String id, String sdp) {
    var row = store.access(session, id);
    return guarded(() -> client.offer(row.getRemoteId(), sdp));
  }
  public void start(Long session, String id) {
    var row = store.access(session, id); guarded(() -> { client.start(row.getRemoteId()); return true; });
  }
  public void heartbeat(Long session, String id) { store.access(session, id); }
  public void audio(Long session, String id, Long turn, String command, byte[] wav) {
    if (wav.length < 46 || wav.length > 8 * 1024 * 1024) throw bad("数字人音频大小无效");
    var header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
    if (!"RIFF".equals(new String(wav, 0, 4, StandardCharsets.US_ASCII))
        || !"WAVE".equals(new String(wav, 8, 4, StandardCharsets.US_ASCII))
        || !"fmt ".equals(new String(wav, 12, 4, StandardCharsets.US_ASCII))
        || !"data".equals(new String(wav, 36, 4, StandardCharsets.US_ASCII))
        || header.getInt(4) != wav.length - 8 || header.getInt(28) != 48000 || header.getShort(32) != 2
        || (wav.length - 44) % 2 != 0
        || header.getShort(20) != 1 || header.getShort(22) != 1 || header.getInt(24) != 24000
        || header.getShort(34) != 16 || header.getInt(40) != wav.length - 44) throw bad("需要 24kHz 单声道 PCM WAV");
    redis.executeWithLock("avatar:renderer:command:" + id, 5, 60, TimeUnit.SECONDS, () -> {
      var row = store.access(session, id);
      if (store.speech(id, turn, command)) {
        try { guarded(() -> { client.audio(row.getRemoteId(), wav); return true; }); }
        catch (BusinessException error) { store.clearCommand(id, command); throw error; }
      }
      return true;
    });
  }
  public void interrupt(Long session, String id) {
    redis.executeWithLock("avatar:renderer:command:" + id, 5, 60, TimeUnit.SECONDS, () -> {
      var row = store.access(session, id); guarded(() -> { client.interrupt(row.getRemoteId()); return true; }); return true;
    });
  }
  public void close(Long session, String id) { store.ownedBinding(session, id); destroy(id); }
  private void destroy(String id) {
    closeStream(id);
    var row = store.close(id);
    if (row.getRemoteId() != null) client.close(row.getRemoteId());
    store.closed(id);
  }
  public SseEmitter events(Long session, String id) {
    var row = store.access(session, id);
    var emitter = new SseEmitter(60_000L);
    var local = new AtomicReference<InputStream>();
    var finished = new AtomicBoolean();
    Runnable finish = () -> {
      finished.set(true);
      var input = local.getAndSet(null);
      if (input != null) {
        streams.remove(id, input);
        try { input.close(); } catch (Exception error) { log.debug("数字人事件流已关闭", error); }
      }
    };
    emitter.onCompletion(finish); emitter.onTimeout(finish); emitter.onError(error -> finish.run());
    try {
      streamPool.execute(() -> {
        try (var input = client.events(row.getRemoteId())) {
          local.set(input);
          if (finished.get()) { input.close(); return; }
          var old = streams.put(id, input); if (old != null) old.close();
          try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String type = "", line;
            while ((line = reader.readLine()) != null) {
              if (line.startsWith("event:")) type = line.substring(6).trim();
              else if (line.startsWith("data:") && Set.of("speech.started", "speech.ended", "error",
                  "tts.started", "tts.finished", "pipeline.error", "session.state_changed").contains(type)) {
                emitter.send(SseEmitter.event().name(type).data(line.substring(5).trim()));
              } else if (line.isEmpty()) type = "";
            }
          } finally { streams.remove(id, input); }
          emitter.complete();
        } catch (Exception error) { emitter.completeWithError(error); }
      });
    } catch (Exception error) { throw bad("数字人状态连接繁忙，请重试"); }
    return emitter;
  }
  private void closeStream(String id) {
    var input = streams.remove(id);
    if (input != null) try { input.close(); } catch (Exception error) { log.debug("关闭数字人事件流失败", error); }
  }
  @Scheduled(fixedDelay = 30_000)
  public void scheduleCleanup() {
    if (cleanupPool.getActiveCount() == 0 && cleanupPool.getQueue().isEmpty()) {
      try { cleanupPool.execute(this::cleanup); }
      catch (RejectedExecutionException error) { log.debug("数字人清理队列暂满", error); }
    }
  }
  public void cleanup() {
    for (var row : renders.cleanupCandidates(Instant.now(), PageRequest.of(0, 20))) {
      try { destroy(row.getId()); } catch (Exception error) { log.warn("OpenTalking 连接清理待重试: {}", row.getId(), error); }
    }
  }
  @PreDestroy public void shutdown() { streams.keySet().forEach(this::closeStream); streamPool.shutdownNow(); cleanupPool.shutdownNow(); }
  private <T> T guarded(Supplier<T> operation) {
    try { return operation.get(); }
    catch (Exception error) { log.warn("OpenTalking 媒体调用失败", error); throw bad("真人数字人服务暂不可用，可切换本地模式继续面试"); }
  }
  private static BusinessException bad(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
}
