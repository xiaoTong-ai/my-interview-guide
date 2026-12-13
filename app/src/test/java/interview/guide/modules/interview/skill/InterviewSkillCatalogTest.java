package interview.guide.modules.interview.skill;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.PromptSanitizer;
import interview.guide.common.ai.StructuredOutputInvoker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class InterviewSkillCatalogTest {

  @Test
  @DisplayName("面试方向按指定顺序展示且可加载出题配置，旧方向仍可读取")
  void loadsSelectableDirectionsAndLegacySkills() throws Exception {
    var service = new InterviewSkillService(
        mock(LlmProviderRegistry.class), mock(StructuredOutputInvoker.class),
        new DefaultResourceLoader(), mock(PromptSanitizer.class));
    service.loadPresetSkills();

    assertThat(service.getAllSkills()).extracting(InterviewSkillService.SkillDTO::name)
        .containsExactly("后端开发", "前端开发", "全栈开发", "测试开发", "数据开发",
            "算法工程师", "大模型应用开发", "嵌入式开发", "游戏开发", "产品经理", "AI Agent 开发");
    for (var skill : service.getAllSkills()) {
      assertThat(skill.description()).isNotBlank();
      assertThat(skill.categories()).isNotEmpty();
      assertThat(service.calculateAllocation(skill.id(), 6).values())
          .allMatch(count -> count >= 0);
      assertThat(service.calculateAllocation(skill.id(), 6).values().stream()
          .mapToInt(Integer::intValue).sum()).isEqualTo(6);
    }
    assertThat(service.getSkill("java-backend").name()).isEqualTo("Java 后端开发");
    assertThat(service.getSkill("algorithm").name()).isEqualTo("算法与数据结构");
  }
}
