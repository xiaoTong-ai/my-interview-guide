package interview.guide.infrastructure.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import interview.guide.common.exception.BusinessException;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeLayoutDTO;
import java.util.List;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("简历正文导出")
class ResumeDocumentExportServiceTest {
  final ResumeDocumentExportService service = new ResumeDocumentExportService(new PdfExportService(JsonMapper.builder().build()));
  private ResumeContentDTO content(String experience) {
    return new ResumeContentDTO("张三", "Java 开发", "mail@example.com", "简介", "Java & SQL", experience, "浙江大学", "");
  }
  @Test @DisplayName("长简历自动分页并保留中文正文")
  void paginatedPdf() throws Exception {
    byte[] bytes = service.export(content("项目职责和结果\n".repeat(150) + "最后一条经历"), "blue", "pdf");
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(bytes)))) {
      assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
      assertThat(PdfTextExtractor.getTextFromPage(pdf.getFirstPage())).contains("张三", "Java");
      assertThat(PdfTextExtractor.getTextFromPage(pdf.getLastPage())).contains("最后一条经历", "浙江大学");
    }
  }
  @Test @DisplayName("Word 为合法 OOXML 文档并转义特殊字符")
  void validWord() throws Exception {
    byte[] bytes = service.export(content("项目 <库存> & 订单"), "classic", "docx");
    String document = null; int entries = 0;
    try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
      ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null) {
        byte[] xml = zip.readAllBytes();
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        if (entry.getName().equals("word/document.xml")) document = new String(xml, StandardCharsets.UTF_8);
        entries++;
      }
    }
    assertThat(entries).isEqualTo(3);
    assertThat(document).contains("张三", "项目 &lt;库存&gt; &amp; 订单", "w:pgSz");
  }
  @Test @DisplayName("阻止待补充内容和反向日期导出")
  void validation() {
    assertThatThrownBy(() -> service.export(content("【待补充真实指标】"), "blue", "pdf")).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> service.export(content("2026.09 — 2025.01"), "blue", "docx")).isInstanceOf(BusinessException.class).hasMessageContaining("日期");
    assertThatThrownBy(() -> service.export(content("项目"), "blue", "exe")).isInstanceOf(BusinessException.class);
  }
  @Test @DisplayName("原文模式导出不添加姓名占位、求职意向或模块标题")
  void rawTextHasNoInventedHeadings() throws Exception {
    var content = ResumeContentDTO.fromOriginal("XX\n原有标题\n原文 & <保留>");
    byte[] pdfBytes = service.export(content, "blue", "pdf");
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdfBytes)))) {
      String text = PdfTextExtractor.getTextFromPage(pdf.getFirstPage());
      assertThat(text).contains("XX", "原有标题", "原文 & <保留>");
      assertThat(text).doesNotContain("求职意向", "个人简介", "联系方式");
    }
    try (var zip = new ZipInputStream(new ByteArrayInputStream(service.export(content, "blue", "docx")))) {
      ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null) {
        String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
        if (entry.getName().equals("word/document.xml")) {
          assertThat(xml).contains("原有标题", "原文 &amp; &lt;保留&gt;");
          assertThat(xml).doesNotContain("求职意向", "个人简介", "联系方式");
        }
      }
    }
  }
  @Test @DisplayName("模块字段生成一致正文与 PDF / Word，不丢失多段经历")
  void layoutExport() throws Exception {
    var layout = new ResumeLayoutDTO(new ResumeLayoutDTO.BasicsDTO("张三", "Java 后端", "13800000000", "test@example.com", "男", "", "杭州", "", "QQ 12345"),
        List.of(new ResumeLayoutDTO.SectionDTO("education", "education", "教育背景", List.of(
            new ResumeLayoutDTO.EntryDTO("a", "示例大学", "计算机科学 | 本科", "2022.09", "2026.06", "相关课程 数据结构"))),
            new ResumeLayoutDTO.SectionDTO("project", "projects", "项目经历", List.of(
                new ResumeLayoutDTO.EntryDTO("p", "抽奖系统", "技术栈 Spring Boot", "2025.01", "2026.01", "负责库存模块的接口开发")))));
    var content = new ResumeContentDTO("", "", "", "", "", "", "", "", "旧正文", layout).normalized();
    assertThat(content.text()).isEqualTo(content.documentText()).contains("示例大学", "抽奖系统", "QQ 12345");
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(service.export(content, "blue", "pdf"))))) {
      String text = PdfTextExtractor.getTextFromPage(pdf.getFirstPage());
      assertThat(text).contains("张三", "教育背景", "示例大学", "抽奖系统", "接口开发").doesNotContain("旧正文");
    }
    try (var zip = new ZipInputStream(new ByteArrayInputStream(service.export(content, "blue", "docx")))) {
      ZipEntry entry;
      while ((entry = zip.getNextEntry()) != null) {
        String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
        if (entry.getName().equals("word/document.xml")) assertThat(xml).contains("示例大学", "抽奖系统", "接口开发").doesNotContain("旧正文");
      }
    }
  }  @Test @DisplayName("PDF 原稿可以导出可编辑 Word，内容和原字体设置正确")
  void editableWordFromPdf() throws Exception {
    var input = content("真实职责与项目成果");
    byte[] original = service.export(input, "blue", "pdf");
    byte[] word = service.wordFromOriginal(input, original);
    try (var zip = new ZipInputStream(new ByteArrayInputStream(word))) {
      boolean found = false; ZipEntry item;
      while ((item = zip.getNextEntry()) != null) if (item.getName().equals("word/document.xml")) {
        String xml = new String(zip.readAllBytes(), StandardCharsets.UTF_8);
        assertThat(xml).contains("真实职责与项目成果", "w:rFonts").doesNotContain("w:ascii=\"Calibri\""); found = true;
      }
      assertThat(found).isTrue();
    }
  }

}
