package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import interview.guide.common.exception.BusinessException;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import interview.guide.modules.review.model.ReviewDTO.Question;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReviewModelTest {
  private final Question question = new Question("0", 0, null, "说明索引原理及时间复杂度", "使用 B+ 树", null,
      "数据库", null, "覆盖索引", "test", "mid");

  @Test @DisplayName("回答原文及题目明确考察点可以作为复盘依据")
  void acceptsEvidence() {
    var report = new Assessment(60, "可补充复杂度", List.of(new Finding("优势", "B+ 树", "", "保留原理说明")),
        List.of(new Finding("关键点遗漏", "", "时间复杂度", "补充查找复杂度")));
    assertThat(ReviewModel.validate(report, question, "使用 B+ 树")).isEqualTo(report);
  }

  @Test @DisplayName("伪造回答引用和题目没有要求的遗漏点不能产生分数")
  void rejectsInventedEvidence() {
    for (Finding finding : List.of(new Finding("概念错误", "使用哈希表", "", "改进"),
        new Finding("关键点遗漏", "", "量化业务收益", "改进"))) {
      assertThatThrownBy(() -> ReviewModel.validate(new Assessment(0, "评价", List.of(), List.of(finding)),
          question, question.answer())).isInstanceOf(BusinessException.class);
    }
  }

  @Test @DisplayName("证据为空、模型未评分或越界评分均不能用零分兜底")
  void rejectsUnsupportedScores() {
    for (Integer score : new Integer[]{null, -1, 101, 0}) {
      assertThatThrownBy(() -> ReviewModel.validate(new Assessment(score, "评价", List.of(), List.of()),
          question, question.answer())).isInstanceOf(BusinessException.class);
    }
  }
}
