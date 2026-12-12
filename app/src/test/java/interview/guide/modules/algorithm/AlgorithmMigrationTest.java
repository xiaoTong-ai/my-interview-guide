package interview.guide.modules.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

class AlgorithmMigrationTest {
  @Test
  @DisplayName("算法迁移创建题库、个人进度与幂等提交表，内置原创题均有来源与用例")
  void migration() throws Exception {
    try (var connection =
        DriverManager.getConnection("jdbc:h2:mem:algorithm-migration;MODE=PostgreSQL")) {
      ScriptUtils.executeSqlScript(
          connection, new ClassPathResource("db/migration/V20261216__algorithm_practice.sql"));
      try (var statement = connection.createStatement();
          var rows =
              statement.executeQuery(
                  "SELECT COUNT(*) FROM algorithm_problems WHERE published=TRUE AND source IS NOT"
                      + " NULL AND license IS NOT NULL AND tests_json IS NOT NULL")) {
        rows.next();
        assertThat(rows.getInt(1)).isEqualTo(3);
      }
      try (var statement = connection.createStatement()) {
        statement.executeUpdate(
            "INSERT INTO algorithm_submissions (id,owner_id,request_id) VALUES"
                + " ('a','alice','same')");
        statement.executeUpdate(
            "INSERT INTO algorithm_submissions (id,owner_id,request_id) VALUES ('b','bob','same')");
      }
    }
  }
}
