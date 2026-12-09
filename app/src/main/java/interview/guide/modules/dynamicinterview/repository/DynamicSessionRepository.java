package interview.guide.modules.dynamicinterview.repository;

import interview.guide.modules.dynamicinterview.model.DynamicSessionEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DynamicSessionRepository extends JpaRepository<DynamicSessionEntity, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from DynamicSessionEntity s where s.id = :id")
  Optional<DynamicSessionEntity> lockById(String id);
  Optional<DynamicSessionEntity> findByVoiceSessionId(Long voiceSessionId);
  List<DynamicSessionEntity> findTop20ByWakeAtLessThanEqualOrderByWakeAtAsc(Instant now);
}
