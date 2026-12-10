package interview.guide.modules.practice.controller;

import interview.guide.common.annotation.RateLimit;
import interview.guide.common.result.Result;
import interview.guide.modules.practice.model.PracticeDTO.AttemptResponse;
import interview.guide.modules.practice.model.PracticeDTO.CollectRequest;
import interview.guide.modules.practice.model.PracticeDTO.CreateAttemptRequest;
import interview.guide.modules.practice.model.PracticeDTO.DetailResponse;
import interview.guide.modules.practice.model.PracticeDTO.EntryPage;
import interview.guide.modules.practice.model.PracticeDTO.EntryResponse;
import interview.guide.modules.practice.model.PracticeDTO.Mastery;
import interview.guide.modules.practice.model.PracticeDTO.MaterialsRequest;
import interview.guide.modules.practice.model.PracticeDTO.MaterialsResponse;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceRequest;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceResponse;
import interview.guide.modules.practice.model.PracticeDTO.QuestionType;
import interview.guide.modules.practice.model.PracticeDTO.SubmitRequest;
import interview.guide.modules.practice.model.PracticeDTO.UpdateRequest;
import interview.guide.modules.practice.service.PracticeService;
import interview.guide.modules.practice.service.QuestionBookService;
import interview.guide.modules.review.model.ReviewDTO.Source;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/question-book")
public class QuestionBookController {
  private final QuestionBookService books;
  private final PracticeService practice;

  @GetMapping
  public Result<EntryPage> list(@RequestParam(required = false) String search,
      @RequestParam(required = false) QuestionType type, @RequestParam(required = false) Mastery mastery,
      @RequestParam(required = false) String reason, @RequestParam(required = false) String topic,
      @RequestParam(defaultValue = "false") boolean favorite, @RequestParam(defaultValue = "false") boolean automatic,
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
    return Result.success(books.list(search, type, mastery, reason, topic, favorite, automatic, page, size));
  }
  @GetMapping("/preferences") public Result<PreferenceResponse> preference() { return Result.success(books.preference()); }
  @PutMapping("/preferences") public Result<PreferenceResponse> preference(@Valid @RequestBody PreferenceRequest request) { return Result.success(books.preference(request)); }
  public record CapabilitiesResponse(int maxAudioSeconds) {}
  @GetMapping("/capabilities") public Result<CapabilitiesResponse> capabilities() { return Result.success(new CapabilitiesResponse(practice.maxAudioSeconds())); }
  @PostMapping @RateLimit(dimension = RateLimit.Dimension.USER, count = 30)
  public Result<EntryResponse> collect(@Valid @RequestBody CollectRequest request) { return Result.success(books.collect(request)); }
  @GetMapping("/{id}") public Result<DetailResponse> detail(@PathVariable String id) { return Result.success(books.detail(id)); }
  @PutMapping("/{id}") public Result<Void> update(@PathVariable String id, @Valid @RequestBody UpdateRequest request) { books.update(id, request); return Result.success(); }
  @DeleteMapping("/{id}") public Result<Void> remove(@PathVariable String id) { books.remove(id); return Result.success(); }
  @PostMapping("/{id}/materials") @RateLimit(dimension = RateLimit.Dimension.USER, count = 15)
  public Result<MaterialsResponse> materials(@PathVariable String id, @Valid @RequestBody MaterialsRequest request) { return Result.success(books.materials(id, request.knowledgeBaseIds())); }
  @GetMapping("/{id}/materials/{searchId}/{index}")
  public Result<Source> material(@PathVariable String id, @PathVariable String searchId, @PathVariable int index) { return Result.success(books.material(id, searchId, index)); }
  @PostMapping("/{id}/attempts") @RateLimit(dimension = RateLimit.Dimension.USER, count = 20)
  public Result<AttemptResponse> create(@PathVariable String id, @Valid @RequestBody CreateAttemptRequest request) { return Result.success(practice.create(id, request)); }
  @GetMapping("/attempts/{id}") public Result<AttemptResponse> attempt(@PathVariable String id) { return Result.success(practice.get(id)); }
  @PostMapping("/attempts/{id}/submit") @RateLimit(dimension = RateLimit.Dimension.USER, count = 20)
  public Result<AttemptResponse> submit(@PathVariable String id, @Valid @RequestBody SubmitRequest request) { return Result.success(practice.submit(id, request)); }
  @PostMapping("/attempts/{id}/retry") @RateLimit(dimension = RateLimit.Dimension.USER, count = 10)
  public Result<Void> retry(@PathVariable String id) { practice.retry(id); return Result.success(); }
  @DeleteMapping("/attempts/{id}") public Result<Void> discard(@PathVariable String id) { practice.discard(id); return Result.success(); }
  @PostMapping(value = "/attempts/{id}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @RateLimit(dimension = RateLimit.Dimension.USER, count = 6)
  public Result<AttemptResponse> upload(@PathVariable String id, @RequestParam("file") MultipartFile file) { return Result.success(practice.upload(id, file)); }
  @GetMapping("/attempts/{id}/audio")
  public ResponseEntity<byte[]> audio(@PathVariable String id) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=practice.wav")
        .header("X-Content-Type-Options", "nosniff").contentType(MediaType.parseMediaType("audio/wav")).body(practice.audio(id));
  }
  @GetMapping("/attempts/{id}/sources/{index}")
  public Result<Source> source(@PathVariable String id, @PathVariable int index) { return Result.success(practice.source(id, index)); }
}
