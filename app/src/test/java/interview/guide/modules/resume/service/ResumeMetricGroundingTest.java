package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ResumeMetricGroundingTest {
  @Test
  @DisplayName("缺少来源的 QPS 与提升比例替换为真实指标占位")
  void unsupported() {
    assertThat(ResumeMetricGrounding.constrain("使用 Redis 缓存", "支撑5w QPS，成本降低40%"))
        .doesNotContain("5w", "40%")
        .contains("待补充真实指标", "核实");
  }

  @Test
  @DisplayName("原始简历明确记载的数字可保留，近似数字不能冒用")
  void supported() {
    assertThat(ResumeMetricGrounding.constrain("QPS 50000", "QPS 50000")).isEqualTo("QPS 50000");
    assertThat(ResumeMetricGrounding.constrain("150000", "QPS 50000")).doesNotContain("50000");
  }
}
