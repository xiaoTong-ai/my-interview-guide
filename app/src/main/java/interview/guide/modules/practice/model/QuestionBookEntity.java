package interview.guide.modules.practice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "question_book_entries")
public class QuestionBookEntity {
  @Id @Column(length = 36)
  private String id;
  @Column(length = 36, nullable = false)
  private String ownerId;
  @Column(length = 64)
  private String sourceKey;
  private String sourceKind;
  private String textSessionId;
  private Long voiceSessionId;
  private String questionKey;
  @Column(columnDefinition = "TEXT")
  private String questionJson;
  @Column(columnDefinition = "TEXT")
  private String contextJson;
  @Column(columnDefinition = "TEXT")
  private String baselineJson;
  @Column(length = 36)
  private String materialsId;
  @Column(columnDefinition = "TEXT")
  private String materialsJson;
  @Column(columnDefinition = "TEXT")
  private String questionText;
  private String questionType;
  @Column(columnDefinition = "TEXT")
  private String reasonsJson;
  @Column(columnDefinition = "TEXT")
  private String topicsJson;
  private boolean favorite;
  private boolean automatic;
  private boolean classificationEdited;
  private boolean deleted;
  private String mastery;
  private int practiceCount;
  @Column(length = 36)
  private String latestAttemptId;
  private Integer latestScore;
  private Instant createdAt;
  private Instant updatedAt;
  private Instant lastPracticedAt;
}
