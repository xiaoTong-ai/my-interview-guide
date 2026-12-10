package interview.guide.modules.practice.repository;

import interview.guide.modules.practice.model.PracticeAttemptEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;

public interface PracticeAttemptRepository extends JpaRepository<PracticeAttemptEntity, String> {
  List<PracticeAttemptEntity> findByEntryIdOrderByCreatedAtAsc(String entryId);
  Optional<PracticeAttemptEntity> findByOwnerIdAndRequestId(String ownerId, String requestId);
  long countByOwnerIdAndStatus(String owner, String status);
  List<PracticeAttemptEntity> findByAudioIdIn(List<String> ids);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select a from PracticeAttemptEntity a where a.id = :id")
  Optional<PracticeAttemptEntity> lockById(String id);
  @Query("select a.id from PracticeAttemptEntity a join QuestionBookEntity e on e.id = a.entryId "
      + "where (a.leaseUntil is null or a.leaseUntil < :now) and "
      + "(((e.deleted = true or a.status = 'DELETED') and a.audioId is not null and a.audioStatus <> 'DELETED') or "
      + "(e.deleted = false and (a.status = 'PENDING' or a.audioStatus = 'PENDING' or (a.audioStatus = 'SAVED' and a.asrStatus = 'PENDING')))) "
      + "order by a.createdAt")
  List<String> due(Instant now, Pageable pageable);
  @Modifying
  @Query("update PracticeAttemptEntity a set a.status = 'DELETED', a.asrStatus = 'CANCELLED' where a.entryId = :id")
  void cancelEntry(String id);
}
