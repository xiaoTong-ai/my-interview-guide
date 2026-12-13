package interview.guide.infrastructure.export;

import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.pdf.PdfArray;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfLiteral;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfNumber;
import com.itextpdf.kernel.pdf.PdfObject;
import com.itextpdf.kernel.pdf.PdfOutputStream;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfStream;
import com.itextpdf.kernel.pdf.PdfString;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.TextRenderInfo;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.infrastructure.file.PdfDigitGlyphRecovery;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Edits text operators in the original PDF, retaining page resources and all graphics.
 * Unsupported fonts/layouts fail explicitly rather than silently regenerating a template. */
@Slf4j
@Component
public class OriginalPdfTextEditor {
  private static BusinessException unsupported(String detail) {
    return new BusinessException(ErrorCode.BAD_REQUEST, "无法在原模板内完成此修改：" + detail);
  }
  public byte[] edit(byte[] original, String source, String target) {
    if (source.equals(target)) return original;
    try (var bytes = new ByteArrayOutputStream();
        var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(original)), new PdfWriter(bytes))) {
      var pages = new ArrayList<Capture>();
      var digits = new PdfDigitGlyphRecovery(pdf);
      for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
        var capture = new Capture(digits);
        capture.processPageContent(pdf.getPage(page));
        pages.add(capture);
      }
      String originalText = compact(source);
      locate(pages, originalText);
      String[] mapping = align(originalText, target);
      for (int page = 0; page < pages.size(); page++) {
        var outputBytes = new ByteArrayOutputStream();
        var output = new PdfOutputStream(outputBytes);
        for (var op : pages.get(page).operations) {
          var replacement = new StringBuilder();
          boolean changed = false;
          int character = 0;
          for (int i = 0; i < op.text.length(); i++) {
            char c = op.text.charAt(i);
            if (Character.isWhitespace(c)) { replacement.append(c); continue; }
            int sourceIndex = op.positions[character++];
            String next = sourceIndex < 0 ? String.valueOf(c) : mapping[sourceIndex];
            replacement.append(next);
            changed |= sourceIndex >= 0 && !next.equals(String.valueOf(c == 0 ? '\uFFFD' : c));
          }
          if (changed) {
            if (!Set.of("Tj", "TJ").contains(op.operator.toString()) || op.font == null) throw unsupported("包含嵌套或特殊文字对象");
            String next = replacement.toString();
            if (next.codePoints().anyMatch(c -> !op.font.containsGlyph(c))) throw unsupported("原文件嵌入字体缺少新增字符，请使用包含完整字体的源文件");
            float width = op.font.getWidth(next) / 1000f * op.size
                + next.length() * op.charSpacing + next.chars().filter(c -> c == ' ').count() * op.wordSpacing;
            // Never squeeze fonts, overlap neighbouring text or change paragraph geometry.
            if (width > op.advance + 0.5f) throw unsupported("文字超过原位置可用宽度，请缩短文字后重试");
            float correction = (width - op.advance) * 1000f / op.size;
            var array = new PdfArray();
            array.add(new PdfString(op.font.convertToBytes(next)));
            array.add(new PdfNumber(correction));
            output.write(array).writeSpace().writeBytes("TJ\n".getBytes(StandardCharsets.US_ASCII));
          } else {
            for (var operand : op.operands) output.write(operand).writeSpace();
            output.writeNewLine();
          }
        }
        pdf.getPage(page + 1).getPdfObject().put(PdfName.Contents, new PdfStream(outputBytes.toByteArray()));
      }
      pdf.close();
      return bytes.toByteArray();
    } catch (BusinessException e) {
      throw e;
    } catch (Exception e) {
      log.warn("原模板 PDF 文字替换失败", e);
      throw unsupported("PDF 文字无法安全替换，请使用可编辑源文件");
    }
  }
  private static String compact(String value) { return value.replaceAll("(?U)\\s+", ""); }

  /** LCS assigns replacements to source characters without changing unaffected text runs. */
  static String[] align(String source, String rawTarget) {
    String target = compact(rawTarget);
    var offsets = new ArrayList<Integer>();
    for (int k = 0; k < rawTarget.length(); k++) if (!Character.isWhitespace(rawTarget.charAt(k))) offsets.add(k);
    int prefix = 0;
    while (prefix < source.length() && prefix < target.length() && source.charAt(prefix) == target.charAt(prefix)) prefix++;
    int suffix = 0;
    while (suffix < source.length() - prefix && suffix < target.length() - prefix
        && source.charAt(source.length() - 1 - suffix) == target.charAt(target.length() - 1 - suffix)) suffix++;
    int n = source.length() - prefix - suffix, m = target.length() - prefix - suffix;
    if ((long) (n + 1) * (m + 1) > 12_000_000) throw unsupported("修改范围过大，请分段修改");
    int[][] lcs = new int[n + 1][m + 1];
    for (int i = n - 1; i >= 0; i--) for (int j = m - 1; j >= 0; j--)
      lcs[i][j] = source.charAt(prefix + i) == target.charAt(prefix + j) ? 1 + lcs[i + 1][j + 1] : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
    String[] result = source.chars().mapToObj(c -> String.valueOf((char) c)).toArray(String[]::new);
    int i = 0, j = 0;
    while (i < n || j < m) {
      if (i < n && j < m && source.charAt(prefix + i) == target.charAt(prefix + j)) { i++; j++; continue; }
      int start = i, from = j;
      while (i < n || j < m) {
        if (i < n && j < m && source.charAt(prefix + i) == target.charAt(prefix + j)) break;
        if (j < m && (i == n || lcs[i][j + 1] >= lcs[i + 1][j])) j++; else i++;
      }
      int rawStart = prefix + from < offsets.size() ? offsets.get(prefix + from) : rawTarget.length();
      int rawEnd = j > from ? offsets.get(prefix + j - 1) + 1 : rawStart;
      if (i == start && j > from) rawEnd = prefix + j < offsets.size() ? offsets.get(prefix + j) : rawTarget.length();
      String replacement = rawTarget.substring(rawStart, rawEnd);
      if (i == start) {
        if (prefix + start == 0) { if (result.length == 0) throw unsupported("原稿无可编辑文字"); result[0] = replacement + result[0]; }
        else result[prefix + start - 1] += replacement;
      } else {
        Arrays.fill(result, prefix + start, prefix + i, "");
        // Distribute new characters across original runs; keep original font and baseline.
        for (int k = 0; k < replacement.length(); k++) result[prefix + start + Math.min(k, i - start - 1)] += replacement.charAt(k);
      }
    }
    return result;
  }
  private static void locate(List<Capture> pages, String source) {
    boolean[] used = new boolean[source.length()];
    for (var page : pages) {
      var ordered = new ArrayList<>(page.operations.stream().filter(op -> !op.text.isEmpty()).toList());
      ordered.sort(Comparator.comparingDouble((Operation op) -> op.y).reversed());
      var rows = new ArrayList<List<Operation>>();
      for (var op : ordered) {
        if (rows.isEmpty() || Math.abs(rows.getLast().getFirst().y - op.y) > 3f) rows.add(new ArrayList<>());
        rows.getLast().add(op);
      }
      for (var row : rows) {
        row.sort(Comparator.comparingDouble(op -> op.x));
        var value = new StringBuilder();
        for (var op : row) value.append(compact(op.text).replace('\0', '\uFFFD').replaceAll("[•▪●]", ""));
        if (value.isEmpty()) continue;
        int start = -1;
        for (int at = source.indexOf(value.toString()); at >= 0; at = source.indexOf(value.toString(), at + 1)) {
          boolean free = true;
          for (int i = at; i < at + value.length(); i++) if (used[i]) { free = false; break; }
          if (free) { start = at; break; }
        }
        if (start < 0) throw unsupported("原文行无法可靠定位，请使用可编辑源文件");
        int index = start;
        for (var op : row) {
          String text = compact(op.text); op.positions = new int[text.length()]; Arrays.fill(op.positions, -1);
          for (int i = 0; i < text.length(); i++) {
            if ("•▪●".indexOf(text.charAt(i)) >= 0) continue;
            op.positions[i] = index; used[index++] = true;
          }
        }
      }
      for (var op : page.operations) if (op.positions == null) op.positions = new int[0];
    }
    for (boolean found : used) if (!found) throw unsupported("部分原文没有可编辑文字对象，请使用可编辑源文件");
  }
  private static class Operation {
    int[] positions;
    PdfLiteral operator;
    List<PdfObject> operands;
    String text = "";
    PdfFont font;
    float size, advance, charSpacing, wordSpacing, x, y;
  }
  private static class Capture extends PdfCanvasProcessor {
    final List<Operation> operations = new ArrayList<>();
    final Listener listener;
    int depth;
    Capture(PdfDigitGlyphRecovery digits) { this(new Listener(digits)); }
    Capture(Listener listener) { super(listener); this.listener = listener; }
    @Override protected void invokeOperator(PdfLiteral operator, List<PdfObject> operands) {
      if (depth > 0) { super.invokeOperator(operator, operands); return; }
      if ("BI".equals(operator.toString())) throw unsupported("包含内联图像，需可编辑源文件");
      var op = new Operation(); op.operator = operator; op.operands = new ArrayList<>(operands);
      listener.operation = op;
      depth++;
      try { super.invokeOperator(operator, operands); } finally { depth--; listener.operation = null; }
      if ("TJ".equals(operator.toString()) && !operands.isEmpty() && operands.getFirst() instanceof PdfArray array) {
        for (int i = 0; i < array.size(); i++) {
          if (array.get(i) instanceof PdfNumber number) op.advance -= number.floatValue() / 1000f * op.size;
        }
      }
      operations.add(op);
    }
  }
  private static class Listener implements IEventListener {
    Operation operation;
    final PdfDigitGlyphRecovery digits;
    Listener(PdfDigitGlyphRecovery digits) { this.digits = digits; }
    @Override public void eventOccurred(IEventData data, EventType type) {
      if (type != EventType.RENDER_TEXT || operation == null) return;
      var info = (TextRenderInfo) data;
      digits.recover(info);
      if (operation.text.isEmpty()) {
        operation.x = info.getBaseline().getStartPoint().get(0);
        operation.y = info.getBaseline().getStartPoint().get(1);
      }
      operation.text += info.getText(); operation.font = info.getFont(); operation.size = info.getFontSize();
      operation.advance += info.getUnscaledWidth() / (info.getHorizontalScaling() / 100f);
      operation.charSpacing = info.getCharSpacing(); operation.wordSpacing = info.getWordSpacing();
    }
    @Override public Set<EventType> getSupportedEvents() { return Set.of(EventType.RENDER_TEXT); }
  }
}
