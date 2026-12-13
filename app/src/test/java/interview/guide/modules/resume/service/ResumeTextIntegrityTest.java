package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfNumber;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfStream;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import interview.guide.common.exception.BusinessException;
import interview.guide.infrastructure.export.PdfExportService;
import interview.guide.infrastructure.export.ResumeDocumentExportService;
import interview.guide.modules.resume.model.ResumeContentDTO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
  @Test @DisplayName("ToUnicode 损坏时根据嵌入字体真实字形恢复四级六级数字")
  void embeddedFontDigits() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(new PdfWriter(out))) {
      var font = PdfFontFactory.createFont(getClass().getResourceAsStream("/fonts/ZhuqueFangsong-Regular.ttf").readAllBytes(),
          PdfEncodings.IDENTITY_H,
          PdfFontFactory.EmbeddingStrategy.FORCE_EMBEDDED);
      font.setSubset(false);
      new PdfCanvas(pdf.addNewPage()).beginText().setFontAndSize(font, 12)
          .moveText(50, 700).showText("CET-4 CET-6 Java 25").endText();
    }
    var damaged = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(
        new PdfReader(new ByteArrayInputStream(out.toByteArray())),
        new PdfWriter(damaged))) {
      var fonts = pdf.getPage(1).getResources().getResource(PdfName.Font);
      for (var name : fonts.keySet()) {
        var cmap = fonts.getAsDictionary(name).getAsStream(PdfName.ToUnicode);
        String mapping = new String(cmap.getBytes(), StandardCharsets.ISO_8859_1);
        // Generated iText cmap uses contiguous ranges: split the range to damage only 4 and 6.
        mapping = mapping.replaceAll("(?i)(<[0-9a-f]+>\\s+)<0034>", "$1<fffd>")
            .replaceAll("(?i)(<[0-9a-f]+>\\s+)<0036>", "$1<fffd>");
        cmap.setData(mapping.getBytes(StandardCharsets.ISO_8859_1));
      }
    }
    String recovered = new ResumePdfTextRecovery().recover(damaged.toByteArray(), "resume.pdf", "CET-� CET-� Java 25");
    assertThat(recovered).contains("CET-4", "CET-6", "Java 25").doesNotContain("�");
  }
  @Test @DisplayName("Type3 数字映射为零时，通过同文件已知数字的轮廓恢复")
  void type3DigitOutlines() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(new PdfWriter(out))) {
      var known = PdfFontFactory.createType3Font(pdf, false);
      var alternate = PdfFontFactory.createType3Font(pdf, false);
      for (var font : List.of(known, alternate)) {
        var four = font.addGlyph('4', 500, 0, 0, 400, 700);
        four.moveTo(0, 0).lineTo(100, 700).lineTo(300, 700).lineTo(400, 0).closePath().fill();
        var six = font.addGlyph('6', 500, 0, 0, 400, 700);
        six.moveTo(0, 0).lineTo(400, 0).lineTo(400, 700).lineTo(0, 700).lineTo(0, 0).closePath().fill();
      }
      var canvas = new PdfCanvas(pdf.addNewPage());
      canvas.beginText().setFontAndSize(known, 12).moveText(50, 700).showText("46")
          .setFontAndSize(alternate, 12).moveText(0, -30).showText("46").endText();
    }
    var damaged = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(out.toByteArray())), new PdfWriter(damaged))) {
      var fonts = pdf.getPage(1).getResources().getResource(PdfName.Font);
      var last = fonts.getAsDictionary(fonts.keySet().stream().sorted().toList().getLast());
      var differences = last.getAsDictionary(PdfName.Encoding).getAsArray(PdfName.Differences);
      var procs = last.getAsDictionary(PdfName.CharProcs);
      var pairs = new StringBuilder(); int code = 0;
      for (int i = 0; i < differences.size(); i++) {
        if (differences.get(i) instanceof PdfNumber number) code = number.intValue();
        else if (differences.get(i) instanceof PdfName name) {
          var custom = new PdfName("unknown" + code);
          procs.put(custom, procs.get(name)); procs.remove(name); differences.set(i, custom);
          pairs.append(String.format("<%02X> <0000>\n", code++));
        }
      }
      String mapping = "/CIDInit /ProcSet findresource begin 12 dict begin begincmap "
          + "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def "
          + "/CMapName /Test def /CMapType 2 def 1 begincodespacerange <00> <FF> endcodespacerange "
          + "2 beginbfchar\n" + pairs + "endbfchar endcmap CMapName currentdict /CMap defineresource pop end end";
      last.put(PdfName.ToUnicode, new PdfStream(mapping.getBytes(StandardCharsets.ISO_8859_1)));
    }
    String recovered = new ResumePdfTextRecovery().recover(damaged.toByteArray(), "type3.pdf", "46\n��");
    assertThat(recovered).isEqualTo("46\n46");
  }
  @Test @DisplayName("无法恢复的文件保留原错误信息，不伪造数字")
  void noGuessing() {
    String broken = "英语（CET-�）";
    assertThat(new ResumePdfTextRecovery().recover(new byte[]{1, 2}, "resume.pdf", broken)).isEqualTo(broken);
  }
}
