package interview.guide.modules.video.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "video_segments")
public class VideoSegmentEntity {
  @Id @Column(length = 36)
  private String id;
  private Long sessionId;
  @Column(length = 36)
  private String ownerId;
  private String questionId;
  @Column(columnDefinition = "TEXT")
  private String questionText;
  private int segmentIndex;
  private boolean cameraEnabled;
  private long durationMs;
  private long byteSize;
  @Column(length = 64)
  private String sha256;
  private String status;
  private String error;
  @Column(length = 36)
  private String taskToken;
  private Instant leaseUntil;
  private Instant createdAt;
}
