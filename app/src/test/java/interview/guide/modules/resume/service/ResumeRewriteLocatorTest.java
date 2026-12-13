package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("改写片段编号及保守原文定位")
class ResumeRewriteLocatorTest {
  @Test @DisplayName("用编号选中重复片段，并添加原样上下文让前端可以唯一采纳")
  void repeatedFragmentById() {
    String source = "项目甲\n负责接口开发\n项目乙\n负责接口开发\n教育背景";
    var fragments = ResumeRewriteLocator.fragments(source);
    var span = ResumeRewriteLocator.locate(source, fragments, "fragment-4", "");
    var patch = ResumeRewriteLocator.patch(source, span, "负责接口实现");
    assertThat(source.replace(patch.before(), patch.after()))
        .isEqualTo("项目甲\n负责接口开发\n项目乙\n负责接口实现\n教育背景");
    assertThat(source.indexOf(patch.before())).isEqualTo(source.lastIndexOf(patch.before()));
  }

  @Test @DisplayName("忽略空白及兼容字符差异，但返回原稿实际字符和换行")
  void mapsNormalizedOffsetsToOriginal() {
    String source = "姓名\n熟悉 Ｊａｖａ、项⽬\r\n开发与 Redis\n教育经历";
    var span = ResumeRewriteLocator.locate(source, ResumeRewriteLocator.fragments(source), null,
        "熟悉Java、项目开发与Redis");
    assertThat(span.text(source)).isEqualTo("熟悉 Ｊａｖａ、项⽬\r\n开发与 Redis");
    var patch = ResumeRewriteLocator.patch(source, span, "熟悉 Java 与 Redis 开发");
    assertThat(source.replace(patch.before(), patch.after()))
        .isEqualTo("姓名\n熟悉 Java 与 Redis 开发\n教育经历");
  }

  @Test @DisplayName("归一化之后仍有多个候选时拒绝猜测；文字和数字不同也不得匹配")
  void refusesAmbiguityAndSemanticChanges() {
    String source = "熟悉 Java\n熟悉\nJava";
    assertThatThrownBy(() -> ResumeRewriteLocator.locate(source,
        ResumeRewriteLocator.fragments(source), null, "熟悉Java"))
        .isInstanceOf(ResumeRewriteException.class)
        .extracting("reason").isEqualTo(ResumeRewriteException.Reason.FRAGMENT_AMBIGUOUS);
    assertThatThrownBy(() -> ResumeRewriteLocator.locate("CET-4", ResumeRewriteLocator.fragments("CET-4"), null, "CET-6"))
        .isInstanceOf(ResumeRewriteException.class);
    assertThatThrownBy(() -> ResumeRewriteLocator.locate("MySQL", ResumeRewriteLocator.fragments("MySQL"), null, "PostgreSQL"))
        .isInstanceOf(ResumeRewriteException.class);
  }

  @Test @DisplayName("不能编造编号、用编号引用其他原文、或只匹配连字的一部分")
  void rejectsInvalidReferences() {
    String source = "原始内容"; var fragments = ResumeRewriteLocator.fragments(source);
    assertThatThrownBy(() -> ResumeRewriteLocator.locate(source, fragments, "fragment-999", "原始内容"))
        .isInstanceOf(ResumeRewriteException.class);
    assertThatThrownBy(() -> ResumeRewriteLocator.locate(source, fragments, "fragment-1", "另一段内容"))
        .isInstanceOf(ResumeRewriteException.class);
    assertThatThrownBy(() -> ResumeRewriteLocator.locate("ﬁ", ResumeRewriteLocator.fragments("ﬁ"), null, "f"))
        .isInstanceOf(ResumeRewriteException.class);
  }

  @Test @DisplayName("长段落切片不会切断补充平面字符，编号不改变源文本")
  void respectsSurrogatePairs() {
    String source = "甲".repeat(1599) + "𠀀" + "尾段";
    var fragments = ResumeRewriteLocator.fragments(source);
    assertThat(fragments).hasSize(2);
    assertThat(fragments.stream().map(f -> f.span().text(source)).reduce("", String::concat)).isEqualTo(source);
    assertThat(fragments.get(1).span().text(source)).startsWith("𠀀");
  }
}
