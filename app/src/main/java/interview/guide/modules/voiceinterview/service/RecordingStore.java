package interview.guide.modules.voiceinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.voiceinterview.config.RecordingProperties;
import interview.guide.modules.voiceinterview.model.VoiceClipEntity;
import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import interview.guide.modules.voiceinterview.repository.VoiceClipRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 仅负责短数据库事务；文件与 S3 操作在调用方事务外执行。 */
@Service
@RequiredArgsConstructor
public class RecordingStore {
  private final VoiceInterviewSessionRepository sessions;
  private final VoiceTurnRepository turns;
  private final VoiceClipRepository clips;
  private final RecordingProperties properties;

  @Transactional
  public VoiceTurnEntity begin(Long sessionId, String speaker) {
    var session = sessions.findByIdForUpdate(sessionId).orElseThrow(RecordingStore::notFound);
    if (session.getEndTime() != null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "面试已结束，不能新增录音");
    }
    var previous = turns.findFirstBySessionIdOrderBySequenceNumDesc(sessionId);
    var turn = new VoiceTurnEntity();
    turn.setSessionId(sessionId);
    turn.setSpeaker(speaker);
    turn.setSequenceNum(previous.map(t -> t.getSequenceNum() + 1).orElse(0));
    turn.setParentTurnId("USER".equals(speaker)
        ? turns.findFirstBySessionIdAndSpeakerAndSubmittedTextIsNotNullOrderBySequenceNumDesc(
            sessionId, "AI").map(VoiceTurnEntity::getId).orElse(null)
        : previous.map(VoiceTurnEntity::getId).orElse(null));
    turn.setPhase(session.getCurrentPhase().name());
    turn.setStatus("RECORDING");
    turn.setStartedAt(LocalDateTime.now());
    turn.setConfigSnapshot("方向：" + session.getSkillId() + "；难度：" + session.getDifficulty()
        + "；模型：" + session.getLlmProvider() + "；计划时长：" + session.getPlannedDuration()
        + " 分钟；记录版本：S2-v1");
    return turns.save(turn);
  }

  @Transactional
  public void text(Long id, String raw, String submitted) {
    turns.lockById(id).ifPresent(turn -> {
      if (!sessions.existsById(turn.getSessionId())) return;
      if (raw != null) turn.setOriginalText(raw);
      if (submitted != null) turn.setSubmittedText(submitted);
    });
  }

  @Transactional
  public void finish(Long id, String status, String error) {
    turns.lockById(id).ifPresent(turn -> {
      turn.setStatus(status);
      turn.setEndedAt(LocalDateTime.now());
      if (error != null) turn.setCaptureError(error);
    });
  }

  @Transactional
  public void reserve(VoiceClipEntity clip) {
    sessions.findByIdForUpdate(clip.getSessionId()).orElseThrow(RecordingStore::notFound);
    var turn = turns.findById(clip.getTurnId()).orElseThrow(RecordingStore::notFound);
    if (turn.isMediaDeleted()) throw notFound();
    if (clips.sessionBytes(clip.getSessionId()) + clip.getByteSize() > properties.getMaxSessionBytes()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "本场面试录音已达到容量上限");
    }
    clips.save(clip);
  }

  /** 持久化任务认领；多个应用实例只会认领到一个有效任务。 */
  @Transactional
  public VoiceClipEntity claim(String id) {
    var clip = clips.lockById(id).orElse(null);
    if (clip == null) return null;
    boolean live = sessions.existsById(clip.getSessionId())
        && turns.findById(clip.getTurnId()).map(t -> !t.isMediaDeleted()).orElse(false);
    if (!live && !List.of("DELETED", "UPLOADING", "DELETE_REQUESTED").contains(clip.getStatus())) {
      clip.setStatus("DELETE_PENDING");
    }
    if ("DELETE_REQUESTED".equals(clip.getStatus())) {
      if (clip.getUpdatedAt().isAfter(LocalDateTime.now().minusMinutes(5))) return null;
      clip.setStatus("DELETE_PENDING");
    }
    if ("UPLOADING".equals(clip.getStatus())
        && clip.getUpdatedAt().isBefore(LocalDateTime.now().minusMinutes(5))) {
      clip.setStatus(live ? "PENDING" : "DELETE_PENDING");
    }
    if ("DELETE_PENDING".equals(clip.getStatus())) return clip;
    if (!"PENDING".equals(clip.getStatus())) return null;
    clip.setStatus("UPLOADING");
    clip.setAttempts(clip.getAttempts() + 1);
    clip.setUpdatedAt(LocalDateTime.now());
    return clip;
  }

  @Transactional
  public void uploaded(String id) {
    clips.lockById(id).ifPresent(clip -> {
      if ("DELETE_REQUESTED".equals(clip.getStatus())) {
        clip.setStatus("DELETE_PENDING");
        return;
      }
      if (!"UPLOADING".equals(clip.getStatus())) return;
      boolean live = sessions.existsById(clip.getSessionId())
          && turns.findById(clip.getTurnId()).map(t -> !t.isMediaDeleted()).orElse(false);
      clip.setStatus(live ? "SAVED" : "DELETE_PENDING");
      clip.setError(null);
      clip.setUpdatedAt(LocalDateTime.now());
    });
  }

  @Transactional
  public void failed(String id, String error) {
    clips.lockById(id).ifPresent(clip -> {
      if ("UPLOADING".equals(clip.getStatus())) {
        clip.setStatus(clip.getAttempts() < Math.max(1, properties.getMaxAttempts()) ? "PENDING" : "FAILED");
      }
      if ("DELETE_REQUESTED".equals(clip.getStatus())) clip.setStatus("DELETE_PENDING");
      clip.setError(error);
      clip.setUpdatedAt(LocalDateTime.now());
    });
  }

  @Transactional
  public void deleted(String id) {
    clips.lockById(id).ifPresent(clip -> {
      clip.setStatus("DELETED");
      clip.setError(null);
      clip.setUpdatedAt(LocalDateTime.now());
    });
  }

  @Transactional
  public void deleteMedia(Long sessionId) {
    revoke(sessionId, false);
  }

  @Transactional
  public void deleteSessionData(Long sessionId) {
    revoke(sessionId, true);
  }

  private void revoke(Long sessionId, boolean eraseText) {
    sessions.findByIdForUpdate(sessionId).orElseThrow(RecordingStore::notFound);
    var entries = turns.lockSessionTurns(sessionId);
    entries.forEach(turn -> {
      turn.setMediaDeleted(true);
      if (eraseText) {
        turn.setOriginalText(null);
        turn.setSubmittedText(null);
        turn.setConfigSnapshot(null);
      }
    });
    var segments = clips.findBySessionIdOrderByCreatedAtAsc(sessionId);
    segments.forEach(clip -> {
      if ("UPLOADING".equals(clip.getStatus())) clip.setStatus("DELETE_REQUESTED");
      else if (!List.of("DELETED", "DELETE_REQUESTED").contains(clip.getStatus())) {
        clip.setStatus("DELETE_PENDING");
      }
    });
  }

  @Transactional
  public void retry(String id) {
    var clip = clips.lockById(id).orElseThrow(RecordingStore::notFound);
    if (!"FAILED".equals(clip.getStatus())) return;
    clip.setStatus("PENDING");
    clip.setAttempts(0);
    clip.setUpdatedAt(LocalDateTime.now());
  }

  @Transactional
  public void playback(Long sessionId, Long turnId, String status, long playedMs) {
    var turn = turns.lockById(turnId).orElseThrow(RecordingStore::notFound);
    if (!sessionId.equals(turn.getSessionId()) || !"AI".equals(turn.getSpeaker())
        || !sessions.existsById(sessionId)) throw notFound();
    if (!List.of("STARTED", "COMPLETED", "INTERRUPTED", "FAILED").contains(status)) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "无效播放状态");
    }
    if ("STARTED".equals(status)) {
      if (turn.getPlaybackStartedAt() != null) return;
      turn.setPlaybackStartedAt(LocalDateTime.now());
    } else {
      turn.setPlaybackEndedAt(LocalDateTime.now());
    }
    turn.setPlaybackStatus(status);
    turn.setPlayedMs(Math.clamp(playedMs, 0L, 3_600_000L));
  }

  @Transactional
  public void recoverInterrupted() {
    var interrupted = turns.findInterrupted();
    interrupted.forEach(turn -> {
      turn.setStatus("INTERRUPTED");
      turn.setEndedAt(LocalDateTime.now());
    });
  }

  @Transactional
  public void purgeDeletedSessions() {
    clips.purgeDeletedSessionClips();
    turns.purgeDeletedSessionTurns();
  }

  private static BusinessException notFound() {
    return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
  }
}
