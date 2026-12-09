package interview.guide.modules.review.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.review.model.ReviewDTO.EvaluateRequest;
import interview.guide.modules.review.model.ReviewDTO.Report;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.service.ReviewService;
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
@RequestMapping("/api/reviews")
public class ReviewController {
  private final ReviewService reviews;

  @GetMapping("/{kind}/{sessionId}")
  public Result<Report> report(@PathVariable String kind, @PathVariable String sessionId) {
    return Result.success(reviews.report(kind, sessionId));
  }

  @PostMapping("/{kind}/{sessionId}/questions/{key}/evaluations")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 20)
  public Result<Version> evaluate(@PathVariable String kind, @PathVariable String sessionId,
      @PathVariable String key, @Valid @RequestBody EvaluateRequest request) {
    return Result.success(reviews.evaluate(kind, sessionId, key, request));
  }

  @GetMapping("/evaluations/{id}/sources/{index}")
  public Result<Source> source(@PathVariable String id, @PathVariable int index) {
    return Result.success(reviews.source(id, index));
  }
}
