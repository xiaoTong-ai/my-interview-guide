package interview.guide.modules.practice.repository;

import interview.guide.modules.practice.model.QuestionBookEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface QuestionBookRepository extends JpaRepository<QuestionBookEntity, String>, JpaSpecificationExecutor<QuestionBookEntity> {
  Optional<QuestionBookEntity> findByOwnerIdAndSourceKey(String owner, String source);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e from QuestionBookEntity e where e.id = :id")
  Optional<QuestionBookEntity> lockById(String id);
}
