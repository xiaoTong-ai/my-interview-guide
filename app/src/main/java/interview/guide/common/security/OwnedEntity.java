package interview.guide.common.security;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import lombok.Getter;

@Getter
@MappedSuperclass
public abstract class OwnedEntity {
  // NULL 的历史记录保持隔离，必须由离线迁移明确指定归属。
  @Column(name = "owner_id", length = 36, updatable = false)
  private String ownerId;

  @PrePersist
  protected void assignOwner() {
    if (ownerId == null) {
      ownerId = CurrentUser.optionalId();
    }
  }
}

