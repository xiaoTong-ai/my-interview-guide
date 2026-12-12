package interview.guide.modules.algorithm.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "algorithm_problems")
public class AlgorithmProblemEntity {
  @Id private String id;
  private String ownerId;
  private boolean published;
  private int version;
  private String title;
  private String difficulty;

  @Column(columnDefinition = "TEXT")
  private String tags;

  @Column(columnDefinition = "TEXT")
  private String description;

  @Column(columnDefinition = "TEXT")
  private String starter;

  @Column(columnDefinition = "TEXT")
  private String samplesJson;

  @Column(columnDefinition = "TEXT")
  private String testsJson;

  @Column(columnDefinition = "TEXT")
  private String referenceCode;

  @Column(columnDefinition = "TEXT")
  private String explanation;

  @Column(columnDefinition = "TEXT")
  private String source;

  private String license;
  private Instant createdAt;
}
