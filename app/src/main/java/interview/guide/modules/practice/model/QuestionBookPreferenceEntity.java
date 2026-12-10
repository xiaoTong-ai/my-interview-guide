package interview.guide.modules.practice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "question_book_preferences")
public class QuestionBookPreferenceEntity {
  @Id @Column(length = 36)
  private String ownerId;
  private boolean autoCollect;
  private int scoreThreshold = 60;
  private Instant enabledAt;
}
