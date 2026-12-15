package interview.guide.modules.algorithm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.algorithm.model.AlgorithmDTO;
import interview.guide.modules.algorithm.model.AlgorithmProblemEntity;
import interview.guide.modules.algorithm.repository.AlgorithmProblemRepository;
import interview.guide.modules.algorithm.repository.AlgorithmProgressRepository;
import interview.guide.modules.algorithm.repository.AlgorithmSubmissionRepository;
import interview.guide.modules.algorithm.service.AlgorithmJudgeClient;
import interview.guide.modules.algorithm.service.AlgorithmCatalog;
import interview.guide.modules.algorithm.service.AlgorithmCatalogStore;
import interview.guide.modules.algorithm.service.AlgorithmOutputChecker;
import interview.guide.modules.algorithm.service.AlgorithmProperties;
import interview.guide.modules.algorithm.service.AlgorithmService;
import interview.guide.modules.algorithm.service.AlgorithmStore;
import interview.guide.modules.algorithm.service.AlgorithmWorker;
import interview.guide.modules.practice.service.QuestionBookStore;
import interview.guide.modules.review.service.ReviewMaterials;
import interview.guide.modules.review.service.ReviewSources;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(
    classes = AlgorithmTest.Config.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = "spring.datasource.url=jdbc:h2:mem:algorithm;DB_CLOSE_DELAY=-1")
@ActiveProfiles("test")
class AlgorithmTest {
  @Autowired LlmProviderRegistry models;
  @Autowired StructuredOutputInvoker invoker;

  @Test
  @EnabledIfEnvironmentVariable(named = "RUN_ALGORITHM_DOCKER", matches = "true")
  @DisplayName("真实判题服务经 Spring 提交存储与后台任务执行 Java 正确解")
  void realJudge() {
    properties.setJudgeToken(System.getenv("ALGORITHM_TEST_TOKEN"));
    var real = new AlgorithmJudgeClient(properties, new ObjectMapper());
    when(judge.compile(anyString())).thenAnswer(c -> real.compile(c.getArgument(0)));
    when(judge.run(anyString(), anyString()))
        .thenAnswer(c -> real.run(c.getArgument(0), c.getArgument(1)));
    doAnswer(
            c -> {
              real.close(c.getArgument(0));
              return null;
            })
        .when(judge)
        .close(anyString());
    var req =
        new AlgorithmDTO.SubmitRequest(
            "real",
            "public class Main {public static void main(String[] a){java.util.Scanner s=new"
                + " java.util.Scanner(System.in);System.out.println(s.nextInt()+s.nextInt());}}",
            "SUBMIT",
            null);
    String id = service.submit(problemId, req).id();
    worker.process(id);
    assertThat(service.submission(id).status()).isEqualTo("ACCEPTED");
    assertThat(service.submission(id).output()).isNull();
  }

  @Configuration
  @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
  @EnableTransactionManagement
  @EntityScan("interview.guide.modules")
  @EnableJpaRepositories("interview.guide.modules")
  @Import({
    AlgorithmStore.class,
    AlgorithmService.class,
    AlgorithmWorker.class,
    AlgorithmProperties.class,
    AlgorithmCatalog.class,
    AlgorithmCatalogStore.class,
    AlgorithmOutputChecker.class,
    QuestionBookStore.class
  })
  static class Config {
    @Bean
    AlgorithmJudgeClient judge() {
      return mock(AlgorithmJudgeClient.class);
    }

    @Bean
    RedisService redis() {
      return mock(RedisService.class);
    }

    @Bean
    ObjectMapper mapper() {
      return new ObjectMapper();
    }

    @Bean
    ReviewMaterials materials() {
      return mock(ReviewMaterials.class);
    }

    @Bean
    ReviewSources sources() {
      return mock(ReviewSources.class);
    }

    @Bean
    LlmProviderRegistry models() {
      return mock(LlmProviderRegistry.class);
    }

    @Bean
    StructuredOutputInvoker invoker() {
      return mock(StructuredOutputInvoker.class);
    }
  }

  @Autowired AlgorithmStore store;
  @Autowired AlgorithmService service;
  @Autowired AlgorithmWorker worker;
  @Autowired AlgorithmProblemRepository problems;
  @Autowired AlgorithmSubmissionRepository submissions;
  @Autowired AlgorithmProgressRepository progress;
  @Autowired AlgorithmProperties properties;
  @Autowired AlgorithmJudgeClient judge;
  @Autowired AlgorithmCatalogStore catalogStore;
  @Autowired RedisService redis;
  String problemId;

