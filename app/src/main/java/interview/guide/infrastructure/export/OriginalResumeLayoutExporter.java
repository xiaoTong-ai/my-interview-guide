package interview.guide.infrastructure.export;

import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.io.font.PdfEncodings;
import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.element.Text;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.HorizontalAlignment;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeLayoutDTO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/** Reflows editable content using typography measured from the original PDF.
 * New text uses a complete font of the same family, not an unrelated generic resume template. */
@Service
public class OriginalResumeLayoutExporter {
  private final ConcurrentHashMap<String, FontProgram> programs = new ConcurrentHashMap<>();

  public byte[] export(byte[] original, ResumeContentDTO content) {
    var style = ResumeSourceStyle.read(original);
    try {
      PdfFont regular = font(style.fontName(), false), bold = font(style.fontName(), true);
      String plain = Normalizer.normalize(content.text(), Normalizer.Form.NFKC);
      if (plain.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !regular.containsGlyph(c)))
        throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "原稿字体缺少新增文字的字形，请提供相同字体的完整字体文件");
      var output = new ByteArrayOutputStream();
      try (var document = new Document(new PdfDocument(new PdfWriter(output)), style.page())) {
        document.setMargins(style.top(), style.right(), 30, style.left());
        document.setFont(regular).setFontSize(style.bodySize()).setFontColor(style.ink());
        if (content.layout() != null) layout(document, content.layout(), style, regular, bold);
        else raw(document, content.text(), style, regular, bold);
      }
      return output.toByteArray();
    } catch (BusinessException e) { throw e; }
    catch (Exception e) { throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "按原简历样式生成预览失败", e); }
  }

  private PdfFont font(String source, boolean bold) throws IOException {
    String name = source.toLowerCase(Locale.ROOT).replaceAll("[ -]", "");
    String resource;
    if (name.contains("notosanssc")) resource = "fonts/NotoSansSC-" + (bold ? "Bold" : "Regular") + ".ttf";
    else if (name.contains("zhuque") || name.contains("朱雀")) resource = "fonts/ZhuqueFangsong-Regular.ttf";
    else if (name.contains("helvetica")) return PdfFontFactory.createFont(bold ? StandardFonts.HELVETICA_BOLD : StandardFonts.HELVETICA);
    else if (name.contains("times")) return PdfFontFactory.createFont(bold ? StandardFonts.TIMES_BOLD : StandardFonts.TIMES_ROMAN);
    else if (name.contains("courier")) return PdfFontFactory.createFont(bold ? StandardFonts.COURIER_BOLD : StandardFonts.COURIER);
    else throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "暂未安装原简历使用的完整字体，已保存编辑内容，请提供相同字体后导出");
    FontProgram program = programs.computeIfAbsent(resource, key -> {
      try { return FontProgramFactory.createFont(new ClassPathResource(key).getContentAsByteArray()); }
      catch (IOException e) { throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "原稿同款字体加载失败", e); }
    });
    return PdfFontFactory.createFont(program, PdfEncodings.IDENTITY_H, PdfFontFactory.EmbeddingStrategy.FORCE_EMBEDDED);
  }

  private Paragraph paragraph(String text, ResumeSourceStyle style) {
    return new Paragraph(nfkc(text)).setFontSize(style.bodySize()).setMultipliedLeading(1.32f)
        .setMarginTop(0).setMarginBottom(1.5f);
  }
  private static String nfkc(String value) { return Normalizer.normalize(value, Normalizer.Form.NFKC); }
  private void heading(Document doc, String title, ResumeSourceStyle style, PdfFont font) {
    var p = paragraph(title, style).setFont(font).setFontSize(style.headingSize()).setFontColor(style.headingInk())
        .setMarginTop(style.bodySize() * 1.2f).setMarginBottom(5).setPaddingLeft(5).setPaddingTop(2).setPaddingBottom(2)
        .setKeepWithNext(true);
    if (style.band() != null) p.setBackgroundColor(style.band());
    doc.add(p);
  }
  private void layout(Document doc, ResumeLayoutDTO layout, ResumeSourceStyle style, PdfFont regular, PdfFont bold) {
    var b = layout.basics();
    String name = String.join("  ", List.of(b.name(), b.gender()).stream().filter(value -> !value.isBlank()).toList());
    if (!name.isBlank()) doc.add(paragraph(name, style).setFontSize(style.nameSize()).setTextAlignment(TextAlignment.CENTER).setMarginBottom(8));
    var notes = new ArrayList<String>();
    for (String line : b.notes().split("\\R")) if (!line.isBlank()) notes.add(line.strip());
    String qq = notes.stream().filter(value -> value.startsWith("QQ")).findFirst().orElse(""); notes.remove(qq);
    String wechat = notes.stream().filter(value -> value.startsWith("微信")).findFirst().orElse(""); notes.remove(wechat);
    var contacts = new Table(new float[]{1, 1}).useAllAvailableWidth().setWidth(340).setHorizontalAlignment(HorizontalAlignment.CENTER);
    for (String value : List.of(b.phone().isBlank() ? "" : "手机 " + b.phone(), qq,
        b.email().isBlank() ? "" : "邮箱 " + b.email(), wechat))
      contacts.addCell(new Cell().setBorder(Border.NO_BORDER).setPadding(2).add(paragraph(value, style)));
    if (!b.phone().isBlank() || !b.email().isBlank() || !qq.isBlank() || !wechat.isBlank()) doc.add(contacts);
    if (!b.role().isBlank()) doc.add(paragraph("求职意向：" + b.role(), style).setTextAlignment(TextAlignment.CENTER));
    String extra = String.join(" | ", List.of(b.age(), b.location(), b.website()).stream().filter(value -> !value.isBlank()).toList());
    if (!extra.isBlank()) doc.add(paragraph(extra, style).setTextAlignment(TextAlignment.CENTER));
    for (String note : notes) doc.add(paragraph(note, style).setTextAlignment(TextAlignment.CENTER));
    for (var section : layout.sections()) {
      var entries = section.entries().stream().filter(entry -> !entry.title().isBlank() || !entry.subtitle().isBlank()
          || !entry.details().isBlank() || !entry.startDate().isBlank() || !entry.endDate().isBlank()).toList();
      if (entries.isEmpty()) continue;
      heading(doc, section.title(), style, regular);
      for (var entry : entries) {
        String dates = String.join(nfkc(entry.endDate()).matches("至今|现在") ? " " : " 至 ",
            List.of(entry.startDate(), entry.endDate()).stream().filter(value -> !value.isBlank()).toList());
        if (!entry.title().isBlank() || !entry.subtitle().isBlank() || !dates.isBlank()) {
          var table = new Table(new float[]{3, 2, 2}).useAllAvailableWidth().setMarginTop(4).setMarginLeft(12).setKeepTogether(true);
          table.addCell(cell(paragraph(entry.title(), style).setFont(bold)));
          table.addCell(cell(paragraph(entry.subtitle(), style).setFontSize(style.bodySize() * 0.9f)));
          table.addCell(cell(paragraph(dates, style).setTextAlignment(TextAlignment.RIGHT).setFontColor(style.dateInk()).setFontSize(style.bodySize() * 0.85f)));
          doc.add(table);
        }
        for (String line : detailLines(entry.details(), section.kind())) {
          if (line.isBlank()) continue;
          String text = nfkc(line);
          boolean label = text.matches("^(项目描述|项目简介|项目技术|技术栈|项目职责|项目成果|项目业绩|主要工作)[：:].*");
          var p = paragraph("", style).setMarginLeft(15);
          if (section.kind().equals("skills") && !text.matches("^[•●▪].*")) p.add("• ");
          if (label) {
            int colon = text.indexOf('：'); if (colon < 0) colon = text.indexOf(':');
            p.add(new Text("• " + text.substring(0, colon + 1)).setFont(bold)); p.add(text.substring(colon + 1));
          } else p.add(text);
          doc.add(p);
        }
      }
    }
  }
  private List<String> detailLines(String details, String kind) {
    var lines = new ArrayList<String>();
    for (String line : details.split("\\R")) {
      if (line.isBlank()) continue;
      String normalized = nfkc(line).strip();
      if (kind.equals("skills") && !lines.isEmpty()
          && !lines.getLast().strip().matches(".*[。；;.!?）)]$")
          && !normalized.matches("^(熟悉|熟练|掌握|了解|深入|精通|英语|具备|擅长|能够|语言|证书|[•●▪]).*"))
        lines.set(lines.size() - 1, lines.getLast() + line.strip());
      else lines.add(line);
    }
    return lines;
  }
  private Cell cell(Paragraph paragraph) { return new Cell().setBorder(Border.NO_BORDER).setPadding(0).add(paragraph); }
  private void raw(Document doc, String text, ResumeSourceStyle style, PdfFont regular, PdfFont bold) {
    boolean first = true;
    for (String line : text.split("\\R")) {
      if (line.isBlank()) continue;
      String normalized = nfkc(line).strip();
      if (normalized.matches("教育背景|教育经历|专业技能|项目经历|工作经历|实习经历|竞赛经历|获奖经历|个人评价|其他信息"))
        heading(doc, line, style, regular);
      else {
        var p = paragraph(line, style);
        if (first && line.length() < 40) p.setFontSize(style.nameSize()).setTextAlignment(TextAlignment.CENTER).setMarginBottom(10);
        doc.add(p); first = false;
      }
    }
  }
}
