package interview.guide.infrastructure.export;

import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeLayoutDTO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResumeDocumentExportService {
  private final PdfExportService fonts;
  private static final List<String> TITLES = List.of("个人简介", "专业技能", "工作与项目经历", "教育经历", "其他信息");

  public byte[] export(ResumeContentDTO content, String template, String format) {
    content.validateExport();
    try {
      return switch (format) {
        case "pdf" -> pdf(content, template);
        case "docx" -> word(content, template);
        default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "仅支持 PDF 和 DOCX");
      };
    } catch (BusinessException e) {
      throw e;
    } catch (Exception e) {
      log.error("导出简历失败: format={}", format, e);
      throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "简历导出失败，请重试", e);
    }
  }

  public byte[] wordFromOriginal(ResumeContentDTO content, byte[] original) {
    content.validateExport();
    var style = ResumeSourceStyle.read(original);
    try {
      byte[] base = word(content, "classic");
      var output = new ByteArrayOutputStream();
      try (var input = new ZipInputStream(new ByteArrayInputStream(base));
          var zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
        ZipEntry item;
        while ((item = input.getNextEntry()) != null) {
          byte[] data = input.readAllBytes();
          if (item.getName().equals("word/document.xml")) {
            String xml = new String(data, StandardCharsets.UTF_8);
            String family = style.fontName().contains("NotoSansSC") ? "Noto Sans SC" : style.fontName();
            family = family.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
            xml = xml.replace("w:ascii=\"Calibri\" w:eastAsia=\"微软雅黑\"", "w:ascii=\"" + family + "\" w:eastAsia=\"" + family + "\"");
            var paragraphs = Pattern.compile("<w:p>.*?</w:p>", Pattern.DOTALL).matcher(xml);
            var styled = new StringBuffer();
            while (paragraphs.find()) {
              String paragraph = paragraphs.group();
              boolean sectionHeading = paragraph.contains("<w:sz w:val=\"26\"/>");
              paragraph = paragraph.replace("w:color w:val=\"222222\"", "w:color w:val=\"" + rgbHex(sectionHeading ? style.headingInk() : style.ink()) + "\"");
              if (sectionHeading && style.band() != null) paragraph = paragraph.replace("<w:pPr>",
                  "<w:pPr><w:shd w:val=\"clear\" w:fill=\"" + rgbHex(style.band()) + "\"/>");
              paragraphs.appendReplacement(styled, Matcher.quoteReplacement(paragraph));
            }
            paragraphs.appendTail(styled); xml = styled.toString();
            xml = xml.replace("w:after=\"120\"", "w:after=\"30\"");
            xml = xml.replace("<w:sz w:val=\"22\"/>", "<w:sz w:val=\"" + Math.round(style.bodySize() * 2) + "\"/>")
                .replace("<w:sz w:val=\"26\"/>", "<w:sz w:val=\"" + Math.round(style.headingSize() * 2) + "\"/>")
                .replace("<w:sz w:val=\"36\"/>", "<w:sz w:val=\"" + Math.round(style.nameSize() * 2) + "\"/>");
            data = xml.getBytes(StandardCharsets.UTF_8);
          }
          zip.putNextEntry(new ZipEntry(item.getName())); zip.write(data); zip.closeEntry();
        }
      }
      return output.toByteArray();
    } catch (IOException e) { throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "Word 导出失败，请重试", e); }
  }

  private String rgbHex(Color color) {
    float[] rgb = color.getColorValue();
    return String.format(Locale.ROOT, "%02X%02X%02X", Math.round(rgb[0] * 255), Math.round(rgb[1] * 255), Math.round(rgb[2] * 255));
  }

  private byte[] pdf(ResumeContentDTO content, String template) {
    var output = new ByteArrayOutputStream();
    var color = "classic".equals(template) ? new DeviceRgb(30, 30, 30) : new DeviceRgb(40, 80, 150);
    try (var document = new Document(new PdfDocument(new PdfWriter(output)), PageSize.A4)) {
      document.setMargins(40, 42, 40, 42);
      fonts.configureFonts(document);
      document.setFontSize(10);
      if (content.layout() != null) {
        layoutPdf(document, content.layout(), color);
      } else if (content.documentText() != null) {
        for (String line : content.documentText().split("\\R", -1)) {
          document.add(new Paragraph(line.isEmpty() ? " " : line).setMarginBottom(4));
        }
      } else {
      document.add(new Paragraph(content.name()).setFontSize(24).setFontColor(color));
      document.add(new Paragraph(content.role()).setFontSize(12));
      document.add(new Paragraph(content.contact()).setFontSize(9));
      var values = content.values();
      for (int i = 3; i < values.size(); i++) {
        if (values.get(i).isBlank()) continue;
        document.add(new Paragraph(TITLES.get(i - 3)).setFontSize(13).setFontColor(color)
            .setMarginTop(18).setKeepWithNext(true));
        for (String line : values.get(i).split("\n")) {
          document.add(new Paragraph(line).setMarginBottom(4));
        }
      }
      }
    }
    return output.toByteArray();
  }

  private byte[] word(ResumeContentDTO content, String template) throws IOException {
    String color = "classic".equals(template) ? "222222" : "285096";
    var body = new StringBuilder();
    if (content.layout() != null) {
      var layout = content.layout(); var b = layout.basics();
      if (!b.name().isBlank()) body.append(paragraph(b.name(), 36, color, true));
      String contact = String.join(" | ", List.of(b.phone(), b.email()).stream().filter(s -> !s.isBlank()).toList());
      if (!contact.isBlank()) body.append(paragraph(contact, 20, "222222", false));
      if (!b.role().isBlank()) body.append(paragraph("求职意向：" + b.role(), 22, "222222", false));
      String extras = String.join(" | ", List.of(b.gender(), b.age(), b.location(), b.website()).stream().filter(s -> !s.isBlank()).toList());
      if (!extras.isBlank()) body.append(paragraph(extras, 20, "222222", false));
      if (!b.notes().isBlank()) for (String line : b.notes().split("\\R", -1)) body.append(paragraph(line, 22, "222222", false));
      for (var section : layout.sections()) {
        if (!hasContent(section)) continue;
        body.append(paragraph(section.title(), 26, color, true));
        for (var entry : section.entries()) {
          String dates = String.join(" — ", List.of(entry.startDate(), entry.endDate()).stream().filter(s -> !s.isBlank()).toList());
          if (!entry.title().isBlank() || !dates.isBlank()) body.append(paragraph(entry.title() + "  " + dates, 22, "222222", true));
          if (!entry.subtitle().isBlank()) body.append(paragraph(entry.subtitle(), 22, "222222", false));
          for (String line : entry.details().split("\\R", -1)) body.append(paragraph(line, 22, "222222", false));
        }
      }
    } else if (content.documentText() != null) {
      for (String line : content.documentText().split("\\R", -1)) body.append(paragraph(line, 22, "222222", false));
    } else {
    body.append(paragraph(content.name(), 36, color, true));
    body.append(paragraph(content.role(), 24, "222222", false));
    body.append(paragraph(content.contact(), 20, "555555", false));
    var values = content.values();
    for (int i = 3; i < values.size(); i++) {
      if (values.get(i).isBlank()) continue;
      body.append(paragraph(TITLES.get(i - 3), 26, color, true));
      for (String line : values.get(i).split("\n")) body.append(paragraph(line, 22, "222222", false));
    }
    }
    var output = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
      entry(zip, "[Content_Types].xml", """
          <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
          </Types>""");
      entry(zip, "_rels/.rels", """
          <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
          </Relationships>""");
      entry(zip, "word/document.xml", """
          <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
          """ + body + """
          <w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="800" w:right="840" w:bottom="800" w:left="840"/></w:sectPr>
          </w:body></w:document>""");
    }
    return output.toByteArray();
  }
  private boolean hasContent(ResumeLayoutDTO.SectionDTO section) {
    return section.entries().stream().anyMatch(e -> !e.title().isBlank() || !e.subtitle().isBlank()
        || !e.details().isBlank() || !e.startDate().isBlank() || !e.endDate().isBlank());
  }
  private void layoutPdf(Document document, ResumeLayoutDTO layout, DeviceRgb color) {
    var b = layout.basics();
    if (!b.name().isBlank()) document.add(new Paragraph(b.name()).setFontSize(22).setTextAlignment(TextAlignment.CENTER));
    String contact = String.join(" | ", List.of(b.phone(), b.email()).stream().filter(s -> !s.isBlank()).toList());
    if (!contact.isBlank()) document.add(new Paragraph(contact).setTextAlignment(TextAlignment.CENTER));
    if (!b.role().isBlank()) document.add(new Paragraph("求职意向：" + b.role()).setTextAlignment(TextAlignment.CENTER));
    String extras = String.join(" | ", List.of(b.gender(), b.age(), b.location(), b.website()).stream().filter(s -> !s.isBlank()).toList());
    if (!extras.isBlank()) document.add(new Paragraph(extras).setTextAlignment(TextAlignment.CENTER));
    if (!b.notes().isBlank()) document.add(new Paragraph(b.notes()));
    for (var section : layout.sections()) {
      if (!hasContent(section)) continue;
      document.add(new Paragraph(section.title()).setFontColor(color).setFontSize(13).setMarginTop(18).setKeepWithNext(true));
      for (var entry : section.entries()) {
        String dates = String.join(" — ", List.of(entry.startDate(), entry.endDate()).stream().filter(s -> !s.isBlank()).toList());
        if (!entry.title().isBlank() || !dates.isBlank()) {
          var table = new Table(new float[] {3, 1}).useAllAvailableWidth();
          table.addCell(new Cell().setBorder(Border.NO_BORDER).add(new Paragraph(entry.title())));
          table.addCell(new Cell().setBorder(Border.NO_BORDER).add(new Paragraph(dates).setTextAlignment(TextAlignment.RIGHT)));
          document.add(table);
        }
        if (!entry.subtitle().isBlank()) document.add(new Paragraph(entry.subtitle()));
        for (String line : entry.details().split("\\R", -1)) document.add(new Paragraph(line.isEmpty() ? " " : line).setMarginBottom(4));
      }
    }
  }

  private String paragraph(String value, int size, String color, boolean heading) {
    return "<w:p><w:pPr><w:spacing w:after=\"120\"/>" + (heading ? "<w:keepNext/>" : "")
        + "</w:pPr><w:r><w:rPr><w:rFonts w:ascii=\"Calibri\" w:eastAsia=\"微软雅黑\"/>"
        + "<w:sz w:val=\"" + size + "\"/><w:color w:val=\"" + color + "\"/>"
        + (heading ? "<w:b/>" : "") + "</w:rPr><w:t xml:space=\"preserve\">"
        + value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        + "</w:t></w:r></w:p>";
  }
  private void entry(ZipOutputStream zip, String path, String xml) throws IOException {
    zip.putNextEntry(new ZipEntry(path));
    zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + xml).getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }
}
