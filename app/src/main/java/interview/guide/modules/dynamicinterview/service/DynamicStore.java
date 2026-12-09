package interview.guide.modules.dynamicinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Action;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.AnswerRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.ControlRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.CreateRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse.EventResponse;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse.QuestionResponse;
import interview.guide.modules.dynamicinterview.model.DynamicEventEntity;
import interview.guide.modules.dynamicinterview.model.DynamicQuestionEntity;
import interview.guide.modules.dynamicinterview.model.DynamicSessionEntity;
import interview.guide.modules.dynamicinterview.repository.DynamicEventRepository;
import interview.guide.modules.dynamicinterview.repository.DynamicQuestionRepository;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.interview.model.InterviewQuestionDTO;
import interview.guide.modules.interview.repository.InterviewSessionRepository;
import interview.guide.modules.voiceinterview.repository.VoiceInterviewSessionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** 所有状态迁移在会话行锁内完成；模型和对象存储调用在事务外。 */
@Service
@RequiredArgsConstructor
public class DynamicStore {
  private final DynamicSessionRepository sessions;
  private final DynamicQuestionRepository questions;
  private final DynamicEventRepository events;
  private final InterviewSessionRepository textSessions;
  private final VoiceInterviewSessionRepository voiceSessions;
  private final DynamicLegacyStore legacy;
  private final ObjectMapper mapper;
  private final DynamicTime clock;
  private final DynamicProperties properties;
  private final ApplicationEventPublisher publisher;

  public record DecisionWork(String sessionId, String ownerId, String questionId, String token,
      long revision, String style, String skillId, String difficulty, String provider,
      String question, String answer, int followUpRound, int maxFollowUps,
      long remainingSeconds, List<String> history) {}

  @Transactional
  public void create(String id, CreateRequest request, List<InterviewQuestionDTO> plan, Long voiceId) {
    if (sessions.existsById(id)) return;
    if (plan.isEmpty()) throw failure("未生成有效主问题，请重试");
    if (voiceId == null) legacy.createText(id, request.skillId(), request.difficulty(),
        request.provider(), request.resumeId());
    var session = new DynamicSessionEntity();
    session.setId(id);
    session.setTextSessionId(voiceId == null ? id : null);
    session.setVoiceSessionId(voiceId);
    session.setSkillId(request.skillId());
    session.setDifficulty(request.difficulty() == null ? "mid" : request.difficulty());
    session.setProvider(request.provider());
    session.setStyle(request.style().name());
    session.setMaxFollowUps(request.maxFollowUps());
    session.setState("ACTIVE");
    session.setBudgetMillis(Duration.ofMinutes(request.durationMinutes()).toMillis());
    session.setActiveSince(clock.now());
    session.setCreatedAt(clock.now());
    session.setUpdatedAt(clock.now());
    session.setLastSeenAt(clock.now());
    session.setPlanJson(mapper.writeValueAsString(plan));
    session = sessions.saveAndFlush(session);
    appendMain(session, plan, 0);
    event(session, "CREATE", UUID.randomUUID().toString(), request.style().name());
    schedule(session);
    sync(session);
  }

  @Transactional
  public DynamicSessionResponse read(String id, String owner) {
    var session = lock(id, owner);
    settle(session);
    return response(session);
  }

  @Transactional
  public void submit(String id, String owner, AnswerRequest request) {
    var session = lock(id, owner);
    if (request.questionId() == null || request.requestId() == null || request.requestId().isBlank()
        || request.requestId().length() > 64 || request.answer() == null || request.answer().isBlank()
        || request.answer().length() > 20000) throw failure("请提交有效的问题编号和回答，回答最多 20000 字");
    var question = current(session);
    if (!question.getId().equals(request.questionId())) throw failure("当前问题已变化，请刷新后作答");
    if (question.getAnswer() != null) {
      if (Objects.equals(question.getSubmissionId(), request.requestId())
          && question.getAnswer().equals(request.answer().trim())) return;
      throw failure("本题回答已经提交，请勿重复提交");
    }
    revision(session, request.revision());
    settle(session);
    if (!List.of("ACTIVE", "GRACE").contains(session.getState())) throw failure("当前状态不能提交回答");
    question.setAnswer(request.answer().trim());
    question.setSubmissionId(request.requestId());
    question.setSubmittedAt(clock.now());
    question.setStatus("SUBMITTED");
    legacy.answer(session, question);
    session.setRevision(session.getRevision() + 1);
    event(session, "ANSWER", request.requestId(), question.getId());
    if ("GRACE".equals(session.getState())) complete(session, "时间耗尽，已保存当前回答");
    else pending(session);
    schedule(session);
    sync(session);
  }

