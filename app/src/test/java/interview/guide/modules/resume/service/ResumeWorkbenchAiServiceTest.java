package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.DefaultResourceLoader;

@DisplayName("按单条分析生成局部改写")
class ResumeWorkbenchAiServiceTest {
  private final ResumeAnalysisResponse analysis = new ResumeAnalysisResponse(62, null, "", List.of(),
      List.of(new ResumeAnalysisResponse.Suggestion("项目", "高", "原分析问题", "原分析的改进建议")), "");
  private ResumeWorkbenchAiService service(String before, String after, String reason) throws Exception {
    var invoker = mock(StructuredOutputInvoker.class);
    doReturn(new ResumeWorkbenchAiService.RewritePatchDTO(before, after, reason)).when(invoker)
        .invoke(isNull(), anyString(), anyString(), any(), any(), anyString(), anyString(), any());
    return new ResumeWorkbenchAiService(mock(LlmProviderRegistry.class), invoker, new DefaultResourceLoader());
  }
  @Test @DisplayName("只输出定位到的局部片段并复用原建议身份")
  void localPatch() throws Exception {
    var result = service("负责库存模块", "负责库存模块的接口开发", "").rewriteOne(
        ResumeContentDTO.fromOriginal("姓名\n负责库存模块\n教育背景"), analysis, 0);
    assertThat(result.before()).isEqualTo("负责库存模块");
    assertThat(result.after()).isEqualTo("负责库存模块的接口开发");
    assertThat(result.suggestionIndex()).isZero(); assertThat(result.issue()).isEqualTo("原分析问题");
    assertThat(result.missingInformation()).isEqualTo("原分析的改进建议");
  }
  @Test @DisplayName("重复片段和模型改动过的原文不能静默变成不可采纳按钮")
  void badAnchor() throws Exception {
    var service = service("库存", "优化库存", "");
    assertThatThrownBy(() -> service.rewriteOne(ResumeContentDTO.fromOriginal("库存与库存"), analysis, 0))
        .isInstanceOf(BusinessException.class).hasMessageContaining("唯一定位");
    assertThatThrownBy(() -> service.rewriteOne(ResumeContentDTO.fromOriginal("没有该片段"), analysis, 0))
        .isInstanceOf(BusinessException.class).hasMessageContaining("唯一定位");
  }
  @Test @DisplayName("缺少真实事实时返回明确的补充原因")
  void missingFacts() throws Exception {
    var service = service("", "", "需要本人提供真实压测记录");
    assertThatThrownBy(() -> service.rewriteOne(ResumeContentDTO.fromOriginal("原文"), analysis, 0))
        .isInstanceOf(BusinessException.class).hasMessageContaining("真实压测记录");
  }
}
