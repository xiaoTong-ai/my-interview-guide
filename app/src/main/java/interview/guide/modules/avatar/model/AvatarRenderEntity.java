package interview.guide.modules.avatar.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "avatar_render_sessions")
public class AvatarRenderEntity {
  @Id @Column(length = 36) private String id;
  private Long sessionId;
  @Column(length = 36) private String ownerId;
  @Column(length = 36) private String remoteId;
  @Column(length = 16) private String status;
  private Instant leaseUntil;
  private Long turnId;
  @Column(length = 36) private String commandId;
}
