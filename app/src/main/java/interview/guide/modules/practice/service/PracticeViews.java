package interview.guide.modules.practice.service;

import interview.guide.modules.practice.model.PracticeAttemptEntity;
import interview.guide.modules.practice.model.PracticeDTO.AttemptResponse;
import interview.guide.modules.practice.model.PracticeDTO.Comparison;
import interview.guide.modules.practice.model.PracticeDTO.EntryResponse;
import interview.guide.modules.practice.model.QuestionBookEntity;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.service.ReviewMaterials;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class PracticeViews {
  private final ObjectMapper mapper;
  private final ReviewMaterials materials;
  public EntryResponse entry(QuestionBookEntity e) {
    return new EntryResponse(e.getId(), e.getSourceKind(), e.getTextSessionId(), e.getVoiceSessionId(),
        e.getQuestionKey(), e.getQuestionText(), e.getQuestionType(), tags(e.getReasonsJson()), tags(e.getTopicsJson()),
        e.isFavorite(), e.isAutomatic(), e.getMastery(), e.getPracticeCount(), e.getLatestScore(), e.getCreatedAt(), e.getLastPracticedAt());
  }
  public List<AttemptResponse> attempts(List<PracticeAttemptEntity> values) {
    var parsed = values.stream().filter(a -> a.getAnalysisJson() != null).collect(Collectors.toMap(PracticeAttemptEntity::getId,
        a -> mapper.readValue(a.getAnalysisJson(), Analysis.class)));
    var owner = values.isEmpty() ? "" : values.getFirst().getOwnerId();
    var current = materials.current(parsed.values().stream().flatMap(a -> a.sources().stream()).map(Source::knowledgeBaseId).toList(), owner);
    return values.stream().map(a -> {
      var analysis = parsed.get(a.getId());
      if (analysis != null) analysis = new Analysis(analysis.contentStatus(), analysis.content(), analysis.speech(), analysis.materialsStatus(),
          analysis.sources().stream().map(s -> materials.refresh(s, current)).toList(), analysis.materialsNote());
      return attempt(a, analysis);
    }).toList();
  }

  private AttemptResponse attempt(PracticeAttemptEntity a, Analysis analysis) {
    return new AttemptResponse(a.getId(), a.getEntryId(), a.getMode(), a.getStatus(), a.getAnswer(),
        a.getOriginalTranscript(), a.getCreatedAt(), a.getSubmittedAt(), a.getProvider(), a.getModel(), a.getRuleVersion(),
        a.getAudioStatus(), a.getAudioDurationMs(), a.getAudioError(), a.getAsrStatus(), a.getAsrError(), a.getError(),
        analysis, a.getComparisonStatus(),
        a.getComparisonJson() == null ? null : mapper.readValue(a.getComparisonJson(), Comparison.class));
  }
  private List<String> tags(String text) { return mapper.readValue(text, new TypeReference<>() {}); }
}
