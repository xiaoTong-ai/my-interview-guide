package interview.guide.modules.algorithm.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.algorithm.model.AlgorithmDTO;
import interview.guide.modules.algorithm.service.AlgorithmService;
import interview.guide.modules.review.model.ReviewDTO.Source;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/algorithms")
public class AlgorithmController {
  private final AlgorithmService service;

  @GetMapping("/capabilities")
  public Result<AlgorithmDTO.CapabilityResponse> capabilities() {
    return Result.success(service.capabilities());
  }

  @GetMapping("/catalog-progress")
  public Result<AlgorithmDTO.CatalogProgressResponse> catalogProgress() {
    return Result.success(service.catalogProgress());
  }

  @GetMapping
  public Result<AlgorithmDTO.ProblemPage> list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String difficulty,
      @RequestParam(defaultValue = "ALL") String state,
      @RequestParam(defaultValue = "ALL") String scope,
      @RequestParam(defaultValue = "") String category,
      @RequestParam(defaultValue = "0") int page) {
    return Result.success(service.list(q, difficulty, state, scope, page, category));
  }

  @GetMapping("/{id}")
  public Result<AlgorithmDTO.ProblemResponse> get(@PathVariable String id) {
    return Result.success(service.get(id));
  }

  @PutMapping("/{id}/progress")
  public Result<AlgorithmDTO.ProgressResponse> save(
      @PathVariable String id, @Valid @RequestBody AlgorithmDTO.ProgressRequest request) {
    return Result.success(service.save(id, request));
  }

  @PostMapping("/{id}/submissions")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 12)
  public Result<AlgorithmDTO.SubmissionResponse> submit(
      @PathVariable String id, @Valid @RequestBody AlgorithmDTO.SubmitRequest request) {
    return Result.success(service.submit(id, request));
  }

  @GetMapping("/{id}/submissions")
  public Result<List<AlgorithmDTO.SubmissionResponse>> history(@PathVariable String id) {
    return Result.success(service.history(id));
  }

  @DeleteMapping("/{id}/submissions")
  public Result<Void> clear(@PathVariable String id) {
    service.clear(id);
    return Result.success();
  }

  @GetMapping("/submissions/{id}")
  public Result<AlgorithmDTO.SubmissionResponse> submission(@PathVariable String id) {
    return Result.success(service.submission(id));
  }

  @PostMapping("/submissions/{id}/cancel")
  public Result<Void> cancel(@PathVariable String id) {
    service.cancel(id);
    return Result.success();
  }

  @GetMapping("/{id}/solution")
  public Result<AlgorithmDTO.SolutionResponse> solution(@PathVariable String id) {
    return Result.success(service.solution(id));
  }

  @PostMapping
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 2)
  public Result<String> create(@Valid @RequestBody AlgorithmDTO.ProblemRequest request) {
    return Result.success(service.create(request));
  }

  @PostMapping("/{id}/collect")
  public Result<String> collect(@PathVariable String id) {
    return Result.success(service.collect(id));
  }

  @PostMapping("/{id}/materials")
  public Result<List<Source>> materials(
      @PathVariable String id, @Valid @RequestBody AlgorithmDTO.MaterialsRequest request) {
    return Result.success(service.materials(id, request));
  }

  @PostMapping("/{id}/materials/open")
  public Result<Source> source(
      @PathVariable String id, @Valid @RequestBody AlgorithmDTO.OpenSourceRequest request) {
    return Result.success(service.source(id, request));
  }

  @PostMapping("/{id}/advice")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 5)
  public Result<AlgorithmDTO.AdviceResponse> advice(
      @PathVariable String id, @Valid @RequestBody AlgorithmDTO.AdviceRequest request)
      throws IOException {
    return Result.success(service.advice(id, request));
  }
}
