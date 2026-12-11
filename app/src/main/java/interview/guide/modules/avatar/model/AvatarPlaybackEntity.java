package interview.guide.modules.avatar.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "avatar_playback_events")
public class AvatarPlaybackEntity {
  @Id @Column(length = 36) private String id;
  @Column(nullable = false) private Long sessionId;
  @Column(nullable = false, length = 36) private String attemptId;
  @Column(nullable = false) private Long turnId;
  @Column(nullable = false, length = 16) private String status;
  private int fragmentIndex;
  private long playedMs;
  private Instant receivedAt;
}
