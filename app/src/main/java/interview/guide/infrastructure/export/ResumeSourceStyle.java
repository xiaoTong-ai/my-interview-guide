package interview.guide.infrastructure.export;

import com.itextpdf.kernel.colors.Color;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.Matrix;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Vector;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.EventType;
import com.itextpdf.kernel.pdf.canvas.parser.PdfCanvasProcessor;
import com.itextpdf.kernel.pdf.canvas.parser.data.IEventData;
import com.itextpdf.kernel.pdf.canvas.parser.data.PathRenderInfo;
import com.itextpdf.kernel.pdf.canvas.parser.data.TextRenderInfo;
import com.itextpdf.kernel.pdf.canvas.parser.listener.IEventListener;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.io.ByteArrayInputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Typography and section decoration measured from the uploaded PDF, not a chosen template. */
record ResumeSourceStyle(PageSize page, String fontName, float bodySize, float headingSize,
    float nameSize, float left, float right, float top, Color ink, Color headingInk, Color dateInk, Color band) {
  private record Run(String text, float x, float y, float endX, float size, String font, Color color) {}
  private record Band(float x, float width, Color color) {}
  static ResumeSourceStyle read(byte[] original) {
    try (var pdf = new PdfDocument(new PdfReader(new ByteArrayInputStream(original)))) {
      var listener = new StyleListener(pdf.getFirstPage().getPageSize().getWidth());
      new PdfCanvasProcessor(listener).processPageContent(pdf.getFirstPage());
      if (listener.runs.isEmpty()) throw new BusinessException(ErrorCode.RESUME_PARSE_FAILED, "原稿没有可读取的文字样式");
      var sizes = new HashMap<Float, Integer>(); var fonts = new HashMap<String, Integer>();
      for (var run : listener.runs) {
        sizes.merge(run.size, run.text.length(), Integer::sum);
        fonts.merge(run.font, run.text.length(), Integer::sum);
      }
      float body = sizes.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
      String face = fonts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
      var inkWeights = new HashMap<String, Integer>();
      for (var run : listener.runs) if (run.size == body)
        inkWeights.merge(Arrays.toString(run.color.getColorValue()), run.text.length(), Integer::sum);
      String mainInk = inkWeights.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
      var bodyRun = listener.runs.stream().filter(run -> run.size == body
          && Arrays.toString(run.color.getColorValue()).equals(mainInk)).findFirst().orElseThrow();
      float heading = body * 1.1f; Color headingColor = bodyRun.color;
      var rows = new ArrayList<List<Run>>();
      var sorted = new ArrayList<>(listener.runs); sorted.sort(Comparator.comparingDouble((Run run) -> run.y).reversed());
      for (var run : sorted) {
        if (rows.isEmpty() || Math.abs(rows.getLast().getFirst().y - run.y) > 3) rows.add(new ArrayList<>());
        rows.getLast().add(run);
      }
      for (var row : rows) {
        row.sort(Comparator.comparingDouble(Run::x));
        String text = Normalizer.normalize(row.stream().map(Run::text).reduce("", String::concat), Normalizer.Form.NFKC).strip();
        if (text.matches("教育背景|教育经历|专业技能|项目经历|工作经历|实习经历|竞赛经历|个人评价|获奖经历")) {
          heading = row.getFirst().size; headingColor = row.getFirst().color; break;
        }
      }
      var page = new PageSize(pdf.getFirstPage().getPageSize());
      float left = (float) listener.runs.stream().mapToDouble(Run::x).min().orElse(40);
      float right = page.getWidth() - (float) listener.runs.stream().mapToDouble(Run::endX).max().orElse(page.getWidth() - 40);
      Band band = listener.bands.stream().max(Comparator.comparingDouble(Band::width)).orElse(null);
      if (band != null) { left = band.x; right = page.getWidth() - band.x - band.width; }
      float maxY = (float) listener.runs.stream().mapToDouble(run -> run.y + run.size).max().orElse(page.getHeight() - 40);
      float name = listener.runs.stream().map(Run::size).max(Float::compare).orElse(body * 1.4f);
      Color dateColor = listener.runs.stream().filter(run -> run.x > page.getWidth() * 0.65f
          && run.text.chars().anyMatch(Character::isDigit)).map(Run::color).findFirst().orElse(bodyRun.color);
      return new ResumeSourceStyle(page, face, body, heading, name, clamp(left, 18, 80), clamp(right, 18, 80),
          clamp(page.getHeight() - maxY, 18, 80), bodyRun.color, headingColor, dateColor, band == null ? null : band.color);
    } catch (BusinessException e) { throw e; }
    catch (Exception e) { throw new BusinessException(ErrorCode.EXPORT_PDF_FAILED, "无法读取原简历样式", e); }
  }
  private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
  private static Color rgb(Color color) {
    float[] c = color.getColorValue();
    if (c.length == 1) return new DeviceRgb(c[0], c[0], c[0]);
    if (c.length == 3) return new DeviceRgb(c[0], c[1], c[2]);
    if (c.length == 4) return new DeviceRgb((1 - c[0]) * (1 - c[3]), (1 - c[1]) * (1 - c[3]), (1 - c[2]) * (1 - c[3]));
    return new DeviceRgb(0, 0, 0);
  }
  private static class StyleListener implements IEventListener {
    final List<Run> runs = new ArrayList<>(); final List<Band> bands = new ArrayList<>(); final float width;
    StyleListener(float width) { this.width = width; }
    @Override public Set<EventType> getSupportedEvents() { return Set.of(EventType.RENDER_TEXT, EventType.RENDER_PATH); }
    @Override public void eventOccurred(IEventData data, EventType type) {
      if (type == EventType.RENDER_TEXT) {
        var info = (TextRenderInfo) data; var matrix = info.getGraphicsState().getCtm();
        float scale = (float) Math.hypot(matrix.get(Matrix.I21), matrix.get(Matrix.I22));
        float size = Math.round(info.getFontSize() * scale * 10) / 10f;
        if (size < 4 || size > 40 || info.getText().isBlank()) return;
        String font = info.getFont().getFontProgram().getFontNames().getFontName();
        runs.add(new Run(info.getText(), info.getBaseline().getStartPoint().get(0),
            info.getBaseline().getStartPoint().get(1), info.getBaseline().getEndPoint().get(0), size,
            font == null ? "" : font.replaceFirst("^[A-Z]{6}\\+", ""), rgb(info.getFillColor())));
      } else {
        var info = (PathRenderInfo) data;
        if ((info.getOperation() & PathRenderInfo.FILL) == 0) return;
        Color fill = rgb(info.getFillColor()); float[] color = fill.getColorValue();
        if (Math.min(color[0], Math.min(color[1], color[2])) < 0.75f
            || Math.max(color[0], Math.max(color[1], color[2])) - Math.min(color[0], Math.min(color[1], color[2])) < 0.015f) return;
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (var path : info.getPath().getSubpaths()) for (var point : path.getPiecewiseLinearApproximation()) {
          var v = new Vector((float) point.getX(), (float) point.getY(), 1).cross(info.getCtm());
          minX = Math.min(minX, v.get(0)); maxX = Math.max(maxX, v.get(0)); minY = Math.min(minY, v.get(1)); maxY = Math.max(maxY, v.get(1));
        }
        if (maxX - minX > width * 0.5f && maxY - minY > 2 && maxY - minY < 30)
          bands.add(new Band(minX, maxX - minX, fill));
      }
    }
  }
}
