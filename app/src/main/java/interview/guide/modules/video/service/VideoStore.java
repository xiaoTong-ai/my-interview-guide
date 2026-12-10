package interview.guide.modules.video.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.dynamicinterview.repository.DynamicQuestionRepository;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.video.model.VideoDTO.ReserveRequest;
import interview.guide.modules.video.model.VideoSegmentEntity;
import interview.guide.modules.video.repository.VideoSegmentRepository;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VideoStore {
  private final VoiceInterviewSessionRepository sessions;
  private final DynamicSessionRepository dynamics;
  private final DynamicQuestionRepository questions;
  private final VideoSegmentRepository segments;
  private final VideoProperties properties;

  public VoiceInterviewSessionEntity owned(Long id, String owner) {
    var row = sessions.findById(id).orElseThrow(VideoStore::missing);
    if (!owner.equals(row.getOwnerId())) throw missing();
    return row;
  }

  public VideoSegmentEntity require(Long session, String id, String owner) {
    var parent = owned(session, owner);
    var row = segments.findById(id).orElseThrow(VideoStore::missing);
    if (parent.isVideoMediaDeleted() || !session.equals(row.getSessionId())
        || !owner.equals(row.getOwnerId()) || List.of("DELETE_PENDING", "DELETED").contains(row.getStatus())) throw missing();
    return row;
  }

  @Transactional
  public String reserve(Long sessionId, String owner, ReserveRequest request) {
    UUID.fromString(request.id());
    var parent = sessions.findByIdForUpdate(sessionId).orElseThrow(VideoStore::missing);
    if (!owner.equals(parent.getOwnerId())) throw missing();
    if (!"VIDEO".equals(parent.getMediaMode()) || parent.isVideoMediaDeleted()) throw bad("当前会话不能保存视频");
    var old = segments.findById(request.id()).orElse(null);
    if (old != null) {
      if (!sessionId.equals(old.getSessionId()) || !owner.equals(old.getOwnerId())) throw missing();
      if (!Objects.equals(old.getSha256(), request.sha256()) || !Objects.equals(old.getQuestionId(), request.questionId())
          || old.getByteSize() != request.byteSize() || old.getDurationMs() != request.durationMs()
          || old.getSegmentIndex() != request.segmentIndex() || old.isCameraEnabled() != request.cameraEnabled()) throw bad("同一片段编号不能覆盖不同内容");
      if (List.of("DELETED", "DELETE_PENDING").contains(old.getStatus())) throw missing();
      return old.getId();
    }
    // 上传可在结束后补传；问题与文字始终由服务端校验，不接受客户端的问题快照。
    var dynamic = dynamics.findByVoiceSessionId(sessionId).orElseThrow(VideoStore::missing);
    var question = questions.findById(request.questionId()).orElseThrow(VideoStore::missing);
    if (!dynamic.getId().equals(question.getSessionId())) throw missing();
    var existing = segments.findBySessionIdOrderByCreatedAtAsc(sessionId);
    if (existing.size() >= Math.max(1, properties.getMaxSegments())) throw bad("本场视频片段数量已达到上限");
    long total = existing.stream()
        .filter(v -> !"DELETED".equals(v.getStatus())).mapToLong(VideoSegmentEntity::getByteSize).sum();
    if (request.byteSize() > properties.getMaxSegmentBytes() || total + request.byteSize() > properties.getMaxSessionBytes()) throw bad("视频已达到容量上限");
    var row = new VideoSegmentEntity();
    row.setId(request.id()); row.setOwnerId(owner); row.setSessionId(sessionId);
    row.setQuestionId(question.getId()); row.setQuestionText(question.getQuestion());
    row.setSegmentIndex(request.segmentIndex()); row.setCameraEnabled(request.cameraEnabled());
    row.setDurationMs(request.durationMs()); row.setByteSize(request.byteSize()); row.setSha256(request.sha256());
    row.setStatus("AWAITING_UPLOAD"); row.setCreatedAt(Instant.now()); segments.save(row);
    return row.getId();
  }

  @Transactional
  public void staged(Long session, String id, String owner) {
    var parent = sessions.findByIdForUpdate(session).orElseThrow(VideoStore::missing);
    if (!owner.equals(parent.getOwnerId()) || parent.isVideoMediaDeleted()) throw missing();
    var row = segments.lockById(id).orElseThrow(VideoStore::missing);
    if (!session.equals(row.getSessionId()) || !owner.equals(row.getOwnerId())) throw missing();
    if (List.of("AWAITING_UPLOAD", "FAILED").contains(row.getStatus())) { row.setStatus("PENDING"); row.setError(null); }
    else if (List.of("DELETE_PENDING", "DELETED").contains(row.getStatus())) throw missing();
  }

  @Transactional
  public void delete(Long session, String owner) {
    var parent = sessions.findByIdForUpdate(session).orElseThrow(VideoStore::missing);
    if (!owner.equals(parent.getOwnerId())) throw missing();
    if (parent.getEndTime() == null) throw bad("请先结束面试再删除视频");
    parent.setVideoMediaDeleted(true);
    markDeleted(session);
  }

  @Transactional
  public void retire(Long session) { markDeleted(session); }

  @Transactional
  public void expire(Long session) {
    sessions.findByIdForUpdate(session).ifPresent(parent -> parent.setVideoMediaDeleted(true));
    markDeleted(session);
  }

  private void markDeleted(Long session) {
    // 只修改撤销字段，保留上传中的租约与令牌，防止清理先于迟到上传完成。
    segments.cancelSession(session);
  }

  @Transactional
  public VideoSegmentEntity claim(String id) {
    var row = segments.lockById(id).orElse(null);
    if (row == null || row.getLeaseUntil() != null && row.getLeaseUntil().isAfter(Instant.now())) return null;
    if (!sessions.existsById(row.getSessionId())) row.setStatus("DELETE_PENDING");
    if (!List.of("PENDING", "DELETE_PENDING").contains(row.getStatus())) return null;
    row.setTaskToken(UUID.randomUUID().toString()); row.setLeaseUntil(Instant.now().plusSeconds(120));
    return row;
  }

  @Transactional
  public void result(String id, String token, boolean deleting, boolean success) {
    var row = segments.lockById(id).orElse(null);
    if (row == null || !Objects.equals(token, row.getTaskToken())) return;
    if (deleting) row.setStatus(success ? "DELETED" : "DELETE_PENDING");
    else if (!"DELETE_PENDING".equals(row.getStatus())) row.setStatus(success ? "SAVED" : "FAILED");
    row.setError(success ? null : "视频处理失败，已保存文字不受影响，可重试");
    row.setTaskToken(null); row.setLeaseUntil("DELETE_PENDING".equals(row.getStatus()) ? Instant.now().plusSeconds(30) : null);
  }

  public static BusinessException missing() { return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问"); }
  public static BusinessException bad(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
}
