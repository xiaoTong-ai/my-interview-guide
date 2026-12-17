package interview.guide.modules.knowledgebase.repository;

import interview.guide.modules.knowledgebase.model.KnowledgeStudyEntryEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeStudyEntryRepository extends JpaRepository<KnowledgeStudyEntryEntity, Long> {
  List<KnowledgeStudyEntryEntity> findBySpaceIdAndOwnerIdOrderByCreatedAtDesc(Long spaceId, String ownerId);
  Optional<KnowledgeStudyEntryEntity> findByIdAndSpaceIdAndOwnerId(Long id, Long spaceId, String ownerId);
}

