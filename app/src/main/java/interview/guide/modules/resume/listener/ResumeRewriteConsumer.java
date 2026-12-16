package interview.guide.modules.resume.listener;

import interview.guide.common.async.AbstractStreamConsumer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.log.ErrorLogSanitizer;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.resume.service.ResumeRevisionStore.RewriteJobDTO;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeRewriteException;
import interview.guide.modules.resume.service.ResumeRewriteProperties;
import interview.guide.modules.resume.service.ResumeWorkbenchAiService;
import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.stream.StreamMessageId;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ResumeRewriteConsumer extends AbstractStreamConsumer<RewriteJobDTO> {
  private final ResumeRevisionStore store;
  private final ResumeWorkbenchAiService ai;
  private final ResumeRewriteProperties properties;
  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(4), r -> { var thread = new Thread(r, "resume-rewrite-call"); thread.setDaemon(true); return thread; },
      new ThreadPoolExecutor.AbortPolicy());
  public ResumeRewriteConsumer(RedisService redis, ResumeRevisionStore store,
      ResumeWorkbenchAiService ai, ResumeRewriteProperties properties) {
    super(redis); this.store = store; this.ai = ai; this.properties = properties;
  }
  @PreDestroy public void closeCalls() { executor.shutdownNow(); }
  @Override protected String taskDisplayName() { return "简历局部改写"; }
  @Override protected String completionLogLabel() { return "message handled (business outcome logged separately)"; }
  @Override protected String streamKey() { return AsyncTaskStreamConstants.RESUME_REWRITE_STREAM; }
  @Override protected String groupName() { return AsyncTaskStreamConstants.RESUME_REWRITE_GROUP; }
  @Override protected String consumerPrefix() { return "resume-rewrite-"; }
  @Override protected String threadName() { return "resume-rewrite-consumer"; }
  @Override protected RewriteJobDTO parsePayload(StreamMessageId id, Map<String, String> data) {
    return new RewriteJobDTO(Long.valueOf(data.get(AsyncTaskStreamConstants.FIELD_REVISION_ID)),
        data.get(AsyncTaskStreamConstants.FIELD_REWRITE_TOKEN), Integer.parseInt(data.get(AsyncTaskStreamConstants.FIELD_SUGGESTION_INDEX)),
        data.containsKey("contentId") ? Long.valueOf(data.get("contentId")) : null,
        data.getOrDefault("analysisJson", "").isBlank() ? null : data.get("analysisJson"));
  }
  @Override protected String payloadIdentifier(RewriteJobDTO task) { return "revisionId=" + task.id(); }
  @Override protected boolean shouldSkip(RewriteJobDTO task) { return store.task(task.id()).isEmpty(); }
  @Override protected void markProcessing(RewriteJobDTO task) { }
  @Override protected boolean tryMarkProcessing(RewriteJobDTO task) { return store.claimRewrite(task); }
  @Override protected void processBusiness(RewriteJobDTO task) {
    var snapshot = store.rewriteInput(task);
    if (snapshot.isEmpty()) { store.finishRewrite(task, null, "编辑版本已不存在，请重新生成"); return; }
    var future = executor.submit(() -> ai.rewriteOne(snapshot.get().content(), snapshot.get().analysis(), task.index()));
    try {
      var suggestion = future.get(Math.max(10, properties.getTimeoutSeconds()), TimeUnit.SECONDS);
      store.finishRewrite(task, suggestion, null);
      log.info("Resume rewrite candidate generated and handled: revisionId={}, suggestionIndex={}", task.id(), task.index());
    } catch (TimeoutException e) {
      future.cancel(true); store.finishRewrite(task, null, "生成超时，请重试或自行编辑");
      log.warn("Resume rewrite failed: revisionId={}, suggestionIndex={}, reason=TIMEOUT", task.id(), task.index());
    } catch (InterruptedException e) {
      future.cancel(true); Thread.currentThread().interrupt(); store.finishRewrite(task, null, "生成已中断，请重试");
      log.warn("Resume rewrite failed: revisionId={}, suggestionIndex={}, reason=INTERRUPTED", task.id(), task.index());
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      String reason = cause instanceof ResumeRewriteException rejected ? rejected.reason().name()
          : cause instanceof BusinessException ? "BUSINESS_REJECTED" : "MODEL_CALL_FAILED";
      log.warn("Resume rewrite failed: revisionId={}, suggestionIndex={}, reason={}, error={}", task.id(), task.index(),
          reason, ErrorLogSanitizer.summarize(cause), ErrorLogSanitizer.forLogging(cause));
      store.finishRewrite(task, null, cause instanceof BusinessException ? cause.getMessage() : "生成失败，请重试或自行编辑");
    }
  }
  @Override protected void markCompleted(RewriteJobDTO task) { }
  @Override protected void markFailed(RewriteJobDTO task, String error) { store.finishRewrite(task, null, error); }
  @Override protected void retryMessage(RewriteJobDTO task, int retry) { store.finishRewrite(task, null, "生成失败，请重试"); }
}
