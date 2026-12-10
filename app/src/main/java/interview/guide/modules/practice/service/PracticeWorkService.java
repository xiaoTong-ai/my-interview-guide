package interview.guide.modules.practice.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.file.RecordingStorage;
import interview.guide.modules.llmprovider.service.LlmProviderConfigService;
import interview.guide.modules.practice.model.PracticeAttemptEntity;
import interview.guide.modules.practice.model.PracticeDTO.CollectRequest;
import interview.guide.modules.practice.model.PracticeDTO.Comparison;
import interview.guide.modules.practice.repository.PracticeAttemptRepository;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.model.ReviewDTO.Speech;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import interview.guide.modules.review.service.ReviewMaterials;
import interview.guide.modules.review.service.ReviewModel;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Comparator;
import java.util.Objects;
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
public class PracticeWorkService implements DisposableBean {
  private final PracticeAttemptRepository attempts;
  private final ReviewEvaluationRepository reviews;
  private final QuestionBookStore books;
  private final PracticeStore store;
  private final PracticeAudioFiles files;
  private final RecordingStorage storage;
  private final PracticeTranscriber transcriber;
  private final ReviewModel model;
  private final ReviewMaterials materials;
  private final LlmProviderConfigService providers;
  private final PracticeComparison comparison;
  private final ObjectMapper mapper;
  private final Set<String> queued = ConcurrentHashMap.newKeySet();
  private volatile long lastSweep;
  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(32), runnable -> {
        var thread = new Thread(runnable, "practice-work"); thread.setDaemon(true); return thread;
      });

  @Scheduled(fixedDelayString = "${app.practice.scan-ms:3000}")
  public void scan() {
    attempts.due(Instant.now(), PageRequest.of(0, 20)).forEach(this::dispatch);
    reviews.collectionCandidates(PageRequest.of(0, 10)).forEach(id -> enqueue("collect-" + id, () -> collect(id)));
    if (System.currentTimeMillis() - lastSweep > TimeUnit.HOURS.toMillis(1)) {
      lastSweep = System.currentTimeMillis(); enqueue("cleanup-staging", this::cleanupStaging);
    }
  }

  private void cleanupStaging() {
    var ids = files.oldIds();
    if (ids.isEmpty()) return;
    var keep = attempts.findByAudioIdIn(ids).stream().filter(a -> !List.of("SAVED", "DELETED", "DELETE_PENDING").contains(a.getAudioStatus()))
        .map(PracticeAttemptEntity::getAudioId).collect(Collectors.toSet());
    ids.stream().filter(id -> !keep.contains(id)).forEach(files::delete);
  }

  public void dispatch(String id) { enqueue(id, () -> process(id)); }
  private void enqueue(String key, Runnable work) {
    if (!queued.add(key)) return;
    try {
      executor.execute(() -> {
        try { work.run(); }
        catch (RuntimeException e) { log.error("单题练习后台任务失败: {}", key, e); }
        finally { queued.remove(key); }
      });
    } catch (RejectedExecutionException e) { queued.remove(key); log.debug("练习队列已满，任务等待下次扫描: {}", key); }
  }

  private void collect(String id) {
    var row = reviews.findById(id).orElse(null);
    if (row == null) return;
    try {
      books.collect(new CollectRequest(row.getTextSessionId() != null ? "TEXT" : "VOICE",
          row.getTextSessionId() != null ? row.getTextSessionId() : row.getVoiceSessionId().toString(), row.getQuestionKey(), id), row.getOwnerId(), true);
      books.handled(id);
    } catch (BusinessException e) {
      if (e.getCode() == ErrorCode.NOT_FOUND.getCode()) books.handled(id);
      else throw e;
    }
  }

  private void process(String id) {
    var work = store.claim(id);
    if (work == null) return;
    if ("EVALUATE".equals(work.getTaskKind())) { evaluate(work); return; }
    try {
      switch (work.getTaskKind()) {
        case "UPLOAD" -> {
          storage.upload(objectKey(work), files.path(work.getAudioId()));
          store.mediaResult(id, work.getTaskToken(), true, null, null);
        }
        case "ASR" -> {
          byte[] wav = Files.isRegularFile(files.path(work.getAudioId()))
              ? Files.readAllBytes(files.path(work.getAudioId())) : storage.download(objectKey(work));
          var result = transcriber.transcribe(work.getId(), wav);
          store.mediaResult(id, work.getTaskToken(), result.complete(), result.text(), result.error());
          files.delete(work.getAudioId());
        }
        case "DELETE" -> {
          storage.delete(objectKey(work)); files.delete(work.getAudioId());
          store.mediaResult(id, work.getTaskToken(), true, null, null);
        }
        default -> throw new BusinessException(ErrorCode.INTERNAL_ERROR, "未知练习任务");
      }
    } catch (Exception e) {
      log.warn("练习录音或转写任务失败: {} / {}", id, work.getTaskKind(), e);
      store.mediaResult(id, work.getTaskToken(), false, null, "处理失败，原始回答与已保存录音保留，可重试");
    }
  }

  private void evaluate(PracticeAttemptEntity work) {
    String provider = null, modelName = null;
    try {
      var entry = books.require(work.getEntryId(), work.getOwnerId(), false);
      var question = mapper.readValue(entry.getQuestionJson(), Question.class);
      Assessment assessment = null;
      String error = null;
      try {
        provider = question.provider() == null || question.provider().isBlank() ? providers.getDefaultProvider().defaultProvider() : question.provider();
        modelName = providers.getProvider(provider).model();
        List<Question> context = mapper.readValue(entry.getContextJson(), new TypeReference<>() {});
        assessment = model.evaluate(question, work.getAnswer(), provider, context.stream().filter(q -> !q.key().equals(question.key()))
            .map(q -> q.question() + "\n原面试回答：" + Objects.toString(q.answer(), "未作答")).collect(Collectors.joining("\n\n")));
      } catch (RuntimeException e) { log.warn("练习内容评估失败: {}", work.getId(), e); error = "内容评估失败或证据不足，不生成分数，可重试"; }
      List<Long> ids = mapper.readValue(work.getKnowledgeBaseIdsJson(), new TypeReference<>() {});
      List<Source> references = List.of();
      String materialStatus = ids.isEmpty() ? "NOT_SELECTED" : "EMPTY";
      String materialNote = ids.isEmpty() ? "选择个人知识库可检索学习资料" : "个人知识库中暂无相关资料";
      try {
        if (!ids.isEmpty()) references = materials.search(question.question(), ids, work.getOwnerId());
        if (!references.isEmpty()) { materialStatus = "COMPLETE"; materialNote = "资料来自本次检索，打开时重新校验"; }
      } catch (RuntimeException e) { log.warn("练习资料检索失败: {}", work.getId(), e); materialStatus = "FAILED"; materialNote = "资料检索失败，可在题目资料区重新检索"; }
      long chars = work.getOriginalTranscript() == null ? 0 : work.getOriginalTranscript().codePoints().filter(Character::isLetterOrDigit).count();
      Double rate = "VOICE".equals(work.getMode()) && "COMPLETED".equals(work.getAsrStatus()) && work.getAudioDurationMs() > 0 && chars > 0
          ? Math.round(chars * 600000.0 / work.getAudioDurationMs()) / 10.0 : null;
      var speech = new Speech("VOICE".equals(work.getMode()) ? "PARTIAL" : "UNAVAILABLE",
          "整段语速按原始转写字符数与录音时长计算，包含静音；没有可靠词级时间戳和填充词标记，停顿、有效发声与口头禅总数不可评估。",
          null, "VOICE".equals(work.getMode()) ? work.getAudioDurationMs() : null, rate, null, null, null, List.of(), List.of());
      Comparison compared = null;
      String comparisonStatus = "NOT_AVAILABLE";
      Version before = entry.getBaselineJson() == null ? firstValid(work) : mapper.readValue(entry.getBaselineJson(), Version.class);
      if (assessment != null && before != null && before.analysis() != null && before.analysis().content() != null) {
        if (before.analysis().content().weaknesses().isEmpty()) {
          comparisonStatus = "NO_WEAK_POINTS";
        } else try {
          compared = comparison.compare(before, work.getAnswer(), provider);
          comparisonStatus = "COMPLETED";
        } catch (RuntimeException e) { log.warn("练习对比不可用，不影响本次评分: {}", work.getId(), e); comparisonStatus = "FAILED"; }
      }
      store.evaluationResult(work.getId(), work.getTaskToken(), provider, modelName,
          new Analysis(assessment == null ? "FAILED" : "COMPLETE", assessment, speech, materialStatus, references, materialNote), comparisonStatus, compared, error);
    } catch (RuntimeException e) {
      log.error("练习评估未完成: {}", work.getId(), e);
      store.evaluationResult(work.getId(), work.getTaskToken(), provider, modelName, null, "NOT_AVAILABLE", null, "练习评估暂不可用，可重试");
    }
  }

  private Version firstValid(PracticeAttemptEntity current) {
    return attempts.findByEntryIdOrderByCreatedAtAsc(current.getEntryId()).stream().filter(a -> !a.getId().equals(current.getId())
        && !"DELETED".equals(a.getStatus()) && a.getSubmittedAt() != null && a.getSubmittedAt().isBefore(current.getSubmittedAt()) && a.getAnalysisJson() != null)
        .sorted(Comparator.comparing(PracticeAttemptEntity::getSubmittedAt))
        .map(a -> new Version(a.getId(), "practice", 1, a.getStatus(), a.getAnswer(), false, a.getProvider(), a.getModel(), a.getRuleVersion(),
            a.getCreatedAt(), a.getError(), mapper.readValue(a.getAnalysisJson(), Analysis.class)))
        .filter(v -> v.analysis().content() != null && "COMPLETE".equals(v.analysis().contentStatus())).findFirst().orElse(null);
  }

  public static String objectKey(PracticeAttemptEntity a) { return "practice/" + a.getOwnerId() + "/" + a.getId() + "/" + a.getAudioId() + ".wav"; }
  @Override public void destroy() throws InterruptedException {
    executor.shutdown(); if (!executor.awaitTermination(10, TimeUnit.SECONDS)) executor.shutdownNow();
  }
}
