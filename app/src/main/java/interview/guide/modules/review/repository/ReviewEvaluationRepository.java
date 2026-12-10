package interview.guide.modules.review.repository;

import interview.guide.modules.review.model.ReviewEvaluationEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;

public interface ReviewEvaluationRepository extends JpaRepository<ReviewEvaluationEntity, String> {
  List<ReviewEvaluationEntity> findByTextSessionIdOrderByCreatedAtDesc(String id);
  List<ReviewEvaluationEntity> findByVoiceSessionIdOrderByCreatedAtDesc(Long id);
  Optional<ReviewEvaluationEntity> findByOwnerIdAndRequestId(String owner, String requestId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select e from ReviewEvaluationEntity e where e.id = :id")
  Optional<ReviewEvaluationEntity> lockById(String id);
  @Query("select e.id from ReviewEvaluationEntity e where e.status = 'PENDING' or "
      + "(e.status = 'PROCESSING' and e.leaseUntil < :now) order by e.createdAt")
  List<String> findDue(Instant now, Pageable pageable);
  @Query("select e.id from ReviewEvaluationEntity e join QuestionBookPreferenceEntity p on p.ownerId = e.ownerId "
      + "where p.autoCollect = true and e.createdAt >= p.enabledAt and e.collectionHandled = false "
      + "and e.status in ('COMPLETED', 'PARTIAL') order by e.createdAt")
  List<String> collectionCandidates(Pageable pageable);
}
