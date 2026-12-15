package interview.guide.modules.practice.repository;

import interview.guide.modules.practice.model.QuestionBookPreferenceEntity;
import interview.guide.modules.interview.model.InterviewSessionEntity;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;

public interface AutomaticReviewRepository extends Repository<QuestionBookPreferenceEntity, String> {
  @Query("select s from InterviewSessionEntity s join QuestionBookPreferenceEntity p on p.ownerId = s.ownerId "
      + "where p.autoCollect = true and coalesce(s.autoReviewPrepared, false) = false "
      + "and s.status in ('COMPLETED', 'EVALUATED') and s.completedAt >= cast(p.enabledAt as LocalDateTime) "
      + "order by s.completedAt")
  List<InterviewSessionEntity> textCandidates(Pageable pageable);

  @Query("select s from VoiceInterviewSessionEntity s join QuestionBookPreferenceEntity p on p.ownerId = s.ownerId "
      + "where p.autoCollect = true and coalesce(s.autoReviewPrepared, false) = false "
      + "and s.status in ('COMPLETED') and s.endTime >= cast(p.enabledAt as LocalDateTime) "
      + "order by s.endTime")
  List<VoiceInterviewSessionEntity> voiceCandidates(Pageable pageable);
}
