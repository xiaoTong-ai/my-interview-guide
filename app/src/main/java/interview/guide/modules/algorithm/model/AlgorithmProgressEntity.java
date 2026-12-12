package interview.guide.modules.algorithm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "algorithm_progress")
public class AlgorithmProgressEntity {
  @Id private String id;
  private String ownerId;
  private String problemId;

  @Column(columnDefinition = "TEXT")
  private String draft;

  private long revision;
  private boolean favorite;
  private boolean weak;
  private String mastery;
  private Instant updatedAt;
}
