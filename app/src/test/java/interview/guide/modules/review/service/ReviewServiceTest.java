package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.llmprovider.dto.ProviderDTO;
import interview.guide.modules.llmprovider.service.LlmProviderConfigService;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Assessment;
import interview.guide.modules.review.model.ReviewDTO.Finding;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Speech;
import interview.guide.modules.review.model.ReviewEvaluationEntity;
import interview.guide.modules.review.repository.ReviewEvaluationRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class ReviewServiceTest {
  private final ReviewSources sources = mock(ReviewSources.class);
  private final ReviewStore store = mock(ReviewStore.class);
  private final ReviewEvaluationRepository repository = mock(ReviewEvaluationRepository.class);
  private final ReviewModel model = mock(ReviewModel.class);
  private final ReviewSpeech speech = mock(ReviewSpeech.class);
  private final ReviewMaterials materials = mock(ReviewMaterials.class);
  private final LlmProviderConfigService providers = mock(LlmProviderConfigService.class);
  private final ObjectMapper mapper = new ObjectMapper();
  private final ReviewService service = new ReviewService(sources, store, repository, model, speech, materials, providers, mapper);

  @BeforeEach void setup() {
    var question = new Question("0", 0, null, "解释索引", "B+树", null, "数据库", null, "", "test", "mid");
    var task = new ReviewEvaluationEntity();
    task.setId("task"); task.setOwnerId("alice"); task.setTaskToken("token");
    task.setQuestionJson(mapper.writeValueAsString(question)); task.setEvaluatedAnswer(question.answer());
    task.setKnowledgeBaseIdsJson("[1]");
    when(store.claim("task")).thenReturn(task);
    when(repository.findDue(any(), any())).thenReturn(List.of("task"));
    when(providers.getProvider("test")).thenReturn(ProviderDTO.builder().id("test").model("test-model").build());
    when(speech.analyze(question, null)).thenReturn(new Speech("UNAVAILABLE", "无录音", null, null,
        null, null, null, null, List.of(), List.of()));
  }
  @AfterEach void cleanup() throws InterruptedException { service.destroy(); }

  @Test @DisplayName("内容模型失败后仍保存表达与资料状态，不生成零分或薄弱点")
  void modelFailureIsIndependent() {
    when(model.evaluate(any(), any(), any())).thenThrow(new BusinessException(ErrorCode.INTERVIEW_EVALUATION_FAILED, "失败"));
    when(materials.search(any(), any(), any())).thenReturn(List.of());
    service.scan();
    var result = ArgumentCaptor.forClass(Analysis.class);
    verify(store, timeout(3000)).save(eq("task"), eq("token"), eq("test"), eq("test-model"), result.capture(), any());
    assertThat(result.getValue().content()).isNull();
    assertThat(result.getValue().contentStatus()).isEqualTo("FAILED");
    assertThat(result.getValue().speech()).isNotNull();
    assertThat(result.getValue().materialsStatus()).isEqualTo("EMPTY");
  }

  @Test @DisplayName("资料检索失败不影响已完成的内容评分")
  void retrievalFailureIsIndependent() {
    when(model.evaluate(any(), any(), any())).thenReturn(new Assessment(80, "原理正确",
        List.of(new Finding("优势", "B+树", "", "保留原理说明")), List.of()));
    when(materials.search(any(), any(), any())).thenThrow(new BusinessException(ErrorCode.KNOWLEDGE_BASE_QUERY_FAILED, "失败"));
    service.scan();
    var result = ArgumentCaptor.forClass(Analysis.class);
    verify(store, timeout(3000)).save(eq("task"), eq("token"), eq("test"), eq("test-model"), result.capture(), isNull());
    assertThat(result.getValue().content().score()).isEqualTo(80);
    assertThat(result.getValue().materialsStatus()).isEqualTo("FAILED");
    assertThat(result.getValue().sources()).isEmpty();
  }
}
