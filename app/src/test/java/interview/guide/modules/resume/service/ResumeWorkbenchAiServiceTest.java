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
  }  @Test @DisplayName("空白和兼容字符差异仍生成可直接应用到原稿的补丁")
  void normalizedModelCopy() throws Exception {
    var result = service("熟悉Java和项目开发", "熟悉 Java 项目开发", "").rewriteOne(
        ResumeContentDTO.fromOriginal("专业技能\n熟悉 Ｊａｖａ 和项⽬\n开发\n教育背景"), analysis, 0);
    assertThat(result.before()).isEqualTo("熟悉 Ｊａｖａ 和项⽬\n开发");
    assertThat(result.after()).isEqualTo("熟悉 Java 项目开发");
  }
  @Test @DisplayName("优先使用系统编号，重复原文也能生成唯一补丁")
  void usesServerFragmentId() throws Exception {
    var invoker = mock(StructuredOutputInvoker.class);
    doReturn(new ResumeWorkbenchAiService.RewritePatchDTO("", "负责接口实现", "", "fragment-4")).when(invoker)
        .invoke(isNull(), anyString(), anyString(), any(), any(), anyString(), anyString(), any());
    var service = new ResumeWorkbenchAiService(mock(LlmProviderRegistry.class), invoker, new DefaultResourceLoader());
    String source = "项目甲\n负责接口开发\n项目乙\n负责接口开发";
    var result = service.rewriteOne(ResumeContentDTO.fromOriginal(source), analysis, 0);
    assertThat(source.replace(result.before(), result.after()))
        .isEqualTo("项目甲\n负责接口开发\n项目乙\n负责接口实现");
  }
  @Test @DisplayName("超长输出和缺少事实使用不同原因码，不把事实不足当作可采纳改写")
  void separatesOutputAndMissingFacts() throws Exception {
    var invalid = service("原文", "文".repeat(8001), "");
    assertThatThrownBy(() -> invalid.rewriteOne(ResumeContentDTO.fromOriginal("原文"), analysis, 0))
        .isInstanceOf(ResumeRewriteException.class).extracting("reason").isEqualTo(ResumeRewriteException.Reason.INVALID_OUTPUT);
    var missing = service("", "", "需本人确认真实指标");
    assertThatThrownBy(() -> missing.rewriteOne(ResumeContentDTO.fromOriginal("原文"), analysis, 0))
        .isInstanceOf(ResumeRewriteException.class).extracting("reason").isEqualTo(ResumeRewriteException.Reason.NEEDS_INPUT);
  }
  @Test @DisplayName("术语统一覆盖全文全部位置，不遗漏 Springboot 或后续项目")
  void terminologyAcrossDocument() throws Exception {
    var service = new ResumeWorkbenchAiService(mock(LlmProviderRegistry.class), mock(StructuredOutputInvoker.class), new DefaultResourceLoader());
    var advice = new ResumeAnalysisResponse(62, null, "", List.of(), List.of(
        new ResumeAnalysisResponse.Suggestion("表达", "中", "技术术语大小写不一致", "统一修正为规范名称：Spring Boot、MySQL、Nacos、XXL-JOB")), "");
    String source = "专业技能\n熟悉Springboot、MySql\n项目经历\n使用 SpringBoot 和 nacos、xx-job\nCET-4 CET-6";
    var result = service.rewriteOne(ResumeContentDTO.fromOriginal(source), advice, 0);
    assertThat(result.before()).isEqualTo(source);
    assertThat(result.after()).contains("熟悉Spring Boot、MySQL", "使用 Spring Boot 和 Nacos、XXL-JOB", "CET-4 CET-6");
  }

}