  @Transactional
  public void control(String id, String owner, ControlRequest request) {
    var session = lock(id, owner);
    if (request.action() == null || request.commandId() == null || request.commandId().isBlank()
        || request.commandId().length() > 64) throw failure("操作参数无效，请刷新后重试");
    if (events.existsBySessionIdAndCommandId(id, request.commandId())) return;
    settle(session);
    if ("COMPLETED".equals(session.getState())) return;
    revision(session, request.revision());
    Instant now = clock.now();
    switch (request.action()) {
      case END -> complete(session, "用户结束面试");
      case PAUSE -> {
        if (!List.of("ACTIVE", "DECIDING", "FAILED").contains(session.getState())) {
          throw failure("当前状态不能暂停");
        }
        stopClock(session);
        session.setState("PAUSED");
        invalidateDecision(session);
      }
      case RESUME -> {
        if (!"PAUSED".equals(session.getState())) throw failure("面试未暂停");
        session.setActiveSince(now);
        session.setLastSeenAt(now);
        if (current(session).getAnswer() != null) pending(session);
        else session.setState("ACTIVE");
      }
      case STYLE -> {
        if (request.style() == null) throw failure("请选择面试官风格");
        session.setStyle(request.style().name());
        if ("DECIDING".equals(session.getState())) pending(session);
      }
      case SKIP -> {
        if ("PAUSED".equals(session.getState())) throw failure("请先恢复面试");
        var question = current(session);
        if (question.getAnswer() == null) question.setStatus("SKIPPED");
        invalidateDecision(session);
        if ("GRACE".equals(session.getState())) complete(session, "时间耗尽，用户跳过当前题");
        else nextMain(session, "用户换题");
      }
      case RETRY -> {
        if (!"FAILED".equals(session.getState())) throw failure("没有可重试的追问任务");
        pending(session);
      }
      case REPEAT -> {
        if (!List.of("ACTIVE", "GRACE").contains(session.getState())) throw failure("当前不能重复问题");
      }
    }
    if (request.action() != Action.REPEAT) session.setRevision(session.getRevision() + 1);
    session.setUpdatedAt(now);
    event(session, request.action().name(), request.commandId(),
        request.action() == Action.STYLE ? session.getStyle() : session.getState());
    schedule(session);
    sync(session);
    if (!"COMPLETED".equals(session.getState())) {
      publisher.publishEvent(new DynamicChanged(session.getId(), session.getVoiceSessionId(), null, session.getState()));
    }
  }

  @Transactional
  public DecisionWork claim(String id) {
    var session = sessions.lockById(id).orElse(null);
    if (session == null || !live(session)) return null;
    settle(session);
    if (!"DECIDING".equals(session.getState()) || session.getDecisionLeaseUntil() != null) return null;
    var question = current(session);
    session.setDecisionLeaseUntil(clock.now().plusSeconds(Math.max(10, properties.getDecisionLeaseSeconds())));
    schedule(session);
    return new DecisionWork(id, session.getOwnerId(), question.getId(), session.getDecisionToken(),
        session.getRevision(), session.getStyle(), session.getSkillId(), session.getDifficulty(),
        session.getProvider(), question.getQuestion(), question.getAnswer(), question.getFollowUpRound(),
        session.getMaxFollowUps(), remaining(session) / 1000,
        questions.findBySessionIdOrderBySequenceNumAsc(id).stream().map(DynamicQuestionEntity::getQuestion).toList());
  }

