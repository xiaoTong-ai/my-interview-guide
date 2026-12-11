package interview.guide.modules.avatar.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class AvatarMigrationTest {
  @Test @DisplayName("真人服务连接迁移保留父会话删除后的持久化清理任务")
  void renderMigrationPreservesCleanup() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:avatar-render-migration;MODE=PostgreSQL");
        var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      sql.execute("INSERT INTO voice_interview_sessions VALUES(42)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261215__avatar_render_sessions.sql"));
      sql.execute("INSERT INTO avatar_render_sessions(id,session_id,owner_id,status,lease_until) VALUES('runtime',42,'alice','CLOSING',CURRENT_TIMESTAMP)");
      sql.execute("DELETE FROM voice_interview_sessions");
      try (var result = sql.executeQuery("SELECT status FROM avatar_render_sessions")) {
        assertThat(result.next()).isTrue(); assertThat(result.getString(1)).isEqualTo("CLOSING");
      }
    }
  }
  @Test @DisplayName("数字人迁移默认关闭旧会话且删除会话级联清理事件")
  void migration() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:avatar-migration;MODE=PostgreSQL");
        var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      sql.execute("INSERT INTO voice_interview_sessions VALUES(42)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261214__avatar_interviewer.sql"));
      try (var result = sql.executeQuery("SELECT avatar_enabled,avatar_character,avatar_voice FROM voice_interview_sessions")) {
        result.next(); assertThat(result.getBoolean(1)).isFalse();
        assertThat(result.getString(2)).isEqualTo("nova"); assertThat(result.getString(3)).isEqualTo("default");
      }
      sql.execute("INSERT INTO avatar_playback_events VALUES('event',42,'attempt',1,'STARTED',0,0,CURRENT_TIMESTAMP)");
      sql.execute("DELETE FROM voice_interview_sessions WHERE id=42");
      try (var result = sql.executeQuery("SELECT COUNT(*) FROM avatar_playback_events")) {
        result.next(); assertThat(result.getInt(1)).isZero();
      }
    }
  }
}
