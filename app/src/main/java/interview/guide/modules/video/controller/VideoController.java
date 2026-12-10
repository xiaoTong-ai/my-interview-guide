package interview.guide.modules.video.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.video.model.VideoDTO.ReserveRequest;
import interview.guide.modules.video.model.VideoDTO.TimelineResponse;
import interview.guide.modules.video.service.VideoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/voice-interview/sessions/{session}/video")
public class VideoController {
  private final VideoService service;
  @GetMapping public Result<TimelineResponse> timeline(@PathVariable Long session) { return Result.success(service.timeline(session)); }
  @PostMapping @RateLimit(dimension = RateLimit.Dimension.USER, count = 120)
  public Result<String> reserve(@PathVariable Long session, @Valid @RequestBody ReserveRequest request) { return Result.success(service.reserve(session, request)); }
  @PostMapping(value = "/{id}/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 120)
  public Result<Void> upload(@PathVariable Long session, @PathVariable String id, @RequestParam("file") MultipartFile file) { service.upload(session, id, file); return Result.success(); }
  @PostMapping("/{id}/retry") @RateLimit(dimension = RateLimit.Dimension.USER, count = 20)
  public Result<Void> retry(@PathVariable Long session, @PathVariable String id) { service.retry(session, id); return Result.success(); }
  @DeleteMapping public Result<Void> delete(@PathVariable Long session) { service.delete(session); return Result.success(); }
  @GetMapping("/{id}/media") public ResponseEntity<byte[]> media(@PathVariable Long session, @PathVariable String id) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=answer.webm")
        .header("X-Content-Type-Options", "nosniff").contentType(MediaType.parseMediaType("video/webm")).body(service.video(session, id));
  }
}
