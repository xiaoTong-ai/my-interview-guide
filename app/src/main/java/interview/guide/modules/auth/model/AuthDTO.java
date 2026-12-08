package interview.guide.modules.auth.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class AuthDTO {
  private AuthDTO() {}
  public record CredentialsRequest(
      @NotBlank @Pattern(regexp = "[A-Za-z0-9_]{3,40}", message = "账号需为3至40位字母、数字或下划线")
      String username,
      @NotBlank @Size(min = 10, max = 128, message = "密码长度需为10至128位")
      String password) {}
  public record ProfileRequest(
      @NotBlank @Size(max = 60, message = "昵称最多60字") String displayName) {}
  public record PasswordRequest(
      @NotBlank String currentPassword,
      @NotBlank @Size(min = 10, max = 128, message = "新密码长度需为10至128位")
      String newPassword) {}
  public record UserResponse(String id, String username, String displayName, String role) {
    public static UserResponse from(UserEntity user) {
      return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }
  }
  public record SessionResponse(UserResponse user, String csrfToken) {}
}

