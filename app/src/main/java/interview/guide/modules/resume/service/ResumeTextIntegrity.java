package interview.guide.modules.resume.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import java.util.List;
import java.util.regex.Pattern;

/** 不猜测损坏的字符；阻止模型引入乱码或更改已有英语等级。 */
public final class ResumeTextIntegrity {
  private static final Pattern QUALIFICATION = Pattern.compile("(?i)CET[\\s-]*[46]|英语[四六46]级");
  private ResumeTextIntegrity() {}
  public static void validateRewrite(String before, String after) {
    if (before.indexOf('\uFFFD') >= 0) {
      throw new BusinessException(ErrorCode.RESUME_PARSE_FAILED, "待改写原文已含乱码，请对照原文件校正后再生成，不能让 AI 猜测丢失数字");
    }
    if (after.indexOf('\uFFFD') >= 0 || after.codePoints().anyMatch(c -> c >= 0xD800 && c <= 0xDFFF)) {
      throw new BusinessException(ErrorCode.RESUME_ANALYSIS_FAILED, "改写结果含不可识别字符，已阻止采纳；请重试或自行编辑");
    }
    List<String> qualifications = QUALIFICATION.matcher(before).results().map(m -> m.group()).toList();
    for (String qualification : qualifications) {
      if (!after.contains(qualification)) {
        throw new BusinessException(ErrorCode.RESUME_ANALYSIS_FAILED, "改写改变了原有英语等级信息，已阻止采纳；请核实后自行编辑");
      }
    }
  }
}
