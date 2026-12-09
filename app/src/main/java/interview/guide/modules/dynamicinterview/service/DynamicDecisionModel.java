package interview.guide.modules.dynamicinterview.service;

import interview.guide.common.ai.LlmProviderRegistry;
import interview.guide.common.ai.PromptSanitizer;
import interview.guide.common.ai.StructuredOutputInvoker;
import interview.guide.common.exception.ErrorCode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class DynamicDecisionModel {
  public record Decision(String action, String question, String evidence, String reason,
      String category) {
    public static Decision next(String reason) { return new Decision("NEXT", "", "", reason, ""); }
  }
  public record Repetition(boolean duplicate) {}
  private final LlmProviderRegistry models;
  private final StructuredOutputInvoker invoker;
  private final PromptSanitizer sanitizer;
  private final DynamicProperties properties;
  private final PromptTemplate decisionTemplate;
  private final PromptTemplate repetitionTemplate;

  public DynamicDecisionModel(LlmProviderRegistry models, StructuredOutputInvoker invoker,
      PromptSanitizer sanitizer, DynamicProperties properties, ResourceLoader loader) throws IOException {
    this.models = models;
    this.invoker = invoker;
    this.sanitizer = sanitizer;
    this.properties = properties;
    decisionTemplate = new PromptTemplate(loader.getResource("classpath:prompts/dynamic-decision.st")
        .getContentAsString(StandardCharsets.UTF_8));
    repetitionTemplate = new PromptTemplate(loader.getResource("classpath:prompts/dynamic-repetition.st")
        .getContentAsString(StandardCharsets.UTF_8));
  }

  public Decision decide(DynamicStore.DecisionWork work) {
    if (work.followUpRound() >= work.maxFollowUps() || work.remainingSeconds() < 20) {
      return Decision.next("已达到追问上限或剩余时间不足");
    }
    var converter = new BeanOutputConverter<>(Decision.class);
    String prompt = decisionTemplate.render(Map.of("style", work.style(),
        "difficulty", work.difficulty(), "skill", work.skillId(),
        "remaining", work.remainingSeconds(), "round", work.followUpRound(),
        "limit", work.maxFollowUps()));
    String content = sanitizer.wrapWithDelimiters("question", sanitizer.sanitize(work.question()))
        + sanitizer.wrapWithDelimiters("answer", sanitizer.sanitize(work.answer()))
        + sanitizer.wrapWithDelimiters("history", String.join("\n", work.history()));
    var model = models.getChatClientOrDefault(work.provider());
    Decision result = invoker.invoke(model, prompt + "\n" + converter.getFormat(), content,
        converter, ErrorCode.INTERVIEW_QUESTION_GENERATION_FAILED, "追问生成失败，", "dynamic-decision", log);
    if (result == null || !"FOLLOW_UP".equals(result.action())) {
      return "END".equals(result == null ? "" : result.action()) ? result : Decision.next("当前问题已完成");
    }
    if (result.question() == null || result.question().isBlank() || result.question().length() > 500
        || result.evidence() == null || result.evidence().isBlank() || result.evidence().length() > 500
        || !work.answer().contains(result.evidence()) || result.reason() == null
        || result.reason().isBlank() || result.reason().length() > 500
        || result.category() == null
        || !Set.of("DETAIL", "PRINCIPLE", "TRADEOFF", "SCENARIO").contains(result.category())) {
      return Decision.next("追问依据无法核验，进入下一道主问题");
    }
    if (work.history().stream().anyMatch(old -> similarity(old, result.question())
        >= properties.getDuplicateSimilarity())) return Decision.next("追问与历史提问重复");
    var duplicateConverter = new BeanOutputConverter<>(Repetition.class);
    var repetition = invoker.invoke(model, repetitionTemplate.render() + "\n" + duplicateConverter.getFormat(),
        sanitizer.wrapWithDelimiters("history", String.join("\n", work.history()))
            + sanitizer.wrapWithDelimiters("candidate", result.question()), duplicateConverter,
        ErrorCode.INTERVIEW_QUESTION_GENERATION_FAILED, "追问去重失败，", "dynamic-repetition", log);
    return repetition.duplicate() ? Decision.next("追问与历史考察点重复") : result;
  }

  static double similarity(String first, String second) {
    Set<String> a = grams(first), b = grams(second);
    if (a.isEmpty() || b.isEmpty()) return 0;
    Set<String> intersection = new HashSet<>(a);
    intersection.retainAll(b);
    return 2.0 * intersection.size() / (a.size() + b.size());
  }

  private static Set<String> grams(String value) {
    String normalized = value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    Set<String> grams = new HashSet<>();
    if (normalized.length() < 2) { if (!normalized.isEmpty()) grams.add(normalized); }
    for (int i = 0; i < normalized.length() - 1; i++) grams.add(normalized.substring(i, i + 2));
    return grams;
  }
}
