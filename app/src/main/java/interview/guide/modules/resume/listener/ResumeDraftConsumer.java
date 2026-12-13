package interview.guide.modules.resume.listener;

import interview.guide.common.async.AbstractStreamConsumer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeGradingService;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import org.redisson.api.stream.StreamMessageId;
import org.springframework.stereotype.Component;

@Component
public class ResumeDraftConsumer extends AbstractStreamConsumer<ResumeDraftConsumer.TaskDTO> {
  record TaskDTO(Long id, String token) {}
  private final ResumeRevisionStore store;
  private final ResumeGradingService grading;
  private final ResumeDraftProducer producer;
  public ResumeDraftConsumer(RedisService redis, ResumeRevisionStore store,
      ResumeGradingService grading, ResumeDraftProducer producer) {
    super(redis); this.store = store; this.grading = grading; this.producer = producer;
  }
  @Override protected String taskDisplayName() { return "简历草稿分析"; }
  @Override protected String streamKey() { return AsyncTaskStreamConstants.RESUME_DRAFT_STREAM; }
  @Override protected String groupName() { return AsyncTaskStreamConstants.RESUME_DRAFT_GROUP; }
  @Override protected String consumerPrefix() { return "resume-draft-"; }
  @Override protected String threadName() { return "resume-draft-consumer"; }
  @Override protected TaskDTO parsePayload(StreamMessageId messageId, Map<String, String> data) {
    return new TaskDTO(Long.valueOf(data.get(AsyncTaskStreamConstants.FIELD_REVISION_ID)), UUID.randomUUID().toString());
  }
  @Override protected String payloadIdentifier(TaskDTO task) { return "revisionId=" + task.id(); }
  @Override protected boolean shouldSkip(TaskDTO task) { return store.task(task.id()).isEmpty(); }
  @Override protected void markProcessing(TaskDTO task) { }
  @Override protected boolean tryMarkProcessing(TaskDTO task) { return store.claim(task.id(), task.token()); }
  @Override protected void processBusiness(TaskDTO task) {
    var current = store.task(task.id());
    if (current.isEmpty()) return;
    var content = current.get().content();
    var analysis = grading.analyzeResume(content.text());
    store.finish(task.id(), task.token(), "COMPLETED", analysis, List.of(), null);
  }
  @Override protected void markCompleted(TaskDTO task) { }
  @Override protected void markFailed(TaskDTO task, String error) {
    store.finish(task.id(), task.token(), "FAILED", null, null, error);
  }
  @Override protected void retryMessage(TaskDTO task, int retry) {
    if (store.finish(task.id(), task.token(), "PENDING", null, null, "分析失败，正在重试")) {
      producer.send(task.id(), retry);
    }
  }
}
