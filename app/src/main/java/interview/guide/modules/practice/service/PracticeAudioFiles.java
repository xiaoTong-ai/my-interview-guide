package interview.guide.modules.practice.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PracticeAudioFiles {
  private final PracticeProperties properties;
  public record AudioInfo(String hash, long durationMs) {}

  public AudioInfo validate(byte[] bytes) {
    int maxSeconds = Math.clamp(properties.getMaxAudioSeconds(), 30, 600);
    if (bytes.length < 3244 || bytes.length > maxSeconds * 32000L + 44) throw bad("录音需至少0.1秒且不能超过" + maxSeconds + "秒");
    var header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    if (!text(bytes, 0, 4).equals("RIFF") || !text(bytes, 8, 4).equals("WAVE") || !text(bytes, 12, 4).equals("fmt ")
        || header.getInt(16) != 16 || header.getShort(20) != 1 || header.getShort(22) != 1 || header.getInt(24) != 16000
        || header.getInt(28) != 32000 || header.getShort(32) != 2 || header.getShort(34) != 16
        || !text(bytes, 36, 4).equals("data") || header.getInt(40) != bytes.length - 44
        || header.getInt(4) != bytes.length - 8 || (bytes.length - 44) % 2 != 0) {
      throw bad("仅接受本页面录制的16kHz单声道PCM WAV录音");
    }
    try { return new AudioInfo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), (bytes.length - 44) / 32L); }
    catch (NoSuchAlgorithmException e) { throw new BusinessException(ErrorCode.INTERNAL_ERROR, "录音摘要计算失败", e); }
  }

  public Path path(String id) {
    UUID.fromString(id);
    Path root = Path.of(properties.getStagingDirectory()).toAbsolutePath().normalize();
    Path result = root.resolve(id + ".wav").normalize();
    if (!result.startsWith(root)) throw bad("无效录音路径");
    return result;
  }

  public void write(String id, byte[] bytes) {
    try { Files.createDirectories(path(id).getParent()); Files.write(path(id), bytes, StandardOpenOption.CREATE_NEW); }
    catch (IOException e) { throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "录音暂存失败，请重试", e); }
  }

  public void delete(String id) {
    if (id == null) return;
    try { Files.deleteIfExists(path(id)); }
    catch (IOException e) { throw new BusinessException(ErrorCode.STORAGE_DELETE_FAILED, "录音暂存清理失败", e); }
  }

  public List<String> oldIds() {
    Path root = Path.of(properties.getStagingDirectory()).toAbsolutePath().normalize();
    if (!Files.isDirectory(root)) return List.of();
    try (var paths = Files.list(root)) {
      return paths.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().matches("[0-9a-f-]{36}\\.wav"))
          .filter(p -> {
            try { return Files.getLastModifiedTime(p).toInstant().isBefore(Instant.now().minusSeconds(3600)); }
            catch (IOException e) { throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取练习暂存时间失败", e); }
          }).limit(100).map(p -> p.getFileName().toString().substring(0, 36)).toList();
    } catch (IOException e) { throw new BusinessException(ErrorCode.INTERNAL_ERROR, "读取练习暂存目录失败", e); }
  }

  private static String text(byte[] bytes, int start, int length) { return new String(bytes, start, length, StandardCharsets.US_ASCII); }
  private static BusinessException bad(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
}
