package interview.guide.modules.avatar.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackRequest;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackResponse;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackStatus;
import interview.guide.modules.avatar.model.AvatarDTO.Settings;
import interview.guide.modules.avatar.model.AvatarPlaybackEntity;
import interview.guide.modules.avatar.repository.AvatarPlaybackRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import interview.guide.modules.voiceinterview.service.VoiceSessionBoundary;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
@RequiredArgsConstructor
public class AvatarService {
  private final VoiceInterviewSessionRepository sessions;
  private final VoiceTurnRepository turns;
  private final AvatarPlaybackRepository events;
  private final AvatarCatalog catalog;
  private final AvatarProperties properties;

  @Transactional(readOnly = true)
  public Settings read(Long session) { return settings(owned(session, false)); }

  @Transactional
  public Settings update(Long session, Settings request) {
    var parent = owned(session, true);
    // Disabling must always work, including when an administrator removes a preset.
    var old = settings(parent);
    if (request.enabled() || !Objects.equals(old.character(), request.character())
        || !Objects.equals(old.voice(), request.voice())) request = catalog.validate(request);
    if (!Objects.equals(old.voice(), request.voice())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "音色请在创建面试时选择");
    }
    parent.setAvatarEnabled(request.enabled()); parent.setAvatarCharacter(request.character());
    return settings(parent);
  }

  @Transactional
  public void record(Long session, PlaybackRequest request) {
    UUID.fromString(request.id()); UUID.fromString(request.attemptId());
    owned(session, true);
    var turn = turns.findById(request.turnId()).orElseThrow(AvatarService::missing);
    if (!session.equals(turn.getSessionId()) || !"AI".equals(turn.getSpeaker())) throw missing();
    var old = events.findById(request.id()).orElse(null);
    if (old != null) {
      if (!session.equals(old.getSessionId()) || !request.attemptId().equals(old.getAttemptId())
          || !request.turnId().equals(old.getTurnId()) || !request.status().name().equals(old.getStatus())
          || request.fragmentIndex() != old.getFragmentIndex() || request.playedMs() != old.getPlayedMs()) {
        throw new BusinessException(ErrorCode.BAD_REQUEST, "播放事件编号不能覆盖不同内容");
      }
      return;
    }
    if (events.countBySessionId(session) >= properties.getMaxEventsPerSession()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "本场播放记录已达容量上限");
    }
    var event = new AvatarPlaybackEntity();
    event.setId(request.id()); event.setAttemptId(request.attemptId()); event.setSessionId(session);
    event.setTurnId(request.turnId()); event.setStatus(request.status().name());
    event.setFragmentIndex(request.fragmentIndex()); event.setPlayedMs(request.playedMs());
    event.setReceivedAt(Instant.now()); events.save(event);
  }

  @Transactional(readOnly = true)
  public List<PlaybackResponse> timeline(Long session) {
    owned(session, false);
    Map<Long, String> text = turns.findBySessionIdOrderBySequenceNumAsc(session).stream()
        .collect(Collectors.toMap(t -> t.getId(), t -> Objects.toString(t.getOriginalText(), "")));
    return events.findBySessionIdOrderByReceivedAtAsc(session).stream().map(e -> new PlaybackResponse(
        e.getId(), e.getAttemptId(), e.getTurnId(), text.getOrDefault(e.getTurnId(), ""),
        PlaybackStatus.valueOf(e.getStatus()), e.getFragmentIndex(), e.getPlayedMs(), e.getReceivedAt())).toList();
  }

  @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
  public void boundary(VoiceSessionBoundary event) {
    if ("DELETE".equals(event.action())) events.deleteBySessionId(event.sessionId());
  }

  private VoiceInterviewSessionEntity owned(Long id, boolean lock) {
    var row = (lock ? sessions.findByIdForUpdate(id) : sessions.findById(id)).orElseThrow(AvatarService::missing);
    if (!CurrentUser.require().id().equals(row.getOwnerId())) throw missing();
    return row;
  }
  public static Settings settings(VoiceInterviewSessionEntity row) {
    return new Settings(row.isAvatarEnabled(), row.getAvatarCharacter(), row.getAvatarVoice());
  }
  private static BusinessException missing() {
    return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
  }
}
