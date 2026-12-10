package interview.guide.modules.practice.model;

import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.model.ReviewDTO.Source;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class PracticeDTO {
  private PracticeDTO() {}
  public enum Mode { TEXT, VOICE }
  public enum Mastery { TODO, IN_PROGRESS, MASTERED }
  public enum QuestionType { BASIC, PROJECT, SYSTEM_DESIGN, BEHAVIOR, SCENARIO, ALGORITHM }
  public record CollectRequest(@NotBlank String kind, @NotBlank @Size(max = 255) String sessionId,
      @NotBlank @Size(max = 255) String questionKey, @Size(max = 36) String evaluationId) {}
  public record UpdateRequest(@NotNull Boolean favorite, @NotNull Mastery mastery,
      @NotNull QuestionType questionType, @Size(max = 6) List<String> reasons,
      @Size(max = 10) List<String> topics) {}
  public record PreferenceRequest(boolean autoCollect, @Min(1) @Max(100) int scoreThreshold) {}
  public record PreferenceResponse(boolean autoCollect, int scoreThreshold, Instant enabledAt) {}
  public record CreateAttemptRequest(@NotBlank @Size(max = 64) String requestId, @NotNull Mode mode) {}
  public record SubmitRequest(@NotBlank @Size(max = 20000) String answer, @Size(max = 10) List<Long> knowledgeBaseIds) {}
  public record MaterialsRequest(@Size(max = 10) List<Long> knowledgeBaseIds) {}
  public record MaterialsResponse(String id, List<Source> sources, String message) {}
  public record EntryResponse(String id, String sourceKind, String textSessionId, Long voiceSessionId,
      String questionKey, String question, String questionType, List<String> reasons, List<String> topics,
      boolean favorite, boolean automatic, String mastery, int practiceCount, Integer latestScore,
      Instant createdAt, Instant lastPracticedAt) {}
  public record EntryPage(List<EntryResponse> items, long total, int page, int size) {}
  public record DetailResponse(EntryResponse entry, Question original, List<Question> context,
      Version baseline, List<AttemptResponse> attempts) {}
  public record Comparison(List<ComparisonPoint> resolved, List<ComparisonPoint> remaining, String note) {}
  public record ComparisonPoint(String point, String previousQuote, String currentQuote) {}
  public record AttemptResponse(String id, String entryId, String mode, String status, String answer,
      String originalTranscript, Instant createdAt, Instant submittedAt, String provider, String model,
      String ruleVersion, String audioStatus, long audioDurationMs, String audioError, String asrStatus,
      String asrError, String error, Analysis analysis, String comparisonStatus, Comparison comparison) {}
}
