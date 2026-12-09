package interview.guide.modules.voiceinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.voiceinterview.config.RecordingProperties;
import interview.guide.modules.voiceinterview.dto.RecordingTimelineResponse;
import interview.guide.modules.voiceinterview.dto.RecordingTimelineResponse.ClipResponse;
import interview.guide.modules.voiceinterview.dto.RecordingTimelineResponse.TurnResponse;
import interview.guide.modules.voiceinterview.model.VoiceClipEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceClipRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import interview.guide.infrastructure.file.RecordingStorage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class VoiceRecordingService implements DisposableBean {
  private final RecordingStore store;
  private final VoiceTurnRepository turns;
  private final VoiceClipRepository clips;
  private final VoiceInterviewSessionRepository sessions;
  private final RecordingProperties properties;
  private final RecordingStorage storage;
  private final Map<Long, Capture> captures = new ConcurrentHashMap<>();
  private final AtomicBoolean workerRunning = new AtomicBoolean();
  private volatile long lastStagingSweep;
  private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(1), runnable -> {
        Thread thread = new Thread(runnable, "voice-recording-archive");
        thread.setDaemon(true);
        return thread;
      });

  private static final class Capture {
    VoiceTurnEntity user;
    VoiceTurnEntity ai;
    final ByteArrayOutputStream pcm = new ByteArrayOutputStream();
    int userIndex;
    int aiIndex;
    String rawText = "";
  }

  /** 只接收服务端通过回声/会话校验后的 PCM；最多缓存一个有界分段。 */
  public void appendUser(String sessionId, byte[] pcm) {
    long sid = Long.parseLong(sessionId);
    Capture capture = captures.computeIfAbsent(sid, ignored -> new Capture());
    synchronized (capture) {
      if (capture.user == null) {
        capture.user = store.begin(sid, "USER");
        capture.userIndex = 0;
        capture.rawText = "";
      }
      int limit = Math.clamp(properties.getSegmentSeconds(), 1, 10) * 32000;
      int offset = 0;
      while (offset < pcm.length) {
        int count = Math.min(limit - capture.pcm.size(), pcm.length - offset);
        capture.pcm.write(pcm, offset, count);
        offset += count;
        if (capture.pcm.size() == limit) flushUser(capture);
      }
    }
  }

  public void recognized(String sessionId, String rawSegment) {
    long sid = Long.parseLong(sessionId);
    Capture capture = captures.computeIfAbsent(sid, ignored -> new Capture());
    synchronized (capture) {
      if (capture.user == null) capture.user = store.begin(sid, "USER");
      capture.rawText = (capture.rawText + " " + rawSegment).trim();
      store.text(capture.user.getId(), capture.rawText, null);
    }
  }

  public void submitUser(String sessionId, String submittedText) {
    confirmUser(prepareUser(sessionId, submittedText), true);
  }

  /** 动态面试先归档真实输入，等待状态机接受后再确认为正式提交。 */
  public long prepareUser(String sessionId, String submittedText) {
    long sid = Long.parseLong(sessionId);
    Capture capture = captures.computeIfAbsent(sid, ignored -> new Capture());
    synchronized (capture) {
      if (capture.user == null) capture.user = store.begin(sid, "USER");
      flushUser(capture);
      store.text(capture.user.getId(), capture.rawText, submittedText);
      long turnId = capture.user.getId();
      store.finish(turnId, "PENDING_SUBMISSION", null);
      capture.user = null;
      capture.rawText = "";
      capture.userIndex = 0;
      return turnId;
    }
  }

  public void confirmUser(long turnId, boolean accepted) {
    if (turnId == 0) return;
    store.finish(turnId, accepted ? "SUBMITTED" : "INTERRUPTED",
        accepted ? null : "本次提交未被面试进度接受，已保留实际录音与文字");
  }

  public void beginAi(String sessionId) {
    long sid = Long.parseLong(sessionId);
    Capture capture = captures.computeIfAbsent(sid, ignored -> new Capture());
    synchronized (capture) {
      if (capture.ai != null) store.finish(capture.ai.getId(), "INTERRUPTED", "已切换到下一次播报");
      capture.ai = store.begin(sid, "AI");
      capture.aiIndex = 0;
    }
  }

  public void aiText(String sessionId, String text, boolean complete) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null) return;
    synchronized (capture) {
      if (capture.ai != null) store.text(capture.ai.getId(), text, complete ? text : null);
    }
  }

  public void aiAudio(String sessionId, byte[] wav) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null) return;
    synchronized (capture) {
      if (capture.ai == null || wav.length <= 44) return;
      // 当前 TTS 输出为 24kHz/16bit/mono WAV；归档仍按有界片段拆分。
      int limit = Math.clamp(properties.getSegmentSeconds(), 1, 10) * 48000;
      for (int offset = 44; offset < wav.length; offset += limit) {
        int count = Math.min(limit, wav.length - offset);
        byte[] part = new byte[count];
        System.arraycopy(wav, offset, part, 0, count);
        stage(capture.ai, capture.aiIndex++, part, 24000);
      }
    }
  }

  public void finishAi(String sessionId, boolean completed) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null) return;
    synchronized (capture) {
      if (capture.ai != null) {
        store.finish(capture.ai.getId(), completed ? "GENERATED" : "INTERRUPTED",
            completed && capture.aiIndex == 0 ? "面试官语音未生成或未归档，文字记录仍可查看" : null);
        capture.ai = null;
      }
    }
  }

  public void aiAudioGap(String sessionId) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null) return;
    synchronized (capture) {
      if (capture.ai != null) store.finish(capture.ai.getId(), "RECORDING",
          "部分面试官语音未生成，已保留实际收到的片段与文字");
    }
  }

  /** 过期的异步播报只能结束自己的录音，不能关闭后续问题的录音。 */
  public void finishAiIfMatches(String sessionId, long turnId, boolean completed) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null || turnId == 0) return;
    synchronized (capture) {
      if (capture.ai != null && capture.ai.getId() == turnId) finishAi(sessionId, completed);
    }
  }

  public long currentAiTurn(String sessionId) {
    Capture capture = captures.get(Long.parseLong(sessionId));
    if (capture == null) return 0;
    synchronized (capture) { return capture.ai == null ? 0 : capture.ai.getId(); }
  }

  public void playback(String sessionId, Long turnId, String status, long playedMs) {
    store.playback(Long.parseLong(sessionId), turnId, status, playedMs);
  }

  /** 暂停/结束/断线：只归档已收到的内容，不把未提交的回答当成正式回答。 */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void flushCommittedBoundary(Long sessionId) {
    // 挂起 AFTER_COMMIT 的已完成事务，让 RecordingStore 分别提交短事务，文件暂存不进入事务。
    interrupt(sessionId.toString());
  }

  public void interrupt(String sessionId) {
    Capture capture = captures.remove(Long.parseLong(sessionId));
    if (capture == null) return;
    synchronized (capture) {
      if (capture.user != null) {
        flushUser(capture);
        store.text(capture.user.getId(), capture.rawText, null);
        store.finish(capture.user.getId(), "INTERRUPTED", null);
      }
      if (capture.ai != null) store.finish(capture.ai.getId(), "INTERRUPTED", null);
    }
  }

  private void flushUser(Capture capture) {
    if (capture.pcm.size() == 0) return;
    stage(capture.user, capture.userIndex++, capture.pcm.toByteArray(), 16000);
    capture.pcm.reset();
  }

  private void stage(VoiceTurnEntity turn, int index, byte[] pcm, int rate) {
    String id = UUID.randomUUID().toString();
    Path target = stagingPath(id);
    try {
      Files.createDirectories(target.getParent());
      byte[] wav = wav(pcm, rate);
      Files.write(target.resolveSibling(id + ".tmp"), wav);
      Files.move(target.resolveSibling(id + ".tmp"), target, StandardCopyOption.REPLACE_EXISTING);
      var clip = new VoiceClipEntity();
      clip.setId(id);
      clip.setSessionId(turn.getSessionId());
      clip.setTurnId(turn.getId());
      clip.setSegmentIndex(index);
      clip.setObjectKey("interview-recordings/" + turn.getSessionId() + "/" + id + ".wav");
      clip.setStatus("PENDING");
      clip.setByteSize(wav.length);
      clip.setDurationMs(pcm.length * 1000L / (rate * 2L));
      clip.setCreatedAt(LocalDateTime.now());
      clip.setUpdatedAt(LocalDateTime.now());
      store.reserve(clip);
    } catch (IOException | BusinessException e) {
      log.error("录音分段暂存失败: turn={}, index={}", turn.getId(), index, e);
      store.finish(turn.getId(), "INTERRUPTED", "部分录音未保存，请检查存储或容量配置");
      try {
        Files.deleteIfExists(target);
        Files.deleteIfExists(target.resolveSibling(id + ".tmp"));
      } catch (IOException cleanup) {
        log.warn("清理未登记录音失败: {}", id, cleanup);
      }
    }
  }

  public Path stagingPath(String id) {
    // 仅允许服务端生成的 UUID，不能使用客户端文件名作为路径。
    UUID.fromString(id);
    return Path.of(properties.getStagingDirectory()).toAbsolutePath().normalize().resolve(id + ".wav");
  }

  static byte[] wav(byte[] pcm, int rate) {
    ByteBuffer buffer = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
    buffer.put(new byte[] {'R', 'I', 'F', 'F'}).putInt(36 + pcm.length);
    buffer.put(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
    buffer.putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2);
    buffer.putShort((short) 2).putShort((short) 16);
    buffer.put(new byte[] {'d', 'a', 't', 'a'}).putInt(pcm.length).put(pcm);
    return buffer.array();
  }

  private void requireOwner(Long sessionId) {
    var session = sessions.findById(sessionId).orElseThrow(VoiceRecordingService::notFound);
    if (!CurrentUser.require().id().equals(session.getOwnerId())) throw notFound();
  }

  public RecordingTimelineResponse timeline(Long sessionId) {
    requireOwner(sessionId);
    var entries = turns.findBySessionIdOrderBySequenceNumAsc(sessionId);
    var groups = clips.findBySessionIdOrderByCreatedAtAsc(sessionId).stream()
        .collect(Collectors.groupingBy(VoiceClipEntity::getTurnId));
    return new RecordingTimelineResponse(entries.isEmpty(), entries.stream().map(turn -> {
      List<VoiceClipEntity> media = groups.getOrDefault(turn.getId(), List.of()).stream()
          .sorted(Comparator.comparingInt(VoiceClipEntity::getSegmentIndex)).toList();
      return new TurnResponse(turn.getId(), turn.getParentTurnId(), turn.getSequenceNum(),
          turn.getSpeaker(), turn.getPhase(), turn.getOriginalText(), turn.getSubmittedText(),
          turn.getStatus(), turn.getStartedAt(), turn.getEndedAt(), archiveStatus(turn, media),
          turn.getCaptureError(), turn.getConfigSnapshot(), turn.getPlaybackStatus(), turn.getPlayedMs(), media.stream().map(clip ->
              new ClipResponse(clip.getId(), clip.getSegmentIndex(), clip.getStatus(),
                  clip.getDurationMs(), clip.getError(), "FAILED".equals(clip.getStatus())
                      && !turn.isMediaDeleted() && Files.isRegularFile(stagingPath(clip.getId())))).toList());
    }).toList());
  }

  static String archiveStatus(VoiceTurnEntity turn, List<VoiceClipEntity> media) {
    if (turn.isMediaDeleted()) return "DELETED";
    if (turn.getCaptureError() != null) return media.isEmpty() ? "FAILED" : "PARTIAL";
    if (media.isEmpty()) return "RECORDING".equals(turn.getStatus()) ? "PENDING" : "NONE";
    long saved = media.stream().filter(c -> "SAVED".equals(c.getStatus())).count();
    boolean pending = media.stream().anyMatch(c -> List.of("PENDING", "UPLOADING").contains(c.getStatus()));
    if (pending) return "PENDING";
    if (saved == media.size()) return "SAVED";
    return saved > 0 ? "PARTIAL" : "FAILED";
  }

  private VoiceClipEntity ownedClip(Long sessionId, String clipId) {
    requireOwner(sessionId);
    var clip = clips.findById(clipId).orElseThrow(VoiceRecordingService::notFound);
    if (!sessionId.equals(clip.getSessionId()) || turns.findById(clip.getTurnId())
        .map(VoiceTurnEntity::isMediaDeleted).orElse(true)) throw notFound();
    return clip;
  }

  public byte[] audio(Long sessionId, String clipId) {
    var clip = ownedClip(sessionId, clipId);
    if (!"SAVED".equals(clip.getStatus())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "录音尚不可播放");
    }
    byte[] result = storage.download(clip.getObjectKey());
    ownedClip(sessionId, clipId); // 下载期间发生删除时不继续返回录音。
    return result;
  }

  public void retry(Long sessionId, String clipId) {
    var clip = ownedClip(sessionId, clipId);
    if (!Files.isRegularFile(stagingPath(clip.getId()))) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "本地录音源已不可用，无法重新归档");
    }
    store.retry(clipId);
  }

  public void deleteMedia(Long sessionId) {
    requireOwner(sessionId);
    var session = sessions.findById(sessionId).orElseThrow(VoiceRecordingService::notFound);
    if (session.getEndTime() == null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请先结束面试再删除录音");
    }
    store.deleteMedia(sessionId);
  }

  /** 数据库是持久化任务队列；重启后继续扫描暂存片段，不依赖进程内 Future。 */
  @Scheduled(fixedDelayString = "${app.voice-recording.worker-delay-ms:3000}")
  public void scheduleArchive() {
    if (!workerRunning.compareAndSet(false, true)) return;
    try {
      worker.execute(() -> {
        try {
          archivePending();
        } catch (Exception e) {
          log.error("扫描录音归档队列失败", e);
        } finally {
          workerRunning.set(false);
        }
      });
    } catch (RejectedExecutionException e) {
      workerRunning.set(false);
      log.debug("录音归档线程已关闭", e);
    }
  }

  public void archivePending() {
    store.recoverInterrupted();
    var batch = clips.findTop50ByStatusInOrderByUpdatedAtAsc(
        List.of("PENDING", "UPLOADING", "DELETE_PENDING", "DELETE_REQUESTED"));
    for (var item : batch) {
      var clip = store.claim(item.getId());
      if (clip == null) continue;
      try {
        if ("DELETE_PENDING".equals(clip.getStatus())) {
          storage.delete(clip.getObjectKey());
          Files.deleteIfExists(stagingPath(clip.getId()));
          store.deleted(clip.getId());
        } else {
          Path source = stagingPath(clip.getId());
          if (!Files.isRegularFile(source)) {
            throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "本地录音源不可用，无法归档");
          }
          storage.upload(clip.getObjectKey(), source);
          store.uploaded(clip.getId());
          Files.deleteIfExists(source);
        }
      } catch (Exception e) {
        log.error("处理录音归档任务失败: clip={}", clip.getId(), e);
        store.failed(clip.getId(), "录音处理失败，请检查对象存储及暂存目录");
      }
    }
    store.purgeDeletedSessions();
    if (System.currentTimeMillis() - lastStagingSweep > TimeUnit.HOURS.toMillis(1)) {
      cleanupStaging();
      lastStagingSweep = System.currentTimeMillis();
    }
  }

  /** 只清理已归档/删除的残留副本和未登记旧临时文件，失败任务的源文件必须保留。 */
  private void cleanupStaging() {
    Path root = Path.of(properties.getStagingDirectory()).toAbsolutePath().normalize();
    if (!Files.isDirectory(root)) return;
    try (var files = Files.list(root)) {
      var candidates = files.filter(Files::isRegularFile).filter(file -> {
        try {
          return Files.getLastModifiedTime(file).toMillis()
              < System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1);
        } catch (IOException e) {
          log.warn("读取录音暂存时间失败", e);
          return false;
        }
      }).filter(file -> file.getFileName().toString()
          .matches("[0-9a-f-]{36}\\.(wav|tmp)")).limit(500).toList();
      var ids = candidates.stream().map(file -> file.getFileName().toString().substring(0, 36)).toList();
      var preserved = new HashSet<String>();
      clips.findAllById(ids).stream().filter(clip -> !List.of("SAVED", "DELETED").contains(clip.getStatus()))
          .forEach(clip -> preserved.add(clip.getId()));
      for (Path file : candidates) {
        if (!preserved.contains(file.getFileName().toString().substring(0, 36))) {
          Files.deleteIfExists(file);
        }
      }
    } catch (IOException e) {
      log.warn("清理录音暂存副本失败", e);
    }
  }

  @EventListener(ContextClosedEvent.class)
  public void shutdown() {
    for (Long id : List.copyOf(captures.keySet())) {
      try {
        interrupt(id.toString());
      } catch (Exception e) {
        log.error("关闭应用时保存录音边界失败: session={}", id, e);
      }
    }
  }

  @Override
  public void destroy() throws InterruptedException {
    worker.shutdown();
    if (!worker.awaitTermination(10, TimeUnit.SECONDS)) worker.shutdownNow();
  }

  private static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
  }
}
