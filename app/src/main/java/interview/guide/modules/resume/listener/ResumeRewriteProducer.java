package interview.guide.modules.resume.listener;

import interview.guide.common.async.AbstractStreamProducer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeRevisionStore.RewriteJobDTO;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ResumeRewriteProducer extends AbstractStreamProducer<RewriteJobDTO> {
  private final ResumeRevisionStore store;
  public ResumeRewriteProducer(RedisService redis, ResumeRevisionStore store) { super(redis); this.store = store; }
  public boolean send(RewriteJobDTO task) { return sendTask(task); }
  @Override protected String taskDisplayName() { return "简历局部改写"; }
  @Override protected String streamKey() { return AsyncTaskStreamConstants.RESUME_REWRITE_STREAM; }
  @Override protected String payloadIdentifier(RewriteJobDTO task) { return "revisionId=" + task.id(); }
  @Override protected Map<String, String> buildMessage(RewriteJobDTO task) {
    return Map.of(AsyncTaskStreamConstants.FIELD_REVISION_ID, task.id().toString(),
        AsyncTaskStreamConstants.FIELD_REWRITE_TOKEN, task.token(),
        AsyncTaskStreamConstants.FIELD_SUGGESTION_INDEX, Integer.toString(task.index()),
        "contentId", task.contentId() == null ? task.id().toString() : task.contentId().toString(),
        "analysisJson", task.analysisJson() == null ? "" : task.analysisJson(),
        AsyncTaskStreamConstants.FIELD_RETRY_COUNT, "0");
  }
  @Override protected void onSendFailed(RewriteJobDTO task, String error) { store.finishRewrite(task, null, "改写任务入队失败，请重试"); }
}
