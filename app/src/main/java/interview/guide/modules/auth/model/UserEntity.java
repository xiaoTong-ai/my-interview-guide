package interview.guide.modules.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "app_users")
public class UserEntity {
  @Id
  @Column(length = 36)
  private String id;
  @Column(nullable = false, unique = true, length = 40)
  private String username;
  @Column(name = "password_hash", nullable = false, length = 256)
  private String passwordHash;
  @Column(name = "display_name", nullable = false, length = 60)
  private String displayName;
  @Column(nullable = false, length = 16)
  private String role = "USER";
  @Column(nullable = false)
  private boolean enabled = true;
  @Column(name = "auth_version", nullable = false)
  private int authVersion;
  @Version
  @Column(name = "row_version", nullable = false)
  private long rowVersion;
  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();
}

