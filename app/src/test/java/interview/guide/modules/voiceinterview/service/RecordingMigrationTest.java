package interview.guide.modules.voiceinterview.service;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecordingMigrationTest {
  @Test
  @DisplayName("S2 增量脚本可在 PostgreSQL 兼容模式建表，轮次与片段序号约束防止重复归档")
  void initializesAndRejectsDuplicateSegments() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:recording-migration;MODE=PostgreSQL")) {
      ScriptUtils.executeSqlScript(connection,
          new ClassPathResource("db/migration/V20261209__voice_recordings.sql"));
      try (var sql = connection.createStatement()) {
        sql.executeUpdate("insert into voice_turns(id,session_id,sequence_num,speaker,status,started_at) "
            + "values(1,42,0,'USER','SUBMITTED',CURRENT_TIMESTAMP)");
        assertThatThrownBy(() -> sql.executeUpdate("insert into voice_turns"
            + "(id,session_id,sequence_num,speaker,status,started_at) "
            + "values(2,42,0,'USER','SUBMITTED',CURRENT_TIMESTAMP)"))
            .isInstanceOf(SQLException.class);
        String segment = "insert into voice_clips(id,session_id,turn_id,segment_index,object_key,status,"
            + "byte_size,duration_ms,created_at,updated_at) values('%s',42,1,0,'private.wav','PENDING',"
            + "32044,1000,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)";
        sql.executeUpdate(segment.formatted("clip-1"));
        assertThatThrownBy(() -> sql.executeUpdate(segment.formatted("clip-2")))
            .isInstanceOf(SQLException.class);
      }
    }
  }
}
