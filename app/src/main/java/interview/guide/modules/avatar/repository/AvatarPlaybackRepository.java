package interview.guide.modules.avatar.repository;

import interview.guide.modules.avatar.model.AvatarPlaybackEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AvatarPlaybackRepository extends JpaRepository<AvatarPlaybackEntity, String> {
  long countBySessionId(Long sessionId);
  List<AvatarPlaybackEntity> findBySessionIdOrderByReceivedAtAsc(Long sessionId);
  void deleteBySessionId(Long sessionId);
}
