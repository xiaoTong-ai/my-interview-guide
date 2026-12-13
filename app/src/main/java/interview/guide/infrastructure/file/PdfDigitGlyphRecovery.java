package interview.guide.infrastructure.file;

import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfSimpleFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDictionary;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfName;
import com.itextpdf.kernel.pdf.PdfNumber;
import com.itextpdf.kernel.pdf.PdfStream;
import com.itextpdf.kernel.pdf.canvas.parser.data.TextRenderInfo;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Recover unmapped Type3 digits only when their vector outlines match a known digit
 * in the same file. No language model, font-name heuristic or hardcoded glyph IDs. */
public final class PdfDigitGlyphRecovery {
  private record Shape(String operators, double[] points) {}
  private record Known(int digit, Shape shape) {}
  private final Map<PdfDictionary, Map<Integer, Integer>> mappings = new HashMap<>();
  public PdfDigitGlyphRecovery(PdfDocument pdf) {
    var fonts = new ArrayList<PdfDictionary>();
    for (int p = 1; p <= pdf.getNumberOfPages(); p++) {
      var dictionary = pdf.getPage(p).getResources().getResource(PdfName.Font);
      if (dictionary == null) continue;
      for (var name : dictionary.keySet()) {
        var font = dictionary.getAsDictionary(name);
        if (PdfName.Type3.equals(font.getAsName(PdfName.Subtype)) && !fonts.contains(font)) fonts.add(font);
      }
    }
    var known = new ArrayList<Known>();
    for (var dictionary : fonts) {
      PdfFont font = PdfFontFactory.createFont(dictionary);
      for (var entry : encoding(dictionary).entrySet()) {
        var glyph = font.getFontProgram().getGlyphByCode(entry.getKey());
        if (glyph == null || glyph.getUnicode() < '0' || glyph.getUnicode() > '9') continue;
        var shape = shape(dictionary.getAsDictionary(PdfName.CharProcs).getAsStream(entry.getValue()));
        if (shape != null) known.add(new Known(glyph.getUnicode(), shape));
      }
    }
    for (var dictionary : fonts) {
      PdfFont font = PdfFontFactory.createFont(dictionary);
      var map = new HashMap<Integer, Integer>();
      for (var entry : encoding(dictionary).entrySet()) {
        var glyph = font.getFontProgram().getGlyphByCode(entry.getKey());
        if (glyph == null || (glyph.getUnicode() > 0 && glyph.getUnicode() != 65533)) continue;
        var value = shape(dictionary.getAsDictionary(PdfName.CharProcs).getAsStream(entry.getValue()));
        if (value == null) continue;
        double best = Double.MAX_VALUE, second = Double.MAX_VALUE; int digit = -1;
        var distances = new HashMap<Integer, Double>();
        for (var reference : known) distances.merge(reference.digit, distance(value, reference.shape), Math::min);
        for (var reference : distances.entrySet()) {
          if (reference.getValue() < best) { second = best; best = reference.getValue(); digit = reference.getKey(); }
          else second = Math.min(second, reference.getValue());
        }
        if (best < 0.025 && second - best > 0.04) map.put(entry.getKey(), digit);
      }
      mappings.put(dictionary, map);
    }
  }
  public void recover(TextRenderInfo info) {
    var map = mappings.get(info.getFont().getPdfObject());
    if (map == null || map.isEmpty()) return;
    var glyphs = info.getFont().decodeIntoGlyphLine(info.getPdfString());
    for (int i = glyphs.start; i < glyphs.end; i++) {
      var glyph = glyphs.get(i); Integer digit = map.get(glyph.getCode());
      if (digit != null) {
        glyph.setUnicode(digit); glyph.setChars(new char[]{(char) digit.intValue()});
        // Simple-font decoding copies the ToUnicode characters on every invocation.
        // Correct the verified cached mapping too, before TextRenderInfo computes its text.
        if (info.getFont() instanceof PdfSimpleFont<?> simple && simple.getToUnicode() != null) {
          char[] mapped = simple.getToUnicode().lookup(glyph.getCode());
          if (mapped != null && mapped.length == 1) mapped[0] = (char) digit.intValue();
        }
      }
    }
  }
  private static Map<Integer, PdfName> encoding(PdfDictionary font) {
    var result = new HashMap<Integer, PdfName>();
    var encoding = font.getAsDictionary(PdfName.Encoding);
    var differences = encoding == null ? null : encoding.getAsArray(PdfName.Differences);
    if (differences == null) return result;
    int code = 0;
    for (int i = 0; i < differences.size(); i++) {
      if (differences.get(i) instanceof PdfNumber number) code = number.intValue();
      else if (differences.get(i) instanceof PdfName name) result.put(code++, name);
    }
    return result;
  }
  private static Shape shape(PdfStream stream) {
    if (stream == null) return null;
    String content = new String(stream.getBytes(), StandardCharsets.US_ASCII);
    int start = content.indexOf("d1");
    if (start < 0 || content.contains(" Do") || content.length() > 30000) return null;
    content = content.substring(start + 2);
    var matcher = Pattern.compile("-?\\d+(?:\\.\\d+)?|[A-Za-z*]+").matcher(content);
    var operators = new StringBuilder(); var coordinates = new ArrayList<Double>();
    while (matcher.find()) {
      String token = matcher.group();
      if (Character.isLetter(token.charAt(0)) || token.charAt(0) == '*') operators.append(token).append(' ');
      else coordinates.add(Double.parseDouble(token));
    }
    if (coordinates.size() < 8 || coordinates.size() % 2 != 0) return null;
    double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
    for (int i = 0; i < coordinates.size(); i += 2) {
      minX = Math.min(minX, coordinates.get(i)); maxX = Math.max(maxX, coordinates.get(i));
      minY = Math.min(minY, coordinates.get(i + 1)); maxY = Math.max(maxY, coordinates.get(i + 1));
    }
    if (maxX == minX || maxY == minY) return null;
    double[] points = new double[coordinates.size()];
    for (int i = 0; i < points.length; i++) points[i] = (coordinates.get(i) - (i % 2 == 0 ? minX : minY)) / (i % 2 == 0 ? maxX - minX : maxY - minY);
    return new Shape(operators.toString(), points);
  }
  private static double distance(Shape a, Shape b) {
    if (!a.operators.equals(b.operators) || a.points.length != b.points.length) return Double.MAX_VALUE;
    double error = 0;
    for (int i = 0; i < a.points.length; i++) error += Math.pow(a.points[i] - b.points[i], 2);
    return Math.sqrt(error / a.points.length);
  }
}
