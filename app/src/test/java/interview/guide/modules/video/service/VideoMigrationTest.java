package interview.guide.modules.video.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class VideoMigrationTest {
  @Test @DisplayName("视频迁移兼容旧会话，删除会话后仍保留媒体清理任务")
  void migrationPreservesCleanup() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:video-migration;MODE=PostgreSQL"); var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      sql.execute("INSERT INTO voice_interview_sessions VALUES(42)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261213__video_interview.sql"));
      try (var result = sql.executeQuery("SELECT media_mode,video_media_deleted FROM voice_interview_sessions")) {
        result.next(); assertThat(result.getString(1)).isEqualTo("VOICE"); assertThat(result.getBoolean(2)).isFalse();
      }
      sql.execute("INSERT INTO video_segments(id,session_id,owner_id,question_id,question_text,segment_index,camera_enabled,duration_ms,byte_size,sha256,status,created_at) "
          + "VALUES('segment',42,'alice','question','题目',0,true,1000,64,'hash','DELETE_PENDING',CURRENT_TIMESTAMP)");
      sql.execute("DELETE FROM voice_interview_sessions");
      try (var result = sql.executeQuery("SELECT status FROM video_segments")) { assertThat(result.next()).isTrue(); assertThat(result.getString(1)).isEqualTo("DELETE_PENDING"); }
    }
  }
}
