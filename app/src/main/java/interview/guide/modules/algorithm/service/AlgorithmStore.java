package interview.guide.modules.algorithm.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.algorithm.model.AlgorithmDTO;
import interview.guide.modules.algorithm.model.AlgorithmProblemEntity;
import interview.guide.modules.algorithm.model.AlgorithmProgressEntity;
import interview.guide.modules.algorithm.model.AlgorithmSubmissionEntity;
import interview.guide.modules.algorithm.repository.AlgorithmProblemRepository;
import interview.guide.modules.algorithm.repository.AlgorithmProgressRepository;
import interview.guide.modules.algorithm.repository.AlgorithmSubmissionRepository;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class AlgorithmStore {
  public static final List<String> ACTIVE = List.of("QUEUED", "COMPILING", "RUNNING");
  private final AlgorithmProblemRepository problems;
  private final AlgorithmProgressRepository progress;
  private final AlgorithmSubmissionRepository submissions;
  private final ObjectMapper mapper;

  public static BusinessException bad(String message) {
    return new BusinessException(ErrorCode.BAD_REQUEST, message);
  }

  public static BusinessException missing() {
    return new BusinessException(ErrorCode.NOT_FOUND, "题目或提交不存在或不可访问");
  }

  @Transactional(readOnly = true)
  public AlgorithmProblemEntity problem(String id, String owner) {
    var p = problems.findById(id).orElseThrow(AlgorithmStore::missing);
    if (!p.isPublished() && !owner.equals(p.getOwnerId())) throw missing();
    return p;
  }

  @Transactional(readOnly = true)
  public AlgorithmSubmissionEntity submission(String id, String owner) {
    var s = submissions.findById(id).orElseThrow(AlgorithmStore::missing);
    if (!owner.equals(s.getOwnerId()) || "DELETED".equals(s.getStatus())) throw missing();
    return s;
  }

  public static String progressId(String owner, String problem) {
    return UUID.nameUUIDFromBytes((owner + ":" + problem).getBytes(StandardCharsets.UTF_8))
        .toString();
  }

  @Transactional
  public AlgorithmProgressEntity saveProgress(
      String id, String owner, AlgorithmDTO.ProgressRequest request) {
    var p = problems.findById(id).orElseThrow(AlgorithmStore::missing);
    if (!p.isPublished() && !owner.equals(p.getOwnerId())) throw missing();
    if (!Set.of("TODO", "IN_PROGRESS", "MASTERED").contains(request.mastery())) throw bad("掌握状态无效");
    var key = progressId(owner, id);
    var row = progress.locked(key).orElseGet(AlgorithmProgressEntity::new);
    if (row.getRevision() != request.revision()) throw bad("草稿已在其他页面修改，请刷新后重试");
    row.setId(key);
    row.setOwnerId(owner);
    row.setProblemId(id);
    row.setDraft(request.draft());
    row.setFavorite(request.favorite());
    row.setWeak(request.weak());
    row.setMastery(request.mastery());
    row.setRevision(row.getRevision() + 1);
    row.setUpdatedAt(Instant.now());
    return progress.save(row);
  }

  @Transactional
  public String submit(String problemId, String owner, AlgorithmDTO.SubmitRequest request) {
    var p = problems.findById(problemId).orElseThrow(AlgorithmStore::missing);
    if (!p.isPublished() && !owner.equals(p.getOwnerId())) throw missing();
    if (!Set.of("RUN", "SUBMIT").contains(request.mode())) throw bad("提交模式无效");
    var old = submissions.findByOwnerIdAndRequestId(owner, request.requestId());
    if (old.isPresent()) {
      var s = old.get();
      if ("DELETED".equals(s.getStatus())) throw bad("该提交已删除，请使用新请求编号重新提交");
      if (!problemId.equals(s.getProblemId())
          || !request.code().equals(s.getCode())
          || !request.mode().equals(s.getMode())
          || !Objects.equals(request.input(), s.getInput())) throw bad("请求编号已经用于其他提交");
      return s.getId();
    }
    if (submissions.countByStatusIn(ACTIVE) >= 32
        || submissions.countByOwnerIdAndStatusIn(owner, ACTIVE) >= 2) throw bad("判题队列已满，请等待已有提交完成");
    var s = new AlgorithmSubmissionEntity();
    s.setId(UUID.randomUUID().toString());
    s.setOwnerId(owner);
    s.setRequestId(request.requestId());
    s.setProblemId(problemId);
    s.setProblemVersion(p.getVersion());
    s.setCode(request.code());
    s.setMode(request.mode());
    s.setLanguage("JAVA25");
    s.setInput(request.input());
    s.setStatus("QUEUED");
    s.setCreatedAt(Instant.now());
    submissions.save(s);
    return s.getId();
  }

  @Transactional
  public AlgorithmSubmissionEntity claim(String id) {
    var s = submissions.locked(id).orElse(null);
    if (s == null) return null;
    if (ACTIVE.contains(s.getStatus())
        && !"QUEUED".equals(s.getStatus())
        && s.getLeaseUntil() != null
        && s.getLeaseUntil().isBefore(Instant.now())) {
      s.setStatus("SYSTEM_ERROR");
      s.setDiagnostic("判题任务中断，请重新提交；不计为答错");
      return null;
    }
    if (!"QUEUED".equals(s.getStatus())) return null;
    s.setStatus("COMPILING");
    s.setLeaseUntil(Instant.now().plusSeconds(300));
    s.setToken(UUID.randomUUID().toString());
    return s;
  }

  @Transactional
  public boolean update(
      String id,
      String token,
      String status,
      int passed,
      int total,
      String output,
      String diagnostic) {
    var s = submissions.locked(id).orElse(null);
    if (s == null || !ACTIVE.contains(s.getStatus()) || !token.equals(s.getToken())) return false;
    s.setStatus(status);
    s.setLeaseUntil(Instant.now().plusSeconds(300));
    s.setPassed(passed);
    s.setTotal(total);
    s.setOutput("RUN".equals(s.getMode()) ? output : null);
    s.setDiagnostic(
        "RUN".equals(s.getMode()) || "COMPILE_ERROR".equals(status)
            ? diagnostic
            : "SYSTEM_ERROR".equals(status) ? "判题服务连接或执行失败，请确认判题服务与 Docker 已启动后重试；不计为答错" : "");
    return true;
  }

  @Transactional
  public void cancel(String id, String owner) {
    var s = submissions.locked(id).orElseThrow(AlgorithmStore::missing);
    if (!owner.equals(s.getOwnerId()) || "DELETED".equals(s.getStatus())) throw missing();
    if (ACTIVE.contains(s.getStatus())) {
      s.setStatus("CANCELLED");
      s.setToken(null);
    }
  }

  @Transactional
  public void clear(String id, String owner) {
    var p = problems.findById(id).orElseThrow(AlgorithmStore::missing);
    if (!p.isPublished() && !owner.equals(p.getOwnerId())) throw missing();
    var key = progressId(owner, id);
    var g = progress.locked(key).orElseGet(AlgorithmProgressEntity::new);
    g.setId(key);
    g.setOwnerId(owner);
    g.setProblemId(id);
    g.setDraft("");
    g.setFavorite(false);
    g.setWeak(false);
    g.setMastery("TODO");
    g.setRevision(g.getRevision() + 1);
    g.setUpdatedAt(Instant.now());
    progress.save(g);
    submissions.erase(owner, id);
  }

  @Transactional
  public String create(AlgorithmDTO.ProblemRequest request, String owner) {
    if (!Set.of("EASY", "MEDIUM", "HARD").contains(request.difficulty())) throw bad("难度无效");
    var tags = List.of(request.tags().split("[,，]"));
    if (tags.size() > 10 || tags.stream().anyMatch(t -> t.isBlank() || t.trim().length() > 32))
      throw bad("最多10个算法标签，每个标签1–32字");
    var p = new AlgorithmProblemEntity();
    p.setId(UUID.randomUUID().toString());
    p.setOwnerId(owner);
    p.setVersion(1);
    p.setTitle(request.title());
    p.setDifficulty(request.difficulty());
    p.setTags(request.tags());
    p.setDescription(request.description());
    p.setStarter(request.starter());
    p.setSamplesJson(mapper.writeValueAsString(request.samples()));
    p.setTestsJson(mapper.writeValueAsString(request.tests()));
    p.setReferenceCode(request.referenceCode());
    p.setExplanation(request.explanation());
    p.setSource(request.source());
    p.setLicense(request.license());
    p.setPublished(request.published());
    p.setCreatedAt(Instant.now());
    problems.save(p);
    return p.getId();
  }
}
