package interview.guide.common.security;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.ResourceAccessService.Resource;
import interview.guide.modules.knowledgebase.model.QueryRequest;
import interview.guide.modules.knowledgebase.model.RagChatDTO;
import interview.guide.modules.knowledgebase.model.CreateKnowledgeBaseInterviewRequest;
import interview.guide.modules.voiceinterview.dto.CreateSessionRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResourceAccessServiceTest {
  private ResourceAccessService access;
  private HandlerInterceptor interceptor;

  @BeforeEach
  void setup() {
    var source = new DriverManagerDataSource("jdbc:h2:mem:owners;DB_CLOSE_DELAY=-1", "sa", "");
    var jdbc = new JdbcTemplate(source);
    jdbc.execute("DROP ALL OBJECTS");
    for (String table : List.of("resumes", "knowledge_bases", "voice_interview_sessions",
        "rag_chat_sessions", "interview_schedule")) {
      jdbc.execute("CREATE TABLE " + table + " (id BIGINT PRIMARY KEY, owner_id VARCHAR(36))");
      jdbc.update("INSERT INTO " + table + " VALUES (1, 'alice'), (2, 'bob'), (3, NULL)");
    }
    jdbc.execute("CREATE TABLE interview_sessions (session_id VARCHAR(36), owner_id VARCHAR(36))");
    jdbc.update("INSERT INTO interview_sessions VALUES ('own', 'alice'), ('other', 'bob')");
    jdbc.execute("CREATE TABLE knowledge_base_questions (id BIGINT, knowledge_base_id BIGINT)");
    jdbc.update("INSERT INTO knowledge_base_questions VALUES (10, 1), (20, 2)");
    access = new ResourceAccessService(new NamedParameterJdbcTemplate(source));
    var registry = new Registry();
    new ResourceAccessConfiguration(access).addInterceptors(registry);
    interceptor = (HandlerInterceptor) registry.entries().getFirst();
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity("alice", "alice", "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  @AfterEach
  void clear() { RequestContextHolder.resetRequestAttributes(); }

  @Test
  @DisplayName("根资源只允许所有者访问且历史无归属数据保持隔离")
  void isolateRoots() {
    for (Resource type : List.of(Resource.RESUME, Resource.KNOWLEDGE_BASE,
        Resource.VOICE, Resource.CHAT, Resource.SCHEDULE)) {
      assertThatCode(() -> access.require(type, 1L)).doesNotThrowAnyException();
      assertThatThrownBy(() -> access.require(type, 2L)).isInstanceOf(BusinessException.class);
      assertThatThrownBy(() -> access.require(type, 3L)).isInstanceOf(BusinessException.class);
      assertThatThrownBy(() -> access.require(type, 99L)).isInstanceOf(BusinessException.class);
    }
    assertThatCode(() -> access.require(Resource.INTERVIEW, "own")).doesNotThrowAnyException();
    assertThatThrownBy(() -> access.require(Resource.INTERVIEW, "other")).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("知识库批量引用与独立题目通过父知识库校验")
  void batchAndQuestions() {
    assertThatCode(() -> access.requireAll(Resource.KNOWLEDGE_BASE, List.of(1L, 1L))).doesNotThrowAnyException();
    assertThatThrownBy(() -> access.requireAll(Resource.KNOWLEDGE_BASE, List.of(1L, 2L)))
        .isInstanceOf(BusinessException.class);
    assertThatCode(() -> access.require(Resource.QUESTION, 10L)).doesNotThrowAnyException();
    assertThatThrownBy(() -> access.require(Resource.QUESTION, 20L)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("详情下载导出评估与聊天入口在执行控制器前拒绝跨账号ID")
  void routeGuard() {
    Map<String, Map<String, String>> paths = Map.of(
        "/api/resumes/2/export", Map.of("id", "2"),
        "/api/knowledgebase/2/download", Map.of("id", "2"),
        "/api/knowledgebase/questions/20", Map.of("questionId", "20"),
        "/api/voice-interview/sessions/2/evaluation", Map.of("sessionId", "2"),
        "/api/interview/sessions/other/details", Map.of("sessionId", "other"),
        "/api/rag-chat/sessions/2/messages/stream", Map.of("sessionId", "2"),
        "/api/interview-schedule/2", Map.of("id", "2"),
        "/api/interview/sessions/unfinished/2", Map.of("resumeId", "2"));
    paths.forEach((path, vars) -> {
      var request = new MockHttpServletRequest("GET", path);
      request.setServletPath(path);
      request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
      assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()))
          .isInstanceOf(BusinessException.class);
    });
  }

  @Test
  @DisplayName("普通用户不能通过根地址新增平台模型")
  void adminRootGuard() {
    var request = new MockHttpServletRequest("POST", "/api/llm-provider");
    request.setServletPath("/api/llm-provider");
    assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("矩阵参数不能绕过资源和管理员权限校验")
  void matrixParametersCannotBypassGuard() {
    var request = new MockHttpServletRequest("GET", "/api/resumes;ignored/2/detail");
    request.setServletPath("/api/resumes;ignored/2/detail");
    request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/resumes/{id}/detail");
    request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("id", "2"));
    assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse(), new Object()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("查询聊天和面试创建请求不能引用其他账号材料")
  void bodyReferencesAreAuthorized() {
    var advice = new ResourceRequestAdvice(access);
    var voice = new CreateSessionRequest();
    voice.setResumeId(2L);
    List<Object> bodies = List.of(
        new QueryRequest(List.of(1L, 2L), "缓存"),
        new RagChatDTO.CreateSessionRequest(List.of(2L), "test"),
        new RagChatDTO.UpdateKnowledgeBasesRequest(List.of(2L)),
        new CreateKnowledgeBaseInterviewRequest(2L, null, "mid", 5, 1, null),
        voice);
    for (Object body : bodies) {
      assertThatThrownBy(() -> advice.afterBodyRead(body, null, null, null, null))
          .isInstanceOf(BusinessException.class);
    }
    assertThatCode(() -> advice.afterBodyRead(new QueryRequest(List.of(1L), "缓存"),
        null, null, null, null)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("相同创建请求按用户产生不同幂等键")
  void userScopedKeys() {
    String alice = CurrentUser.scopeKey("request-12345");
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity("bob", "bob", "USER", 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    assertThat(CurrentUser.scopeKey("request-12345")).hasSize(64).isNotEqualTo(alice);
  }

  private static class Registry extends InterceptorRegistry {
    List<Object> entries() { return getInterceptors(); }
  }
}

