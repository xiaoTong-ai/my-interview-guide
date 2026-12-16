package interview.guide.modules.resume.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import interview.guide.common.async.AbstractStreamConsumer;
import interview.guide.common.constant.AsyncTaskStreamConstants;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse;
import interview.guide.modules.resume.service.ResumeRevisionStore;
import interview.guide.modules.resume.service.ResumeRewriteException;
import interview.guide.modules.resume.service.ResumeRewriteProperties;
import interview.guide.modules.resume.service.ResumeWorkbenchAiService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.stream.StreamMessageId;
import org.slf4j.LoggerFactory;

@DisplayName("异步改写失败与超时恢复")
class ResumeRewriteConsumerTest {
  @Test @DisplayName("队列往返保留报告快照和最新编辑版本，消费者使用新内容")
  void roundTripLatestContent() {
    var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var redis = mock(RedisService.class);
    var task = new ResumeRevisionStore.RewriteJobDTO(1L, "token", 1, 9L, "frozen-analysis");
    var producer = new ResumeRewriteProducer(redis, store);
    var consumer = new ResumeRewriteConsumer(redis, store, ai, new ResumeRewriteProperties());
    var content = ResumeContentDTO.fromOriginal("已连续修改两处的最新内容");
    var analysis = new ResumeAnalysisResponse(60, null, "历史报告", List.of(), List.of(), "原内容");
    when(store.rewriteInput(task)).thenReturn(Optional.of(new ResumeRevisionStore.RewriteInputDTO(content, analysis)));
    try {
      var restored = consumer.parsePayload(new StreamMessageId(1, 0), producer.buildMessage(task));
      assertThat(restored).isEqualTo(task);
      consumer.processBusiness(restored);
      verify(ai).rewriteOne(content, analysis, 1);
    } finally { consumer.closeCalls(); }
  }
  @Test @DisplayName("缺少真实信息时保存明确失败原因，不能保持处理中")
  void meaningfulFailure() {
    var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var snapshot = mock(ResumeRevisionStore.RewriteInputDTO.class); var content = ResumeContentDTO.fromOriginal("原文");
    var analysis = new ResumeAnalysisResponse(60, null, "", List.of(), List.of(), "原文");
    when(store.rewriteInput(any())).thenReturn(Optional.of(snapshot)); when(snapshot.content()).thenReturn(content); when(snapshot.analysis()).thenReturn(analysis);
    when(ai.rewriteOne(content, analysis, 0)).thenThrow(new BusinessException(ErrorCode.BAD_REQUEST, "需要补充真实压测记录"));
    var consumer = new ResumeRewriteConsumer(mock(RedisService.class), store, ai, new ResumeRewriteProperties());
    var task = new ResumeRevisionStore.RewriteJobDTO(1L, "token", 0);
    try { consumer.processBusiness(task); verify(store).finishRewrite(task, null, "需要补充真实压测记录"); }
    finally { consumer.closeCalls(); }
  }
  @Test @DisplayName("模型不返回时取消调用并保存可重试的超时原因")
  void timeout() {
    var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var snapshot = mock(ResumeRevisionStore.RewriteInputDTO.class); when(store.rewriteInput(any())).thenReturn(Optional.of(snapshot));
    when(snapshot.content()).thenReturn(ResumeContentDTO.fromOriginal("原文"));
    when(ai.rewriteOne(any(), any(), eq(0))).thenAnswer(call -> { Thread.sleep(30000); return null; });
    var properties = new ResumeRewriteProperties(); properties.setTimeoutSeconds(10);
    var consumer = new ResumeRewriteConsumer(mock(RedisService.class), store, ai, properties);
    var task = new ResumeRevisionStore.RewriteJobDTO(1L, "token", 0);
    try { consumer.processBusiness(task); verify(store).finishRewrite(task, null, "生成超时，请重试或自行编辑"); }
    finally { consumer.closeCalls(); }
  }  @Test @DisplayName("业务失败后只记录消息已处理并正常 ACK；原因码可诊断但不泄露简历与模型解释")
  void failedBusinessIsNotLoggedAsCompleted() throws Exception {
    var redis = mock(RedisService.class); var store = mock(ResumeRevisionStore.class); var ai = mock(ResumeWorkbenchAiService.class);
    var snapshot = mock(ResumeRevisionStore.RewriteInputDTO.class);
    when(store.rewriteInput(any())).thenReturn(Optional.of(snapshot));
    when(store.claimRewrite(any())).thenReturn(true);
    when(store.task(1L)).thenReturn(Optional.of(mock(ResumeWorkbenchResponse.class)));
    when(ai.rewriteOne(any(), any(), eq(0))).thenThrow(new ResumeRewriteException(
        ResumeRewriteException.Reason.NEEDS_INPUT, "private-resume-and-model-reason"));
    var consumer = new ResumeRewriteConsumer(redis, store, ai, new ResumeRewriteProperties());
    var appender = new ListAppender<ILoggingEvent>(); appender.start();
    Logger own = (Logger) LoggerFactory.getLogger(ResumeRewriteConsumer.class);
    Logger base = (Logger) LoggerFactory.getLogger(AbstractStreamConsumer.class);
    own.addAppender(appender); base.addAppender(appender);
    try {
      var method = AbstractStreamConsumer.class.getDeclaredMethod("processMessage", StreamMessageId.class, Map.class);
      method.setAccessible(true); var id = new StreamMessageId(1, 0);
      method.invoke(consumer, id, Map.of(AsyncTaskStreamConstants.FIELD_REVISION_ID, "1",
          AsyncTaskStreamConstants.FIELD_REWRITE_TOKEN, "token", AsyncTaskStreamConstants.FIELD_SUGGESTION_INDEX, "0"));
      verify(redis).streamAck(consumer.streamKey(), consumer.groupName(), id);
      String logs = appender.list.stream().map(event -> event.getFormattedMessage()
          + (event.getThrowableProxy() == null ? "" : ThrowableProxyUtil.asString(event.getThrowableProxy())))
          .reduce("", (a, b) -> a + "\n" + b);
      assertThat(logs).contains("reason=NEEDS_INPUT", "message handled")
          .doesNotContain("task completed", "private-resume-and-model-reason");
      verify(store).finishRewrite(new ResumeRevisionStore.RewriteJobDTO(1L, "token", 0), null,
          "private-resume-and-model-reason");
    } finally {
      consumer.closeCalls(); own.detachAppender(appender); base.detachAppender(appender); appender.stop();
    }
  }

}
