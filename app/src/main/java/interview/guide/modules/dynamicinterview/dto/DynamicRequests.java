package interview.guide.modules.dynamicinterview.dto;

import interview.guide.modules.interview.skill.InterviewSkillService.CategoryDTO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class DynamicRequests {
  private DynamicRequests() {}
  public enum Style { GUIDED, STANDARD, CHALLENGING }
  public enum Kind { TEXT, VOICE, VIDEO }
  public enum Action { PAUSE, RESUME, SKIP, END, RETRY, STYLE, REPEAT }
  public record CreateRequest(@NotBlank @Size(max = 64) String requestId,
      @NotNull Kind kind, @NotBlank String skillId, String difficulty, String provider,
      Long resumeId, @Min(3) @Max(20) int mainQuestions,
      @Min(1) @Max(90) int durationMinutes, @Min(0) @Max(3) int maxFollowUps,
      @NotNull Style style, List<CategoryDTO> customCategories, String jdText) {}
  public record AnswerRequest(@NotBlank String questionId, @NotBlank @Size(max = 64) String requestId,
      @Min(0) long revision, @NotBlank @Size(max = 20000) String answer) {}
  public record ControlRequest(@NotBlank @Size(max = 64) String commandId,
      @Min(0) long revision, @NotNull Action action, Style style) {}
}
