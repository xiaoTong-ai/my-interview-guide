package interview.guide.modules.algorithm.service;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.algorithm.model.AlgorithmDTO;
import interview.guide.modules.algorithm.model.AlgorithmProblemEntity;
import interview.guide.modules.algorithm.model.AlgorithmProgressEntity;
import interview.guide.modules.algorithm.model.AlgorithmSubmissionEntity;
import interview.guide.modules.algorithm.repository.AlgorithmProblemRepository;
import interview.guide.modules.algorithm.repository.AlgorithmProgressRepository;
import interview.guide.modules.algorithm.repository.AlgorithmSubmissionRepository;
import interview.guide.modules.practice.service.QuestionBookStore;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.service.ReviewMaterials;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class AlgorithmService {
  private final AlgorithmStore store;
  private final AlgorithmProblemRepository problems;
  private final AlgorithmProgressRepository progress;
  private final AlgorithmSubmissionRepository submissions;
  private final AlgorithmProperties properties;
  private final AlgorithmJudgeClient judge;
  private final RedisService redis;
  private final ObjectMapper mapper;
  private final QuestionBookStore books;
  private final ReviewMaterials materials;
  private final LlmProviderRegistry models;
  private final StructuredOutputInvoker invoker;
  private final AlgorithmCatalog catalog;

  private String owner() {
    return CurrentUser.require().id();
  }

  public boolean enabled() {
    return properties.isEnabled();
  }

  public AlgorithmDTO.CapabilityResponse capabilities() {
    if (!enabled()) return capability(false, "DISABLED", "判题尚未启用，可以浏览题目和保存草稿。");
    if (properties.getJudgeToken().length() < 32)
      return capability(false, "TOKEN_MISSING", "判题连接配置未完成，可以浏览题目和保存草稿。");
    try {
      if (!"ok".equals(judge.readiness()))
        return capability(false, "SANDBOX_UNAVAILABLE", "判题运行环境暂不可用，请稍后重新检测。");
      return capability(true, "READY", "判题服务已就绪");
    } catch (Exception error) {
      log.debug("判题就绪检查失败", error);
      return capability(false, "OFFLINE", "无法连接判题服务，请稍后重新检测。");
    }
  }

  private AlgorithmDTO.CapabilityResponse capability(boolean ready, String status, String message) {
    return new AlgorithmDTO.CapabilityResponse(enabled(), ready, status, message, "JAVA25");
  }

  public AlgorithmDTO.CatalogProgressResponse catalogProgress() {
    return new AlgorithmDTO.CatalogProgressResponse(
        problems.search(owner(), "", "", "ALL", "HOT100", "", PageRequest.of(0, 1)).getTotalElements(),
        problems.search(owner(), "", "", "SOLVED", "HOT100", "", PageRequest.of(0, 1)).getTotalElements(),
        catalog.all().stream().sorted(Comparator.comparingInt(AlgorithmCatalog.Entry::order))
            .map(AlgorithmCatalog.Entry::category).distinct().toList());
  }

  public AlgorithmDTO.ProblemPage list(
      String q, String difficulty, String state, String scope, int page) {
    return list(q, difficulty, state, scope, page, "");
  }

  public AlgorithmDTO.ProblemPage list(
      String q, String difficulty, String state, String scope, int page, String category) {
    var values =
        problems.search(
            owner(), q, difficulty, state, scope, category, PageRequest.of(Math.max(0, page), 20));
    var states =
        progress
            .findByOwnerIdAndProblemIdIn(
                owner(), values.map(AlgorithmProblemEntity::getId).toList())
            .stream()
            .collect(Collectors.toMap(AlgorithmProgressEntity::getProblemId, Function.identity()));
    return new AlgorithmDTO.ProblemPage(
        values.map(p -> view(p, states.get(p.getId()), false)).toList(), values.getTotalElements());
  }

  public AlgorithmDTO.ProblemResponse get(String id) {
    var p = store.problem(id, owner());
    return view(p, progress.findById(AlgorithmStore.progressId(owner(), id)).orElse(null), true);
  }

  private AlgorithmDTO.ProgressResponse state(AlgorithmProgressEntity g, boolean draft) {
    return g == null
        ? new AlgorithmDTO.ProgressResponse("", 0, false, false, "TODO")
        : new AlgorithmDTO.ProgressResponse(
            draft ? g.getDraft() : "", g.getRevision(), g.isFavorite(), g.isWeak(), g.getMastery());
  }

  private AlgorithmDTO.ProblemResponse view(
      AlgorithmProblemEntity p, AlgorithmProgressEntity g, boolean detail) {
    return new AlgorithmDTO.ProblemResponse(
        p.getId(),
        p.getVersion(),
        p.getTitle(),
        p.getDifficulty(),
        p.getTags(),
        detail ? p.getDescription() : null,
        detail ? p.getStarter() : null,
        detail
            ? mapper.readValue(
                p.getSamplesJson(), new TypeReference<List<AlgorithmDTO.CaseDTO>>() {})
            : List.of(),
        p.getSource(),
        p.getLicense(),
        p.isPublished(),
        owner().equals(p.getOwnerId()),
        state(g, detail),
        catalog.find(p.getId()) == null ? "STDIO" : "METHOD",
        catalog.find(p.getId()) == null ? null : catalog.find(p.getId()).category(),
        catalog.find(p.getId()) == null ? null : catalog.find(p.getId()).number());
  }

  public AlgorithmDTO.ProgressResponse save(String id, AlgorithmDTO.ProgressRequest request) {
    return redis.executeWithLock(
        "algorithm:progress:" + AlgorithmStore.progressId(owner(), id),
        3,
        10,
        TimeUnit.SECONDS,
        () -> state(store.saveProgress(id, owner(), request), true));
  }

  public AlgorithmDTO.SubmissionResponse submit(String id, AlgorithmDTO.SubmitRequest request) {
    if (!enabled()) throw AlgorithmStore.bad("判题服务尚未启用，可先保存代码草稿");
    String key =
        redis.executeWithLock(
            "algorithm:capacity",
            3,
            10,
            TimeUnit.SECONDS,
            () -> store.submit(id, owner(), request));
    return submission(key);
  }

  public AlgorithmDTO.SubmissionResponse submission(String id) {
    return response(store.submission(id, owner()));
  }

  private AlgorithmDTO.SubmissionResponse response(AlgorithmSubmissionEntity s) {
    return new AlgorithmDTO.SubmissionResponse(
        s.getId(),
        s.getProblemId(),
        s.getProblemVersion(),
        s.getCode(),
        s.getMode(),
        s.getStatus(),
        s.getPassed(),
        s.getTotal(),
        "RUN".equals(s.getMode()) ? s.getOutput() : null,
        "RUN".equals(s.getMode())
                || "COMPILE_ERROR".equals(s.getStatus())
                || "SYSTEM_ERROR".equals(s.getStatus())
            ? s.getDiagnostic()
            : null,
        s.getCreatedAt());
  }

  public List<AlgorithmDTO.SubmissionResponse> history(String id) {
    store.problem(id, owner());
    return submissions
        .findByOwnerIdAndProblemIdOrderByCreatedAtDesc(owner(), id, PageRequest.of(0, 100))
        .stream()
        .map(this::response)
        .toList();
  }

  public void cancel(String id) {
    store.cancel(id, owner());
  }

  public void clear(String id) {
    redis.executeWithLock(
        "algorithm:capacity",
        3,
        10,
        TimeUnit.SECONDS,
        () ->
            redis.executeWithLock(
                "algorithm:progress:" + AlgorithmStore.progressId(owner(), id),
                3,
                10,
                TimeUnit.SECONDS,
                () -> {
                  store.clear(id, owner());
                  return true;
                }));
  }

  public AlgorithmDTO.SolutionResponse solution(String id) {
    var p = store.problem(id, owner());
    boolean submitted =
        submissions
            .findByOwnerIdAndProblemIdOrderByCreatedAtDesc(owner(), id, PageRequest.of(0, 100))
            .stream()
            .anyMatch(
                s ->
                    "SUBMIT".equals(s.getMode())
                        && !AlgorithmStore.ACTIVE.contains(s.getStatus())
                        && !List.of("SYSTEM_ERROR", "CANCELLED").contains(s.getStatus()));
    if (!submitted) throw AlgorithmStore.bad("请先完成一次正式提交后再查看参考解");
    return new AlgorithmDTO.SolutionResponse(p.getReferenceCode(), p.getExplanation());
  }

  public String create(AlgorithmDTO.ProblemRequest request) {
    if (!enabled()) throw AlgorithmStore.bad("判题服务尚未启用，不能验证或保存题目");
    if (request.published() && !"ADMIN".equals(CurrentUser.require().role()))
      throw AlgorithmStore.bad("只有管理员可以发布公共题");
    // Validation always executes the reference code; LLM output is never a publication gate.
    try {
      for (var c :
          Stream.concat(request.samples().stream(), request.tests().stream()).distinct().toList()) {
        var compiled = judge.compile(request.referenceCode());
        if (!"READY".equals(compiled.status())) throw AlgorithmStore.bad("参考解无法编译或判题服务不可用");
        try {
          var run = judge.run(compiled.id(), c.input());
          if (!"OK".equals(run.status())
              || !AlgorithmWorker.normalize(run.output())
                  .equals(AlgorithmWorker.normalize(c.output())))
            throw AlgorithmStore.bad("参考解未通过全部用例，不能保存题目");
        } finally {
          try {
            judge.close(compiled.id());
          } catch (Exception error) {
            log.warn("参考解容器等待自动清理", error);
          }
        }
      }
    } catch (BusinessException error) {
      throw error;
    } catch (Exception error) {
      log.warn("算法题参考解验证服务失败", error);
      throw AlgorithmStore.bad("判题服务暂不可用，题目尚未保存，请稍后重试");
    }
    return store.create(request, owner());
  }

  public String collect(String id) {
    var p = store.problem(id, owner());
    return redis.executeWithLock(
        "algorithm:book:" + AlgorithmStore.progressId(owner(), id),
        3,
        10,
        TimeUnit.SECONDS,
        () ->
            books.collectAlgorithm(
                p.getId(), p.getTitle(), p.getDescription(), p.getTags(), owner()));
  }

  public List<Source> materials(String id, AlgorithmDTO.MaterialsRequest request) {
    var p = store.problem(id, owner());
    return materials.search(p.getTitle() + " " + p.getTags(), request.knowledgeBaseIds(), owner());
  }

  public Source source(String id, AlgorithmDTO.OpenSourceRequest request) {
    return materials(id, new AlgorithmDTO.MaterialsRequest(request.knowledgeBaseIds())).stream()
        .filter(
            s ->
                request.chunkId().equals(s.chunkId())
                    && request.documentVersion().equals(s.documentVersion()))
        .findFirst()
        .orElseThrow(() -> AlgorithmStore.bad("资料已失效或正在更新，请重新检索"));
  }

  public record Advice(String text) {}

  public AlgorithmDTO.AdviceResponse advice(String id, AlgorithmDTO.AdviceRequest request)
      throws IOException {
    var p = store.problem(id, owner());
    if (request.level() < 1 || request.level() > 3) throw AlgorithmStore.bad("提示等级必须为 1–3");
    String verdict = "尚未提交";
    if (request.submissionId() != null) {
      var s = store.submission(request.submissionId(), owner());
      if (!id.equals(s.getProblemId())) throw AlgorithmStore.missing();
      verdict =
          request.code().equals(s.getCode())
              ? s.getStatus() + " " + s.getPassed() + "/" + s.getTotal()
              : "当前代码未经判题；已修改，旧提交结果不代表当前代码";
    }
    var converter = new BeanOutputConverter<>(Advice.class);
    String prompt =
        new ClassPathResource("prompts/algorithm-advice.st")
            .getContentAsString(StandardCharsets.UTF_8);
    var result =
        invoker.invoke(
            models.getChatClientOrDefault(null),
            prompt + "\n" + converter.getFormat(),
            mapper.writeValueAsString(
                Map.of(
                    "problem",
                    p.getDescription(),
                    "code",
                    request.code(),
                    "level",
                    request.level(),
                    "verdict",
                    verdict)),
            converter,
            ErrorCode.INTERVIEW_EVALUATION_FAILED,
            "算法辅导暂不可用",
            "algorithm-advice",
            log);
    if (result == null
        || result.text() == null
        || result.text().isBlank()
        || result.text().length() > 10000) throw AlgorithmStore.bad("算法辅导结果无效，请重试");
    return new AlgorithmDTO.AdviceResponse(result.text(), "AI 辅导仅供参考；代码正确性以真实判题结果为准");
  }
}
