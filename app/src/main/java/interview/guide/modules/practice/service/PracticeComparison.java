package interview.guide.modules.practice.service;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.PromptSanitizer;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.practice.model.PracticeDTO.Comparison;
import interview.guide.modules.practice.model.PracticeDTO.ComparisonPoint;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import interview.guide.modules.review.model.ReviewDTO.Version;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class PracticeComparison {
  private final LlmProviderRegistry models;
  private final StructuredOutputInvoker invoker;
  private final PromptSanitizer sanitizer;
  private final PromptTemplate prompt;

  public PracticeComparison(LlmProviderRegistry models, StructuredOutputInvoker invoker,
      PromptSanitizer sanitizer, ResourceLoader loader) throws IOException {
    this.models = models; this.invoker = invoker; this.sanitizer = sanitizer;
    prompt = new PromptTemplate(loader.getResource("classpath:prompts/practice-comparison.st").getContentAsString(StandardCharsets.UTF_8));
  }

  public Comparison compare(Version previous, String currentAnswer, String provider) {
    var converter = new BeanOutputConverter<>(Comparison.class);
    var findings = previous.analysis().content().weaknesses();
    var result = invoker.invoke(models.getChatClientOrDefault(provider), prompt.render() + "\n" + converter.getFormat(),
        wrap("previous_answer", previous.evaluatedAnswer()) + wrap("current_answer", currentAnswer)
            + wrap("points", String.join("\n", findings.stream().map(PracticeComparison::point).toList())), converter,
        ErrorCode.INTERVIEW_EVALUATION_FAILED, "练习对比失败", "practice-comparison", log);
    return validate(result, previous.evaluatedAnswer(), currentAnswer, findings);
  }

  static Comparison validate(Comparison value, String before, String after, List<Finding> findings) {
    var allowed = findings.stream().map(PracticeComparison::point).toList();
    if (value == null || value.resolved() == null || value.remaining() == null || value.note() == null
        || value.note().length() > 1500 || value.resolved().size() + value.remaining().size() > 12
        || value.resolved().stream().anyMatch(p -> !valid(p, allowed, before, after, true))
        || value.remaining().stream().anyMatch(p -> !valid(p, allowed, before, after, false))
        || Stream.concat(value.resolved().stream(), value.remaining().stream()).map(ComparisonPoint::point).distinct().count()
            != value.resolved().size() + value.remaining().size()) {
      throw new BusinessException(ErrorCode.INTERVIEW_EVALUATION_FAILED, "对比证据无法核验，本次不生成进步判断");
    }
    return value;
  }

  private static boolean valid(ComparisonPoint p, List<String> allowed, String before, String after, boolean resolved) {
    if (p == null || !allowed.contains(p.point()) || p.previousQuote() == null || p.currentQuote() == null
        || !before.contains(p.previousQuote()) || !after.contains(p.currentQuote())) return false;
    return !resolved || !p.currentQuote().isBlank();
  }

  private static String point(Finding f) { return f.missingPoint() != null && !f.missingPoint().isBlank()
      ? f.missingPoint() : f.category() + "：" + f.quote(); }
  private String wrap(String tag, String value) { return sanitizer.wrapWithDelimiters(tag, sanitizer.sanitize(value)); }
}
