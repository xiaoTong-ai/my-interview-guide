package interview.guide.infrastructure.export;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.TextRenderInfo;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import interview.guide.common.exception.BusinessException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("原稿 PDF 只替换文字")
class OriginalPdfTextEditorTest {
  private byte[] original() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var pdf = new PdfDocument(new PdfWriter(out))) {
      var canvas = new PdfCanvas(pdf.addNewPage());
      canvas.setFillColor(ColorConstants.CYAN).rectangle(35, 600, 500, 20).fill();
      canvas.beginText().setFontAndSize(PdfFontFactory.createFont(StandardFonts.HELVETICA), 12)
          .setFillColor(ColorConstants.BLUE).moveText(40, 700).showText("CET-4 and CET-6")
          .moveText(0, -30).showText("Java 25").endText();
    }
    return out.toByteArray();
  }
  @Test @DisplayName("改字后保留原字体字号颜色、基线、页面大小和背景绘图")
  void preservesStyle() throws Exception {
    var original = original();
    var edited = new OriginalPdfTextEditor().edit(original, "CET-4 and CET-6\nJava 25", "CET-6 and CET-6\nJava 21");
    try (var before = new PdfDocument(new PdfReader(new ByteArrayInputStream(original)));
        var after = new PdfDocument(new PdfReader(new ByteArrayInputStream(edited)))) {
      assertThat(PdfTextExtractor.getTextFromPage(after.getPage(1))).contains("CET-6 and CET-6", "Java 21").doesNotContain("CET-4");
      assertThat(after.getPage(1).getPageSize().toString()).isEqualTo(before.getPage(1).getPageSize().toString());
      assertThat(styles(after)).isEqualTo(styles(before));
      assertThat(new String(after.getPage(1).getContentBytes(), StandardCharsets.ISO_8859_1)).contains("35 600 500 20 re");
    }
  }
  private List<String> styles(PdfDocument pdf) {
    var rows = new ArrayList<String>();
    new PdfCanvasProcessor(new IEventListener() {
      public Set<EventType> getSupportedEvents() { return Set.of(EventType.RENDER_TEXT); }
      public void eventOccurred(IEventData data, EventType type) {
        var info = (TextRenderInfo) data;
        rows.add(info.getFont().getFontProgram().getFontNames().getFontName() + ":" + info.getFontSize()
            + ":" + info.getFillColor() + ":" + info.getBaseline().getStartPoint());
      }
    }).processPageContent(pdf.getPage(1));
    return rows;
  }
  @Test @DisplayName("无法定位或超出原宽度时明确拒绝，不能自动更换模板")
  void rejectsUnsafeChange() throws Exception {
    var bytes = original();
    assertThatThrownBy(() -> new OriginalPdfTextEditor().edit(bytes, "wrong source", "other"))
        .isInstanceOf(BusinessException.class).hasMessageContaining("无法可靠定位");
    assertThatThrownBy(() -> new OriginalPdfTextEditor().edit(bytes, "CET-4 and CET-6 Java 25", "CET-4 and CET-6 Java 25252525252525252525252525"))
        .isInstanceOf(BusinessException.class).hasMessageContaining("宽度");
  }
  @Test @DisplayName("原稿未变时直接返回原文件")
  void untouched() throws Exception {
    var bytes = original();
    assertThat(new OriginalPdfTextEditor().edit(bytes, "text", "text")).isSameAs(bytes);
  }
}
