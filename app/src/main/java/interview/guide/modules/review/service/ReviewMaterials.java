package interview.guide.modules.review.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseEntity;
import interview.guide.modules.knowledgebase.model.VectorStatus;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseVectorService;
import interview.guide.modules.review.model.ReviewDTO.Source;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReviewMaterials {
  private final KnowledgeBaseRepository knowledgeBases;
  private final KnowledgeBaseVectorService vectors;

  public void requireOwned(List<Long> ids, String owner) {
    if (ids == null || ids.isEmpty()) return;
    if (ids.stream().anyMatch(Objects::isNull) || ids.size() > 10) throw badSelection();
    var found = knowledgeBases.findAllById(ids);
    if (found.size() != ids.stream().distinct().count()
        || found.stream().anyMatch(k -> !owner.equals(k.getOwnerId()))) throw badSelection();
  }

  public List<Source> search(String query, List<Long> ids, String owner) {
    requireOwned(ids, owner);
    if (ids.isEmpty()) return List.of();
    var before = knowledgeBases.findAllById(ids).stream()
        .filter(k -> owner.equals(k.getOwnerId()) && k.getVectorStatus() == VectorStatus.COMPLETED)
        .collect(Collectors.toMap(KnowledgeBaseEntity::getId, Function.identity()));
    var eligible = before.keySet().stream().sorted().toList();
    if (eligible.isEmpty()) return List.of();
    var hits = vectors.similaritySearch(query.substring(0, Math.min(1500, query.length())), eligible, 4, 0.35);
    var current = current(eligible, owner);
    if (current.size() != before.size() || current.values().stream().anyMatch(k ->
        k.getVectorStatus() != VectorStatus.COMPLETED || !version(k).equals(version(before.get(k.getId()))))) {
      throw new BusinessException(ErrorCode.KNOWLEDGE_BASE_QUERY_FAILED, "资料正在更新，请重新检索");
    }
    return hits.stream().filter(doc -> doc.getText() != null && !doc.getText().isBlank()).map(doc -> {
      Long kbId;
      try { kbId = Long.valueOf(Objects.toString(doc.getMetadata().get("kb_id"), "")); }
      catch (NumberFormatException e) { return null; }
      var kb = current.get(kbId);
      if (kb == null || kb.getVectorStatus() != VectorStatus.COMPLETED || doc.getId() == null) return null;
      Object index = doc.getMetadata().get("chunk_index");
      return new Source(kbId, kb.getName(), doc.getId(), Objects.toString(doc.getMetadata().get("source_id"), ""),
          index instanceof Number n && n.intValue() >= 0 ? n.intValue() : null,
          version(kb), doc.getText().substring(0, Math.min(2000, doc.getText().length())),
          "从你选择的个人知识库检索，与本题及待补充知识点相关", true);
    }).filter(Objects::nonNull).toList();
  }

  public Map<Long, KnowledgeBaseEntity> current(List<Long> ids, String owner) {
    return knowledgeBases.findAllById(ids.stream().distinct().toList()).stream()
        .filter(k -> owner.equals(k.getOwnerId())).collect(Collectors.toMap(KnowledgeBaseEntity::getId, Function.identity()));
  }

  public Source refresh(Source source, Map<Long, KnowledgeBaseEntity> current) {
    var kb = current.get(source.knowledgeBaseId());
    boolean available = kb != null && kb.getVectorStatus() == VectorStatus.COMPLETED
        && source.documentVersion().equals(version(kb));
    // 引用每次展示及打开都重新校验，删除、归属变化及重新分块后不再返回旧原文。
    return new Source(source.knowledgeBaseId(), source.documentName(), source.chunkId(), source.sourceId(),
        source.chunkIndex(), source.documentVersion(), available ? source.excerpt() : "",
        available ? source.reason() : "资料已删除、不可访问或已重新分块，请重新检索", available);
  }

  private static String version(KnowledgeBaseEntity kb) {
    return kb.getFileHash() + ":" + kb.getVectorizedAt() + ":" + kb.getVectorConfig();
  }

  private static BusinessException badSelection() {
    return new BusinessException(ErrorCode.NOT_FOUND, "所选资料不存在或不可访问");
  }
}
