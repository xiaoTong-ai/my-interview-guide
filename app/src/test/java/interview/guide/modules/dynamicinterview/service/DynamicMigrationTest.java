package interview.guide.modules.dynamicinterview.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class DynamicMigrationTest {
  @Test @DisplayName("动态面试迁移可执行，删除文字或语音原记录会清除动态问题与事件")
  void migrationAndCascade() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:dynamic-migration;MODE=PostgreSQL");
        var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE interview_sessions(session_id VARCHAR(255) PRIMARY KEY)");
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261210__dynamic_interviews.sql"));
      sql.execute("INSERT INTO interview_sessions VALUES('text')");
      sql.execute("INSERT INTO voice_interview_sessions VALUES(1)");
      for (String kind : new String[]{"text", "voice"}) {
        String parent = "text".equals(kind) ? "'text',NULL" : "NULL,1";
        sql.execute("INSERT INTO dynamic_sessions(id,owner_id,text_session_id,voice_session_id,style,skill_id,state,"
            + "main_index,max_follow_ups,revision,active_millis,budget_millis,created_at,updated_at,last_seen_at,plan_json)"
            + " VALUES('" + kind + "','owner'," + parent + ",'STANDARD','java','ACTIVE',0,2,0,0,60000,"
            + "CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,'[]')");
        sql.execute("INSERT INTO dynamic_questions(id,session_id,sequence_num,main_index,follow_up_round,question,"
            + "status,style,created_at) VALUES('" + kind + "','" + kind + "',0,0,0,'question','WAITING','STANDARD',CURRENT_TIMESTAMP)");
        sql.execute("INSERT INTO dynamic_events(session_id,command_id,action,revision,created_at) VALUES('" + kind
            + "','command','CREATE',0,CURRENT_TIMESTAMP)");
      }
      sql.execute("DELETE FROM interview_sessions");
      sql.execute("DELETE FROM voice_interview_sessions");
      for (String table : new String[]{"dynamic_sessions", "dynamic_questions", "dynamic_events"}) {
        try (var result = sql.executeQuery("SELECT COUNT(*) FROM " + table)) {
          result.next();
          assertThat(result.getLong(1)).isZero();
        }
      }
    }
  }
}
