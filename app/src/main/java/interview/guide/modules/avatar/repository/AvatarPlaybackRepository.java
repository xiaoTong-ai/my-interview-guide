package interview.guide.modules.avatar.repository;

import interview.guide.modules.avatar.model.AvatarPlaybackEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AvatarPlaybackRepository extends JpaRepository<AvatarPlaybackEntity, String> {
  long countBySessionId(Long sessionId);
  List<AvatarPlaybackEntity> findBySessionIdOrderByReceivedAtAsc(Long sessionId);
  // 父会话在同一事务中删除时，数据库也会级联清理事件。
  // 批量删除不创建逐条 EntityDeleteAction，允许级联已清理后的零行结果。
  @Modifying
  @Query("delete from AvatarPlaybackEntity e where e.sessionId = :sessionId")
  void deleteBySessionId(Long sessionId);
}
