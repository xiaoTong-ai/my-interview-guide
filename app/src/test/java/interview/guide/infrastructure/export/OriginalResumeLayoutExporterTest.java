package interview.guide.infrastructure.export;

import static org.assertj.core.api.Assertions.assertThat;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeLayoutDTO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.text.Normalizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

@DisplayName("按原稿字体与配色重排编辑后的内容")
class OriginalResumeLayoutExporterTest {
  private byte[] source() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(new PdfWriter(out))) {
      var font = PdfFontFactory.createFont(new ClassPathResource("fonts/NotoSansSC-Regular.ttf").getContentAsByteArray(),
          PdfEncodings.IDENTITY_H, PdfFontFactory.EmbeddingStrategy.FORCE_EMBEDDED);
      var canvas = new PdfCanvas(pdf.addNewPage());
      canvas.setFillColor(new DeviceRgb(0.92f, 0.96f, 1f)).rectangle(35, 680, 525, 16).fill();
      canvas.setFillColor(new DeviceRgb(0, 0, 0)).beginText().setFontAndSize(font, 14).moveText(280, 780).showText("张三")
          .setFontAndSize(font, 10).moveText(-240, -95).showText("项目经历")
          .setFontAndSize(font, 9).moveText(10, -35).showText("原项目的真实描述，以及原项目的真实职责")
          .moveText(0, -15).showText("原模板正文使用同一字体，并保持原有字号和配色").endText();
    }
    return out.toByteArray();
  }
  @Test @DisplayName("超过旧行宽的改写、新增和删除模块能分页，原字体字号和标题底色继续生效")
  void reflowsAndPreservesSourceStyle() throws Exception {
    byte[] source = source();
    var originalStyle = ResumeSourceStyle.read(source);
    assertThat(originalStyle.fontName()).contains("NotoSansSC"); assertThat(originalStyle.bodySize()).isEqualTo(9);
    var basics = new ResumeLayoutDTO.BasicsDTO("张三", "后端开发", "13800000000", "test@example.com", "男", "", "", "", "");
    var layout = new ResumeLayoutDTO(basics, List.of(
        new ResumeLayoutDTO.SectionDTO("projects", "projects", "项目经历", List.of(
            new ResumeLayoutDTO.EntryDTO("new", "新增项目", "Java 后端开发", "2025.01", "2026.01", "项目描述：" + "负责真实业务的接口开发与实现。".repeat(600)),
            new ResumeLayoutDTO.EntryDTO("second", "另一个项目", "", "", "", "项目职责：完成接口设计"))),
        new ResumeLayoutDTO.SectionDTO("internship", "internship", "实习经历", List.of(
            new ResumeLayoutDTO.EntryDTO("intern", "实习公司", "实习工程师", "2025.01", "2025.03", "真实实习工作"))),
        new ResumeLayoutDTO.SectionDTO("custom", "custom-example", "开源贡献", List.of(
            new ResumeLayoutDTO.EntryDTO("opensource", "开源项目", "", "", "", "贡献真实文档")))));
    var content = new ResumeContentDTO("", "", "", "", "", "", "", "", null, layout).normalized();
    byte[] result = new OriginalResumeLayoutExporter().export(source, content);
    var resultingStyle = ResumeSourceStyle.read(result);
    assertThat(resultingStyle.fontName()).contains("NotoSansSC"); assertThat(resultingStyle.bodySize()).isEqualTo(9);
    assertThat(resultingStyle.band().getColorValue()).containsExactly(originalStyle.band().getColorValue());
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(result)))) {
      assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
      var all = new StringBuilder();
      for (int p = 1; p <= pdf.getNumberOfPages(); p++) all.append(PdfTextExtractor.getTextFromPage(pdf.getPage(p)));
      String flat = Normalizer.normalize(all, Normalizer.Form.NFKC).replaceAll("(?U)\\s+", "");
      assertThat(flat.split("负责真实业务的接口开发与实现。", -1).length - 1).isEqualTo(600);
      assertThat(Normalizer.normalize(all, Normalizer.Form.NFKC)).contains("新增项目", "另一个项目", "实习公司", "开源贡献", "贡献真实文档").doesNotContain("原项目的真实描述", "�");
    }
  }
  @Test @DisplayName("原文编辑的长段落也可换行，不受原文字对象宽度限制")
  void rawTextCanExpand() throws Exception {
    var result = new OriginalResumeLayoutExporter().export(source(), ResumeContentDTO.fromOriginal(
        "张三\n项目经历\n" + "完成接口设计和真实业务开发。".repeat(600) + "全文尾部标记"));
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(result)))) {
      assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
      assertThat(Normalizer.normalize(PdfTextExtractor.getTextFromPage(pdf.getLastPage()), Normalizer.Form.NFKC)).contains("全文尾部标记");
    }
  }
}
