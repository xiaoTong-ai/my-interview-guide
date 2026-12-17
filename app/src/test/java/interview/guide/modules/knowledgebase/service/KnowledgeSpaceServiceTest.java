package interview.guide.modules.knowledgebase.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.knowledgebase.model.KnowledgeBaseEntity;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveSpaceRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceDTO.SaveEntryRequest;
import interview.guide.modules.knowledgebase.model.KnowledgeSpaceEntity;
import interview.guide.modules.knowledgebase.repository.KnowledgeBaseRepository;
import interview.guide.modules.knowledgebase.repository.KnowledgeSpaceRepository;
import interview.guide.modules.knowledgebase.repository.KnowledgeStudyEntryRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@ExtendWith(MockitoExtension.class)
class KnowledgeSpaceServiceTest {
  @Mock KnowledgeSpaceRepository spaces;
  @Mock KnowledgeStudyEntryRepository entries;
  @Mock KnowledgeBaseRepository documents;
  KnowledgeSpaceService service;

  @BeforeEach
  void setup() {
    var request = new MockHttpServletRequest();
    request.setAttribute(CurrentUser.ATTRIBUTE,
        new CurrentUser.Identity("owner", "tester", "USER", 1, "csrf"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    service = new KnowledgeSpaceService(spaces, entries, documents);
  }

  @AfterEach
  void cleanup() {
    RequestContextHolder.resetRequestAttributes();
  }

  @Test
  @DisplayName("不能把其他用户的资料加入个人知识库")
  void rejectForeignDocuments() {
    var document = new KnowledgeBaseEntity();
    ReflectionTestUtils.setField(document, "ownerId", "another-owner");
    when(documents.findAllById(any())).thenReturn(List.of(document));
    assertThatThrownBy(() -> service.save(null,
        new SaveSpaceRequest("学习空间", "", List.of(1L), null)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("无权访问");
    verify(spaces, never()).saveAndFlush(any());
  }

  @Test
  @DisplayName("过期版本不能覆盖较新的知识库配置")
  void rejectStaleVersion() {
    var space = new KnowledgeSpaceEntity();
    space.setVersion(3L);
    when(documents.findAllById(any())).thenReturn(List.of());
    when(spaces.findByIdAndOwnerId(1L, "owner")).thenReturn(Optional.of(space));
    assertThatThrownBy(() -> service.save(1L,
        new SaveSpaceRequest("学习空间", "", List.of(), 2L)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("已被更新");
    verify(spaces, never()).saveAndFlush(any());
  }

  @Test
  @DisplayName("面试范围不能包含知识库之外的资料")
  void rejectOutOfScope() {
    var space = new KnowledgeSpaceEntity();
    space.setDocumentIds(new LinkedHashSet<>(List.of(1L, 2L)));
    when(spaces.findByIdAndOwnerId(1L, "owner")).thenReturn(Optional.of(space));
    assertThatThrownBy(() -> service.validateScope(1L, List.of(3L)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("空间内");
    verify(documents, never()).findAllById(any());
  }

  @Test
  @DisplayName("其他用户不能读取学习记录")
  void rejectForeignSpace() {
    when(spaces.findByIdAndOwnerId(2L, "owner")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.entries(2L)).isInstanceOf(BusinessException.class);
    verify(entries, never()).findBySpaceIdAndOwnerIdOrderByCreatedAtDesc(any(), any());
  }

  @Test
  @DisplayName("资料已删除时不能继续组卷")
  void rejectDeletedDocuments() {
    var space = new KnowledgeSpaceEntity();
    space.setDocumentIds(new LinkedHashSet<>(List.of(1L)));
    when(spaces.findByIdAndOwnerId(1L, "owner")).thenReturn(Optional.of(space));
    when(documents.findAllById(List.of(1L))).thenReturn(List.of());
    assertThatThrownBy(() -> service.validateScope(1L, List.of(1L)))
        .isInstanceOf(BusinessException.class).hasMessageContaining("已删除");
  }

  @Test
  @DisplayName("笔记与待巩固内容保存到当前知识库")
  void saveStudyEntry() {
    when(spaces.findByIdAndOwnerId(1L, "owner"))
        .thenReturn(Optional.of(new KnowledgeSpaceEntity()));
    when(entries.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    var result = service.addEntry(1L,
        new SaveEntryRequest("REVIEW", "需要复习", "原回答及参考依据", 7L));
    assertThat(result.kind()).isEqualTo("REVIEW");
    assertThat(result.questionId()).isEqualTo(7L);
    assertThat(result.content()).contains("原回答");
    assertThat(result.mastered()).isFalse();
  }
}

