package interview.guide.modules.dynamicinterview.service;

import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import interview.guide.common.security.CurrentUser;
import interview.guide.common.security.ResourceAccessService;
import interview.guide.infrastructure.redis.RedisService;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.AnswerRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.ControlRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.CreateRequest;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Kind;
import interview.guide.modules.dynamicinterview.dto.DynamicRequests.Action;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse;
import interview.guide.modules.dynamicinterview.repository.DynamicSessionRepository;
import interview.guide.modules.interview.service.InterviewQuestionService;
import interview.guide.modules.resume.repository.ResumeRepository;
import interview.guide.modules.voiceinterview.dto.CreateSessionRequest;
import interview.guide.modules.voiceinterview.service.VoiceInterviewService;
import interview.guide.modules.voiceinterview.service.InterviewOpening;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class DynamicInterviewService implements DisposableBean {
  private final DynamicStore store;
  private final DynamicSessionRepository sessions;
  private final DynamicDecisionModel model;
  private final DynamicTime time;
  private final InterviewQuestionService seeder;
  private final ResumeRepository resumes;
  private final ResourceAccessService access;
  private final VoiceInterviewService voices;
  private final RedisService redis;
  private final Set<String> queued = ConcurrentHashMap.newKeySet();
  private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(32), runnable -> {
        Thread thread = new Thread(runnable, "dynamic-decision");
        thread.setDaemon(true);
        return thread;
      });

  public DynamicSessionResponse create(CreateRequest request) {
    String owner = CurrentUser.require().id();
    String id = "dyn-" + CurrentUser.scopeKey(request.requestId()).substring(0, 28);
    return redis.executeWithLock("dynamic:create:" + id, 5, 600, TimeUnit.SECONDS, () -> {
      if (sessions.existsById(id)) return store.read(id, owner);
      String resume = "";
      if (request.resumeId() != null) {
        access.require(ResourceAccessService.Resource.RESUME, request.resumeId());
        resume = resumes.findById(request.resumeId()).orElseThrow().getResumeText();
      }
      var plan = seeder.generateQuestionsBySkill(request.provider(), request.skillId(),
          request.difficulty(), resume, request.kind() == Kind.TEXT ? request.mainQuestions() : request.mainQuestions() - 1, List.of(),
          request.customCategories(), request.jdText()).stream()
          .filter(question -> !question.isFollowUp()).limit(request.mainQuestions()).toList();
      if (request.kind() != Kind.TEXT) plan = InterviewOpening.prepend(plan, request.mainQuestions());
      Long voiceId = null;
      if (request.kind() != Kind.TEXT) {
        var voice = voices.createSession(CreateSessionRequest.builder().skillId(request.skillId())
            .difficulty(request.difficulty()).llmProvider(request.provider()).resumeId(request.resumeId())
            .customJdText(request.jdText()).plannedDuration(request.durationMinutes())
            .avatar(request.avatar()).mediaMode(request.kind() == Kind.VIDEO ? "VIDEO" : "VOICE").build());
        voiceId = voice.getSessionId();
      }
      try {
        store.create(id, request, plan, voiceId);
        if (request.kind() == Kind.VIDEO) {
          var created = store.read(id, owner);
          store.control(id, owner, new ControlRequest(UUID.randomUUID().toString(), created.revision(), Action.PAUSE, null));
        }
      } catch (RuntimeException e) {
        if (voiceId != null) {
          try { voices.deleteSession(voiceId); }
          catch (RuntimeException cleanup) { log.error("清理未完成的动态语音会话失败: {}", voiceId, cleanup); }
        }
        throw e;
      }
      return store.read(id, owner);
    });
  }

  public DynamicSessionResponse get(String id) { return store.read(id, CurrentUser.require().id()); }

  public DynamicSessionResponse submit(String id, AnswerRequest request) {
    if (get(id).voiceSessionId() != null) {
      throw new BusinessException(ErrorCode.BAD_REQUEST, "请通过语音会话提交回答");
    }
    store.submit(id, CurrentUser.require().id(), request);
    dispatch(id);
    return get(id);
  }

  public DynamicSessionResponse control(String id, ControlRequest request) {
    store.control(id, CurrentUser.require().id(), request);
    dispatch(id);
    return get(id);
  }

  public void heartbeat(String id) { store.heartbeat(id, CurrentUser.require().id()); }

  /** 仅供已认证 WebSocket 使用；owner 来自握手认证上下文，不能来自消息体。 */
  public DynamicSessionResponse voiceState(Long voiceId, String owner) {
    return sessions.findByVoiceSessionId(voiceId).map(session -> store.read(session.getId(), owner)).orElse(null);
  }

  public DynamicSessionResponse voiceSubmit(Long voiceId, String owner, AnswerRequest request) {
    var state = voiceState(voiceId, owner);
    if (state == null) throw new BusinessException(ErrorCode.NOT_FOUND, "动态面试不存在");
    store.submit(state.id(), owner, request);
    dispatch(state.id());
    return store.read(state.id(), owner);
  }

  public DynamicSessionResponse voiceControl(Long voiceId, String owner, ControlRequest request) {
    var state = voiceState(voiceId, owner);
    if (state == null) throw new BusinessException(ErrorCode.NOT_FOUND, "动态面试不存在");
    store.control(state.id(), owner, request);
    dispatch(state.id());
    return store.read(state.id(), owner);
  }

  public void systemControl(Long voiceId, String action) {
    sessions.findByVoiceSessionId(voiceId).ifPresent(session -> {
      var state = store.read(session.getId(), session.getOwnerId());
      if ("COMPLETED".equals(state.state())) return;
      if ("PAUSE".equals(action) && "PAUSED".equals(state.state())) return;
      if ("PAUSE".equals(action) && "GRACE".equals(state.state())) return;
      if ("RESUME".equals(action) && !"PAUSED".equals(state.state())) return;
      var control = new ControlRequest(UUID.randomUUID().toString(), state.revision(),
          Action.valueOf(action), null);
      store.control(state.id(), session.getOwnerId(), control);
      dispatch(state.id());
    });
  }

  public boolean disconnected(Long voiceId) {
    if (sessions.findByVoiceSessionId(voiceId).isEmpty()) return false;
    systemControl(voiceId, "PAUSE");
    return true;
  }

  @Scheduled(fixedDelayString = "${app.dynamic-interview.tick-ms:1000}")
  public void tick() {
    for (var session : sessions.findTop20ByWakeAtLessThanEqualOrderByWakeAtAsc(time.now())) {
      try {
        store.tick(session.getId());
        dispatch(session.getId());
      } catch (RuntimeException e) {
        log.error("更新动态面试时间或任务状态失败: {}", session.getId(), e);
      }
    }
  }

  private void dispatch(String id) {
    if (!queued.add(id)) return;
    try {
      executor.execute(() -> {
        DynamicStore.DecisionWork work = null;
        try {
          work = store.claim(id);
          if (work != null) store.apply(work, model.decide(work));
        } catch (RuntimeException e) {
          log.error("动态面试决策失败: {}", id, e);
          if (work != null) store.fail(work);
        } finally { queued.remove(id); }
      });
    } catch (RejectedExecutionException e) {
      queued.remove(id);
      log.debug("动态面试任务等待下一轮扫描: {}", id, e);
    }
  }

  @Override public void destroy() throws InterruptedException {
    executor.shutdown();
    if (!executor.awaitTermination(10, TimeUnit.SECONDS)) executor.shutdownNow();
  }
}
