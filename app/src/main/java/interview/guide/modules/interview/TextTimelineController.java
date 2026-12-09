package interview.guide.modules.interview;

import interview.guide.common.result.Result;
import interview.guide.modules.interview.model.TextTimelineResponse;
import interview.guide.modules.interview.service.TextTimelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TextTimelineController {
  private final TextTimelineService service;

  @GetMapping("/api/interview/sessions/{sessionId}/timeline")
  public Result<TextTimelineResponse> timeline(@PathVariable String sessionId) {
    return Result.success(service.timeline(sessionId));
  }
}