  @Transactional
  public void apply(DecisionWork work, DynamicDecisionModel.Decision decision) {
    var session = sessions.lockById(work.sessionId()).orElse(null);
    if (session == null || !live(session)) return;
    settle(session);
    if (!validWork(session, work)) return;
    var question = current(session);
    if ("END".equals(decision.action()) && explicitlyEnded(work.answer())) {
      complete(session, "用户明确要求结束");
    } else if ("FOLLOW_UP".equals(decision.action())
        && question.getFollowUpRound() < session.getMaxFollowUps() && remaining(session) >= 20000
        && decision.evidence() != null && !decision.evidence().isBlank()
        && decision.question() != null && !decision.question().isBlank()
        && question.getAnswer().contains(decision.evidence())) {
      var follow = new DynamicQuestionEntity();
      follow.setId(UUID.randomUUID().toString());
      follow.setSessionId(session.getId());
      follow.setRootQuestionId(question.getFollowUpRound() == 0 ? question.getId() : question.getRootQuestionId());
      follow.setTriggerQuestionId(question.getId());
      follow.setSequenceNum(question.getSequenceNum() + 1);
      follow.setMainIndex(session.getMainIndex());
      follow.setFollowUpRound(question.getFollowUpRound() + 1);
      follow.setQuestion(decision.question());
      follow.setCategory(decision.category());
      follow.setEvidence(decision.evidence());
      follow.setReason(decision.reason());
      follow.setDecisionType(decision.category());
      publishQuestion(session, follow);
    } else nextMain(session, decision.reason());
    session.setRevision(session.getRevision() + 1);
    session.setUpdatedAt(clock.now());
    schedule(session);
    sync(session);
  }

  @Transactional
  public void fail(DecisionWork work) {
    var session = sessions.lockById(work.sessionId()).orElse(null);
    if (session == null || !live(session) || !validWork(session, work)) return;
    session.setState("FAILED");
    session.setError("下一步提问生成失败。回答已保存，可重试或进入下一主问题。");
    invalidateDecision(session);
    session.setRevision(session.getRevision() + 1);
    schedule(session);
  }

  @Transactional
  public void tick(String id) {
    var session = sessions.lockById(id).orElse(null);
    if (session != null && live(session)) settle(session);
  }

  @Transactional
  public void heartbeat(String id, String owner) {
    var session = lock(id, owner);
    settle(session);
    if (!List.of("PAUSED", "COMPLETED").contains(session.getState())) {
      session.setLastSeenAt(clock.now());
      schedule(session);
    }
  }

  private boolean validWork(DynamicSessionEntity session, DecisionWork work) {
    return "DECIDING".equals(session.getState()) && session.getRevision() == work.revision()
        && Objects.equals(session.getDecisionToken(), work.token())
        && Objects.equals(session.getCurrentQuestionId(), work.questionId());
  }

  private DynamicSessionEntity lock(String id, String owner) {
    var session = sessions.lockById(id).orElseThrow(DynamicStore::notFound);
    if (owner == null || !owner.equals(session.getOwnerId()) || !live(session)) throw notFound();
    return session;
  }

  private boolean live(DynamicSessionEntity session) {
    return session.getTextSessionId() != null
        ? textSessions.findBySessionId(session.getTextSessionId())
            .map(parent -> session.getOwnerId().equals(parent.getOwnerId())).orElse(false)
        : voiceSessions.findById(session.getVoiceSessionId())
            .map(parent -> session.getOwnerId().equals(parent.getOwnerId())).orElse(false);
  }

  private void revision(DynamicSessionEntity session, long expected) {
    if (session.getRevision() != expected) throw failure("面试进度已变化，请刷新后重试");
  }

  private DynamicQuestionEntity current(DynamicSessionEntity session) {
    return questions.findById(session.getCurrentQuestionId()).orElseThrow(DynamicStore::notFound);
  }

  private List<InterviewQuestionDTO> plan(DynamicSessionEntity session) {
    return mapper.readValue(session.getPlanJson(), new TypeReference<List<InterviewQuestionDTO>>() {});
  }

  private void appendMain(DynamicSessionEntity session, List<InterviewQuestionDTO> plan, int index) {
    var seed = plan.get(index);
    var question = new DynamicQuestionEntity();
    question.setId(UUID.randomUUID().toString());
    question.setSessionId(session.getId());
    question.setMainIndex(index);
    question.setQuestion(seed.question());
    question.setCategory(seed.category());
    question.setSequenceNum(session.getCurrentQuestionId() == null ? 0 : current(session).getSequenceNum() + 1);
    session.setMainIndex(index);
    publishQuestion(session, question);
  }

