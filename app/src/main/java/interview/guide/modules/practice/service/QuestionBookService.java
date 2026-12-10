package interview.guide.modules.practice.service;

import interview.guide.common.security.CurrentUser;
import interview.guide.modules.practice.model.PracticeDTO.CollectRequest;
import interview.guide.modules.practice.model.PracticeDTO.DetailResponse;
import interview.guide.modules.practice.model.PracticeDTO.EntryPage;
import interview.guide.modules.practice.model.PracticeDTO.EntryResponse;
import interview.guide.modules.practice.model.PracticeDTO.Mastery;
import interview.guide.modules.practice.model.PracticeDTO.MaterialsResponse;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceRequest;
import interview.guide.modules.practice.model.PracticeDTO.PreferenceResponse;
import interview.guide.modules.practice.model.PracticeDTO.QuestionType;
import interview.guide.modules.practice.model.PracticeDTO.UpdateRequest;
import interview.guide.modules.practice.model.QuestionBookEntity;
import interview.guide.modules.practice.repository.PracticeAttemptRepository;
import interview.guide.modules.practice.repository.QuestionBookPreferenceRepository;
import interview.guide.modules.practice.repository.QuestionBookRepository;
import interview.guide.modules.review.model.ReviewDTO.Question;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.model.ReviewDTO.Version;
import interview.guide.modules.review.service.ReviewMaterials;
import interview.guide.modules.review.service.ReviewSources;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class QuestionBookService {
  private final QuestionBookRepository entries;
  private final QuestionBookStore store;
  private final PracticeAttemptRepository attempts;
  private final QuestionBookPreferenceRepository preferences;
  private final PracticeViews views;
  private final PracticeStore practice;
  private final ReviewMaterials materials;
  private final ObjectMapper mapper;

  public EntryPage list(String search, QuestionType type, Mastery mastery, String reason, String topic,
      boolean favorite, boolean automatic, int page, int size) {
    String owner = CurrentUser.require().id();
    Specification<QuestionBookEntity> spec = (root, query, cb) -> {
      var conditions = new ArrayList<Predicate>();
      conditions.add(cb.equal(root.get("ownerId"), owner)); conditions.add(cb.isFalse(root.get("deleted")));
      if (search != null && !search.isBlank()) conditions.add(cb.like(cb.lower(root.get("questionText")), pattern(search), '\\'));
      if (type != null) conditions.add(cb.equal(root.get("questionType"), type.name()));
      if (mastery != null) conditions.add(cb.equal(root.get("mastery"), mastery.name()));
      if (favorite) conditions.add(cb.isTrue(root.get("favorite")));
      if (automatic) conditions.add(cb.isTrue(root.get("automatic")));
      if (reason != null && !reason.isBlank()) conditions.add(cb.like(root.get("reasonsJson"), pattern(reason), '\\'));
      if (topic != null && !topic.isBlank()) conditions.add(cb.like(cb.lower(root.get("topicsJson")), pattern(topic), '\\'));
      return cb.and(conditions.toArray(Predicate[]::new));
    };
    var result = entries.findAll(spec, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 50), Sort.by("createdAt").descending()));
    return new EntryPage(result.getContent().stream().map(views::entry).toList(), result.getTotalElements(), result.getNumber(), result.getSize());
  }

  public DetailResponse detail(String id) {
    var row = store.require(id, CurrentUser.require().id(), false);
    return new DetailResponse(views.entry(row), mapper.readValue(row.getQuestionJson(), Question.class),
        mapper.readValue(row.getContextJson(), new TypeReference<>() {}), baseline(row),
        views.attempts(attempts.findByEntryIdOrderByCreatedAtAsc(id).stream().filter(a -> !"DELETED".equals(a.getStatus())).toList()));
  }

  public EntryResponse collect(CollectRequest request) {
    return views.entry(store.require(store.collect(request, CurrentUser.require().id(), false), CurrentUser.require().id(), false));
  }

  public void update(String id, UpdateRequest request) { store.update(id, CurrentUser.require().id(), request); }
  public void remove(String id) { store.remove(id, CurrentUser.require().id()); }
  public PreferenceResponse preference() {
    return preferences.findById(CurrentUser.require().id()).map(p -> new PreferenceResponse(p.isAutoCollect(), p.getScoreThreshold(), p.getEnabledAt()))
        .orElse(new PreferenceResponse(false, 60, null));
  }
  public PreferenceResponse preference(PreferenceRequest request) { return store.preference(CurrentUser.require().id(), request); }

  public MaterialsResponse materials(String id, List<Long> ids) {
    var row = store.require(id, CurrentUser.require().id(), false);
    var values = materials.search(row.getQuestionText(), ids == null ? List.of() : ids, row.getOwnerId());
    String searchId = practice.saveMaterials(id, row.getOwnerId(), values);
    return new MaterialsResponse(searchId, values, values.isEmpty() ? "个人知识库中暂无相关资料" : "资料来自本次检索，打开时重新校验");
  }

  public Source material(String id, String searchId, int index) {
    var row = store.require(id, CurrentUser.require().id(), false);
    if (!searchId.equals(row.getMaterialsId()) || row.getMaterialsJson() == null) throw ReviewSources.notFound();
    List<Source> values = mapper.readValue(row.getMaterialsJson(), new TypeReference<>() {});
    if (index < 0 || index >= values.size()) throw ReviewSources.notFound();
    var source = values.get(index);
    return materials.refresh(source, materials.current(List.of(source.knowledgeBaseId()), row.getOwnerId()));
  }

  private Version baseline(QuestionBookEntity row) {
    if (row.getBaselineJson() == null) return null;
    var version = mapper.readValue(row.getBaselineJson(), Version.class);
    var a = version.analysis();
    if (a == null) return version;
    // 原报告快照保留内容证据；资料引用通过题本的独立检索入口重新取得。
    return new Version(version.id(), version.questionKey(), version.version(), version.status(), version.evaluatedAnswer(),
        version.corrected(), version.provider(), version.model(), version.ruleVersion(), version.createdAt(), version.error(),
        new Analysis(a.contentStatus(), a.content(), a.speech(), "NOT_SELECTED", List.of(), "请在题本中重新检索资料"));
  }

  private static String pattern(String value) {
    return "%" + value.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
  }
}
