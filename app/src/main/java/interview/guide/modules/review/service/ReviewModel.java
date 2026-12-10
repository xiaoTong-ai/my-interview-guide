package interview.guide.modules.review.service;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.PromptSanitizer;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import interview.guide.modules.review.model.ReviewDTO.Question;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ReviewModel {
  private static final Set<String> CATEGORIES = Set.of("概念错误", "关键点遗漏", "缺少项目证据", "表达不完整", "逻辑不清", "答非所问", "优势");
  private final LlmProviderRegistry models;
  private final StructuredOutputInvoker invoker;
  private final PromptSanitizer sanitizer;
  private final PromptTemplate template;

  public ReviewModel(LlmProviderRegistry models, StructuredOutputInvoker invoker,
      PromptSanitizer sanitizer, ResourceLoader loader) throws IOException {
    this.models = models;
    this.invoker = invoker;
    this.sanitizer = sanitizer;
    template = new PromptTemplate(loader.getResource("classpath:prompts/review-evidence.st")
        .getContentAsString(StandardCharsets.UTF_8));
  }

  public Assessment evaluate(Question question, String answer, String provider) {
    return evaluate(question, answer, provider, "");
  }

  public Assessment evaluate(Question question, String answer, String provider, String context) {
    var converter = new BeanOutputConverter<>(Assessment.class);
    String contextRule = context.isBlank() ? "" : "\ninterview_context 仅用于理解当前题目的背景，不能作为当前回答的得分证据，也不能增加本题未要求的考察点。";
    var result = invoker.invoke(models.getChatClientOrDefault(provider), template.render() + contextRule + "\n" + converter.getFormat(),
        wrap("question", question.question()) + wrap("answer", answer)
            + wrap("reference_points", question.referencePoints()) + wrap("difficulty", question.difficulty())
            + (context.isBlank() ? "" : wrap("interview_context", context)),
        converter, ErrorCode.INTERVIEW_EVALUATION_FAILED, "单题复盘失败", "review-evidence", log);
    return validate(result, question, answer);
  }

  static Assessment validate(Assessment result, Question question, String answer) {
    if (result == null || result.score() == null || result.score() < 0 || result.score() > 100
        || result.summary() == null || result.summary().isBlank() || result.summary().length() > 2000
        || result.strengths() == null || result.weaknesses() == null
        || result.strengths().size() + result.weaknesses().size() == 0
        || result.strengths().size() + result.weaknesses().size() > 12
        || result.strengths().stream().anyMatch(f -> !valid(f, question, answer, true))
        || result.weaknesses().stream().anyMatch(f -> !valid(f, question, answer, false))) {
      throw new BusinessException(ErrorCode.INTERVIEW_EVALUATION_FAILED, "评估证据无法核验，本次不生成分数，请重试");
    }
    return result;
  }

  private static boolean valid(Finding f, Question question, String answer, boolean strength) {
    if (f == null || f.category() == null || !CATEGORIES.contains(f.category()) || f.suggestion() == null
        || f.suggestion().isBlank() || f.suggestion().length() > 2000) return false;
    boolean quote = f.quote() != null && !f.quote().isBlank() && f.quote().length() <= 1000 && answer.contains(f.quote());
    boolean missing = f.missingPoint() != null && !f.missingPoint().isBlank() && f.missingPoint().length() <= 500
        && (question.question().contains(f.missingPoint())
            || question.referencePoints() != null && question.referencePoints().contains(f.missingPoint()));
    return strength ? quote && "优势".equals(f.category()) : !"优势".equals(f.category()) && (quote || missing);
  }

  private String wrap(String tag, String text) {
    return sanitizer.wrapWithDelimiters(tag, sanitizer.sanitize(text == null ? "" : text));
  }
}
