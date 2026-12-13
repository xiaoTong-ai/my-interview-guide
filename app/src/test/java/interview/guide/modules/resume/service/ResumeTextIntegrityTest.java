package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import interview.guide.common.exception.BusinessException;
import interview.guide.infrastructure.export.PdfExportService;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
import interview.guide.modules.resume.model.ResumeContentDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("简历数字与字符完整性")
class ResumeTextIntegrityTest {
  @Test @DisplayName("英语四级六级、年份与技术版本正常保留")
  void preserveNumbers() {
    assertThatThrownBy(() -> ResumeTextIntegrity.validateRewrite("英语（CET-�）", "英语（CET-4）"))
        .isInstanceOf(BusinessException.class).hasMessageContaining("原文已含乱码");
    ResumeTextIntegrity.validateRewrite("英语（CET-4）、英语（CET-6），Java 25", "熟悉 Java 25；英语（CET-4）、英语（CET-6）");
    assertThatThrownBy(() -> ResumeTextIntegrity.validateRewrite("英语（CET-4）", "英语（CET-�）"))
        .isInstanceOf(BusinessException.class).hasMessageContaining("不可识别");
    assertThatThrownBy(() -> ResumeTextIntegrity.validateRewrite("英语（CET-4）", "英语（CET-6）"))
        .isInstanceOf(BusinessException.class).hasMessageContaining("英语等级");
  }
  @Test @DisplayName("独立 PDF 解码恢复实际存在的数字，不用上下文猜测")
  void fallbackExtraction() {
    var exporter = new ResumeDocumentExportService(new PdfExportService(JsonMapper.builder().build()));
    var text = "英语（CET-4）、英语（CET-6）\\n2023 年 Java 25";
    var bytes = exporter.export(ResumeContentDTO.fromOriginal(text), "blue", "pdf");
    var recovered = new ResumePdfTextRecovery().recover(bytes, "resume.pdf", text.replace("4", "�").replace("6", "�"));
    assertThat(recovered).contains("CET-4", "CET-6", "2023", "25").doesNotContain("�");
  }
  @Test @DisplayName("无法恢复的文件保留原错误信息，不伪造数字")
  void noGuessing() {
    String broken = "英语（CET-�）";
    assertThat(new ResumePdfTextRecovery().recover(new byte[]{1, 2}, "resume.pdf", broken)).isEqualTo(broken);
  }
}
