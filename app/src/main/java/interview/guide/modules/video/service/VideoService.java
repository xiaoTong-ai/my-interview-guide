package interview.guide.modules.video.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.video.model.VideoDTO.ReserveRequest;
import interview.guide.modules.video.model.VideoDTO.SegmentResponse;
import interview.guide.modules.video.model.VideoDTO.TimelineResponse;
import interview.guide.modules.video.model.VideoSegmentEntity;
import interview.guide.modules.video.repository.VideoSegmentRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class VideoService {
  private final VideoStore store;
  private final VideoSegmentRepository segments;
  private final VideoProperties properties;
  private final RecordingStorage storage;

  public TimelineResponse timeline(Long sessionId) {
    var parent = store.owned(sessionId, CurrentUser.require().id());
    return new TimelineResponse("VIDEO".equals(parent.getMediaMode()), parent.isVideoMediaDeleted(),
        Math.max(1, properties.getRetentionDays()), segments.findBySessionIdOrderByCreatedAtAsc(sessionId).stream().map(v ->
            new SegmentResponse(v.getId(), v.getQuestionId(), v.getQuestionText(), v.getSegmentIndex(),
                v.isCameraEnabled(), v.getDurationMs(), v.getByteSize(), v.getStatus(), v.getError(), v.getCreatedAt())).toList());
  }
  public String reserve(Long session, ReserveRequest request) { return store.reserve(session, CurrentUser.require().id(), request); }
  public void delete(Long session) { store.delete(session, CurrentUser.require().id()); }

  public void upload(Long session, String id, MultipartFile file) {
    String owner = CurrentUser.require().id();
    var row = store.require(session, id, owner);
    if (file.isEmpty() || file.getSize() != row.getByteSize() || file.getSize() > properties.getMaxSegmentBytes()) throw VideoStore.bad("视频大小与登记片段不一致");
    Path temporary = null;
    try {
      byte[] bytes = file.getBytes();
      validate(bytes, row.getSha256());
      if ("SAVED".equals(row.getStatus())) return;
      Path target = path(id); Files.createDirectories(target.getParent());
      temporary = Files.createTempFile(target.getParent(), "video-", ".tmp");
      Files.write(temporary, bytes);
      Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      store.staged(session, id, owner);
    } catch (IOException e) { throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "视频暂存失败，请补传", e); }
    finally {
      if (temporary != null) {
        try { Files.deleteIfExists(temporary); }
        catch (IOException e) { throw new BusinessException(ErrorCode.STORAGE_DELETE_FAILED, "视频临时文件清理失败", e); }
      }
    }
  }

  static void validate(byte[] bytes, String hash) {
    String header = new String(bytes, 0, Math.min(bytes.length, 65536), StandardCharsets.ISO_8859_1);
    if (bytes.length < 32 || bytes[0] != 0x1a || bytes[1] != 0x45 || bytes[2] != (byte) 0xdf || bytes[3] != (byte) 0xa3
        || !header.contains("webm") || !(header.contains("V_VP8") || header.contains("V_VP9")) || !header.contains("A_OPUS")) throw VideoStore.bad("仅支持包含 VP8/VP9 画面与 Opus 音轨的 WebM 视频");
    try {
      if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).equals(hash)) throw VideoStore.bad("视频校验失败，请重新补传原片段");
    } catch (NoSuchAlgorithmException e) { throw new BusinessException(ErrorCode.INTERNAL_ERROR, "视频摘要计算失败", e); }
  }

  public void retry(Long session, String id) {
    var row = store.require(session, id, CurrentUser.require().id());
    if (!List.of("FAILED", "AWAITING_UPLOAD").contains(row.getStatus())) return;
    if (!Files.isRegularFile(path(id))) throw VideoStore.bad("服务器没有该片段，请从原浏览器补传；未保存画面无法恢复");
    store.staged(session, id, CurrentUser.require().id());
  }
  public byte[] video(Long session, String id) {
    var row = store.require(session, id, CurrentUser.require().id());
    if (!"SAVED".equals(row.getStatus())) throw VideoStore.bad("视频尚不可播放");
    byte[] bytes = storage.download(key(row));
    store.require(session, id, CurrentUser.require().id());
    return bytes;
  }
  public Path path(String id) { UUID.fromString(id); return Path.of(properties.getStagingDirectory()).toAbsolutePath().normalize().resolve(id + ".webm"); }
  public static String key(VideoSegmentEntity row) { return "interview-video/" + row.getOwnerId() + "/" + row.getSessionId() + "/" + row.getId() + ".webm"; }
}
