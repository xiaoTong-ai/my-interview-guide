package interview.guide.modules.algorithm.repository;

import interview.guide.modules.algorithm.model.AlgorithmProgressEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AlgorithmProgressRepository
    extends JpaRepository<AlgorithmProgressEntity, String> {
  List<AlgorithmProgressEntity> findByOwnerIdAndProblemIdIn(String ownerId, List<String> ids);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select g from AlgorithmProgressEntity g where g.id=:id")
  Optional<AlgorithmProgressEntity> locked(String id);
}
