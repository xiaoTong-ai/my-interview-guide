package interview.guide.modules.interview.model;

import java.time.LocalDateTime;
import java.util.List;

public record TextTimelineResponse(String sessionId, String configSnapshot,
    List<QuestionResponse> questions) {
  public record QuestionResponse(int questionIndex, Integer parentQuestionIndex,
      boolean followUp, String question, String answer, String status, LocalDateTime submittedAt) {}
}
