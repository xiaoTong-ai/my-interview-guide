package interview.guide.modules.resume.service;

import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import com.itextpdf.kernel.pdf.canvas.parser.listener.LocationTextExtractionStrategy;
import java.io.ByteArrayInputStream;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class ResumePdfTextRecovery {
  public String recover(byte[] bytes, String filename, String parsed) {
    if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".pdf") || !parsed.contains("\uFFFD")) return parsed;
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(bytes)))) {
      var text = new StringBuilder();
      for (int i = 1; i <= pdf.getNumberOfPages(); i++) {
        text.append(PdfTextExtractor.getTextFromPage(pdf.getPage(i), new LocationTextExtractionStrategy())).append('\n');
      }
      String candidate = text.toString();
      // 只在独立提取确实恢复了字符、正文没有明显缺失时使用；绝不把 � 猜成某个数字。
      long originalBad = parsed.chars().filter(c -> c == 0xFFFD).count();
      long candidateBad = candidate.chars().filter(c -> c == 0xFFFD).count();
      if (candidateBad < originalBad && sameVisibleText(parsed, candidate)) {
        log.info("简历 PDF 备用提取改善字符映射: before={}, after={}", originalBad, candidateBad);
        return candidate;
      }
    } catch (Exception e) {
      log.warn("简历 PDF 备用提取失败，保留原提取结果", e);
    }
    return parsed;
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
