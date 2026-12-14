package interview.guide.modules.avatar.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.avatar.model.AvatarDTO.Catalog;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackRequest;
import interview.guide.modules.avatar.model.AvatarDTO.PlaybackResponse;
import interview.guide.modules.avatar.model.AvatarDTO.Settings;
import interview.guide.modules.avatar.service.AvatarCatalog;
import interview.guide.modules.avatar.service.AvatarService;
import interview.guide.modules.avatar.service.AvatarVoicePreview;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class AvatarController {
  private final AvatarCatalog catalog;
  private final AvatarService service;
  private final AvatarVoicePreview voicePreview;
  @PostMapping("/avatars/{character}/preview")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 6)
  public Result<String> preview(@PathVariable String character) {
    return Result.success(voicePreview.synthesize(character));
  }
  @GetMapping("/avatars") public Result<Catalog> catalog() { return Result.success(catalog.read()); }
  @GetMapping("/voice-interview/sessions/{session}/avatar")
  public Result<Settings> read(@PathVariable Long session) { return Result.success(service.read(session)); }
  @PutMapping("/voice-interview/sessions/{session}/avatar")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 30)
  public Result<Settings> update(@PathVariable Long session, @Valid @RequestBody Settings request) {
    return Result.success(service.update(session, request));
  }
  @GetMapping("/voice-interview/sessions/{session}/avatar/events")
  public Result<List<PlaybackResponse>> timeline(@PathVariable Long session) { return Result.success(service.timeline(session)); }
  @PostMapping("/voice-interview/sessions/{session}/avatar/events")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 240)
  public Result<Void> record(@PathVariable Long session, @Valid @RequestBody PlaybackRequest request) {
    service.record(session, request); return Result.success();
  }
}
