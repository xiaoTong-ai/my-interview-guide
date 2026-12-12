package interview.guide.modules.resume.service;

import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 不替用户生成未经原始简历支持的具体数字，保留原文并提示核实。 */
public final class ResumeMetricGrounding {
  private static final Pattern NUMBER = Pattern.compile("[0-9]+(?:[.,][0-9]+)*(?:[wW万千亿kK%]+)?");

  private ResumeMetricGrounding() {}

  public static String constrain(String source, String suggestion) {
    if (suggestion == null) return null;
    String original = source == null ? "" : source;
    var known =
        NUMBER.matcher(original).results().map(match -> match.group()).collect(Collectors.toSet());
    var matcher = NUMBER.matcher(suggestion);
    StringBuffer result = new StringBuffer();
    boolean replaced = false;
    while (matcher.find()) {
      boolean supported = known.contains(matcher.group());
      matcher.appendReplacement(result, supported ? matcher.group() : "【待补充真实指标】");
      replaced |= !supported;
    }
    matcher.appendTail(result);
    return result + (replaced ? "（请用原始监控、压测或业务记录核实后填写，勿直接作为个人成果。）" : "");
  }
}
