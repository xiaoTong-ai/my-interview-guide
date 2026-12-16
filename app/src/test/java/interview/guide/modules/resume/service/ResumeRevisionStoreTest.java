package interview.guide.modules.resume.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.security.CurrentUser;
import interview.guide.modules.resume.model.ResumeContentDTO;
import interview.guide.modules.resume.model.ResumeDraftRequest;
import interview.guide.modules.resume.model.ResumeEntity;
import interview.guide.modules.resume.model.ResumeRevisionEntity;
import interview.guide.modules.resume.model.ResumeWorkbenchResponse.RewriteSuggestionDTO;
import interview.guide.modules.interview.model.ResumeAnalysisResponse;
import interview.guide.modules.resume.repository.ResumeRepository;
import interview.guide.modules.resume.repository.ResumeRevisionRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@DisplayName("简历草稿版本隔离")
class ResumeRevisionStoreTest {
  @Mock ResumeRepository resumes;
  @Mock ResumeRevisionRepository revisions;
  ResumeRevisionStore store;
  final ResumeContentDTO content = new ResumeContentDTO("张三", "Java", "mail@example.com", "简介", "技能", "项目", "教育", "");
  @BeforeEach void setup() {
    store = new ResumeRevisionStore(resumes, revisions, JsonMapper.builder().build(), new ResumeRewriteProperties());
  }
  private ResumeEntity owned() {
    var entity = new ResumeEntity(); entity.setId(1L); entity.setResumeText("原稿不可覆盖");
    ReflectionTestUtils.setField(entity, "ownerId", "owner"); return entity;
  }
  private MockedStatic<CurrentUser> user() {
    var mocked = Mockito.mockStatic(CurrentUser.class);
    mocked.when(CurrentUser::require).thenReturn(new CurrentUser.Identity("owner", "test", "USER", 1, "csrf"));
    return mocked;
  }
  @Test @DisplayName("旧版本保存必须拒绝，防止多窗口覆盖")
  void rejectStaleSave() {
    try (var ignored = user()) {
      var parent = owned();
      when(resumes.findByIdForUpdate(1L)).thenReturn(Optional.of(parent));
      when(resumes.findById(1L)).thenReturn(Optional.of(parent));
      var latest = new ResumeRevisionEntity(); latest.setRevision(4);
      when(revisions.findFirstByResumeIdOrderByRevisionDesc(1L)).thenReturn(Optional.of(latest));
      assertThatThrownBy(() -> store.save(1L, new ResumeDraftRequest(3, content, "blue", List.of())))
          .isInstanceOf(BusinessException.class).hasMessageContaining("其他窗口");
      verify(revisions, never()).save(any());
      assertThat(parent.getResumeText()).isEqualTo("原稿不可覆盖");
    }
  }
  @Test @DisplayName("无权访问其他用户的版本")
  void rejectOtherOwner() {
    try (var ignored = user()) {
      var parent = owned(); ReflectionTestUtils.setField(parent, "ownerId", "other");
      when(resumes.findById(1L)).thenReturn(Optional.of(parent));
      assertThatThrownBy(() -> store.get(1L, null)).isInstanceOf(BusinessException.class).hasMessageContaining("无权");
      verify(revisions, never()).findFirstByResumeIdOrderByRevisionDesc(any());
    }
  }
  @Test @DisplayName("超时消费者的旧结果不能覆盖新的执行代次")
  void rejectStaleWorker() {
    var entity = new ResumeRevisionEntity(); entity.setStatus("PROCESSING"); entity.setAttemptId("new-token");
    when(revisions.lockById(5L)).thenReturn(Optional.of(entity));
    assertThat(store.finish(5L, "old-token", "COMPLETED", null, List.of(), null)).isFalse();
    assertThat(entity.getStatus()).isEqualTo("PROCESSING");
    assertThat(entity.getAttemptId()).isEqualTo("new-token");
  }
  @Test @DisplayName("过期处理中任务可以重新认领，重复消息不能并发执行")
  void claimStaleTask() {
    var entity = new ResumeRevisionEntity(); entity.setResumeId(1L); entity.setStatus("PROCESSING");
    entity.setTaskUpdatedAt(LocalDateTime.now().minusMinutes(6));
    when(revisions.lockById(5L)).thenReturn(Optional.of(entity)); when(resumes.existsById(1L)).thenReturn(true);
    assertThat(store.claim(5L, "new-token")).isTrue();
    assertThat(store.claim(5L, "duplicate-token")).isFalse();
    assertThat(entity.getAttemptId()).isEqualTo("new-token");
  }
  @Test @DisplayName("已删除的任务直接跳过")
  void deletedTask() {
    when(revisions.lockById(5L)).thenReturn(Optional.empty());
    assertThat(store.claim(5L, "token")).isFalse();
  }
  @Test @DisplayName("保存创建独立快照，不修改原稿或历史评分")
  void saveSnapshot() {
    try (var ignored = user()) {
      var parent = owned();
      when(resumes.findByIdForUpdate(1L)).thenReturn(Optional.of(parent));
      when(resumes.findById(1L)).thenReturn(Optional.of(parent));
      var old = new ResumeRevisionEntity(); old.setRevision(1); old.setContentJson("{}");
      old.setAnalysisJson("历史评分");
      when(revisions.findFirstByResumeIdOrderByRevisionDesc(1L)).thenReturn(Optional.of(old));
      when(revisions.save(any())).thenAnswer(call -> { ResumeRevisionEntity row = call.getArgument(0); row.setId(2L); return row; });
      var result = store.save(1L, new ResumeDraftRequest(1, content, "blue", List.of()));
      assertThat(result.revision()).isEqualTo(2); assertThat(result.analysis()).isNull();
      assertThat(result.content()).isEqualTo(content); assertThat(result.contentHash()).hasSize(64);
      assertThat(old.getAnalysisJson()).isEqualTo("历史评分");
      assertThat(parent.getResumeText()).isEqualTo("原稿不可覆盖");
      verify(resumes, never()).save(any());
    }
  }
  @Test @DisplayName("改写超时后必须转为可重试失败，旧执行代次不能覆盖新任务")
  void rewriteTimeoutAndFencing() {
    var row = new ResumeRevisionEntity(); row.setRewriteStatus("PROCESSING"); row.setRewriteToken("new");
    row.setRewriteStartedAt(LocalDateTime.now().minusMinutes(5));
    when(revisions.lockById(5L)).thenReturn(Optional.of(row));
    store.finishRewrite(new ResumeRevisionStore.RewriteJobDTO(5L, "old", 0), null, "旧任务失败");
    assertThat(row.getRewriteStatus()).isEqualTo("PROCESSING");
    store.finishRewrite(new ResumeRevisionStore.RewriteJobDTO(5L, "new", 0), null, null);
    assertThat(row.getRewriteStatus()).isEqualTo("FAILED");
    assertThat(row.getRewriteError()).contains("超时"); assertThat(row.getRewriteToken()).isNull();
  }
  @Test @DisplayName("局部改写完成只合并指定建议，不覆盖其他候选")
  void mergeRewrite() {
    var row = new ResumeRevisionEntity(); row.setRewriteStatus("PROCESSING"); row.setRewriteToken("token");
    row.setRewriteStartedAt(LocalDateTime.now());
    row.setSuggestionsJson("[]"); when(revisions.lockById(5L)).thenReturn(Optional.of(row));
    var suggestion = new RewriteSuggestionDTO(
        "patch", "documentText", "问题", "原文", "新内容", "建议", 0);
    store.finishRewrite(new ResumeRevisionStore.RewriteJobDTO(5L, "token", 0), suggestion, null);
    assertThat(row.getRewriteStatus()).isEqualTo("COMPLETED"); assertThat(row.getSuggestionsJson()).contains("patch", "suggestionIndex");
  }
  @Test @DisplayName("历史报告可对连续保存的新版本生成改写，不要求再次分析")
  void rewriteLatestContentUsingEarlierReport() {
    try (var ignored = user()) {
      var mapper = JsonMapper.builder().build();
      var analysis = new ResumeAnalysisResponse(60, null, "报告", List.of(),
          List.of(new ResumeAnalysisResponse.Suggestion("技能", "高", "规范名称", "统一命名")), "原文");
      var report = new ResumeRevisionEntity(); report.setId(10L); report.setResumeId(1L);
      report.setRevision(1); report.setStatus("PROCESSING");
      report.setAnalysisJson(mapper.writeValueAsString(analysis));
      var current = new ResumeRevisionEntity(); current.setId(30L); current.setResumeId(1L);
      current.setRevision(3); current.setStatus("IDLE");
      current.setContentJson(mapper.writeValueAsString(ResumeContentDTO.fromOriginal("保留第一次修改后的最新文本")));
      when(resumes.findById(1L)).thenReturn(Optional.of(owned()));
      when(revisions.findByResumeIdAndRevision(1L, 1)).thenReturn(Optional.of(report));
      when(revisions.findByResumeIdAndRevision(1L, 3)).thenReturn(Optional.of(current));
      when(revisions.lockById(10L)).thenReturn(Optional.of(report));
      assertThatThrownBy(() -> store.prepareRewrite(1L, 1, 0, 3,
          new ResumeAnalysisResponse.Suggestion("技能", "高", "旧报告的另一条建议", "内容已更新")))
          .isInstanceOf(BusinessException.class).hasMessageContaining("分析建议已更新");
      var task = store.prepareRewrite(1L, 1, 0, 3, analysis.suggestions().getFirst());
      assertThat(task.contentId()).isEqualTo(30L);
      when(revisions.findById(10L)).thenReturn(Optional.of(report));
      when(revisions.findById(30L)).thenReturn(Optional.of(current));
      when(resumes.existsById(1L)).thenReturn(true);
      var input = store.rewriteInput(task).orElseThrow();
      assertThat(input.content().text()).isEqualTo("保留第一次修改后的最新文本");
      assertThat(input.analysis()).isEqualTo(analysis);
      store.finishRewrite(task, new RewriteSuggestionDTO("patch", "documentText", "规范名称", "最新文本", "改进文本", "", 0), null);
      assertThat(current.getStatus()).isEqualTo("IDLE");
      assertThat(current.getAnalysisJson()).isNull();
      assertThat(report.getRewriteStatus()).isEqualTo("COMPLETED");
      assertThat(store.prepareRewrite(1L, 1, 0, 3, analysis.suggestions().getFirst()).token()).isNotEqualTo(task.token());
    }
  }
  @Test @DisplayName("新报告完成后旧改写不能混入新建议集合")
  void newAnalysisFencesOldRewrite() {
    var row = new ResumeRevisionEntity(); row.setAttemptId("analysis-token");
    row.setRewriteStatus("PROCESSING"); row.setRewriteToken("old-rewrite");
    when(revisions.lockById(5L)).thenReturn(Optional.of(row));
    var analysis = new ResumeAnalysisResponse(80, null, "新报告", List.of(), List.of(), "当前文本");
    assertThat(store.finish(5L, "analysis-token", "COMPLETED", analysis, List.of(), null)).isTrue();
    store.finishRewrite(new ResumeRevisionStore.RewriteJobDTO(5L, "old-rewrite", 0),
        new RewriteSuggestionDTO("old", "documentText", "旧建议", "前", "后", "", 0), null);
    assertThat(row.getSuggestionsJson()).isEqualTo("[]");
    assertThat(row.getRewriteStatus()).isEqualTo("IDLE");
  }
}
