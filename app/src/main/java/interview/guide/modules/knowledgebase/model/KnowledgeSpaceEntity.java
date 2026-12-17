package interview.guide.modules.knowledgebase.model;

import interview.guide.common.security.OwnedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "knowledge_spaces")
@Getter
@Setter
public class KnowledgeSpaceEntity extends OwnedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  @Column(nullable = false, length = 100)
  private String name;
  @Column(length = 500)
  private String description;
  @ElementCollection
  @CollectionTable(name = "knowledge_space_documents", joinColumns = @JoinColumn(name = "space_id"))
  @Column(name = "document_id", nullable = false)
  private Set<Long> documentIds = new LinkedHashSet<>();
  private LocalDateTime updatedAt = LocalDateTime.now();
  @Version
  private Long version;
}

