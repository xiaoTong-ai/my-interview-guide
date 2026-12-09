package interview.guide.modules.dynamicinterview.model;

import interview.guide.common.security.OwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = false)
@Entity
@Table(name = "dynamic_sessions")
public class DynamicSessionEntity extends OwnedEntity {
  @Id @Column(length = 64)
  private String id;
  private String textSessionId;
  private Long voiceSessionId;
  private String style;
  private String skillId;
  private String difficulty;
  private String provider;
  private String state;
  private int mainIndex;
  private int maxFollowUps;
  private long revision;
  private long activeMillis;
  private long budgetMillis;
  private Instant activeSince;
  private Instant graceUntil;
  private Instant wakeAt;
  private Instant createdAt;
  private Instant updatedAt;
  private Instant lastSeenAt;
  private String currentQuestionId;
  private String decisionToken;
  private Instant decisionLeaseUntil;
  @Column(columnDefinition = "TEXT")
  private String planJson;
  @Column(length = 500)
  private String error;
}
