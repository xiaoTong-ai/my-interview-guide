package interview.guide.modules.dynamicinterview.dto;

import java.time.Instant;
import java.util.List;

public record DynamicSessionResponse(String id, Long voiceSessionId, String state, String style,
    String skillId, String difficulty, long revision, int mainNumber, int mainTotal,
    int maxFollowUps, long remainingSeconds, long graceSeconds, String error,
    String currentQuestionId, List<QuestionResponse> questions, List<EventResponse> events) {
  public record QuestionResponse(String id, String rootQuestionId, String triggerQuestionId,
      int sequenceNum, int mainNumber, int followUpRound, String question, String category,
      String answer, String status, String style, String decisionType, String evidence,
      String reason, String provider, String ruleVersion, Instant createdAt, Instant submittedAt) {}
  public record EventResponse(String action, String detail, long revision, Instant createdAt) {}
}
