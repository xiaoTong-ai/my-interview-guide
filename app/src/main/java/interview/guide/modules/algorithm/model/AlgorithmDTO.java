package interview.guide.modules.algorithm.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class AlgorithmDTO {
  private AlgorithmDTO() {}

  public record CapabilityResponse(
      boolean enabled, boolean ready, String status, String message, String language) {}

  public record CatalogProgressResponse(long total, long solved, List<String> categories) {}

  public record CaseDTO(
      @NotNull @Size(max = 8192) String input, @NotNull @Size(max = 8192) String output) {}

  public record ProblemRequest(
      @NotBlank @Size(max = 150) String title,
      @NotBlank @Pattern(regexp = "EASY|MEDIUM|HARD") String difficulty,
      @NotBlank @Size(max = 300) String tags,
      @NotBlank @Size(max = 20000) String description,
      @NotBlank @Size(max = 32000) String starter,
      @NotNull @Size(min = 1, max = 3) List<@NotNull @Valid CaseDTO> samples,
      @NotNull @Size(min = 1, max = 10) List<@NotNull @Valid CaseDTO> tests,
      @NotBlank @Size(max = 32000) String referenceCode,
      @NotBlank @Size(max = 10000) String explanation,
      @NotBlank @Size(max = 500) String source,
      @NotBlank @Size(max = 150) String license,
      boolean published) {}

  public record ProblemResponse(
      String id,
      int version,
      String title,
      String difficulty,
      String tags,
      String description,
      String starter,
      List<CaseDTO> samples,
      String source,
      String license,
      boolean published,
      boolean mine,
      ProgressResponse progress,
      String executionMode,
      String category,
      Integer number) {}

  public record ProblemPage(List<ProblemResponse> items, long total) {}

  public record ProgressResponse(
      String draft, long revision, boolean favorite, boolean weak, String mastery) {}

  public record ProgressRequest(
      @NotNull @Size(max = 32000) String draft,
      long revision,
      boolean favorite,
      boolean weak,
      @NotBlank @Pattern(regexp = "TODO|IN_PROGRESS|MASTERED") String mastery) {}

  public record SubmitRequest(
      @NotBlank @Size(max = 64) String requestId,
      @NotBlank @Size(max = 32000) String code,
      @NotBlank @Pattern(regexp = "RUN|SUBMIT") String mode,
      @Size(max = 8192) String input) {}

  public record SubmissionResponse(
      String id,
      String problemId,
      int problemVersion,
      String code,
      String mode,
      String status,
      int passed,
      int total,
      String output,
      String diagnostic,
      Instant createdAt) {}

  public record SolutionResponse(String code, String explanation) {}

  public record AdviceRequest(
      @NotBlank @Size(max = 32000) String code, @Size(max = 36) String submissionId, int level) {}

  public record AdviceResponse(String text, String note) {}

  public record MaterialsRequest(@NotNull @Size(max = 10) List<Long> knowledgeBaseIds) {}

  public record OpenSourceRequest(
      @NotNull @Size(max = 10) List<Long> knowledgeBaseIds,
      @NotBlank @Size(max = 255) String chunkId,
      @NotBlank @Size(max = 255) String documentVersion) {}
}
