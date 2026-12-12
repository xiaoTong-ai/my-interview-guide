package interview.guide.modules.practice.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.practice.model.PracticeAttemptEntity;
import interview.guide.modules.practice.model.PracticeDTO.Comparison;
import interview.guide.modules.practice.model.PracticeDTO.CreateAttemptRequest;
import interview.guide.modules.practice.model.PracticeDTO.SubmitRequest;
import interview.guide.modules.practice.repository.PracticeAttemptRepository;
import interview.guide.modules.review.model.ReviewDTO.Analysis;
import interview.guide.modules.review.model.ReviewDTO.Source;
import interview.guide.modules.review.service.ReviewSources;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class PracticeStore {
  private final PracticeAttemptRepository attempts;
  private final QuestionBookStore books;
  private final PracticeProperties properties;
  private final ObjectMapper mapper;

  @Transactional
  public String create(String entryId, String owner, CreateAttemptRequest request) {
    var entry = books.require(entryId, owner, true);
    if ("ALGORITHM".equals(entry.getSourceKind())) throw bad("请从算法练习入口编码与判题");
    var old = attempts.findByOwnerIdAndRequestId(owner, request.requestId());
    if (old.isPresent()) {
      if ("DELETED".equals(old.get().getStatus())) throw bad("该练习已移除，请重新创建");
      if (!entryId.equals(old.get().getEntryId()) || !request.mode().name().equals(old.get().getMode())) throw bad("同一请求编号不能用于不同练习");
      return old.get().getId();
    }
    if (attempts.countByOwnerIdAndStatus(owner, "DRAFT") >= Math.max(1, properties.getMaxOpenDrafts())) throw bad("未完成练习过多，请先提交或移除已有草稿");
    var row = new PracticeAttemptEntity(); row.setId(UUID.randomUUID().toString());
    row.setEntryId(entryId); row.setOwnerId(owner); row.setRequestId(request.requestId());
    row.setMode(request.mode().name()); row.setStatus("DRAFT"); row.setCreatedAt(Instant.now());
    row.setKnowledgeBaseIdsJson("[]"); row.setAudioStatus("NONE"); row.setAsrStatus("NONE");
    row.setComparisonStatus("NOT_AVAILABLE");
    attempts.save(row);
    if ("TODO".equals(entry.getMastery())) entry.setMastery("IN_PROGRESS");
    return row.getId();
  }

  @Transactional
  public boolean attachAudio(String id, String owner, String audioId, String hash, long bytes, long duration) {
    var row = require(id, owner, true);
    if (!"VOICE".equals(row.getMode()) || !"DRAFT".equals(row.getStatus())) throw bad("当前练习不能上传录音");
    if (row.getAudioId() != null) {
      if (hash.equals(row.getAudioHash())) return false;
      throw bad("本次练习已经保存另一份录音，请新建练习重新作答");
    }
    row.setAudioId(audioId); row.setAudioHash(hash); row.setAudioBytes(bytes); row.setAudioDurationMs(duration);
    row.setAudioStatus("PENDING"); row.setAsrStatus("PENDING");
    return true;
  }

  @Transactional
  public void submit(String id, String owner, SubmitRequest request) {
    var row = require(id, owner, true);
    var entry = books.require(row.getEntryId(), owner, false);
    String kbIds = mapper.writeValueAsString(request.knowledgeBaseIds() == null ? List.of()
        : request.knowledgeBaseIds().stream().distinct().sorted().toList());
    String text = request.answer().trim();
    if (!"DRAFT".equals(row.getStatus())) {
      if (text.equals(row.getAnswer()) && kbIds.equals(row.getKnowledgeBaseIdsJson())) return;
      throw bad("本次回答已提交，继续作答请创建新的练习");
    }
    if (text.isBlank() || text.length() > 20000) throw bad("回答不能为空且最多20000字");
    if ("VOICE".equals(row.getMode()) && (!"SAVED".equals(row.getAudioStatus())
        || List.of("PENDING", "NONE").contains(row.getAsrStatus()) || row.getLeaseUntil() != null)) {
      throw bad("请先完成录音保存和转写；转写失败时可手动填写后提交");
    }
    row.setAnswer(text); row.setKnowledgeBaseIdsJson(kbIds); row.setSubmittedAt(Instant.now());
    row.setStatus("PENDING"); row.setRuleVersion("S5-evidence-v1");
    entry.setPracticeCount(entry.getPracticeCount() + 1); entry.setLatestAttemptId(id);
    entry.setLatestScore(null); entry.setLastPracticedAt(row.getSubmittedAt()); entry.setUpdatedAt(Instant.now());
  }

  @Transactional
  public void retry(String id, String owner) {
    var row = require(id, owner, true);
    if (row.getLeaseUntil() != null && row.getLeaseUntil().isAfter(Instant.now())) throw bad("任务仍在处理中，请稍后重试");
    if ("DRAFT".equals(row.getStatus())) {
      if ("FAILED".equals(row.getAudioStatus())) { row.setAudioStatus("PENDING"); row.setAsrStatus("PENDING"); row.setAudioError(null); }
      else if ("SAVED".equals(row.getAudioStatus()) && "FAILED".equals(row.getAsrStatus())) {
        row.setAsrStatus("PENDING"); row.setAsrError(null);
      } else throw bad("当前没有可重试的录音或转写任务");
    } else {
      Analysis analysis = row.getAnalysisJson() == null ? null : mapper.readValue(row.getAnalysisJson(), Analysis.class);
      if (!"FAILED".equals(row.getStatus()) && !("PARTIAL".equals(row.getStatus()) && analysis != null && analysis.content() == null)) {
        throw bad("已有有效评分的练习会保留原报告，请新建练习继续作答");
      }
      row.setStatus("PENDING"); row.setError(null);
    }
    row.setTaskToken(null); row.setTaskKind(null); row.setLeaseUntil(null);
  }

  @Transactional
  public PracticeAttemptEntity claim(String id) {
    var row = attempts.lockById(id).orElse(null);
    if (row == null || row.getLeaseUntil() != null && row.getLeaseUntil().isAfter(Instant.now())) return null;
    boolean live;
    try { books.require(row.getEntryId(), row.getOwnerId(), false); live = true; }
    catch (BusinessException e) { if (e.getCode() != ErrorCode.NOT_FOUND.getCode()) throw e; live = false; }
    live = live && !"DELETED".equals(row.getStatus());
    String kind;
    if (!live) { if (row.getAudioId() == null || "DELETED".equals(row.getAudioStatus())) return null; kind = "DELETE"; }
    else if ("PENDING".equals(row.getAudioStatus())) kind = "UPLOAD";
    else if ("SAVED".equals(row.getAudioStatus()) && "PENDING".equals(row.getAsrStatus())) kind = "ASR";
    else if ("PENDING".equals(row.getStatus())) kind = "EVALUATE";
    else return null;
    row.setTaskKind(kind); row.setTaskToken(UUID.randomUUID().toString());
    row.setLeaseUntil(Instant.now().plusSeconds(Math.max(120, properties.getLeaseSeconds())));
    return row;
  }

  @Transactional
  public void mediaResult(String id, String token, boolean success, String transcript, String error) {
    var row = attempts.lockById(id).orElse(null);
    if (row == null || !Objects.equals(token, row.getTaskToken())) return;
    if ("DELETE".equals(row.getTaskKind())) {
      row.setAudioStatus(success ? "DELETED" : "DELETE_PENDING");
    } else if ("DELETED".equals(row.getStatus())) row.setAudioStatus("DELETE_PENDING");
    else if ("UPLOAD".equals(row.getTaskKind())) {
      row.setAudioStatus(success ? "SAVED" : "FAILED"); row.setAudioError(error);
      if (!success) row.setAsrStatus("NONE");
    } else if ("ASR".equals(row.getTaskKind())) {
      row.setOriginalTranscript(transcript); row.setAsrStatus(success ? "COMPLETED" : transcript == null || transcript.isBlank() ? "FAILED" : "PARTIAL");
      row.setAsrError(error);
    }
    clearLease(row);
    if ("DELETE_PENDING".equals(row.getAudioStatus())) row.setLeaseUntil(Instant.now().plusSeconds(30));
  }

  @Transactional
  public void discard(String id, String owner) {
    var row = require(id, owner, true);
    if (!"DRAFT".equals(row.getStatus())) throw bad("仅未提交的练习可以移除");
    row.setStatus("DELETED"); row.setAsrStatus("CANCELLED");
  }

  @Transactional
  public void evaluationResult(String id, String token, String provider, String model, Analysis analysis,
      String comparisonStatus, Comparison comparison, String error) {
    var initial = attempts.findById(id).orElse(null);
    if (initial == null || "DELETED".equals(initial.getStatus())) return;
    // 与提交、编辑及移除保持相同的锁顺序，避免迟到评分覆盖最新练习计数或掌握状态。
    var entry = books.require(initial.getEntryId(), initial.getOwnerId(), true);
    var row = attempts.lockById(id).orElse(null);
    if (row == null || !Objects.equals(token, row.getTaskToken()) || "DELETED".equals(row.getStatus())) return;
    row.setProvider(provider); row.setModel(model); row.setAnalysisJson(analysis == null ? null : mapper.writeValueAsString(analysis));
    row.setComparisonStatus(comparisonStatus); row.setComparisonJson(comparison == null ? null : mapper.writeValueAsString(comparison));
    row.setStatus(analysis == null ? "FAILED" : analysis.content() != null && !"FAILED".equals(analysis.materialsStatus()) ? "COMPLETED" : "PARTIAL");
    row.setError(error); clearLease(row);
    if (id.equals(entry.getLatestAttemptId())) entry.setLatestScore(analysis == null || analysis.content() == null ? null : analysis.content().score());
  }

  @Transactional
  public String saveMaterials(String entryId, String owner, List<Source> values) {
    var entry = books.require(entryId, owner, true);
    String id = UUID.randomUUID().toString(); entry.setMaterialsId(id); entry.setMaterialsJson(mapper.writeValueAsString(values));
    return id;
  }

  public PracticeAttemptEntity require(String id, String owner, boolean lock) {
    var initial = attempts.findById(id).orElseThrow(ReviewSources::notFound);
    books.require(initial.getEntryId(), owner, lock);
    var row = lock ? attempts.lockById(id).orElseThrow(ReviewSources::notFound) : initial;
    if (!owner.equals(row.getOwnerId()) || "DELETED".equals(row.getStatus())) throw ReviewSources.notFound();
    return row;
  }

  private static void clearLease(PracticeAttemptEntity row) { row.setTaskKind(null); row.setTaskToken(null); row.setLeaseUntil(null); }
  private static BusinessException bad(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
}
