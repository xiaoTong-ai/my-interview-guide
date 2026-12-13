package interview.guide.modules.resume.service;

import com.itextpdf.io.font.FontProgram;
import com.itextpdf.io.font.FontProgramFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfStream;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.TextRenderInfo;
import com.itextpdf.kernel.pdf.canvas.parser.listener.LocationTextExtractionStrategy;
import interview.guide.infrastructure.file.PdfDigitGlyphRecovery;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ResumePdfTextRecovery {
  public String recover(byte[] bytes, String filename, String parsed) {
    if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".pdf") || !parsed.contains("\uFFFD")) return parsed;
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(bytes)))) {
      var text = new StringBuilder();
      var digitRecovery = new PdfDigitGlyphRecovery(pdf);
      for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
        text.append(PdfTextExtractor.getTextFromPage(pdf.getPage(i), new EmbeddedDigitStrategy(digitRecovery))).append('\n');
      }
      String candidate = text.toString();
      // 只在独立提取确实恢复了字符、正文没有明显缺失时使用；绝不把 � 猜成某个数字。
      long originalBad = parsed.chars().filter(c -> c == 0xFFFD).count();
      long candidateBad = candidate.chars().filter(c -> c == 0xFFFD).count();
      if (candidateBad < originalBad && sameVisibleText(parsed, candidate)) {
        log.info("简历 PDF 备用提取改善字符映射: before={}, after={}", originalBad, candidateBad);
        // Preserve Tika's original order and whitespace; only replace verified bad characters.
        String visible = candidate.replaceAll("(?U)\\s+", "");
        var repaired = new StringBuilder(parsed);
        int position = 0;
        for (int i = 0; i < parsed.length(); i++) {
          char c = parsed.charAt(i);
          if (Character.isWhitespace(c)) continue;
          if (c == '\uFFFD') repaired.setCharAt(i, visible.charAt(position));
          position++;
        }
        return repaired.toString();
      }
      // Multi-column PDFs can have a different extraction order. Recover only digit groups
      // with unique, identical local anchors on both sides; retain the original text order.
      String source = parsed.replaceAll("(?U)\\s+", "");
      String target = candidate.replaceAll("(?U)\\s+", "");
      var repaired = new StringBuilder(parsed);
      var offsets = new ArrayList<Integer>();
      for (int k = 0; k < parsed.length(); k++) if (!Character.isWhitespace(parsed.charAt(k))) offsets.add(k);
      var groups = Pattern.compile("\uFFFD+").matcher(source);
      while (groups.find()) {
        int from = groups.start(), to = groups.end();
        int left = Math.max(source.lastIndexOf('\uFFFD', from - 1) + 1, from - 12);
        int rightBad = source.indexOf('\uFFFD', to);
        int right = Math.min(source.length(), Math.min(to + 12, rightBad < 0 ? source.length() : rightBad));
        String prefix = source.substring(Math.max(0, left), from), suffix = source.substring(to, right);
        String digits = null;
        search: for (int l = prefix.length(); l >= 1; l--) {
          for (int r = suffix.length(); r >= 1; r--) {
            if (l + r < 8) continue;
            var anchored = Pattern.compile(Pattern.quote(prefix.substring(prefix.length() - l))
                + "([0-9]{" + (to - from) + "})" + Pattern.quote(suffix.substring(0, r))).matcher(target);
            if (!anchored.find()) continue;
            String value = anchored.group(1);
            if (anchored.find()) continue;
            digits = value; break search;
          }
        }
        if (digits == null) continue;
        for (int k = from; k < to; k++) repaired.setCharAt(offsets.get(k), digits.charAt(k - from));
      }
      return repaired.toString();
    } catch (Exception e) {
      log.warn("简历 PDF 备用提取失败，保留原提取结果", e);
    }
    return parsed;
  }
  /** Some producers supply a broken ToUnicode entry even though the embedded TTF cmap is valid.
   * Recover digits using the actual CID -> GID -> Unicode mapping, never surrounding prose. */
  private static class EmbeddedDigitStrategy extends LocationTextExtractionStrategy {
    private final PdfDigitGlyphRecovery digitRecovery;
    EmbeddedDigitStrategy(PdfDigitGlyphRecovery digitRecovery) { this.digitRecovery = digitRecovery; }
    private final Map<PdfStream, FontProgram> programs = new IdentityHashMap<>();
    @Override public void eventOccurred(IEventData data, EventType type) {
      if (type == EventType.RENDER_TEXT) {
        var info = (TextRenderInfo) data;
        digitRecovery.recover(info);
        var font = info.getFont();
        var dictionary = font.getPdfObject();
        var descendants = dictionary.getAsArray(PdfName.DescendantFonts);
        var cidFont = descendants == null ? dictionary : descendants.getAsDictionary(0);
        var descriptor = cidFont.getAsDictionary(PdfName.FontDescriptor);
        var embedded = descriptor == null ? null : descriptor.getAsStream(PdfName.FontFile2);
        if (embedded != null) {
          FontProgram program = programs.computeIfAbsent(embedded, stream -> {
            try { return FontProgramFactory.createFont(stream.getBytes()); }
            catch (Exception e) { log.debug("嵌入字体不能提供备用数字映射", e); return null; }
          });
          if (program != null) {
            var glyphs = font.decodeIntoGlyphLine(info.getPdfString());
            var cidMap = cidFont.getAsStream(PdfName.CIDToGIDMap);
            byte[] gids = cidMap == null ? null : cidMap.getBytes();
            for (int i = glyphs.start; i < glyphs.end; i++) {
              var glyph = glyphs.get(i);
              if (glyph.getUnicode() > 0 && glyph.getUnicode() != 0xFFFD) continue;
              int code = glyph.getCode();
              if (gids != null) {
                if (code * 2 + 1 >= gids.length) continue;
                code = (gids[code * 2] & 255) * 256 + (gids[code * 2 + 1] & 255);
              }
              var actual = program.getGlyphByCode(code);
              if (actual != null && actual.getUnicode() >= '0' && actual.getUnicode() <= '9') {
                glyph.setUnicode(actual.getUnicode());
                glyph.setChars(new char[]{(char) actual.getUnicode()});
              }
            }
          }
        }
      }
      super.eventOccurred(data, type);
    }
  }
  private boolean sameVisibleText(String parsed, String candidate) {
    String source = parsed.replaceAll("(?U)\\s+", "");
    String target = candidate.replaceAll("(?U)\\s+", "");
    if (source.length() != target.length()) return false;
    for (int i = 0; i < source.length(); i++) {
      if (source.charAt(i) != '\uFFFD' && source.charAt(i) != target.charAt(i)) return false;
    }
    return true;
  }
}
