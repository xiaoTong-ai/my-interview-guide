package interview.guide.modules.voiceinterview.controller;

import interview.guide.common.result.Result;
import interview.guide.modules.voiceinterview.dto.RecordingTimelineResponse;
import interview.guide.modules.voiceinterview.service.VoiceRecordingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/voice-interview/sessions/{sessionId}/recordings")
public class VoiceRecordingController {
  private final VoiceRecordingService recordings;

  @GetMapping
  public Result<RecordingTimelineResponse> timeline(@PathVariable Long sessionId) {
    return Result.success(recordings.timeline(sessionId));
  }

  @GetMapping("/{clipId}/audio")
  public ResponseEntity<byte[]> audio(@PathVariable Long sessionId, @PathVariable String clipId) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=recording.wav")
        .header("X-Content-Type-Options", "nosniff")
        .contentType(MediaType.parseMediaType("audio/wav"))
        .body(recordings.audio(sessionId, clipId));
  }

  @PostMapping("/{clipId}/retry")
  public Result<Void> retry(@PathVariable Long sessionId, @PathVariable String clipId) {
    recordings.retry(sessionId, clipId);
    return Result.success();
  }

  @DeleteMapping
  public Result<Void> delete(@PathVariable Long sessionId) {
    recordings.deleteMedia(sessionId);
    return Result.success();
  }
}
