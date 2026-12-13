package interview.guide.modules.resume.repository;

import interview.guide.modules.resume.model.ResumeRevisionEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ResumeRevisionRepository extends JpaRepository<ResumeRevisionEntity, Long> {
  Optional<ResumeRevisionEntity> findFirstByResumeIdOrderByRevisionDesc(Long resumeId);
  Optional<ResumeRevisionEntity> findByResumeIdAndRevision(Long resumeId, int revision);
  List<ResumeRevisionEntity> findByResumeIdOrderByRevisionDesc(Long resumeId);
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select r from ResumeRevisionEntity r where r.id = :id")
  Optional<ResumeRevisionEntity> lockById(@Param("id") Long id);
  void deleteByResumeId(Long resumeId);
}
