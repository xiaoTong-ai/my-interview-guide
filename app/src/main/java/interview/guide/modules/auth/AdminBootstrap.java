package interview.guide.modules.auth;

import interview.guide.common.security.AuthProperties;
import interview.guide.modules.auth.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {
  private final AuthProperties properties;
  private final UserService users;
  @Override
  public void run(ApplicationArguments args) {
    if (properties.getAdminUsername() != null && !properties.getAdminUsername().isBlank()) {
      users.provisionAdmin(properties.getAdminUsername(), properties.getAdminPassword());
    }
  }
}

