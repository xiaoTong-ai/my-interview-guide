package interview.guide.modules.dynamicinterview.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.PromptSanitizer;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.config.LlmProviderProperties;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.io.DefaultResourceLoader;

class DynamicDecisionModelTest {
  private LlmProviderRegistry registry;
  private StructuredOutputInvoker invoker;
  private DynamicDecisionModel model;
  private DynamicDecisionModel.Decision result;
  private boolean duplicate;
  @BeforeEach void setup() throws Exception {
    registry = mock(LlmProviderRegistry.class);
    invoker = mock(StructuredOutputInvoker.class);
    var client = mock(ChatClient.class);
    when(registry.getChatClientOrDefault("test")).thenReturn(client);
    result = new DynamicDecisionModel.Decision("FOLLOW_UP", "出现缓存击穿时如何保证系统可用？", "使用 Redis 缓存", "需补充异常场景", "SCENARIO");
    doAnswer(call -> "dynamic-decision".equals(call.getArgument(6)) ? result : new DynamicDecisionModel.Repetition(duplicate))
        .when(invoker).invoke(eq(client), anyString(), anyString(), any(), any(), anyString(), anyString(), any());
    model = new DynamicDecisionModel(registry, invoker, new PromptSanitizer(new LlmProviderProperties()),
        new DynamicProperties(), new DefaultResourceLoader());
  }
  private DynamicStore.DecisionWork work(int round, int limit, long seconds) {
    return new DynamicStore.DecisionWork("session", "owner", "question", "token", 1, "GUIDED", "java", "mid", "test",
        "介绍项目设计", "我使用 Redis 缓存", round, limit, seconds, List.of("介绍项目设计"));
  }
  @Test @DisplayName("达到追问轮数或剩余时间不足时不调用模型")
  void noUnnecessaryCall() {
    assertThat(model.decide(work(2, 2, 60)).action()).isEqualTo("NEXT");
    assertThat(model.decide(work(0, 2, 19)).action()).isEqualTo("NEXT");
    verifyNoInteractions(registry, invoker);
  }
  @Test @DisplayName("有效追问保留原文依据与可解释的追问类型")
  void verifiedEvidence() { assertThat(model.decide(work(0, 2, 60))).isEqualTo(result); }
  @Test @DisplayName("不存在于实际回答中的依据拒绝发布")
  void fabricatedQuote() {
    result = new DynamicDecisionModel.Decision("FOLLOW_UP", "解释 Kafka", "使用 Kafka", "深入原理", "PRINCIPLE");
    assertThat(model.decide(work(0, 2, 60)).action()).isEqualTo("NEXT");
  }
  @Test @DisplayName("同义重复由独立语义检查拦截")
  void semanticDeduplication() {
    duplicate = true;
    assertThat(model.decide(work(0, 2, 60)).action()).isEqualTo("NEXT");
  }
  @Test @DisplayName("完全重复的问题不进入发布流程")
  void exactDeduplication() {
    result = new DynamicDecisionModel.Decision("FOLLOW_UP", "介绍项目设计！", "使用 Redis 缓存", "补充细节", "DETAIL");
    assertThat(model.decide(work(0, 2, 60)).action()).isEqualTo("NEXT");
    assertThat(DynamicDecisionModel.similarity("Redis 缓存？", "redis缓存")).isEqualTo(1);
  }
  @Test @DisplayName("无效追问类型拒绝发布")
  void invalidCategory() {
    result = new DynamicDecisionModel.Decision("FOLLOW_UP", result.question(), result.evidence(), result.reason(), "UNKNOWN");
    assertThat(model.decide(work(0, 2, 60)).action()).isEqualTo("NEXT");
  }
}
