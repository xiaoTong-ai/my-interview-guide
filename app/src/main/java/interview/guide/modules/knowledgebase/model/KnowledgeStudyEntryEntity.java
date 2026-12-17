package interview.guide.modules.knowledgebase.model;

import interview.guide.common.security.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "knowledge_study_entries")
@Getter
@Setter
public class KnowledgeStudyEntryEntity extends OwnedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  @Column(nullable = false)
  private Long spaceId;
  @Column(nullable = false, length = 20)
  private String kind;
  @Column(nullable = false, length = 300)
  private String title;
  @Column(nullable = false, columnDefinition = "text")
  private String content;
  private Long questionId;
  private boolean mastered;
  private LocalDateTime createdAt = LocalDateTime.now();
}

