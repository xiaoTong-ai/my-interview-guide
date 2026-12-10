package interview.guide.modules.video.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import java.util.List;

public final class VideoDTO {
  private VideoDTO() {}
  public record ReserveRequest(@NotBlank @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}") String id,
      @NotBlank String questionId, @Min(0) @Max(10000) int segmentIndex,
      boolean cameraEnabled, @Min(1) @Max(30000) long durationMs,
      @Min(1) long byteSize, @Pattern(regexp = "[0-9a-f]{64}") @NotBlank String sha256) {}
  public record SegmentResponse(String id, String questionId, String question, int segmentIndex,
      boolean cameraEnabled, long durationMs, long byteSize, String status, String error, Instant createdAt) {}
  public record TimelineResponse(boolean video, boolean mediaDeleted, int retentionDays,
      List<SegmentResponse> segments) {}
}
