package interview.guide.modules.resume.model;

import interview.guide.modules.interview.model.ResumeAnalysisResponse.Suggestion;

/** 绑定用户看到的建议，避免报告更新后按旧下标改写另一条内容。 */
public record ResumeRewriteRequest(Suggestion expectedAdvice) {}
