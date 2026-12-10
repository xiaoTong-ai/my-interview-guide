package interview.guide.modules.practice.repository;

import interview.guide.modules.practice.model.QuestionBookPreferenceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionBookPreferenceRepository extends JpaRepository<QuestionBookPreferenceEntity, String> {}
