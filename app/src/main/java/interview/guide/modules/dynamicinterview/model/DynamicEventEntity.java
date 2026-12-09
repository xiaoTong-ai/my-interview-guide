package interview.guide.modules.dynamicinterview.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "dynamic_events")
public class DynamicEventEntity {
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;
  @Column(length = 64)
  private String sessionId;
  private String commandId;
  private String action;
  private String detail;
  private long revision;
  private Instant createdAt;
}
