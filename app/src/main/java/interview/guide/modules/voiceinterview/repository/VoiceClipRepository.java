package interview.guide.modules.voiceinterview.repository;

import interview.guide.modules.voiceinterview.model.VoiceClipEntity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface VoiceClipRepository extends JpaRepository<VoiceClipEntity, String> {
  List<VoiceClipEntity> findBySessionIdOrderByCreatedAtAsc(Long sessionId);
  List<VoiceClipEntity> findTop50ByStatusInOrderByUpdatedAtAsc(Collection<String> statuses);
  @Query("select coalesce(sum(c.byteSize), 0) from VoiceClipEntity c where c.sessionId = :sessionId")
  long sessionBytes(Long sessionId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from VoiceClipEntity c where c.id = :id")
  Optional<VoiceClipEntity> lockById(String id);
  @Modifying
  @Query("delete from VoiceClipEntity c where c.status = 'DELETED' and not exists "
      + "(select s.id from VoiceInterviewSessionEntity s where s.id = c.sessionId)")
  void purgeDeletedSessionClips();
}
