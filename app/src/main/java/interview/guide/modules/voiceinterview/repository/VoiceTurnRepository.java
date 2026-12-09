package interview.guide.modules.voiceinterview.repository;

import interview.guide.modules.voiceinterview.model.VoiceTurnEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoiceTurnRepository extends JpaRepository<VoiceTurnEntity, Long> {
  List<VoiceTurnEntity> findBySessionIdOrderBySequenceNumAsc(Long sessionId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from VoiceTurnEntity t where t.sessionId = :sessionId order by t.sequenceNum")
  List<VoiceTurnEntity> lockSessionTurns(Long sessionId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from VoiceTurnEntity t where t.id = :id")
  Optional<VoiceTurnEntity> lockById(Long id);
  Optional<VoiceTurnEntity> findFirstBySessionIdOrderBySequenceNumDesc(Long sessionId);
  Optional<VoiceTurnEntity> findFirstBySessionIdAndSpeakerAndSubmittedTextIsNotNullOrderBySequenceNumDesc(
      Long sessionId, String speaker);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from VoiceTurnEntity t where t.status = 'RECORDING' and "
      + "not exists (select s.id from VoiceInterviewSessionEntity s where s.id = t.sessionId and s.endTime is null)")
  List<VoiceTurnEntity> findInterrupted();
  @Modifying
  @Query("delete from VoiceTurnEntity t where not exists (select s.id from VoiceInterviewSessionEntity s "
      + "where s.id = t.sessionId) and not exists (select c.id from VoiceClipEntity c where c.turnId = t.id)")
  void purgeDeletedSessionTurns();
}
