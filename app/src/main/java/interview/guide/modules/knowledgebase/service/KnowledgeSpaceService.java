package interview.guide.modules.knowledgebase.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.EntryResponse;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveEntryRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveSpaceRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SpaceResponse;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceEntity;
import interview.guide.modules.knowledgebase.model.KnowledgeStudyEntryEntity;
import interview.guide.modules.knowledgebase.model.VectorStatus;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.knowledgebase.repository.KnowledgeSpaceRepository;
import interview.guide.modules.knowledgebase.repository.KnowledgeStudyEntryRepository;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class KnowledgeSpaceService {
  private final KnowledgeSpaceRepository spaces;
  private final KnowledgeStudyEntryRepository entries;
  private final KnowledgeBaseRepository documents;

  @Transactional(readOnly = true)
  public List<SpaceResponse> list() {
    return spaces.findByOwnerIdOrderByUpdatedAtDesc(CurrentUser.require().id())
        .stream().map(this::response).toList();
  }

  @Transactional
  public SpaceResponse save(Long id, SaveSpaceRequest request) {
    String owner = CurrentUser.require().id();
    var ids = new LinkedHashSet<>(request.documentIds());
    var found = documents.findAllById(ids);
    if (found.size() != ids.size() || found.stream().anyMatch(d -> !owner.equals(d.getOwnerId()))) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "部分资料不存在或无权访问");
    }
    var space = id == null ? new KnowledgeSpaceEntity() : owned(id);
    if (id != null && !Objects.equals(space.getVersion(), request.version())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "学习空间已被更新，请刷新后重试");
    }
    space.setName(request.name().trim());
    space.setDescription(request.description());
    space.setDocumentIds(ids);
    space.setUpdatedAt(LocalDateTime.now());
    return response(spaces.saveAndFlush(space));
  }

  @Transactional(readOnly = true)
  public List<EntryResponse> entries(Long spaceId) {
    owned(spaceId);
    return entries.findBySpaceIdAndOwnerIdOrderByCreatedAtDesc(spaceId, CurrentUser.require().id())
        .stream().map(this::entryResponse).toList();
  }

  @Transactional
  public EntryResponse addEntry(Long spaceId, SaveEntryRequest request) {
    owned(spaceId);
    if (!List.of("NOTE", "REVIEW").contains(request.kind())) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "不支持的学习记录类型");
    }
    var entry = new KnowledgeStudyEntryEntity();
    entry.setSpaceId(spaceId);
    entry.setKind(request.kind());
    entry.setTitle(request.title().trim());
    entry.setContent(request.content());
    entry.setQuestionId(request.questionId());
    return entryResponse(entries.save(entry));
  }

  @Transactional
  public EntryResponse mastery(Long spaceId, Long id, boolean mastered) {
    owned(spaceId);
    var entry = entries.findByIdAndSpaceIdAndOwnerId(id, spaceId, CurrentUser.require().id())
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "学习记录不存在"));
    entry.setMastered(mastered);
    return entryResponse(entries.save(entry));
  }

  private KnowledgeSpaceEntity owned(Long id) {
    return spaces.findByIdAndOwnerId(id, CurrentUser.require().id())
        .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "学习空间不存在"));
  }

  @Transactional(readOnly = true)
  public List<Long> validateScope(Long id, List<Long> selected) {
    var space = owned(id);
    if (selected.isEmpty() || !space.getDocumentIds().containsAll(selected)) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请选择学习空间内的资料");
    }
    var found = documents.findAllById(selected);
    if (found.size() != new LinkedHashSet<>(selected).size()
        || found.stream().anyMatch(d -> !CurrentUser.require().id().equals(d.getOwnerId()))) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "部分资料已删除或无权访问");
    }
    if (found.stream().anyMatch(d -> d.getVectorStatus() != VectorStatus.COMPLETED)) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "部分资料尚未就绪，请调整学习范围");
    }
    return List.copyOf(new LinkedHashSet<>(selected));
  }

  private SpaceResponse response(KnowledgeSpaceEntity space) {
    return new SpaceResponse(space.getId(), space.getName(), space.getDescription(),
        List.copyOf(space.getDocumentIds()), space.getUpdatedAt(), space.getVersion());
  }

  private EntryResponse entryResponse(KnowledgeStudyEntryEntity entry) {
    return new EntryResponse(entry.getId(), entry.getKind(), entry.getTitle(), entry.getContent(),
        entry.getQuestionId(), entry.isMastered(), entry.getCreatedAt());
  }
}

