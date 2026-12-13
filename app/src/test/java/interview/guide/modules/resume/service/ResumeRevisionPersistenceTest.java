package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import interview.guide.modules.resume.model.ResumeRevisionEntity;
import java.sql.DriverManager;
import java.util.UUID;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

@DisplayName("简历草稿数据库迁移与快照持久化")
class ResumeRevisionPersistenceTest {
  @Test @DisplayName("H2 校验迁移与实体一致，历史快照保留且删除原稿时级联清理")
  void migrationAndSnapshots() throws Exception {
    String url = "jdbc:h2:mem:resume-" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
    try (var connection = DriverManager.getConnection(url, "sa", ""); var statement = connection.createStatement()) {
      statement.execute("CREATE TABLE resumes (id BIGINT PRIMARY KEY)");
      statement.execute("INSERT INTO resumes (id) VALUES (1)");
    }
    var dataSource = new DriverManagerDataSource(url, "sa", "");
    new ResourceDatabasePopulator(new ClassPathResource("db/migration/V20261217__resume_workbench.sql")).execute(dataSource);
    new ResourceDatabasePopulator(new ClassPathResource("db/migration/V20261218__resume_rewrite_tasks.sql")).execute(dataSource);
    var config = new Configuration().addAnnotatedClass(ResumeRevisionEntity.class);
    config.setProperty("hibernate.connection.url", url);
    config.setProperty("hibernate.connection.username", "sa");
    config.setProperty("hibernate.connection.password", "");
    config.setProperty("hibernate.hbm2ddl.auto", "validate");
    config.setProperty("hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl");
    try (var factory = config.buildSessionFactory()) {
      factory.inTransaction(session -> {
        for (int i = 1; i <= 2; i++) {
          var entity = new ResumeRevisionEntity(); entity.setResumeId(1L); entity.setRevision(i);
          entity.setContentJson("{\"name\":\"版本" + i + "\"}"); entity.setContentHash("hash-" + i); entity.setTemplate("blue");
          session.persist(entity);
        }
      });
      factory.inSession(session -> {
        var rows = session.createQuery("from ResumeRevisionEntity order by revision", ResumeRevisionEntity.class).getResultList();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getContentJson()).contains("版本1");
        assertThat(rows.get(1).getContentJson()).contains("版本2");
      });
      try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
        statement.execute("DELETE FROM resumes WHERE id = 1");
      }
      factory.inSession(session -> assertThat(session.createQuery("select count(r) from ResumeRevisionEntity r", Long.class).getSingleResult()).isZero());
    }
  }
}
