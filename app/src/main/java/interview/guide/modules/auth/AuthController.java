package interview.guide.modules.auth;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.common.security.AuthProperties;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.auth.model.AuthDTO.CredentialsRequest;
import interview.guide.modules.auth.model.AuthDTO.PasswordRequest;
import interview.guide.modules.auth.model.AuthDTO.ProfileRequest;
import interview.guide.modules.auth.model.AuthDTO.SessionResponse;
import interview.guide.modules.auth.model.AuthDTO.UserResponse;
import interview.guide.modules.auth.model.UserEntity;
import interview.guide.modules.auth.service.LoginSessionService;
import interview.guide.modules.auth.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
  private final UserService users;
  private final LoginSessionService sessions;
  private final AuthProperties properties;

  @PostMapping("/register")
  @RateLimit(dimension = RateLimit.Dimension.IP, count = 3, interval = 60)
  public Result<UserResponse> register(@Valid @RequestBody CredentialsRequest request) {
    return Result.success(users.register(request));
  }

  @PostMapping("/login")
  @RateLimit(dimension = RateLimit.Dimension.IP, count = 5, interval = 60)
  public Result<SessionResponse> login(@Valid @RequestBody CredentialsRequest request,
      @CookieValue(name = LoginSessionService.COOKIE, required = false) String previous,
      HttpServletResponse response) {
    UserEntity user = users.authenticate(request);
    sessions.revoke(previous);
    var issued = sessions.create(user);
    setCookie(response, issued.token(), properties.getSessionTtl());
    return Result.success(new SessionResponse(UserResponse.from(user), issued.csrfToken()));
  }

  @GetMapping("/me")
  public Result<SessionResponse> me() {
    return Result.success(new SessionResponse(users.profile(), CurrentUser.require().csrfToken()));
  }

  @PutMapping("/profile")
  public Result<UserResponse> profile(@Valid @RequestBody ProfileRequest request) {
    return Result.success(users.updateProfile(request));
  }

  @PutMapping("/password")
  public Result<Void> password(@Valid @RequestBody PasswordRequest request,
      @CookieValue(name = LoginSessionService.COOKIE, required = false) String token,
      HttpServletResponse response) {
    users.changePassword(request);
    sessions.revoke(token);
    setCookie(response, "", Duration.ZERO);
    return Result.success();
  }

  @PostMapping("/logout")
  public Result<Void> logout(
      @CookieValue(name = LoginSessionService.COOKIE, required = false) String token,
      HttpServletResponse response) {
    sessions.revoke(token);
    setCookie(response, "", Duration.ZERO);
    return Result.success();
  }

  private void setCookie(HttpServletResponse response, String value, Duration maxAge) {
    response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(LoginSessionService.COOKIE, value)
        .httpOnly(true).secure(properties.isSecureCookie()).sameSite("Lax").path("/")
        .maxAge(maxAge).build().toString());
  }
}

