package interview.guide.common.security;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ResourceAccessService {
  private final NamedParameterJdbcTemplate jdbc;

  public enum Resource {
    RESUME("SELECT id FROM resumes WHERE owner_id = :owner AND id IN (:ids)"),
    KNOWLEDGE_BASE("SELECT id FROM knowledge_bases WHERE owner_id = :owner AND id IN (:ids)"),
    INTERVIEW("SELECT session_id FROM interview_sessions WHERE owner_id = :owner AND session_id IN (:ids)"),
    VOICE("SELECT id FROM voice_interview_sessions WHERE owner_id = :owner AND id IN (:ids)"),
    CHAT("SELECT id FROM rag_chat_sessions WHERE owner_id = :owner AND id IN (:ids)"),
    SCHEDULE("SELECT id FROM interview_schedule WHERE owner_id = :owner AND id IN (:ids)"),
    QUESTION("SELECT q.id FROM knowledge_base_questions q JOIN knowledge_bases k "
        + "ON q.knowledge_base_id = k.id WHERE k.owner_id = :owner AND q.id IN (:ids)");
    private final String sql;
    Resource(String sql) { this.sql = sql; }
  }

  public void require(Resource resource, Object id) {
    if (id != null) {
      requireAll(resource, List.of(id), CurrentUser.require().id());
    }
  }

  public void requireAll(Resource resource, Collection<?> ids) {
    if (ids != null && !ids.isEmpty()) {
      requireAll(resource, ids, CurrentUser.require().id());
    }
  }

  public void requireAll(Resource resource, Collection<?> ids, String owner) {
    if (ids.stream().anyMatch(value -> value == null)) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
    }
    long found = jdbc.queryForList(resource.sql,
        Map.of("owner", owner, "ids", ids)).size();
    if (found != new HashSet<>(ids).size()) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问");
    }
  }
}

