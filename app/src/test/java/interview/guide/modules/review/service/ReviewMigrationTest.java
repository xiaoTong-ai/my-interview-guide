package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class ReviewMigrationTest {
  @Test @DisplayName("S4 迁移可执行，删除原面试会级联清理复盘版本")
  void migrationAndDeletion() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:review-migration;MODE=PostgreSQL");
        var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE interview_sessions(session_id VARCHAR(255) PRIMARY KEY)");
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261211__review_evaluations.sql"));
      sql.execute("INSERT INTO interview_sessions VALUES('text')");
      sql.execute("INSERT INTO voice_interview_sessions VALUES(1)");
      for (String kind : new String[]{"text", "voice"}) {
        String parent = "text".equals(kind) ? "'text',NULL" : "NULL,1";
        sql.execute("INSERT INTO review_evaluations(id,owner_id,text_session_id,voice_session_id,question_key,"
            + "version,request_id,status,question_json,evaluated_answer,corrected,knowledge_base_ids_json,rule_version,created_at) "
            + "VALUES('" + kind + "','alice'," + parent + ",'0',1,'" + kind
            + "','PENDING','{}','answer',false,'[]','S4-evidence-v1',CURRENT_TIMESTAMP)");
      }
      sql.execute("DELETE FROM interview_sessions");
      sql.execute("DELETE FROM voice_interview_sessions");
      try (var result = sql.executeQuery("SELECT COUNT(*) FROM review_evaluations")) {
        result.next(); assertThat(result.getInt(1)).isZero();
      }
    }
  }
}
