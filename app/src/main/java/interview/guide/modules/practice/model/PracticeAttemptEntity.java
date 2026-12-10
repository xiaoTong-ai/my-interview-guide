package interview.guide.modules.practice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "practice_attempts")
public class PracticeAttemptEntity {
  @Id @Column(length = 36)
  private String id;
  @Column(length = 36)
  private String entryId;
  @Column(length = 36, nullable = false)
  private String ownerId;
  @Column(length = 64)
  private String requestId;
  private String mode;
  private String status;
  @Column(columnDefinition = "TEXT")
  private String answer;
  @Column(columnDefinition = "TEXT")
  private String originalTranscript;
  @Column(columnDefinition = "TEXT")
  private String knowledgeBaseIdsJson;
  @Column(columnDefinition = "TEXT")
  private String analysisJson;
  private String provider;
  private String model;
  private String ruleVersion;
  private Instant createdAt;
  private Instant submittedAt;
  private String audioStatus;
  @Column(length = 36)
  private String audioId;
  private String audioHash;
  private long audioBytes;
  private long audioDurationMs;
  private String asrStatus;
  private String taskKind;
  @Column(length = 36)
  private String taskToken;
  private Instant leaseUntil;
  @Column(length = 500)
  private String error;
  @Column(length = 500)
  private String audioError;
  @Column(length = 500)
  private String asrError;
  private String comparisonStatus;
  @Column(columnDefinition = "TEXT")
  private String comparisonJson;
}
