package interview.guide.modules.video.repository;

import interview.guide.modules.video.model.VideoSegmentEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface VideoSegmentRepository extends JpaRepository<VideoSegmentEntity, String> {
  @Modifying
  @Query("update VideoSegmentEntity v set v.status = 'DELETE_PENDING', v.error = null where v.sessionId = :session and v.status <> 'DELETED'")
  void cancelSession(Long session);
  List<VideoSegmentEntity> findBySessionIdOrderByCreatedAtAsc(Long sessionId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from VideoSegmentEntity v where v.id = :id")
  Optional<VideoSegmentEntity> lockById(String id);
  @Query("select v.id from VideoSegmentEntity v where v.status in ('PENDING','DELETE_PENDING') "
      + "and (v.leaseUntil is null or v.leaseUntil < :now) order by v.createdAt")
  List<String> due(Instant now, Pageable pageable);
  @Query("select distinct v.sessionId from VideoSegmentEntity v where v.createdAt < :before and v.status <> 'DELETED'")
  List<Long> expired(Instant before, Pageable pageable);
}
