package interview.guide.modules.auth.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class PasswordHasherTest {
  private final PasswordHasher hasher = new PasswordHasher();
  @Test
  @DisplayName("相同密码使用独立盐且只有正确密码可以验证")
  void saltedPasswords() {
    String first = hasher.hash("correct-password-2026");
    String second = hasher.hash("correct-password-2026");
    assertThat(first).isNotEqualTo(second).doesNotContain("correct-password");
    assertThat(hasher.matches("correct-password-2026", first)).isTrue();
    assertThat(hasher.matches("wrong-password", first)).isFalse();
    assertThat(hasher.matches("anything", "malformed")).isFalse();
    assertThat(hasher.matches("anything", "999999999:a:b")).isFalse();
  }
}

