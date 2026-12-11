package interview.guide.modules.avatar.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.avatar.model.AvatarRenderEntity;
import interview.guide.modules.avatar.repository.AvatarRenderRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceTurnRepository;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AvatarRenderStore {
  private final VoiceInterviewSessionRepository sessions;
  private final VoiceTurnRepository turns;
  private final AvatarRenderRepository renders;
  private final AvatarRendererProperties properties;

  @Transactional(readOnly = true)
  public VoiceInterviewSessionEntity parent(Long session) {
    var parent = sessions.findById(session).orElseThrow(AvatarRenderStore::missing);
    if (!CurrentUser.require().id().equals(parent.getOwnerId())) throw missing();
    return parent;
  }

  @Transactional
  public AvatarRenderEntity reserve(Long session) {
    var parent = sessions.findByIdForUpdate(session).orElseThrow(AvatarRenderStore::missing);
    String owner = CurrentUser.require().id();
    if (!owner.equals(parent.getOwnerId())) throw missing();
    if (!parent.isAvatarEnabled() || parent.getEndTime() != null) throw bad("当前会话不能启用真人数字人");
    if (renders.countByStatusNot("CLOSED") >= properties.getMaxSessions()
        || renders.countByOwnerIdAndStatusNot(owner, "CLOSED") >= properties.getMaxSessionsPerUser()) {
      throw bad("数字人服务容量已满，请关闭已有连接后重试");
    }
    var row = new AvatarRenderEntity(); row.setId(UUID.randomUUID().toString());
    row.setSessionId(session); row.setOwnerId(owner); row.setStatus("CREATING");
    row.setLeaseUntil(Instant.now().plusSeconds(properties.getLeaseSeconds()));
    return renders.save(row);
  }

  @Transactional
  public boolean activate(String id, String remote) {
    var row = renders.lockById(id).orElseThrow(AvatarRenderStore::missing);
    row.setRemoteId(remote);
    boolean live = "CREATING".equals(row.getStatus()) && row.getLeaseUntil().isAfter(Instant.now())
        && sessions.findById(row.getSessionId()).map(s -> s.getEndTime() == null && s.isAvatarEnabled()).orElse(false);
    row.setStatus(live ? "READY" : "CLOSING");
    return live;
  }

  @Transactional
  public AvatarRenderEntity access(Long session, String id) {
    var parent = sessions.findById(session).orElseThrow(AvatarRenderStore::missing);
    var row = renders.lockById(id).orElseThrow(AvatarRenderStore::missing);
    String owner = CurrentUser.require().id();
    if (!owner.equals(parent.getOwnerId()) || !owner.equals(row.getOwnerId())
        || !session.equals(row.getSessionId()) || !"READY".equals(row.getStatus())
        || row.getLeaseUntil().isBefore(Instant.now()) || parent.getEndTime() != null || !parent.isAvatarEnabled()) throw missing();
    row.setLeaseUntil(Instant.now().plusSeconds(properties.getLeaseSeconds()));
    return row;
  }

  @Transactional
  public boolean speech(String id, Long turnId, String command) {
    var row = renders.lockById(id).orElseThrow(AvatarRenderStore::missing);
    if (!"READY".equals(row.getStatus())) throw missing();
    var turn = turns.findById(turnId).orElseThrow(AvatarRenderStore::missing);
    if (!row.getSessionId().equals(turn.getSessionId()) || !"AI".equals(turn.getSpeaker())) throw missing();
    if (row.getTurnId() != null && turnId < row.getTurnId()) throw bad("旧问题播报已失效");
    if (command.equals(row.getCommandId())) return false;
    row.setTurnId(turnId); row.setCommandId(command); return true;
  }

  @Transactional(readOnly = true)
  public void ownedBinding(Long session, String id) {
    var row = renders.findById(id).orElseThrow(AvatarRenderStore::missing);
    if (!session.equals(row.getSessionId()) || !CurrentUser.require().id().equals(row.getOwnerId())) throw missing();
  }

  @Transactional
  public void clearCommand(String id, String command) {
    renders.lockById(id).filter(r -> command.equals(r.getCommandId())).ifPresent(r -> r.setCommandId(null));
  }

  @Transactional
  public AvatarRenderEntity close(String id) {
    var row = renders.lockById(id).orElseThrow(AvatarRenderStore::missing);
    row.setStatus("CLOSING"); return row;
  }

  @Transactional
  public void closed(String id) { renders.lockById(id).ifPresent(r -> r.setStatus("CLOSED")); }

  private static BusinessException missing() { return new BusinessException(ErrorCode.NOT_FOUND, "数字人连接不存在或不可访问"); }
  private static BusinessException bad(String text) { return new BusinessException(ErrorCode.BAD_REQUEST, text); }
}
