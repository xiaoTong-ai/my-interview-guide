package interview.guide.modules.auth.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.stereotype.Component;

@Component
public class PasswordHasher {
  private static final int ITERATIONS = 600_000;
  private final SecureRandom random = new SecureRandom();

  public String hash(String password) {
    byte[] salt = new byte[16];
    random.nextBytes(salt);
    return ITERATIONS + ":" + encode(salt) + ":" + encode(derive(password, salt, ITERATIONS));
  }

  public boolean matches(String password, String stored) {
    if (stored == null) {
      return false;
    }
    try {
      String[] parts = stored.split(":");
      if (parts.length != 3) {
        return false;
      }
      int iterations = Integer.parseInt(parts[0]);
      if (iterations < 100_000 || iterations > 2_000_000) {
        return false;
      }
      return MessageDigest.isEqual(Base64.getDecoder().decode(parts[2]),
          derive(password, Base64.getDecoder().decode(parts[1]), iterations));
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private byte[] derive(String password, byte[] salt, int iterations) {
    PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, 256);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    } catch (GeneralSecurityException e) {
      throw new BusinessException(ErrorCode.INTERNAL_ERROR, "密码处理失败", e);
    } finally {
      spec.clearPassword();
    }
  }

  private String encode(byte[] bytes) {
    return Base64.getEncoder().encodeToString(bytes);
  }
}

