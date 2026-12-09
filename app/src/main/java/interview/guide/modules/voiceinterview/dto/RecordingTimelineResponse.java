package interview.guide.modules.voiceinterview.dto;

import java.time.LocalDateTime;
import java.util.List;

public record RecordingTimelineResponse(boolean legacy, List<TurnResponse> turns) {
  public record TurnResponse(Long id, Long parentTurnId, int sequenceNum, String speaker,
      String phase, String originalText, String submittedText, String status,
      LocalDateTime startedAt, LocalDateTime endedAt, String archiveStatus, String error,
      String configSnapshot, String playbackStatus, Long playedMs, List<ClipResponse> clips) {}
  public record ClipResponse(String id, int segmentIndex, String status, long durationMs,
      String error, boolean retryable) {}
}
