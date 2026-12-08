package interview.guide.modules.auth.service;

import interview.guide.common.security.AuthProperties;
import interview.guide.common.security.CurrentUser;
import interview.guide.common.security.AuthenticationRevoked;
import interview.guide.modules.auth.model.UserEntity;
import interview.guide.modules.auth.repository.UserRepository;
import java.security.SecureRandom;
import java.util.Base64;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;

@Service
@RequiredArgsConstructor
public class LoginSessionService {
  public static final String COOKIE = "interview_session";
  private static final String PREFIX = "auth:session:";
  private final RedissonClient redis;
  private final UserRepository users;
  private final AuthProperties properties;
  private final ApplicationEventPublisher events;
  private final SecureRandom random = new SecureRandom();

  public record IssuedSession(String token, String csrfToken) {}

  public IssuedSession create(UserEntity user) {
    String token = randomToken();
    String csrf = randomToken();
    redis.<String>getBucket(PREFIX + token).set(
        user.getId() + ":" + user.getAuthVersion() + ":" + csrf, properties.getSessionTtl());
    return new IssuedSession(token, csrf);
  }

  public CurrentUser.Identity resolve(String token) {
    if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
      return null;
    }
    String stored = redis.<String>getBucket(PREFIX + token).get();
    if (stored == null) {
      return null;
    }
    String[] parts = stored.split(":");
    if (parts.length != 3) {
      return null;
    }
    return users.findById(parts[0]).filter(UserEntity::isEnabled)
        .filter(user -> Integer.toString(user.getAuthVersion()).equals(parts[1]))
        .map(user -> new CurrentUser.Identity(user.getId(), user.getUsername(),
            user.getRole(), user.getAuthVersion(), parts[2])).orElse(null);
  }

  public void revoke(String token) {
    if (token != null && token.matches("[A-Za-z0-9_-]{43}")) {
      redis.getBucket(PREFIX + token).delete();
      events.publishEvent(new AuthenticationRevoked(token, null));
    }
  }

  private String randomToken() {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }
}

