package interview.guide.modules.algorithm.service;

import interview.guide.modules.algorithm.model.AlgorithmDTO.CaseDTO;
import interview.guide.modules.algorithm.repository.AlgorithmProblemRepository;
import interview.guide.modules.algorithm.repository.AlgorithmSubmissionRepository;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class AlgorithmWorker {
  private final AlgorithmStore store;
  private final AlgorithmSubmissionRepository submissions;
  private final AlgorithmProblemRepository problems;
  private final AlgorithmJudgeClient judge;
  private final AlgorithmProperties properties;
  private final ObjectMapper mapper;
  private final AlgorithmCatalog catalog;
  private final AlgorithmOutputChecker checker;
  private final ThreadPoolExecutor pool =
      new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1));

  @Scheduled(fixedDelay = 2000)
  public void scan() {
    if (properties.isEnabled() && pool.getActiveCount() == 0 && pool.getQueue().isEmpty())
      pool.execute(
          () -> {
            for (String id : submissions.pending(Instant.now(), PageRequest.of(0, 10))) process(id);
          });
  }

  public void process(String id) {
    var s = store.claim(id);
    if (s == null) return;
    int total = 0;
    int passed = 0;
    try {
      var p = problems.findById(s.getProblemId()).orElseThrow(AlgorithmStore::missing);
      List<CaseDTO> cases =
          "SUBMIT".equals(s.getMode())
              ? Stream.concat(
                      mapper
                          .readValue(p.getSamplesJson(), new TypeReference<List<CaseDTO>>() {})
                          .stream(),
                      mapper
                          .readValue(p.getTestsJson(), new TypeReference<List<CaseDTO>>() {})
                          .stream())
                  .distinct()
                  .toList()
              : s.getInput() != null
                  ? List.of(new CaseDTO(s.getInput(), ""))
                  : mapper.readValue(p.getSamplesJson(), new TypeReference<List<CaseDTO>>() {});
      total = cases.size();
      if (cases.isEmpty()) throw AlgorithmStore.bad("题目没有可执行测试");
      if (!store.update(id, s.getToken(), "COMPILING", passed, cases.size(), null, null)) return;
      var compile = judge.compile(catalog.executable(p.getId(), s.getCode()));
      if (!"READY".equals(compile.status())) {
        store.update(
            id,
            s.getToken(),
            valid(compile.status()),
            passed,
            cases.size(),
            null,
            compile.diagnostic());
        return;
      }
      try {
        for (var c : cases) {
          if (!store.update(id, s.getToken(), "RUNNING", passed, cases.size(), null, null)) return;
          var run = judge.run(compile.id(), c.input());
          if (!"OK".equals(run.status())) {
            store.update(
                id,
                s.getToken(),
                valid(run.status()),
                passed,
                cases.size(),
                run.output(),
                run.diagnostic());
            return;
          }
          if (("RUN".equals(s.getMode()) && s.getInput() != null)
              || checker.matches(p.getId(), c.input(), run.output(), c.output())) passed++;
          else {
            store.update(id, s.getToken(), "WRONG_ANSWER", passed, cases.size(), run.output(), "");
            return;
          }
          store.update(
              id,
              s.getToken(),
              passed == cases.size()
                  ? ("RUN".equals(s.getMode()) ? "RUN_COMPLETED" : "ACCEPTED")
                  : "RUNNING",
              passed,
              cases.size(),
              run.output(),
              "");
        }
      } finally {
        try {
          judge.close(compile.id());
        } catch (Exception error) {
          log.warn("判题容器等待租约回收", error);
        }
      }
    } catch (Exception error) {
      log.warn("算法判题失败: {}", id, error);
      store.update(id, s.getToken(), "SYSTEM_ERROR", passed, total, null, "判题服务连接或请求失败，请确认判题服务与 Docker 已启动后重试");
    }
  }

  private String valid(String state) {
    return Set.of("COMPILE_ERROR", "TIME_LIMIT", "MEMORY_LIMIT", "OUTPUT_LIMIT", "RUNTIME_ERROR")
            .contains(state)
        ? state
        : "SYSTEM_ERROR";
  }

  static String normalize(String value) {
    return value == null ? "" : value.replace("\r\n", "\n").stripTrailing();
  }

  @PreDestroy
  public void close() {
    pool.shutdownNow();
  }
}
