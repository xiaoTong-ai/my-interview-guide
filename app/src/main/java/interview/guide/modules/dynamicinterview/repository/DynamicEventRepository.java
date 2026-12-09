package interview.guide.modules.dynamicinterview.repository;

import interview.guide.modules.dynamicinterview.model.DynamicEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DynamicEventRepository extends JpaRepository<DynamicEventEntity, Long> {
  boolean existsBySessionIdAndCommandId(String sessionId, String commandId);
  List<DynamicEventEntity> findBySessionIdOrderByIdAsc(String sessionId);
}
