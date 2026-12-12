package interview.guide.modules.algorithm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "algorithm_submissions")
public class AlgorithmSubmissionEntity {
  @Id private String id;
  private String ownerId;
  private String requestId;
  private String problemId;
  private int problemVersion;

  @Column(columnDefinition = "TEXT")
  private String code;

  private String mode;
  private String language;

  @Column(columnDefinition = "TEXT")
  private String input;

  private String status;
  private int passed;
  private int total;

  @Column(columnDefinition = "TEXT")
  private String output;

  @Column(columnDefinition = "TEXT")
  private String diagnostic;

  private Instant createdAt;
  private Instant leaseUntil;
  private String token;
}
