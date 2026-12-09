package interview.guide.modules.review.service;

import interview.guide.common.security.CurrentUser;
import interview.guide.modules.llmprovider.service.LlmProviderConfigService;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.EvaluateRequest;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Report;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.model.ReviewDTO.Speech;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReviewService implements DisposableBean {
  private final ReviewSources sources;
  private final ReviewStore store;
  private final ReviewEvaluationRepository evaluations;
  private final ReviewModel model;
  private final ReviewSpeech speech;
  private final ReviewMaterials materials;
  private final LlmProviderConfigService providers;
  private final ObjectMapper mapper;
  private final Set<String> queued = ConcurrentHashMap.newKeySet();
  private final ThreadPoolExecutor worker = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(32), runnable -> {
        var thread = new Thread(runnable, "review-analysis");
        thread.setDaemon(true);
        return thread;
      });

  public Report report(String kind, String id) {
    String owner = CurrentUser.require().id();
    var questions = sources.questions(kind, id, owner);
    var rows = store.versions(kind, id);
    Map<String, Analysis> parsed = rows.stream().filter(r -> r.getResultJson() != null)
        .collect(Collectors.toMap(r -> r.getId(), r -> mapper.readValue(r.getResultJson(), Analysis.class)));
    var current = materials.current(parsed.values().stream().flatMap(a -> a.sources().stream())
        .map(Source::knowledgeBaseId).toList(), owner);
    var versions = rows.stream().map(row -> {
      var a = parsed.get(row.getId());
      if (a != null) a = new Analysis(a.contentStatus(), a.content(), a.speech(), a.materialsStatus(),
          a.sources().stream().map(s -> materials.refresh(s, current)).toList(), a.materialsNote());
      return store.response(row, a);
    }).toList();
    return new Report(kind, id, questions, versions);
  }

  public Version evaluate(String kind, String id, String key, EvaluateRequest request) {
    String owner = CurrentUser.require().id();
    sources.requireParent(kind, id, owner, false);
    materials.requireOwned(request.knowledgeBaseIds(), owner);
    String evaluationId = store.create(kind, id, key, owner, request);
    dispatch(evaluationId);
    var row = evaluations.findById(evaluationId).orElseThrow(ReviewSources::notFound);
    return store.response(row, null);
  }

  public Source source(String evaluationId, int index) {
    var row = evaluations.findById(evaluationId).orElseThrow(ReviewSources::notFound);
    if (!CurrentUser.require().id().equals(row.getOwnerId())) throw ReviewSources.notFound();
    store.requireLive(row);
    if (row.getResultJson() == null) throw ReviewSources.notFound();
    var result = mapper.readValue(row.getResultJson(), Analysis.class);
    if (index < 0 || index >= result.sources().size()) throw ReviewSources.notFound();
    var source = result.sources().get(index);
    return materials.refresh(source, materials.current(List.of(source.knowledgeBaseId()), row.getOwnerId()));
  }

  @Scheduled(fixedDelayString = "${app.review.scan-ms:3000}")
  public void scan() {
    evaluations.findDue(Instant.now(), PageRequest.of(0, 20)).forEach(this::dispatch);
  }

  private void dispatch(String id) {
    if (!queued.add(id)) return;
    try {
      worker.execute(() -> {
        try { process(id); }
        catch (RuntimeException e) { log.error("处理复盘任务失败: {}", id, e); }
        finally { queued.remove(id); }
      });
    } catch (RejectedExecutionException e) {
      queued.remove(id);
      log.debug("复盘队列已满，等待持久化任务扫描: {}", id);
    }
  }

  private void process(String id) {
    var row = store.claim(id);
    if (row == null) return;
    String provider = null;
    String modelName = null;
    try {
      Question question = mapper.readValue(row.getQuestionJson(), Question.class);
      Assessment content = null;
      String contentError = null;
      try {
        provider = question.provider() == null || question.provider().isBlank()
            ? providers.getDefaultProvider().defaultProvider() : question.provider();
        modelName = providers.getProvider(provider).model();
        content = model.evaluate(question, row.getEvaluatedAnswer(), provider);
      }
      catch (RuntimeException e) {
        log.warn("本题内容复盘失败，不生成分数: {}", id, e);
        contentError = "内容分析失败或证据不足，本次无评分，可重新评估";
      }
      Speech expression;
      try { expression = speech.analyze(question, row.getVoiceSessionId()); }
      catch (RuntimeException e) {
        log.warn("本题表达分析失败: {}", id, e);
        expression = new Speech("FAILED", "表达分析失败，原始问答仍可查看", null, null,
            null, null, null, null, List.of(), List.of());
      }
      List<Long> kbIds = mapper.readValue(row.getKnowledgeBaseIdsJson(), new TypeReference<>() {});
      List<Source> references = List.of();
      String materialStatus = kbIds.isEmpty() ? "NOT_SELECTED" : "EMPTY";
      String note = kbIds.isEmpty() ? "选择个人知识库后可检索原文资料" : "个人知识库中暂无相关资料";
      if (!kbIds.isEmpty()) {
        try {
          String query = question.question() + (content == null ? "" : content.weaknesses().stream()
              .map(f -> f.missingPoint() == null ? "" : f.missingPoint()).collect(Collectors.joining(" ")));
          references = materials.search(query, kbIds, row.getOwnerId());
          if (!references.isEmpty()) { materialStatus = "COMPLETE"; note = "引用来自本次检索的原文，打开时重新校验"; }
        } catch (RuntimeException e) {
          log.warn("复盘资料检索失败: {}", id, e);
          materialStatus = "FAILED";
          note = "资料检索失败或所选资料已失效，可重新选择知识库并重评";
        }
      }
      store.save(id, row.getTaskToken(), provider, modelName,
          new Analysis(content == null ? "FAILED" : "COMPLETE", content, expression, materialStatus, references, note), contentError);
    } catch (RuntimeException e) {
      log.error("复盘任务未完成: {}", id, e);
      store.save(id, row.getTaskToken(), provider, modelName, null, "复盘服务暂不可用，原始回答已保留，可重试");
    }
  }

  @Override
  public void destroy() throws InterruptedException {
    worker.shutdown();
    if (!worker.awaitTermination(10, TimeUnit.SECONDS)) worker.shutdownNow();
  }
}
