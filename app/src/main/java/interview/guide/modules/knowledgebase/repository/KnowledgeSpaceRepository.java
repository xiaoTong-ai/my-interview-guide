package interview.guide.modules.knowledgebase.repository;

import interview.guide.modules.knowledgebase.model.KnowledgeSpaceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KnowledgeSpaceRepository extends JpaRepository<KnowledgeSpaceEntity, Long> {
  List<KnowledgeSpaceEntity> findByOwnerIdOrderByUpdatedAtDesc(String ownerId);
  Optional<KnowledgeSpaceEntity> findByIdAndOwnerId(Long id, String ownerId);
}

