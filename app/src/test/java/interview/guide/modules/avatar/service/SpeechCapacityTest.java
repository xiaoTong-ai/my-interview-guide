package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import interview.guide.common.ai.SpeechCapacityLimiter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SpeechCapacityTest {
  @Test @DisplayName("同账号跨会话共享限额，平台满载拒绝调用，释放许可后恢复")
  void capacityAndRelease() {
    var limiter = new SpeechCapacityLimiter();
    var alice = limiter.acquire("alice", 2, 1);
    assertThat(alice).isNotNull(); assertThat(limiter.acquire("alice", 2, 1)).isNull();
    var bob = limiter.acquire("bob", 2, 1);
    assertThat(bob).isNotNull(); assertThat(limiter.acquire("charlie", 2, 1)).isNull();
    alice.close(); alice.close();
    try (var permit = limiter.acquire("charlie", 2, 1)) { assertThat(permit).isNotNull(); }
    bob.close();
    try (var permit = limiter.acquire("alice", 2, 1)) { assertThat(permit).isNotNull(); }
  }
}
