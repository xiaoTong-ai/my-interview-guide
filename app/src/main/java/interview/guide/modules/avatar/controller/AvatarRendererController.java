package interview.guide.modules.avatar.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.avatar.service.AvatarRendererService;
import interview.guide.modules.avatar.service.OpenTalkingClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/voice-interview/sessions/{session}/avatar/renderer")
public class AvatarRendererController {
  private final AvatarRendererService service;
  public record OfferRequest(@NotBlank @Size(max = 65536) String sdp) {}
  @GetMapping public Result<AvatarRendererService.Info> info(@PathVariable Long session) { return Result.success(service.info(session)); }
  @PostMapping @RateLimit(dimension = RateLimit.Dimension.USER, count = 10)
  public Result<String> open(@PathVariable Long session) { return Result.success(service.open(session)); }
  @GetMapping("/{id}/ice") public Result<Map<?, ?>> ice(@PathVariable Long session, @PathVariable String id) { return Result.success(service.ice(session, id)); }
  @PostMapping("/{id}/offer") public Result<OpenTalkingClient.Answer> offer(@PathVariable Long session, @PathVariable String id, @Valid @RequestBody OfferRequest request) { return Result.success(service.offer(session, id, request.sdp())); }
  @PostMapping("/{id}/start") public Result<Void> start(@PathVariable Long session, @PathVariable String id) { service.start(session, id); return Result.success(); }
  @PostMapping("/{id}/heartbeat") public Result<Void> heartbeat(@PathVariable Long session, @PathVariable String id) { service.heartbeat(session, id); return Result.success(); }
  @PostMapping("/{id}/interrupt") public Result<Void> interrupt(@PathVariable Long session, @PathVariable String id) { service.interrupt(session, id); return Result.success(); }
  @PostMapping("/{id}/audio") @RateLimit(dimension = RateLimit.Dimension.USER, count = 30)
  public Result<Void> audio(@PathVariable Long session, @PathVariable String id, @RequestParam Long turnId,
      @RequestParam String commandId, @RequestParam MultipartFile file) throws IOException {
    if (file.getSize() > 8 * 1024 * 1024) throw new BusinessException(ErrorCode.BAD_REQUEST, "数字人音频过大");
    try { UUID.fromString(commandId); } catch (IllegalArgumentException error) { throw new BusinessException(ErrorCode.BAD_REQUEST, "无效的播放命令编号"); }
    service.audio(session, id, turnId, commandId, file.getBytes()); return Result.success();
  }
  @GetMapping(value = "/{id}/events", produces = "text/event-stream")
  public SseEmitter events(@PathVariable Long session, @PathVariable String id) { return service.events(session, id); }
  @DeleteMapping("/{id}") public Result<Void> close(@PathVariable Long session, @PathVariable String id) { service.close(session, id); return Result.success(); }
}
