package interview.guide.modules.auth.service;

import interview.guide.common.security.AuthProperties;
import interview.guide.modules.auth.model.UserEntity;
import interview.guide.modules.auth.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LoginSessionServiceTest {
  private final RedissonClient redis = mock(RedissonClient.class);
  private final UserRepository users = mock(UserRepository.class);
  private final AuthProperties properties = new AuthProperties();
  @SuppressWarnings("unchecked")
  private final RBucket<String> bucket = mock(RBucket.class);
  private final LoginSessionService service = new LoginSessionService(
      redis, users, properties, mock(ApplicationEventPublisher.class));

  @Test
  @DisplayName("会话使用随机不透明令牌且按配置过期")
  void issueSession() {
    when(redis.<String>getBucket(anyString())).thenReturn(bucket);
    UserEntity user = user();
    var session = service.create(user);
    assertThat(session.token()).matches("[A-Za-z0-9_-]{43}");
    assertThat(session.csrfToken()).isNotEqualTo(session.token());
    verify(bucket).set("u1:2:" + session.csrfToken(), properties.getSessionTtl());
  }

  @Test
  @DisplayName("密码变更或账号停用后旧会话失效")
  void revokedVersion() {
    when(redis.<String>getBucket(anyString())).thenReturn(bucket);
    when(bucket.get()).thenReturn("u1:1:csrf");
    when(users.findById("u1")).thenReturn(Optional.of(user()));
    assertThat(service.resolve("a".repeat(43))).isNull();
    when(bucket.get()).thenReturn("u1:2:csrf");
    UserEntity user = user();
    when(users.findById("u1")).thenReturn(Optional.of(user));
    assertThat(service.resolve("a".repeat(43)).id()).isEqualTo("u1");
    user.setEnabled(false);
    assertThat(service.resolve("a".repeat(43))).isNull();
    assertThat(service.resolve("../../invalid")).isNull();
  }

  private UserEntity user() {
    UserEntity user = new UserEntity();
    user.setId("u1");
    user.setUsername("alice");
    user.setAuthVersion(2);
    return user;
  }
}

