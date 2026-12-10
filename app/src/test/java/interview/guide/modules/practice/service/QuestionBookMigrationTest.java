package interview.guide.modules.practice.service;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class QuestionBookMigrationTest {
  @Test @DisplayName("删除原面试只清除来源链接，题目快照与独立练习保留")
  void originalDeletionRetainsPractice() throws Exception {
    try (var connection = DriverManager.getConnection("jdbc:h2:mem:question-book-migration;MODE=PostgreSQL"); var sql = connection.createStatement()) {
      sql.execute("CREATE TABLE interview_sessions(session_id VARCHAR(255) PRIMARY KEY)");
      sql.execute("CREATE TABLE voice_interview_sessions(id BIGINT PRIMARY KEY)");
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261211__review_evaluations.sql"));
      ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V20261212__question_book_and_practice.sql"));
      sql.execute("INSERT INTO interview_sessions VALUES('original')");
      sql.execute("INSERT INTO question_book_entries(id,owner_id,source_key,source_kind,text_session_id,question_key,question_json,context_json,question_text,question_type,"
          + "reasons_json,topics_json,favorite,automatic,classification_edited,deleted,mastery,practice_count,created_at,updated_at) VALUES "
          + "('book','alice','source','TEXT','original','0','{}','[]','question','BASIC','[]','[]',true,false,false,false,'TODO',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)");
      sql.execute("INSERT INTO practice_attempts(id,entry_id,owner_id,request_id,mode,status,knowledge_base_ids_json,created_at,audio_status,audio_bytes,audio_duration_ms,asr_status) "
          + "VALUES('attempt','book','alice','request','TEXT','DRAFT','[]',CURRENT_TIMESTAMP,'NONE',0,0,'NONE')");
      sql.execute("DELETE FROM interview_sessions");
      try (var result = sql.executeQuery("SELECT text_session_id,question_text FROM question_book_entries")) {
        result.next(); assertThat(result.getString(1)).isNull(); assertThat(result.getString(2)).isEqualTo("question");
      }
      try (var result = sql.executeQuery("SELECT COUNT(*) FROM practice_attempts")) { result.next(); assertThat(result.getInt(1)).isEqualTo(1); }
    }
  }
}
