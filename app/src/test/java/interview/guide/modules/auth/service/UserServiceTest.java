package interview.guide.modules.auth.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.auth.model.AuthDTO.CredentialsRequest;
import interview.guide.modules.auth.model.AuthDTO.PasswordRequest;
import interview.guide.modules.auth.model.UserEntity;
import interview.guide.modules.auth.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTest {
  private final UserRepository repository = mock(UserRepository.class);
  private final PasswordHasher passwords = mock(PasswordHasher.class);
  private final UserService service = new UserService(repository, passwords,
      mock(ApplicationEventPublisher.class));

  @AfterEach
  void clear() { RequestContextHolder.resetRequestAttributes(); }

  @Test
  @DisplayName("注册仅创建普通账号并规范化账号名")
  void registerUser() {
    when(passwords.hash("password-123")).thenReturn("hashed");
    when(repository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    var user = service.register(new CredentialsRequest("Candidate_A", "password-123"));
    assertThat(user.username()).isEqualTo("candidate_a");
    assertThat(user.role()).isEqualTo("USER");
    assertThat(user.id()).isNotBlank();
  }

  @Test
  @DisplayName("不能将已注册普通账号自动升级为管理员")
  void refuseAdminPromotion() {
    UserEntity user = new UserEntity();
    when(repository.findByUsername("candidate")).thenReturn(Optional.of(user));
    assertThatThrownBy(() -> service.provisionAdmin("candidate", "strong-password"))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("修改密码推进认证版本以撤销旧设备会话")
  void revokeOldSessions() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity("u1", "alice", "USER", 3, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    UserEntity user = new UserEntity();
    user.setPasswordHash("old-hash");
    user.setAuthVersion(3);
    when(repository.findById("u1")).thenReturn(Optional.of(user));
    when(passwords.matches("old-password", "old-hash")).thenReturn(true);
    when(passwords.hash("new-password")).thenReturn("new-hash");
    service.changePassword(new PasswordRequest("old-password", "new-password"));
    assertThat(user.getAuthVersion()).isEqualTo(4);
    assertThat(user.getPasswordHash()).isEqualTo("new-hash");
    verify(repository).save(user);
  }

  @Test
  @DisplayName("不存在与密码错误的账号返回一致错误")
  void uniformCredentialsError() {
    when(repository.findByUsername("missing")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.authenticate(new CredentialsRequest("missing", "password-123")))
        .isInstanceOf(BusinessException.class).hasMessage("账号或密码不正确");
    verify(passwords).hash("password-123");
  }
}