  private void publishQuestion(DynamicSessionEntity session, DynamicQuestionEntity question) {
    question.setStatus("WAITING");
    question.setStyle(session.getStyle());
    question.setProvider(session.getProvider());
    question.setRuleVersion("S3-v1");
    question.setCreatedAt(clock.now());
    questions.save(question);
    session.setCurrentQuestionId(question.getId());
    session.setState("ACTIVE");
    session.setError(null);
    invalidateDecision(session);
    publisher.publishEvent(new DynamicChanged(session.getId(), session.getVoiceSessionId(),
        question.getId(), "ACTIVE"));
  }

  private void nextMain(DynamicSessionEntity session, String reason) {
    var plan = plan(session);
    if (session.getMainIndex() + 1 >= plan.size()) complete(session, "全部主问题已完成");
    else appendMain(session, plan, session.getMainIndex() + 1);
    event(session, "ADVANCE", UUID.randomUUID().toString(), trim(reason));
  }

  private void pending(DynamicSessionEntity session) {
    session.setState("DECIDING");
    session.setDecisionToken(UUID.randomUUID().toString());
    session.setDecisionLeaseUntil(null);
    session.setError(null);
  }

  private void invalidateDecision(DynamicSessionEntity session) {
    session.setDecisionToken(null);
    session.setDecisionLeaseUntil(null);
  }

  private void complete(DynamicSessionEntity session, String reason) {
    if ("COMPLETED".equals(session.getState())) return;
    stopClock(session);
    session.setState("COMPLETED");
    session.setWakeAt(null);
    session.setGraceUntil(null);
    invalidateDecision(session);
    event(session, "COMPLETED", UUID.randomUUID().toString(), reason);
    publisher.publishEvent(new DynamicChanged(session.getId(), session.getVoiceSessionId(), null, "COMPLETED"));
  }

  private long remaining(DynamicSessionEntity session) {
    long running = session.getActiveSince() == null ? 0
        : Math.max(0, Duration.between(session.getActiveSince(), clock.now()).toMillis());
    return Math.max(0, session.getBudgetMillis() - session.getActiveMillis() - running);
  }

  private void stopClock(DynamicSessionEntity session) {
    if (session.getActiveSince() != null) {
      session.setActiveMillis(session.getActiveMillis()
          + Math.max(0, Duration.between(session.getActiveSince(), clock.now()).toMillis()));
      session.setActiveSince(null);
    }
  }

  private void settle(DynamicSessionEntity session) {
    if ("COMPLETED".equals(session.getState()) || "PAUSED".equals(session.getState())) return;
    if (!"GRACE".equals(session.getState()) && session.getLastSeenAt() != null
        && !clock.now().isBefore(session.getLastSeenAt().plusSeconds(Math.max(5, properties.getDisconnectSeconds())))) {
      if (session.getActiveSince() != null) {
        session.setActiveMillis(session.getActiveMillis() + Math.max(0,
            Duration.between(session.getActiveSince(), session.getLastSeenAt()).toMillis()));
      }
      session.setActiveSince(null);
      session.setState("PAUSED");
      invalidateDecision(session);
      session.setRevision(session.getRevision() + 1);
      event(session, "DISCONNECTED", UUID.randomUUID().toString(), "连接超时，按最后心跳停止计时");
      publisher.publishEvent(new DynamicChanged(session.getId(), session.getVoiceSessionId(), null, "PAUSED"));
      schedule(session);
      return;
    }
    if ("GRACE".equals(session.getState())) {
      if (!clock.now().isBefore(session.getGraceUntil())) {
        complete(session, "提交宽限时间结束");
        sync(session);
      }
    } else if (remaining(session) == 0) {
      Instant deadline = session.getActiveSince().plusMillis(
          Math.max(0, session.getBudgetMillis() - session.getActiveMillis()));
      if (current(session).getAnswer() == null && "ACTIVE".equals(session.getState())) {
        stopClock(session);
        session.setState("GRACE");
        session.setGraceUntil(deadline.plusSeconds(Math.clamp(properties.getAnswerGraceSeconds(), 0, 180)));
        session.setRevision(session.getRevision() + 1);
        if (!clock.now().isBefore(session.getGraceUntil())) complete(session, "提交宽限时间结束");
      } else complete(session, "有效面试时间耗尽");
      sync(session);
    } else if ("DECIDING".equals(session.getState()) && session.getDecisionLeaseUntil() != null
        && !clock.now().isBefore(session.getDecisionLeaseUntil())) {
      session.setState("FAILED");
      session.setError("追问生成超时，回答已保存。可重试或进入下一主问题。");
      invalidateDecision(session);
      session.setRevision(session.getRevision() + 1);
    }
    schedule(session);
  }

