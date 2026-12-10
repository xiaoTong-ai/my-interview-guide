package interview.guide.modules.review.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "review_evaluations")
public class ReviewEvaluationEntity {
  @Id @Column(length = 36)
  private String id;
  @Column(length = 36, nullable = false)
  private String ownerId;
  private String textSessionId;
  private Long voiceSessionId;
  private String questionKey;
  private int version;
  private String requestId;
  private String status;
  @Column(columnDefinition = "TEXT")
  private String questionJson;
  @Column(columnDefinition = "TEXT")
  private String evaluatedAnswer;
  private boolean corrected;
  @Column(columnDefinition = "TEXT")
  private String knowledgeBaseIdsJson;
  @Column(columnDefinition = "TEXT")
  private String resultJson;
  private String provider;
  private String model;
  private String ruleVersion;
  private Instant createdAt;
  private Instant leaseUntil;
  @Column(length = 36)
  private String taskToken;
  @Column(length = 500)
  private String error;
  @Column(nullable = false)
  private boolean collectionHandled;
}
