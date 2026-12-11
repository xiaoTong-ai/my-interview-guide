package interview.guide.common.ai;

import java.util.HashMap;
import java.util.Map;

/** Non-blocking admission for external speech calls. Only active users occupy map entries. */
public final class SpeechCapacityLimiter {
  private final Map<String, Integer> users = new HashMap<>();
  private int active;

  public synchronized Permit acquire(String owner, int globalLimit, int userLimit) {
    int count = users.getOrDefault(owner, 0);
    if (active >= globalLimit || count >= userLimit) return null;
    active++; users.put(owner, count + 1);
    return new Permit(owner);
  }

  public final class Permit implements AutoCloseable {
    private final String owner;
    private boolean closed;
    private Permit(String owner) { this.owner = owner; }
    @Override public void close() {
      synchronized (SpeechCapacityLimiter.this) {
        if (closed) return;
        closed = true; active--;
        users.computeIfPresent(owner, (key, count) -> count == 1 ? null : count - 1);
      }
    }
  }
}
