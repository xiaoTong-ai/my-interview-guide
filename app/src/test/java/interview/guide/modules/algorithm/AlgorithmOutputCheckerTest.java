package interview.guide.modules.algorithm;

import static org.assertj.core.api.Assertions.assertThat;

import interview.guide.modules.algorithm.service.AlgorithmCatalog;
import interview.guide.modules.algorithm.service.AlgorithmOutputChecker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class AlgorithmOutputCheckerTest {
  private final ObjectMapper mapper = new ObjectMapper();
  private final AlgorithmCatalog catalog = new AlgorithmCatalog(mapper);
  private final AlgorithmOutputChecker checker = new AlgorithmOutputChecker(catalog, mapper);

  AlgorithmOutputCheckerTest() throws Exception {}

  @Test
  @DisplayName("题单包含100个唯一题号且每题均有模板、驱动、参考解和隐藏测试")
  void complete() {
    assertThat(catalog.all()).hasSize(100);
    assertThat(catalog.all().stream().map(AlgorithmCatalog.Entry::number).distinct()).hasSize(100);
    for (var p : catalog.all()) {
      assertThat(p.starter()).isNotBlank();
      assertThat(p.tests()).hasSizeGreaterThanOrEqualTo(2);
      assertThat(catalog.executable(p.id(), p.referenceCode())).contains("public class Main");
      assertThat(checker.matches(p.id(), p.samples().getFirst().input(), "\"wrong\"",
          p.samples().getFirst().output())).isFalse();
    }
  }

  @Test
  @DisplayName("无序结果保留重复计数且排列内部不能被随意排序")
  void unordered() {
    assertThat(checker.matches("lc-1", "[]", "[2,0]", "[0,2]")).isTrue();
    assertThat(checker.matches("lc-49", "[]", "[[\"ab\",\"ba\"],[\"x\"]]",
        "[[\"x\"],[\"ba\",\"ab\"]]")).isTrue();
    assertThat(checker.matches("lc-49", "[]", "[[\"ab\"]]", "[[\"ab\",\"ab\"]]")).isFalse();
    assertThat(checker.matches("lc-46", "[]", "[[1,2],[1,2]]", "[[1,2],[2,1]]")).isFalse();
    assertThat(checker.matches("lc-131", "[]", "[[\"b\",\"a\"]]", "[[\"a\",\"b\"]]")).isFalse();
  }

  @Test
  @DisplayName("多解回文与最短窗口接受合法替代答案并拒绝长度正确但内容错误的答案")
  void multipleAnswers() {
    assertThat(checker.matches("lc-5", "[\"babad\"]", "\"aba\"", "\"bab\"")).isTrue();
    assertThat(checker.matches("lc-5", "[\"babad\"]", "\"bad\"", "\"bab\"")).isFalse();
    assertThat(checker.matches("lc-76", "[\"abxba\",\"ab\"]", "\"ba\"", "\"ab\"")).isTrue();
    assertThat(checker.matches("lc-76", "[\"abxba\",\"ab\"]", "\"bx\"", "\"ab\"")).isFalse();
  }

  @Test
  @DisplayName("平衡搜索树接受不同合法结构，拒绝不平衡、错序、缺失及多余节点")
  void balancedTrees() {
    assertThat(checker.matches("lc-108", "[[1,2]]", "[2,1]", "[1,null,2]")).isTrue();
    assertThat(checker.matches("lc-108", "[[1,2,3]]", "[1,null,2,null,3]", "[2,1,3]")).isFalse();
    assertThat(checker.matches("lc-108", "[[1,2,3]]", "[2,3,1]", "[2,1,3]")).isFalse();
    assertThat(checker.matches("lc-108", "[[1]]", "[1,null,null,9]", "[1]")).isFalse();
    assertThat(checker.matches("lc-108", "[[1]]", "[]", "[1]")).isFalse();
  }

  @Test
  @DisplayName("数值结果允许JSON整数小数等价并拒绝额外输出")
  void numericAndProtocol() {
    assertThat(checker.matches("lc-4", "[[1],[3]]", "2", "2.0")).isTrue();
    assertThat(checker.matches("lc-4", "[[1],[3]]", "NaN", "2.0")).isFalse();
    assertThat(checker.matches("lc-1", "[]", "debug\n[0,1]", "[0,1]")).isFalse();
    assertThat(checker.matches("lc-1", "[]", "[0,1]\n[0,1]", "[0,1]")).isFalse();
  }
}
