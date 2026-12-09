package interview.guide.modules.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import interview.guide.common.exception.BusinessException;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseEntity;
import interview.guide.modules.knowledgebase.model.VectorStatus;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.knowledgebase.service.KnowledgeBaseVectorService;
import interview.guide.modules.review.model.ReviewDTO.Source;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.test.util.ReflectionTestUtils;

class ReviewMaterialsTest {
  private final KnowledgeBaseRepository repository = mock(KnowledgeBaseRepository.class);
  private final KnowledgeBaseVectorService vectors = mock(KnowledgeBaseVectorService.class);
  private final ReviewMaterials service = new ReviewMaterials(repository, vectors);

  private KnowledgeBaseEntity kb(long id, String owner) {
    var kb = new KnowledgeBaseEntity(); kb.setId(id); kb.setName("笔记"); kb.setFileHash("hash");
    kb.setVectorStatus(VectorStatus.COMPLETED); kb.setVectorizedAt(LocalDateTime.of(2026, 12, 9, 12, 0));
    ReflectionTestUtils.setField(kb, "ownerId", owner);
    return kb;
  }

  @Test @DisplayName("其他账号资料在向量检索前被拒绝")
  void rejectsForeignSelection() {
    when(repository.findAllById(List.of(2L))).thenReturn(List.of(kb(2, "bob")));
    assertThatThrownBy(() -> service.search("索引", List.of(2L), "alice")).isInstanceOf(BusinessException.class);
    verifyNoInteractions(vectors);
  }

  @Test @DisplayName("检索层返回额外知识库片段时仍不能成为复盘引用")
  void rejectsForeignHits() {
    when(repository.findAllById(List.of(1L))).thenReturn(List.of(kb(1, "alice")));
    when(vectors.similaritySearch(anyString(), any(), anyInt(), anyDouble())).thenReturn(List.of(
        new Document("自己的原文", Map.of("kb_id", "1", "chunk_index", 0)),
        new Document("其他用户的原文", Map.of("kb_id", "2", "chunk_index", 0))));
    var result = service.search("索引", List.of(1L), "alice");
    assertThat(result).hasSize(1);
    assertThat(result.getFirst().excerpt()).isEqualTo("自己的原文");
    assertThat(result.getFirst().chunkIndex()).isZero();
  }

  @Test @DisplayName("删除和重新分块后旧引用明确失效且不返回原文")
  void invalidatesDeletedOrRechunkedSources() {
    var source = new Source(1L, "笔记", "chunk", "source", 0, "old", "旧原文", "原因", true);
    assertThat(service.refresh(source, Map.of()).available()).isFalse();
    assertThat(service.refresh(source, Map.of()).excerpt()).isEmpty();
    assertThat(service.refresh(source, Map.of(1L, kb(1, "alice"))).available()).isFalse();
  }

  @Test @DisplayName("检索途中重新分块时不能将旧片段绑定到新版本")
  void rejectsRechunkingRace() {
    var old = kb(1, "alice");
    var updated = kb(1, "alice");
    updated.setVectorizedAt(old.getVectorizedAt().plusSeconds(1));
    when(repository.findAllById(List.of(1L))).thenReturn(List.of(old)).thenReturn(List.of(old)).thenReturn(List.of(updated));
    when(vectors.similaritySearch(anyString(), any(), anyInt(), anyDouble())).thenReturn(List.of(
        new Document("旧片段", Map.of("kb_id", "1"))));
    assertThatThrownBy(() -> service.search("索引", List.of(1L), "alice")).isInstanceOf(BusinessException.class);
  }
}
