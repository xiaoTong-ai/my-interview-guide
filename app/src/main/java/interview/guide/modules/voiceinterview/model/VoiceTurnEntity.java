package interview.guide.modules.voiceinterview.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.Data;

/** 原始轮次账本；摘要和评估均不能覆盖本表。 */
@Data
@Entity
@Table(name = "voice_turns")
public class VoiceTurnEntity {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  private Long sessionId;
  private Long parentTurnId;
  private int sequenceNum;
  private String speaker;
  private String phase;
  @Column(columnDefinition = "TEXT")
  private String originalText;
  @Column(columnDefinition = "TEXT")
  private String submittedText;
  private String status;
  private LocalDateTime startedAt;
  private LocalDateTime endedAt;
  private boolean mediaDeleted;
  @Column(length = 500)
  private String captureError;
  @Column(columnDefinition = "TEXT")
  private String configSnapshot;
  private String playbackStatus;
  private LocalDateTime playbackStartedAt;
  private LocalDateTime playbackEndedAt;
  private Long playedMs;
}
