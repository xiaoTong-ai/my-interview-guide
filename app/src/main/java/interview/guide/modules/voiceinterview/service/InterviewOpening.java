package interview.guide.modules.voiceinterview.service;

import interview.guide.modules.interview.model.InterviewQuestionDTO;
import java.util.ArrayList;
import java.util.List;

/** 语音和视频共用的首题，作为正式问答保存，恢复会话时沿用已有进度。 */
public final class InterviewOpening {
  public static final String QUESTION = "你好，欢迎参加本次模拟面试。请先用 1 到 2 分钟做一个自我介绍，介绍你的学习或工作背景、主要技能，以及一段与目标岗位相关的项目经历。";

  private InterviewOpening() {}

  public static List<InterviewQuestionDTO> prepend(
      List<InterviewQuestionDTO> questions, int total) {
    var plan = new ArrayList<InterviewQuestionDTO>();
    plan.add(InterviewQuestionDTO.create(0, QUESTION, "INTRO", "自我介绍"));
    plan.addAll(questions.stream().limit(Math.max(0, total - 1)).toList());
    return List.copyOf(plan);
  }
}
