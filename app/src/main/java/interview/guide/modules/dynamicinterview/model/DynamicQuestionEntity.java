package interview.guide.modules.dynamicinterview.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "dynamic_questions")
public class DynamicQuestionEntity {
  @Id @Column(length = 36)
  private String id;
  @Column(length = 64)
  private String sessionId;
  private String rootQuestionId;
  private String triggerQuestionId;
  private int sequenceNum;
  private int mainIndex;
  private int followUpRound;
  @Column(columnDefinition = "TEXT")
  private String question;
  private String category;
  @Column(columnDefinition = "TEXT")
  private String answer;
  private String submissionId;
  private String status;
  private String style;
  private String decisionType;
  @Column(columnDefinition = "TEXT")
  private String evidence;
  @Column(columnDefinition = "TEXT")
  private String reason;
  private String provider;
  private String ruleVersion;
  private Instant createdAt;
  private Instant submittedAt;
}
