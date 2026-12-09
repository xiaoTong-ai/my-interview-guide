package interview.guide.modules.review.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class ReviewDTO {
  private ReviewDTO() {}

  public record EvaluateRequest(@NotBlank @Size(max = 64) String requestId,
      @Size(max = 20000) String correctedTranscript, @Size(max = 10) List<Long> knowledgeBaseIds) {}

  public record Question(String key, int index, String parentKey, String question,
      String answer, String rawTranscript, String category, Long voiceTurnId,
      String referencePoints, String provider, String difficulty) {}

  public record Report(String kind, String sessionId, List<Question> questions,
      List<Version> versions) {}

  public record Version(String id, String questionKey, int version, String status,
      String evaluatedAnswer, boolean corrected, String provider, String model,
      String ruleVersion, Instant createdAt, String error, Analysis analysis) {}

  public record Finding(String category, String quote, String missingPoint, String suggestion) {}
  public record Assessment(Integer score, String summary, List<Finding> strengths,
      List<Finding> weaknesses) {}
  public record TextEvidence(String text, int start, int end, int occurrences) {}
  public record Speech(String status, String note, Long answerDurationMs, Long audioDurationMs,
      Double charactersPerMinute, Long activeSpeechMs, Integer pauseCount, Integer fillerCount,
      List<TextEvidence> observedFillers, List<TextEvidence> repeatedExpressions) {}
  public record Source(Long knowledgeBaseId, String documentName, String chunkId,
      String sourceId, Integer chunkIndex, String documentVersion, String excerpt,
      String reason, boolean available) {}
  public record Analysis(String contentStatus, Assessment content, Speech speech,
      String materialsStatus, List<Source> sources, String materialsNote) {}
}
