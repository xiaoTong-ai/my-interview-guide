package interview.guide.modules.dynamicinterview.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.common.security.CurrentUser;
import interview.guide.common.security.ResourceAccessService;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.AnswerRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.ControlRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.CreateRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse;
import interview.guide.modules.dynamicinterview.service.DynamicInterviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/dynamic-interviews")
public class DynamicInterviewController {
  private final DynamicInterviewService service;
  private final ResourceAccessService access;

  @PostMapping
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 6, interval = 60)
  public Result<DynamicSessionResponse> create(@Valid @RequestBody CreateRequest request) {
    return Result.success(service.create(request));
  }
  @GetMapping("/{id}")
  public Result<DynamicSessionResponse> get(@PathVariable String id) { return Result.success(service.get(id)); }
  @PostMapping("/{id}/answers")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 20, interval = 60)
  public Result<DynamicSessionResponse> submit(@PathVariable String id, @Valid @RequestBody AnswerRequest request) {
    return Result.success(service.submit(id, request));
  }
  @PostMapping("/{id}/control")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 60, interval = 60)
  public Result<DynamicSessionResponse> control(@PathVariable String id, @Valid @RequestBody ControlRequest request) {
    return Result.success(service.control(id, request));
  }
  @PostMapping("/{id}/heartbeat")
  public Result<Void> heartbeat(@PathVariable String id) { service.heartbeat(id); return Result.success(); }
  @GetMapping("/voice/{voiceId}")
  public Result<DynamicSessionResponse> voice(@PathVariable Long voiceId) {
    access.require(ResourceAccessService.Resource.VOICE, voiceId);
    return Result.success(service.voiceState(voiceId, CurrentUser.require().id()));
  }
}
