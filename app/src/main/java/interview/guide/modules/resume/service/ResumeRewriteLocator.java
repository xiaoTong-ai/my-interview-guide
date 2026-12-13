package interview.guide.modules.resume.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Maps model references back to exact source offsets. Never changes the source to match a model. */
final class ResumeRewriteLocator {
  record Span(int start, int end) {
    String text(String source) { return source.substring(start, end); }
  }
  record Fragment(String id, Span span) {}
  record Patch(String before, String after) {}
  private record TextMap(String text, List<Integer> starts, List<Integer> ends) {}

  private ResumeRewriteLocator() {}

  static List<Fragment> fragments(String source) {
    var result = new ArrayList<Fragment>();
    var lines = Pattern.compile("[^\\r\\n]+").matcher(source);
    while (lines.find()) {
      for (int from = lines.start(); from < lines.end();) {
        int to = Math.min(from + 1600, lines.end());
        if (to < lines.end() && Character.isLowSurrogate(source.charAt(to))) to--;
        if (!source.substring(from, to).isBlank())
          result.add(new Fragment("fragment-" + (result.size() + 1), new Span(from, to)));
        from = to;
      }
    }
    return List.copyOf(result);
  }

  static String promptSource(String source, List<Fragment> fragments) {
    var result = new StringBuilder();
    for (var fragment : fragments)
      result.append('[').append(fragment.id()).append("]\n")
          .append(fragment.span().text(source)).append("\n\n");
    return result.toString();
  }

  static Span locate(String source, List<Fragment> fragments, String id, String before) {
    if (id != null && !id.isBlank()) {
      var fragment = fragments.stream().filter(item -> item.id().equals(id)).findFirst()
          .orElseThrow(() -> failure(ResumeRewriteException.Reason.INVALID_FRAGMENT_ID,
              "模型引用了不存在的原文片段，请重试"));
      // A valid ID names the entire immutable fragment. Reject conflicting copied text.
      if (before != null && !before.isBlank()
          && !normalized(before).equals(normalized(fragment.span().text(source))))
        throw failure(ResumeRewriteException.Reason.FRAGMENT_MISMATCH,
            "片段编号与返回原文不一致，请重试");
      return fragment.span();
    }
    if (before == null || before.isBlank())
      throw failure(ResumeRewriteException.Reason.INVALID_OUTPUT, "模型未返回原文片段，请重试");
    int exact = source.indexOf(before);
    if (exact >= 0) {
      if (exact != source.lastIndexOf(before)) throw ambiguous();
      return new Span(exact, exact + before.length());
    }
    var map = map(source);
    String needle = normalized(before);
    if (needle.isEmpty()) throw failure(ResumeRewriteException.Reason.FRAGMENT_NOT_FOUND,
        "未能唯一定位需要修改的原文，请重试或自行编辑");
    var matches = new ArrayList<Span>();
    for (int at = map.text().indexOf(needle); at >= 0; at = map.text().indexOf(needle, at + 1)) {
      int end = at + needle.length();
      // Do not match only part of a normalized ligature/supplementary character.
      if (at > 0 && map.starts().get(at).equals(map.starts().get(at - 1))) continue;
      if (end < map.text().length() && map.ends().get(end - 1).equals(map.ends().get(end))) continue;
      matches.add(new Span(map.starts().get(at), map.ends().get(end - 1)));
      if (matches.size() > 1) throw ambiguous();
    }
    if (matches.isEmpty()) throw failure(ResumeRewriteException.Reason.FRAGMENT_NOT_FOUND,
        "未能唯一定位需要修改的原文，请重试或自行编辑");
    return matches.getFirst();
  }

  /** Add unchanged context for repeated fragment text so existing adoption remains unique. */
  static Patch patch(String source, Span span, String replacement) {
    int from = span.start(), to = span.end();
    while (true) {
      String before = source.substring(from, to);
      if (source.indexOf(before) == source.lastIndexOf(before))
        return new Patch(before, source.substring(from, span.start()) + replacement
            + source.substring(span.end(), to));
      if (to - from >= 6000 || (from == 0 && to == source.length())) throw ambiguous();
      from = Math.max(0, from - 32); to = Math.min(source.length(), to + 32);
      if (from > 0 && Character.isLowSurrogate(source.charAt(from))) from--;
      if (to < source.length() && Character.isLowSurrogate(source.charAt(to))) to++;
    }
  }

  private static String normalized(String value) { return map(value).text(); }
  private static TextMap map(String value) {
    var text = new StringBuilder();
    var starts = new ArrayList<Integer>(); var ends = new ArrayList<Integer>();
    for (int i = 0; i < value.length();) {
      int length = Character.charCount(value.codePointAt(i));
      String next = Normalizer.normalize(value.substring(i, i + length), Normalizer.Form.NFKC);
      for (int j = 0; j < next.length(); j++) {
        char c = next.charAt(j);
        if (Character.isWhitespace(c) || Character.isSpaceChar(c)) continue;
        text.append(c); starts.add(i); ends.add(i + length);
      }
      i += length;
    }
    return new TextMap(text.toString(), starts, ends);
  }
  private static ResumeRewriteException ambiguous() {
    return failure(ResumeRewriteException.Reason.FRAGMENT_AMBIGUOUS,
        "未能唯一定位需要修改的原文：存在多处相同片段，请选择编号片段重试或自行编辑");
  }
  private static ResumeRewriteException failure(ResumeRewriteException.Reason reason, String message) {
    return new ResumeRewriteException(reason, message);
  }
}
