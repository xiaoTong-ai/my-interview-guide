package interview.guide.modules.algorithm.repository;

import interview.guide.modules.algorithm.model.AlgorithmSubmissionEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AlgorithmSubmissionRepository
    extends JpaRepository<AlgorithmSubmissionEntity, String> {
  Optional<AlgorithmSubmissionEntity> findByOwnerIdAndRequestId(String ownerId, String requestId);

  @Query(
      "select s from AlgorithmSubmissionEntity s where s.ownerId=:ownerId and"
          + " s.problemId=:problemId and s.status<>'DELETED' order by s.createdAt desc")
  List<AlgorithmSubmissionEntity> findByOwnerIdAndProblemIdOrderByCreatedAtDesc(
      String ownerId, String problemId, Pageable page);

  @Modifying
  @Query(
      "update AlgorithmSubmissionEntity s set"
          + " s.status='DELETED',s.code=null,s.input=null,s.output=null,s.diagnostic=null,s.token=null"
          + " where s.ownerId=:owner and s.problemId=:problem")
  int erase(String owner, String problem);

  long countByStatusIn(List<String> states);

  long countByOwnerIdAndStatusIn(String ownerId, List<String> states);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from AlgorithmSubmissionEntity s where s.id=:id")
  Optional<AlgorithmSubmissionEntity> locked(String id);

  @Query(
      "select s.id from AlgorithmSubmissionEntity s where s.status='QUEUED' or (s.status in"
          + " ('COMPILING','RUNNING') and s.leaseUntil<:now) order by s.createdAt")
  List<String> pending(Instant now, Pageable page);
}
