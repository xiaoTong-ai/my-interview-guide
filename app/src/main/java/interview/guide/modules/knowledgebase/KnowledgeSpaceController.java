package interview.guide.modules.knowledgebase;

import interview.guide.common.result.Result;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.EntryResponse;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.MasteryRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveEntryRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveSpaceRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SpaceResponse;
import interview.guide.modules.knowledgebase.service.KnowledgeSpaceService;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseInterviewService;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseQuestionService;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseQuestionDTO;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.StartPracticeRequest;
import interview.guide.modules.interview.model.InterviewSessionDTO;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

@RestController
@RequestMapping("/api/knowledge-spaces")
@RequiredArgsConstructor
public class KnowledgeSpaceController {
  private final KnowledgeSpaceService service;
  private final KnowledgeBaseInterviewService interviews;
  private final KnowledgeBaseQuestionService questions;

  @GetMapping("/{id}/questions")
  public Result<List<KnowledgeBaseQuestionDTO>> questions(@PathVariable Long id,
      @RequestParam List<Long> documentIds) {
    return Result.success(questions.listWorkspaceQuestions(service.validateScope(id, documentIds)));
  }

  @PostMapping("/{id}/interviews")
  public Result<InterviewSessionDTO> start(@PathVariable Long id,
      @Valid @RequestBody StartPracticeRequest request) {
    var scope = service.validateScope(id, request.documentIds());
    return Result.success(interviews.createWorkspaceSession(scope, request.difficulty(), request.count()));
  }

  @GetMapping
  public Result<List<SpaceResponse>> list() {
    return Result.success(service.list());
  }

  @PostMapping
  public Result<SpaceResponse> create(@Valid @RequestBody SaveSpaceRequest request) {
    return Result.success(service.save(null, request));
  }

  @PutMapping("/{id}")
  public Result<SpaceResponse> update(@PathVariable Long id,
      @Valid @RequestBody SaveSpaceRequest request) {
    return Result.success(service.save(id, request));
  }

  @GetMapping("/{id}/entries")
  public Result<List<EntryResponse>> entries(@PathVariable Long id) {
    return Result.success(service.entries(id));
  }

  @PostMapping("/{id}/entries")
  public Result<EntryResponse> addEntry(@PathVariable Long id,
      @Valid @RequestBody SaveEntryRequest request) {
    return Result.success(service.addEntry(id, request));
  }

  @PutMapping("/{id}/entries/{entryId}")
  public Result<EntryResponse> mastery(@PathVariable Long id, @PathVariable Long entryId,
      @RequestBody MasteryRequest request) {
    return Result.success(service.mastery(id, entryId, request.mastered()));
  }
}

