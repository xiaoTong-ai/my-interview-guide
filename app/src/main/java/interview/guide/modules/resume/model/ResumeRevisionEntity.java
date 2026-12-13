package interview.guide.modules.resume.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "resume_revisions", uniqueConstraints = @UniqueConstraint(columnNames = {"resume_id", "revision"}))
public class ResumeRevisionEntity {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  @Column(name = "resume_id", nullable = false)
  private Long resumeId;
  @Column(nullable = false)
  private int revision;
  @Column(nullable = false, columnDefinition = "TEXT")
  private String contentJson;
  @Column(nullable = false, length = 64)
  private String contentHash;
  @Column(nullable = false, length = 20)
  private String template;
  @Column(nullable = false, columnDefinition = "TEXT")
  private String acceptedJson = "[]";
  @Column(nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();
  @Column(nullable = false, length = 20)
  private String status = "IDLE";
  private LocalDateTime taskUpdatedAt;
  @Column(length = 36)
  private String attemptId;
  @Column(length = 500)
  private String error;
  @Column(columnDefinition = "TEXT")
  private String analysisJson;
  @Column(columnDefinition = "TEXT")
  private String suggestionsJson;
  @Column(nullable = false, length = 20)
  private String rewriteStatus = "IDLE";
  private Integer rewriteIndex;
  private LocalDateTime rewriteStartedAt;
  @Column(length = 36)
  private String rewriteToken;
  @Column(length = 500)
  private String rewriteError;
}
