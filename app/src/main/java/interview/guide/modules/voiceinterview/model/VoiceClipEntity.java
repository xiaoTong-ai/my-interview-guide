package interview.guide.modules.voiceinterview.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@Entity
@Table(name = "voice_clips")
public class VoiceClipEntity {
  @Id
  @Column(length = 36)
  private String id;
  private Long sessionId;
  private Long turnId;
  private int segmentIndex;
  private String objectKey;
  private String status;
  private int attempts;
  private long byteSize;
  private long durationMs;
  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;
  @Column(length = 500)
  private String error;
}
