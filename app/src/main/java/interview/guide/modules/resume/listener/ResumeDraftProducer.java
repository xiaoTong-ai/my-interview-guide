package interview.guide.modules.resume.listener;

import interview.guide.common.async.AbstractStreamProducer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.infrastructure.redis.RedisService;
import java.util.Map;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import org.springframework.stereotype.Component;

@Component
public class ResumeDraftProducer extends AbstractStreamProducer<ResumeDraftProducer.TaskDTO> {
  public record TaskDTO(Long id, int retry) {}
  private final ResumeRevisionStore store;
  public ResumeDraftProducer(RedisService redis, ResumeRevisionStore store) { super(redis); this.store = store; }
  public boolean send(Long id, int retry) { return sendTask(new TaskDTO(id, retry)); }
  @Override protected String taskDisplayName() { return "简历草稿分析"; }
  @Override protected String streamKey() { return AsyncTaskStreamConstants.RESUME_DRAFT_STREAM; }
  @Override protected String payloadIdentifier(TaskDTO task) { return "revisionId=" + task.id(); }
  @Override protected Map<String, String> buildMessage(TaskDTO task) {
    return Map.of(AsyncTaskStreamConstants.FIELD_REVISION_ID, task.id().toString(),
        AsyncTaskStreamConstants.FIELD_RETRY_COUNT, Integer.toString(task.retry()));
  }
  @Override protected void onSendFailed(TaskDTO task, String error) {
    store.queueFailed(task.id());
  }
}
