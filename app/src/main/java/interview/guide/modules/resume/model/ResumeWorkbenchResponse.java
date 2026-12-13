package interview.guide.modules.resume.model;

import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import java.time.LocalDateTime;
import java.util.List;

public record ResumeWorkbenchResponse(
    Long resumeId, Long id, int revision, String contentHash, ResumeContentDTO content,
    String template, List<String> accepted, LocalDateTime createdAt, String status,
    String error, ResumeAnalysisResponse analysis, List<RewriteSuggestionDTO> suggestions, RewriteTaskDTO rewriteTask) {
  public record RewriteTaskDTO(String status, Integer suggestionIndex, String error, LocalDateTime startedAt, String expiresAt) {}
  public record RewriteSuggestionDTO(String id, String field, String issue, String before,
      String after, String missingInformation, Integer suggestionIndex) {
    public RewriteSuggestionDTO(String id, String field, String issue, String before, String after, String missingInformation) {
      this(id, field, issue, before, after, missingInformation, null);
    }
  }
}
