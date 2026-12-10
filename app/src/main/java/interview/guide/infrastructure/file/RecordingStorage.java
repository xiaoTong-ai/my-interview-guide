package interview.guide.infrastructure.file;

import interview.guide.common.config.StorageConfigProperties;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.nio.file.Path;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.core.exception.SdkException;

/** 媒体不返回对象存储地址；下载必须通过业务层归属校验。 */
@Service
@RequiredArgsConstructor
public class RecordingStorage {
  private final S3Client s3;
  private final StorageConfigProperties config;

  public void upload(String key, Path file) {
    upload(key, file, "audio/wav");
  }

  public void upload(String key, Path file, String contentType) {
    try {
      s3.putObject(PutObjectRequest.builder().bucket(config.getBucket()).key(key)
          .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30)))
          .contentType(contentType).build(), RequestBody.fromFile(file));
    } catch (SdkException e) {
      throw new BusinessException(ErrorCode.STORAGE_UPLOAD_FAILED, "媒体归档失败", e);
    }
  }

  public byte[] download(String key) {
    try {
      return s3.getObjectAsBytes(GetObjectRequest.builder().bucket(config.getBucket()).key(key)
          .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30)))
          .build()).asByteArray();
    } catch (SdkException e) {
      throw new BusinessException(ErrorCode.STORAGE_DOWNLOAD_FAILED, "录音读取失败，请稍后重试", e);
    }
  }

  public void delete(String key) {
    try {
      s3.deleteObject(DeleteObjectRequest.builder().bucket(config.getBucket()).key(key)
          .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(30))).build());
    } catch (SdkException e) {
      throw new BusinessException(ErrorCode.STORAGE_DELETE_FAILED, "录音清理失败", e);
    }
  }
}