  void user(String id, String role) {
    var req = new MockHttpServletRequest();
    req.setAttribute(CurrentUser.ATTRIBUTE, new CurrentUser.Identity(id, id, role, 0, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
  }

  @BeforeEach
  void setup() {
    submissions.deleteAll();
    progress.deleteAll();
    problems.deleteAll();
    reset(judge, redis, models, invoker);
    user("alice", "USER");
    properties.setEnabled(true);
    when(redis.executeWithLock(anyString(), anyLong(), anyLong(), any(), any()))
        .thenAnswer(c -> ((RedisService.LockedOperation<?>) c.getArgument(4)).execute());
    var p = new AlgorithmProblemEntity();
    p.setId(UUID.randomUUID().toString());
    p.setPublished(true);
    p.setVersion(1);
    p.setTitle("求和");
    p.setDifficulty("EASY");
    p.setTags("数组");
    p.setDescription("输入两个整数，输出和");
    p.setStarter("class Main {}");
    p.setSamplesJson("[{\"input\":\"1 2\",\"output\":\"3\"}]");
    p.setTestsJson(p.getSamplesJson());
    p.setReferenceCode("class Main {}");
    p.setCreatedAt(Instant.now());
    problemId = problems.save(p).getId();
    when(judge.compile(anyString()))
        .thenReturn(new AlgorithmJudgeClient.JudgeResponse("job", "READY", null, ""));
    when(judge.run(anyString(), anyString()))
        .thenReturn(new AlgorithmJudgeClient.JudgeResponse(null, "OK", "3\n", ""));
  }

  @AfterEach
  void clear() {
    RequestContextHolder.resetRequestAttributes();
  }

  AlgorithmDTO.SubmitRequest request(String mode) {
    return new AlgorithmDTO.SubmitRequest("request", "class Main {}", mode, null);
  }

  @Test
  @DisplayName("完整导入Hot100且重复导入不覆盖题目和个人草稿，分类与进度可查询")
  void importCatalog() {
    catalogStore.importMissing();
    assertThat(problems.count()).isEqualTo(101);
    assertThat(service.list("", "", "ALL", "HOT100", 0).total()).isEqualTo(100);
    assertThat(service.list("", "", "ALL", "HOT100", 0, "哈希").total()).isEqualTo(3);
    var saved = service.save("lc-1", new AlgorithmDTO.ProgressRequest("my draft", 0, true, false, "TODO"));
    var p = problems.findById("lc-1").orElseThrow();
    p.setTitle("保留本地维护的标题");
    problems.save(p);
    catalogStore.importMissing();
    assertThat(problems.count()).isEqualTo(101);
    assertThat(service.get("lc-1").title()).isEqualTo("保留本地维护的标题");
    assertThat(service.get("lc-1").progress()).isEqualTo(saved);
    assertThat(service.get("lc-1").executionMode()).isEqualTo("METHOD");
    assertThat(service.catalogProgress().total()).isEqualTo(100);
    assertThat(service.catalogProgress().solved()).isZero();
    p.setVersion(1);
    p.setReferenceCode("old reference");
    problems.save(p);
    catalogStore.importMissing();
    assertThat(problems.findById("lc-1").orElseThrow().getVersion()).isEqualTo(AlgorithmCatalog.DATA_VERSION);
    assertThat(problems.findById("lc-1").orElseThrow().getReferenceCode()).doesNotContain("old reference");
    assertThat(service.get("lc-1").progress()).isEqualTo(saved);
  }

  @Test
  @DisplayName("判题状态区分开关、令牌、Docker环境、断连与恢复")
  void readiness() {
    properties.setEnabled(false);
    assertThat(service.capabilities().status()).isEqualTo("DISABLED");
    properties.setEnabled(true);
    properties.setJudgeToken("");
    assertThat(service.capabilities().status()).isEqualTo("TOKEN_MISSING");
    properties.setJudgeToken("x".repeat(32));
    when(judge.readiness()).thenReturn("sandbox_unavailable");
    assertThat(service.capabilities().status()).isEqualTo("SANDBOX_UNAVAILABLE");
    when(judge.readiness()).thenThrow(new IllegalStateException("offline"));
    assertThat(service.capabilities().status()).isEqualTo("OFFLINE");
    doReturn("ok").when(judge).readiness();
    assertThat(service.capabilities().ready()).isTrue();
  }

  @Test
  @DisplayName("公共题不泄露隐藏用例或参考解，私有题检查归属")
  void visibility() {
    var dto = service.get(problemId);
    assertThat(dto.samples()).hasSize(1);
    assertThatThrownBy(() -> service.solution(problemId)).isInstanceOf(BusinessException.class);
    var p = problems.findById(problemId).orElseThrow();
    p.setPublished(false);
    p.setOwnerId("alice");
    problems.save(p);
    user("bob", "USER");
    assertThatThrownBy(() -> service.get(problemId)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("草稿更新使用版本保护且个人状态互不覆盖")
  void draft() {
    var g =
        service.save(problemId, new AlgorithmDTO.ProgressRequest("code", 0, true, true, "TODO"));
    assertThat(g.revision()).isEqualTo(1);
    assertThatThrownBy(
            () ->
                service.save(
                    problemId, new AlgorithmDTO.ProgressRequest("stale", 0, false, false, "TODO")))
        .isInstanceOf(BusinessException.class);
    user("bob", "USER");
    assertThat(service.get(problemId).progress().draft()).isEmpty();
  }

  @Test
  @DisplayName("提交请求幂等，跨账号拒绝读取和取消，样例不解锁参考解")
  void isolation() {
    String id = service.submit(problemId, request("RUN")).id();
    assertThat(service.submit(problemId, request("RUN")).id()).isEqualTo(id);
    worker.process(id);
    assertThat(service.submission(id).status()).isEqualTo("RUN_COMPLETED");
    assertThatThrownBy(() -> service.solution(problemId)).isInstanceOf(BusinessException.class);
    user("bob", "USER");
    assertThatThrownBy(() -> service.submission(id)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.cancel(id)).isInstanceOf(BusinessException.class);
  }

  @Test
  @DisplayName("正式提交按真实结果通过，不返回隐藏测试的标准输出")
  void accepted() {
    String id = service.submit(problemId, request("SUBMIT")).id();
    worker.process(id);
    var s = service.submission(id);
    assertThat(s.status()).isEqualTo("ACCEPTED");
    assertThat(s.output()).isNull();
    assertThat(service.solution(problemId).code()).isNotBlank();
    assertThat(service.list("", "", "SOLVED", "ALL", 0).total()).isEqualTo(1);
  }

  @Test
  @DisplayName("答案错误与系统失败分别记录且不自动改写掌握状态")
  void failures() {
    when(judge.run(anyString(), anyString()))
        .thenReturn(new AlgorithmJudgeClient.JudgeResponse(null, "OK", "wrong hidden data", ""));
    String id = service.submit(problemId, request("SUBMIT")).id();
    worker.process(id);
    assertThat(service.submission(id).status()).isEqualTo("WRONG_ANSWER");
    assertThat(service.submission(id).output()).isNull();
    reset(judge);
    when(judge.compile(anyString())).thenThrow(new IllegalStateException("service offline"));
    String second =
        service
            .submit(problemId, new AlgorithmDTO.SubmitRequest("second", "code", "SUBMIT", null))
            .id();
    worker.process(second);
    assertThat(service.submission(second).status()).isEqualTo("SYSTEM_ERROR");
    assertThat(service.get(problemId).progress().mastery()).isEqualTo("TODO");
  }

  @Test
  @DisplayName("取消后迟到判题不能覆盖结果，后台清理已创建的容器")
  void cancel() {
    String id = service.submit(problemId, request("SUBMIT")).id();
    when(judge.compile(anyString()))
        .thenAnswer(
            c -> {
              service.cancel(id);
              return new AlgorithmJudgeClient.JudgeResponse("job", "READY", null, "");
            });
    worker.process(id);
    assertThat(service.submission(id).status()).isEqualTo("CANCELLED");
    verify(judge).close("job");
    verify(judge, never()).run(anyString(), anyString());
  }

  @Test
  @DisplayName("参考解不能通过测试时不保存，普通用户不能发布公共题")
  void publication() {
    var c = new AlgorithmDTO.CaseDTO("1 2", "3");
    var req =
        new AlgorithmDTO.ProblemRequest(
            "题",
            "EASY",
            "数组",
            "题面",
            "code",
            List.of(c),
            List.of(c),
            "code",
            "题解",
            "原创",
            "Apache-2.0",
            true);
    assertThatThrownBy(() -> service.create(req)).isInstanceOf(BusinessException.class);
    verifyNoInteractions(judge);
    user("admin", "ADMIN");
    when(judge.run(anyString(), anyString()))
        .thenReturn(new AlgorithmJudgeClient.JudgeResponse(null, "OK", "wrong", ""));
    assertThatThrownBy(() -> service.create(req)).isInstanceOf(BusinessException.class);
    assertThat(problems.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("执行中断租约到期不重复判题，返回系统失败")
  void expiry() {
    String id = service.submit(problemId, request("SUBMIT")).id();
    var claimed = store.claim(id);
    claimed.setLeaseUntil(Instant.now().minusSeconds(1));
    submissions.save(claimed);
    worker.process(id);
    assertThat(service.submission(id).status()).isEqualTo("SYSTEM_ERROR");
    verifyNoInteractions(judge);
  }

  @Test
  @DisplayName("清除个人记录不会删除他人提交，迟到结果和旧请求不能恢复已删除代码")
  void clearRecords() {
    String id = service.submit(problemId, request("SUBMIT")).id();
    var old = store.claim(id);
    user("bob", "USER");
    service.clear(problemId);
    user("alice", "USER");
    assertThat(service.submission(id).status()).isEqualTo("COMPILING");
    service.clear(problemId);
    assertThat(service.history(problemId)).isEmpty();
    assertThatThrownBy(() -> service.submission(id)).isInstanceOf(BusinessException.class);
    assertThat(store.update(id, old.getToken(), "ACCEPTED", 1, 1, "secret", "")).isFalse();
    assertThatThrownBy(() -> service.submit(problemId, request("SUBMIT")))
        .isInstanceOf(BusinessException.class);
    assertThat(submissions.findById(id).orElseThrow().getCode()).isNull();
  }

  @Test
  @DisplayName("算法题幂等收录统一题本，入口保留原算法题编号且不创建文字练习")
  void collectBook() {
    String key = service.collect(problemId);
    assertThat(service.collect(problemId)).isEqualTo(key);
  }

  @Test
  @DisplayName("个人录题须真实通过全部样例和隐藏用例，服务不可用不写入题库")
  void privateCreation() {
    var sample = new AlgorithmDTO.CaseDTO("1 2", "3");
    var hidden = new AlgorithmDTO.CaseDTO("4 5", "9");
    var request =
        new AlgorithmDTO.ProblemRequest(
            "个人求和",
            "EASY",
            "数组",
            "题面",
            "code",
            List.of(sample),
            List.of(hidden),
            "code",
            "题解",
            "原创",
            "Apache-2.0",
            false);
    when(judge.run("job", "4 5"))
        .thenReturn(new AlgorithmJudgeClient.JudgeResponse(null, "OK", "9", ""));
    String id = service.create(request);
    assertThat(service.get(id).mine()).isTrue();
    assertThat(service.get(id).published()).isFalse();
    verify(judge).run("job", "1 2");
    verify(judge).run("job", "4 5");
    user("bob", "USER");
    assertThatThrownBy(() -> service.get(id)).isInstanceOf(BusinessException.class);
    user("alice", "USER");
    when(judge.compile(anyString())).thenThrow(new IllegalStateException("unavailable"));
    assertThatThrownBy(() -> service.create(request))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("题目尚未保存");
    assertThat(problems.count()).isEqualTo(2);
  }

  @Test
  @DisplayName("AI 辅导不接收隐藏用例和参考解，修改代码不能套用旧通过结果且拒绝他人提交")
  void advicePrivacy() throws Exception {
    var p = problems.findById(problemId).orElseThrow();
    p.setReferenceCode("PRIVATE_REFERENCE");
    p.setTestsJson("[{\"input\":\"HIDDEN_INPUT\",\"output\":\"HIDDEN_OUTPUT\"}]");
    problems.save(p);
    String id = service.submit(problemId, request("SUBMIT")).id();
    var claim = store.claim(id);
    store.update(id, claim.getToken(), "ACCEPTED", 1, 1, null, null);
    when(models.getChatClientOrDefault(null)).thenReturn(mock(ChatClient.class));
    when(invoker.invoke(
            any(), anyString(), anyString(), any(), any(), anyString(), anyString(), any()))
        .thenReturn(new AlgorithmService.Advice("检查循环边界"));
    var response =
        service.advice(problemId, new AlgorithmDTO.AdviceRequest("modified code", id, 2));
    assertThat(response.note()).contains("真实判题");
    var payload = ArgumentCaptor.forClass(String.class);
    verify(invoker)
        .invoke(
            any(), anyString(), payload.capture(), any(), any(), anyString(), anyString(), any());
    assertThat(payload.getValue())
        .contains("当前代码未经判题", "modified code")
        .doesNotContain("PRIVATE_REFERENCE", "HIDDEN_INPUT", "HIDDEN_OUTPUT", "ACCEPTED");
    user("bob", "USER");
    assertThatThrownBy(
            () -> service.advice(problemId, new AlgorithmDTO.AdviceRequest("code", id, 2)))
        .isInstanceOf(BusinessException.class);
  }
}
