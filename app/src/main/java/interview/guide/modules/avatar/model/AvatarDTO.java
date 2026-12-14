package interview.guide.modules.avatar.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class AvatarDTO {
  private AvatarDTO() {}
  public record Settings(boolean enabled, @NotBlank @Size(max = 32) String character,
      @NotBlank @Size(max = 64) String voice) {
    public static Settings defaults() { return new Settings(false, "nova", "default"); }
  }
  public record Option(String id, String label) {}
  public record CharacterOption(String id, String label, String voice, String voiceLabel) {}
  public record Catalog(boolean enabled, List<CharacterOption> characters, List<Option> voices) {}
  public enum PlaybackStatus { STARTED, COMPLETED, INTERRUPTED, FAILED }
  public record PlaybackRequest(
      @NotBlank @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}") String id,
      @NotBlank @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}") String attemptId,
      @NotNull Long turnId, @NotNull PlaybackStatus status,
      @Min(-1) @Max(1000) int fragmentIndex, @Min(0) @Max(3600000) long playedMs) {}
  public record PlaybackResponse(String id, String attemptId, Long turnId, String text,
      PlaybackStatus status, int fragmentIndex, long playedMs, Instant receivedAt) {}
}
