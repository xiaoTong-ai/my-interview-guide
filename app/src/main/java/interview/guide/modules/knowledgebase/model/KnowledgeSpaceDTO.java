package interview.guide.modules.knowledgebase.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public final class KnowledgeSpaceDTO {
  private KnowledgeSpaceDTO() {}
  public record SaveSpaceRequest(
      @NotBlank @Size(max = 100) String name,
      @Size(max = 500) String description,
      @NotNull @Size(max = 100) List<@NotNull Long> documentIds,
      Long version) {}
  public record SpaceResponse(Long id, String name, String description,
      List<Long> documentIds, LocalDateTime updatedAt, Long version) {}
  public record SaveEntryRequest(
      @NotBlank String kind,
      @NotBlank @Size(max = 300) String title,
      @NotBlank @Size(max = 100000) String content,
      Long questionId) {}
  public record EntryResponse(Long id, String kind, String title, String content,
      Long questionId, boolean mastered, LocalDateTime createdAt) {}
  public record MasteryRequest(boolean mastered) {}
  public record StartPracticeRequest(
      @NotNull @Size(min = 1, max = 100) List<@NotNull Long> documentIds,
      @NotBlank String difficulty,
      @Min(1) @Max(20) int count) {}
}

