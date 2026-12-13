package interview.guide.modules.resume.listener;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeRewriteProperties;
import interview.guide.modules.resume.service.ResumeWorkbenchAiService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("异步改写失败与超时恢复")
class ResumeRewriteConsumerTest {
  @Test @DisplayName("缺少真实信息时保存明确失败原因，不能保持处理中")
  void meaningfulFailure() {
    var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var snapshot = mock(ResumeWorkbenchResponse.class); var content = ResumeContentDTO.fromOriginal("原文");
    var analysis = new ResumeAnalysisResponse(60, null, "", List.of(), List.of(), "原文");
    when(store.task(1L)).thenReturn(Optional.of(snapshot)); when(snapshot.content()).thenReturn(content); when(snapshot.analysis()).thenReturn(analysis);
    when(ai.rewriteOne(content, analysis, 0)).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "需要补充真实压测记录"));
    var consumer = new ResumeRewriteConsumer(mock(RedisService.class), store, ai, new ResumeRewriteProperties());
    var task = new ResumeRevisionStore.RewriteJobDTO(1L, "token", 0);
    try { consumer.processBusiness(task); verify(store).finishRewrite(task, null, "需要补充真实压测记录"); }
    finally { consumer.closeCalls(); }
  }
  @Test @DisplayName("模型不返回时取消调用并保存可重试的超时原因")
  void timeout() {
    var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var snapshot = mock(ResumeWorkbenchResponse.class); when(store.task(1L)).thenReturn(Optional.of(snapshot));
    when(snapshot.content()).thenReturn(ResumeContentDTO.fromOriginal("原文"));
    when(ai.rewriteOne(any(), any(), eq(0))).thenAnswer(call -> { Thread.sleep(30000); return null; });
    var properties = new ResumeRewriteProperties(); properties.setTimeoutSeconds(10);
    var consumer = new ResumeRewriteConsumer(mock(RedisService.class), store, ai, properties);
    var task = new ResumeRevisionStore.RewriteJobDTO(1L, "token", 0);
    try { consumer.processBusiness(task); verify(store).finishRewrite(task, null, "生成超时，请重试或自行编辑"); }
    finally { consumer.closeCalls(); }
  }
}
