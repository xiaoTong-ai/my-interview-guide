package interview.guide.modules.avatar.repository;

import interview.guide.modules.avatar.model.AvatarRenderEntity;
import java.time.Instant;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AvatarRenderRepository extends JpaRepository<AvatarRenderEntity, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from AvatarRenderEntity r where r.id = :id")
  Optional<AvatarRenderEntity> lockById(String id);
  long countByStatusNot(String status);
  long countByOwnerIdAndStatusNot(String owner, String status);
  @Query("select r from AvatarRenderEntity r where r.status <> 'CLOSED' and (r.status = 'CLOSING' "
      + "or r.leaseUntil < :now or not exists (select s.id from VoiceInterviewSessionEntity s "
      + "where s.id = r.sessionId and s.endTime is null)) order by r.leaseUntil")
  List<AvatarRenderEntity> cleanupCandidates(Instant now, Pageable page);
}
