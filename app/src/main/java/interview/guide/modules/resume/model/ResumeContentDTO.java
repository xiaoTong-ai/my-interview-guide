package interview.guide.modules.resume.model;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.regex.Pattern;

/** 标准模板的数据源；各段文本支持多条经历，不限制为单个项目。 */
public record ResumeContentDTO(
    @NotNull @Size(max = 100) String name,
    @NotNull @Size(max = 200) String role,
    @NotNull @Size(max = 1000) String contact,
    @NotNull @Size(max = 10000) String summary,
    @NotNull @Size(max = 15000) String skills,
    @NotNull @Size(max = 30000) String experience,
    @NotNull @Size(max = 10000) String education,
    @NotNull @Size(max = 20000) String other,
    @Size(max = 200000) String documentText, @Valid ResumeLayoutDTO layout) {
  public ResumeContentDTO(String name, String role, String contact, String summary,
      String skills, String experience, String education, String other, String documentText) {
    this(name, role, contact, summary, skills, experience, education, other, documentText, null);
  }
  public ResumeContentDTO normalized() {
    if (layout == null) return this;
    return new ResumeContentDTO(layout.basics().name(), layout.basics().role(),
        String.join(" | ", List.of(layout.basics().phone(), layout.basics().email()).stream().filter(s -> !s.isBlank()).toList()),
        summary, skills, experience, education, other, layout.text(), layout);
  }
  public ResumeContentDTO(String name, String role, String contact, String summary,
      String skills, String experience, String education, String other) {
    this(name, role, contact, summary, skills, experience, education, other, null);
  }
  public static ResumeContentDTO fromOriginal(String source) {
    return new ResumeContentDTO("", "", "", "", "", "", "", "", source);
  }
  public List<String> values() {
    return List.of(name, role, contact, summary, skills, experience, education, other);
  }
  public String text() {
    if (layout != null) return layout.text();
    if (documentText != null) return documentText;
    var v = values();
    var labels = List.of("姓名", "求职意向", "联系方式", "个人简介", "专业技能", "工作与项目经历", "教育经历", "其他信息");
    var result = new StringBuilder();
    for (int i = 0; i < v.size(); i++) {
      if (!v.get(i).isBlank()) result.append(labels.get(i)).append("：\n").append(v.get(i)).append("\n\n");
    }
    return result.toString();
  }
  public void validateExport() {
    if (documentText != null && documentText.isBlank()) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "简历正文不能为空");
    }
    if (documentText == null && (name.isBlank() || role.isBlank() || contact.isBlank())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请先补全姓名、求职意向与联系方式");
    }
    var dates = Pattern.compile("(20[0-9]{2})[./年-]([0-9]{1,2})月?\\s*(?:—|–|至|~|-)\\s*(20[0-9]{2})[./年-]([0-9]{1,2})").matcher(text());
    while (dates.find()) {
      int fromMonth = Integer.parseInt(dates.group(2));
      int toMonth = Integer.parseInt(dates.group(4));
      int from = Integer.parseInt(dates.group(1)) * 12 + fromMonth;
      int to = Integer.parseInt(dates.group(3)) * 12 + toMonth;
      if (fromMonth < 1 || fromMonth > 12 || toMonth < 1 || toMonth > 12 || from > to) {
        throw new BusinessException(ErrorCode.BAD_REQUEST, "请核实经历日期，开始时间不能晚于结束时间：" + dates.group());
      }
    }
    if (text().contains("待补充") || text().contains("待确认")) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请先核实并替换待补充或待确认内容");
    }
  }
}
