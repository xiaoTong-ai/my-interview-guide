package interview.guide.modules.dynamicinterview.repository;

import interview.guide.modules.dynamicinterview.model.DynamicQuestionEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DynamicQuestionRepository extends JpaRepository<DynamicQuestionEntity, String> {
  List<DynamicQuestionEntity> findBySessionIdOrderBySequenceNumAsc(String sessionId);
}
