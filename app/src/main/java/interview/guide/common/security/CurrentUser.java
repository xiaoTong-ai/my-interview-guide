package interview.guide.common.security;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public final class CurrentUser {
  public static final String ATTRIBUTE = CurrentUser.class.getName();
  private CurrentUser() {}
  public record Identity(String id, String username, String role, int version, String csrfToken) {}
  public static Identity optional() {
    if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
      return (Identity) attributes.getRequest().getAttribute(ATTRIBUTE);
    }
    return null;
  }
  public static String optionalId() {
    Identity identity = optional();
    return identity == null ? null : identity.id();
  }
  public static Identity require() {
    Identity identity = optional();
    if (identity == null) {
      throw new BusinessException(ErrorCode.UNAUTHORIZED, "请先登录");
    }
    return identity;
  }

  public static String scopeKey(String value) {
    if (optionalId() == null) {
      return value;
    }
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest((require().id() + ":" + value).getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "请求标识生成失败", e);
    }
  }
}