  private void schedule(DynamicSessionEntity session) {
    if (List.of("PAUSED", "COMPLETED").contains(session.getState())) { session.setWakeAt(null); return; }
    if ("GRACE".equals(session.getState())) { session.setWakeAt(session.getGraceUntil()); return; }
    Instant deadline = clock.now().plusMillis(remaining(session));
    if (session.getLastSeenAt() != null) {
      Instant presence = session.getLastSeenAt().plusSeconds(Math.max(5, properties.getDisconnectSeconds()));
      if (presence.isBefore(deadline)) deadline = presence;
    }
    if ("DECIDING".equals(session.getState())) {
      Instant next = session.getDecisionLeaseUntil() == null ? clock.now() : session.getDecisionLeaseUntil();
      if (next.isBefore(deadline)) deadline = next;
    }
    session.setWakeAt(deadline);
  }

  private void sync(DynamicSessionEntity session) {
    legacy.sync(session, questions.findBySessionIdOrderBySequenceNumAsc(session.getId()), plan(session));
  }

  private void event(DynamicSessionEntity session, String action, String commandId, String detail) {
    var event = new DynamicEventEntity();
    event.setSessionId(session.getId());
    event.setAction(action);
    event.setCommandId(commandId);
    event.setDetail(trim(detail));
    event.setRevision(session.getRevision());
    event.setCreatedAt(clock.now());
    events.save(event);
  }

  private DynamicSessionResponse response(DynamicSessionEntity session) {
    var asked = questions.findBySessionIdOrderBySequenceNumAsc(session.getId());
    return new DynamicSessionResponse(session.getId(), session.getVoiceSessionId(), session.getState(),
        session.getStyle(), session.getSkillId(), session.getDifficulty(), session.getRevision(),
        session.getMainIndex() + 1, plan(session).size(), session.getMaxFollowUps(),
        (remaining(session) + 999) / 1000, session.getGraceUntil() == null ? 0 :
            Math.max(0, Duration.between(clock.now(), session.getGraceUntil()).toSeconds()),
        session.getError(), session.getCurrentQuestionId(), asked.stream().map(q ->
            new QuestionResponse(q.getId(), q.getRootQuestionId(), q.getTriggerQuestionId(),
                q.getSequenceNum(), q.getMainIndex() + 1, q.getFollowUpRound(), q.getQuestion(),
                q.getCategory(), q.getAnswer(), q.getStatus(), q.getStyle(), q.getDecisionType(),
                q.getEvidence(), q.getReason(), q.getProvider(), q.getRuleVersion(), q.getCreatedAt(),
                q.getSubmittedAt())).toList(), events.findBySessionIdOrderByIdAsc(session.getId()).stream()
            .map(e -> new EventResponse(e.getAction(), e.getDetail(), e.getRevision(), e.getCreatedAt())).toList());
  }

  private static boolean explicitlyEnded(String answer) {
    return answer.matches("(?is).*(结束面试|提前交卷|不想继续面试|end the interview).*");
  }
  private static String trim(String text) { return text == null ? "" : text.substring(0, Math.min(250, text.length())); }
  private static BusinessException failure(String message) { return new BusinessException(ErrorCode.BAD_REQUEST, message); }
  private static BusinessException notFound() { return new BusinessException(ErrorCode.NOT_FOUND, "资源不存在或不可访问"); }
}
