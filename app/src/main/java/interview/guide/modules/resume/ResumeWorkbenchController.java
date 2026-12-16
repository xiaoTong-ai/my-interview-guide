package interview.guide.modules.resume;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.resume.model.ResumeRewriteRequest;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeWorkbenchService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/resumes/{id}/workbench")
public class ResumeWorkbenchController {
  private final ResumeWorkbenchService service;
  private final ResumeRevisionStore store;

  @PostMapping
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 5)
  public Result<ResumeWorkbenchResponse> open(@PathVariable Long id) {
    return Result.success(service.open(id));
  }
  @GetMapping
  public Result<ResumeWorkbenchResponse> get(@PathVariable Long id) {
    return Result.success(store.get(id, null));
  }
  @PutMapping
  public Result<ResumeWorkbenchResponse> save(@PathVariable Long id, @Valid @RequestBody ResumeDraftRequest request) {
    return Result.success(service.save(id, request));
  }
  @GetMapping("/versions")
  public Result<List<ResumeWorkbenchResponse>> versions(@PathVariable Long id) {
    return Result.success(store.history(id));
  }
  @GetMapping("/versions/{revision}")
  public Result<ResumeWorkbenchResponse> version(@PathVariable Long id, @PathVariable int revision) {
    return Result.success(store.get(id, revision));
  }
  @PostMapping("/versions/{revision}/analyze")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 3)
  @RateLimit(dimension = RateLimit.Dimension.GLOBAL, count = 10)
  public Result<Void> analyze(@PathVariable Long id, @PathVariable int revision) {
    service.analyze(id, revision);
    return Result.success(null);
  }
  @PostMapping("/from-original")
  public Result<ResumeWorkbenchResponse> fromOriginal(@PathVariable Long id, @RequestParam int baseRevision) {
    return Result.success(service.fromOriginal(id, baseRevision));
  }
  @PostMapping("/versions/{revision}/rewrite")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 3)
  public Result<ResumeWorkbenchResponse> rewrite(@PathVariable Long id, @PathVariable int revision,
      @RequestParam(defaultValue = "0") int suggestionIndex, @RequestParam(required = false) Integer contentRevision,
      @RequestBody(required = false) ResumeRewriteRequest request) {
    return Result.success(service.rewrite(id, revision, suggestionIndex, contentRevision == null ? revision : contentRevision,
        request == null ? null : request.expectedAdvice()));
  }
  @GetMapping("/original")
  public ResponseEntity<byte[]> original(@PathVariable Long id) {
    var file = service.original(id);
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
            .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
        .header("X-Content-Type-Options", "nosniff").body(file.bytes());
  }
  @PostMapping("/repair-text")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 5)
  public Result<ResumeWorkbenchResponse> repairText(@PathVariable Long id, @RequestParam int baseRevision) {
    return Result.success(service.repairText(id, baseRevision));
  }
  @PostMapping("/preview")
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 60)
  public ResponseEntity<byte[]> preview(@PathVariable Long id, @Valid @RequestBody ResumeContentDTO content) {
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("X-Content-Type-Options", "nosniff").body(service.preview(id, content));
  }
  @GetMapping("/versions/{revision}/export")
  public ResponseEntity<byte[]> export(@PathVariable Long id, @PathVariable int revision, @RequestParam String format) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
            .filename("简历-版本" + revision + "." + format, StandardCharsets.UTF_8).build().toString())
        .contentType(MediaType.parseMediaType("pdf".equals(format) ? "application/pdf"
            : "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        .body(service.exportBytes(id, revision, format));
  }
}
