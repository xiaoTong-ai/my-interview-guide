package interview.guide.modules.auth.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.common.security.AuthenticationRevoked;
import interview.guide.modules.auth.model.AuthDTO.CredentialsRequest;
import interview.guide.modules.auth.model.AuthDTO.PasswordRequest;
import interview.guide.modules.auth.model.AuthDTO.ProfileRequest;
import interview.guide.modules.auth.model.AuthDTO.UserResponse;
import interview.guide.modules.auth.model.UserEntity;
import interview.guide.modules.auth.repository.UserRepository;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {
  private final UserRepository repository;
  private final PasswordHasher passwords;
  private final ApplicationEventPublisher events;

  @Transactional
  public void provisionAdmin(String username, String password) {
    if (!username.matches("[A-Za-z0-9_]{3,40}")) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员账号格式不正确");
    }
    String normalized = username.toLowerCase(Locale.ROOT);
    var existing = repository.findByUsername(normalized);
    if (existing.isPresent()) {
      if (!"ADMIN".equals(existing.get().getRole())) {
        throw new BusinessException(ErrorCode.FORBIDDEN, "管理员初始化账号已被占用");
      }
      return;
    }
    if (password == null || password.length() < 10 || password.length() > 128) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "管理员初始化密码需为10至128位");
    }
    UserEntity admin = new UserEntity();
    admin.setId(UUID.randomUUID().toString());
    admin.setUsername(normalized);
    admin.setDisplayName(username);
    admin.setPasswordHash(passwords.hash(password));
    admin.setRole("ADMIN");
    repository.saveAndFlush(admin);
  }

  @Transactional
  public UserResponse register(CredentialsRequest request) {
    UserEntity user = new UserEntity();
    user.setId(UUID.randomUUID().toString());
    user.setUsername(request.username().toLowerCase(Locale.ROOT));
    user.setDisplayName(request.username());
    user.setPasswordHash(passwords.hash(request.password()));
    try {
      return UserResponse.from(repository.saveAndFlush(user));
    } catch (DataIntegrityViolationException e) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "该账号不可用，请更换账号", e);
    }
  }

  public UserEntity authenticate(CredentialsRequest request) {
    UserEntity user = repository.findByUsername(request.username().toLowerCase(Locale.ROOT))
        .orElse(null);
    // 即使账号不存在也执行同等代价的密码计算。
    if (user == null) {
      passwords.hash(request.password());
      throw invalidCredentials();
    }
    if (!passwords.matches(request.password(), user.getPasswordHash()) || !user.isEnabled()) {
      throw invalidCredentials();
    }
    return user;
  }

  @Transactional(readOnly = true)
  public UserResponse profile() {
    return UserResponse.from(currentEntity());
  }

  @Transactional
  public UserResponse updateProfile(ProfileRequest request) {
    UserEntity user = currentEntity();
    user.setDisplayName(request.displayName().trim());
    return UserResponse.from(repository.save(user));
  }

  @Transactional
  public void changePassword(PasswordRequest request) {
    UserEntity user = currentEntity();
    if (!passwords.matches(request.currentPassword(), user.getPasswordHash())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "当前密码不正确");
    }
    user.setPasswordHash(passwords.hash(request.newPassword()));
    user.setAuthVersion(user.getAuthVersion() + 1);
    repository.save(user);
    events.publishEvent(new AuthenticationRevoked(null, user.getId()));
  }

  private UserEntity currentEntity() {
    return repository.findById(CurrentUser.require().id())
        .filter(UserEntity::isEnabled)
        .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED, "登录已失效"));
  }

  private BusinessException invalidCredentials() {
    return new BusinessException(ErrorCode.UNAUTHORIZED, "账号或密码不正确");
  }
}

