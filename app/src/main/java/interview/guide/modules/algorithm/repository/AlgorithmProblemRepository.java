package interview.guide.modules.algorithm.repository;

import interview.guide.modules.algorithm.model.AlgorithmProblemEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AlgorithmProblemRepository extends JpaRepository<AlgorithmProblemEntity, String> {
  @Query(
      """
      select p from AlgorithmProblemEntity p where (p.published=true or p.ownerId=:owner)
      and (:scope='ALL' or (:scope='MINE' and p.ownerId=:owner) or (:scope='PUBLIC' and p.published=true) or (:scope='HOT100' and p.id like 'lc-%'))
      and (:difficulty='' or p.difficulty=:difficulty)
      and (:category='' or locate(concat(',',:category),p.tags)>0)
      and (locate(lower(:q),lower(p.title))>0 or locate(lower(:q),lower(p.tags))>0)
      and (:state='ALL' or (:state='SOLVED' and exists(select s.id from AlgorithmSubmissionEntity s where s.problemId=p.id and s.ownerId=:owner and s.mode='SUBMIT' and s.status='ACCEPTED'))
      or (:state='TODO' and not exists(select s.id from AlgorithmSubmissionEntity s where s.problemId=p.id and s.ownerId=:owner and s.mode='SUBMIT' and s.status='ACCEPTED'))
      or (:state='FAVORITE' and exists(select g.id from AlgorithmProgressEntity g where g.problemId=p.id and g.ownerId=:owner and g.favorite=true))
      or (:state='WEAK' and exists(select g.id from AlgorithmProgressEntity g where g.problemId=p.id and g.ownerId=:owner and g.weak=true)))
      order by p.createdAt desc, p.id
      """)
  Page<AlgorithmProblemEntity> search(
      String owner, String q, String difficulty, String state, String scope, String category,
      Pageable page);
}
