package interview.guide.common.security;

import interview.guide.modules.resume.model.ResumeEntity;
import interview.guide.modules.resume.repository.ResumeRepository;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseEntity;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.interviewschedule.repository.InterviewScheduleRepository;
import interview.guide.modules.knowledgebase.repository.RagChatSessionRepository;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = OwnershipPersistenceTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class OwnershipPersistenceTest {
  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  static class Config {}

  @Autowired private ResumeRepository resumes;
  @Autowired private KnowledgeBaseRepository knowledgeBases;
  @Autowired private InterviewSessionRepository interviews;
  @Autowired private InterviewScheduleRepository schedules;
  @Autowired private RagChatSessionRepository chats;

  @AfterEach
  void clear() { RequestContextHolder.resetRequestAttributes(); }

  @Test
  @DisplayName("相同文件允许不同账号保存且归属在持久化时由认证上下文赋值")
  void ownerAndDedup() {
    String hash = UUID.randomUUID().toString();
    asUser("alice");
    ResumeEntity alice = resume(hash);
    resumes.saveAndFlush(alice);
    asUser("bob");
    ResumeEntity bob = resume(hash);
    resumes.saveAndFlush(bob);
    assertThat(alice.getOwnerId()).isEqualTo("alice");
    assertThat(bob.getOwnerId()).isEqualTo("bob");
    assertThat(resumes.findByOwnerIdAndFileHash("alice", hash)).contains(alice);
    assertThat(resumes.findByOwnerIdAndFileHash("bob", hash)).contains(bob);
    assertThat(resumes.findByOwnerIdOrderByUploadedAtDesc("alice")).contains(alice).doesNotContain(bob);
  }

  @Test
  @DisplayName("知识库同内容跨账号不冲突且分类搜索只返回当前账号")
  void knowledgeScope() {
    String hash = UUID.randomUUID().toString();
    asUser("alice");
    KnowledgeBaseEntity alice = knowledge(hash, "Alice note");
    knowledgeBases.saveAndFlush(alice);
    asUser("bob");
    KnowledgeBaseEntity bob = knowledge(hash, "Bob note");
    knowledgeBases.saveAndFlush(bob);
    assertThat(knowledgeBases.searchOwned("alice", "note")).contains(alice).doesNotContain(bob);
    assertThat(knowledgeBases.findOwnedCategories("alice")).containsExactly("alice");
    assertThat(knowledgeBases.findByOwnerIdAndFileHash("bob", hash)).contains(bob);
  }

  @Test
  @DisplayName("所有新增用户范围查询能够由JPA解析执行")
  void queryDefinitions() {
    assertThat(interviews.findByOwnerIdOrderByCreatedAtDesc("nobody")).isEmpty();
    assertThat(interviews.findTop10ByOwnerIdAndSkillIdOrderByCreatedAtDesc("nobody", "java")).isEmpty();
    assertThat(interviews.findTop10ByOwnerIdAndResumeIdAndSkillIdOrderByCreatedAtDesc("nobody", 1L, "java")).isEmpty();
    assertThat(schedules.findByOwnerIdOrderByInterviewTimeAsc("nobody")).isEmpty();
    assertThat(chats.findOwned("nobody")).isEmpty();
  }

  private void asUser(String id) {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(id, id, "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  private ResumeEntity resume(String hash) {
    ResumeEntity entity = new ResumeEntity();
    entity.setFileHash(hash);
    entity.setOriginalFilename("resume.txt");
    entity.setFileSize(10L);
    return entity;
  }

  private KnowledgeBaseEntity knowledge(String hash, String name) {
    KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
    entity.setFileHash(hash);
    entity.setName(name);
    entity.setOriginalFilename("note.txt");
    entity.setCategory(CurrentUser.require().id());
    return entity;
  }
}

