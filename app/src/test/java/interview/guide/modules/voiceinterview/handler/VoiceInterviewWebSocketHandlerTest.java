package interview.guide.modules.voiceinterview.handler;

import java.util.List;
import java.net.URI;
import interview.guide.modules.voiceinterview.model.VoiceInterviewMessageEntity;
import interview.guide.modules.auth.service.LoginSessionService;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import interview.guide.modules.voiceinterview.config.VoiceInterviewProperties;
import interview.guide.modules.voiceinterview.context.VoiceContextCompressor;
import interview.guide.modules.voiceinterview.service.DashscopeLlmService;
import interview.guide.modules.voiceinterview.service.QwenAsrService;
import interview.guide.modules.voiceinterview.service.QwenTtsService;
import interview.guide.modules.voiceinterview.service.VoiceInterviewService;
import interview.guide.modules.voiceinterview.service.VoiceRecordingService;
import interview.guide.modules.dynamicinterview.service.DynamicInterviewService;
import interview.guide.modules.dynamicinterview.dto.DynamicSessionResponse;
import interview.guide.modules.voiceinterview.model.VoiceInterviewSessionEntity;
import interview.guide.common.exception.BusinessException;
import interview.guide.common.exception.ErrorCode;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.slf4j.LoggerFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.function.Consumer;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceInterviewWebSocketHandlerTest {

  @Mock
  private ObjectMapper objectMapper;
  @Mock
  private QwenAsrService sttService;
  @Mock
  private QwenTtsService ttsService;
  @Mock
  private DashscopeLlmService llmService;
  @Mock
  private VoiceInterviewService interviewService;
  @Mock
  private VoiceRecordingService recordings;
  @Mock
  private VoiceContextCompressor voiceContextCompressor;
  @Mock
  private interview.guide.modules.voiceinterview.context.VoiceHistoryLoader voiceHistoryLoader;
  @Mock
  private ObjectProvider<MeterRegistry> meterRegistryProvider;

  private VoiceInterviewWebSocketHandler handler;

  @Test
  @DisplayName("所有岗位的普通语音面试均先自我介绍，旧岗位开场配置不覆盖首题")
  void everyRoleStartsWithIntroduction() {
    var properties = new VoiceInterviewProperties();
    properties.getOpening().setSkillQuestions(Map.of("backend", "解释缓存一致性"));
    handler = newHandler(properties);
    for (String skill : List.of("backend", "algorithm", "product-manager")) {
      var session = VoiceInterviewSessionEntity.builder().skillId(skill).build();
      String opening = ReflectionTestUtils.invokeMethod(handler, "buildOpeningQuestion", session);
      assertThat(opening).contains("自我介绍", "项目经历");
    }
  }

  @Test
  @DisplayName("普通语音重复问题只重播原题，不调用模型或推进问答")
  void repeatsLegacyQuestionWithoutAdvancing() throws Exception {
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    var socket = mock(WebSocketSession.class);
    when(socket.isOpen()).thenReturn(true);
    prepareSttState("42", socket, false);
    when(socket.getUri()).thenReturn(URI.create("ws://localhost/api/voice-interview/ws/42"));
    when(interviewService.getSession("42")).thenReturn(VoiceInterviewSessionEntity.builder().id(42L).build());
    when(interviewService.getConversationHistory("42")).thenReturn(List.of(
        VoiceInterviewMessageEntity.builder()
            .aiGeneratedText("解释事务隔离").build()));
    when(recordings.currentAiTurn("42")).thenReturn(2L);
    when(ttsService.synthesize("解释事务隔离")).thenReturn(new byte[] {1, 0});
    ReflectionTestUtils.invokeMethod(handler, "repeatLegacyQuestion", "42", socket);
    verify(recordings).finishAiIfMatches("42", 2L, true);
    verify(llmService, never()).chat(anyString(), any(), any());
    verify(interviewService, never()).saveMessage(anyString(), any(), any());
  }

  @Test
  @DisplayName("所有会话语音合成使用本场音色，默认会话继续使用默认音色")
  void synthesisUsesSessionVoice() {
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    when(interviewService.getSession("42")).thenReturn(VoiceInterviewSessionEntity.builder().avatarVoice("Cherry").build());
    when(ttsService.synthesize("测试", "Cherry")).thenReturn(new byte[] {1, 0});
    byte[] result = ReflectionTestUtils.invokeMethod(handler, "synthesize", "42", "测试");
    assertThat(result).containsExactly((byte) 1, (byte) 0);
    verify(ttsService, never()).synthesize("测试");
  }

  @Test
  @DisplayName("动态状态机拒绝过期回答时，不能将预存录音确认为已提交")
  void rejectsStaleDynamicRecording() throws Exception {
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    var socket = mock(WebSocketSession.class);
    when(socket.isOpen()).thenReturn(true);
    prepareSttState("42", socket, false);
    Object state = fieldMap("sessionStates").get("42");
    ReflectionTestUtils.invokeMethod(state, "setAccumulatedText", "过期问题的回答");
    ReflectionTestUtils.setField(state, "pendingRecordingTurnId", 123L);
    ReflectionTestUtils.setField(state, "submissionId", "submission");
    when(interviewService.getSession(42L)).thenReturn(VoiceInterviewSessionEntity.builder().id(42L).build());
    var dynamic = (DynamicInterviewService) ReflectionTestUtils.getField(handler, "dynamic");
    when(dynamic.voiceState(eq(42L), any())).thenReturn(mock(DynamicSessionResponse.class));
    when(dynamic.voiceSubmit(eq(42L), any(), any())).thenThrow(
        new BusinessException(ErrorCode.BAD_REQUEST, "当前问题已变化"));
    ReflectionTestUtils.invokeMethod(handler, "triggerLlmResponse", "42", socket, state);
    verify(recordings).confirmUser(123L, false);
    verify(recordings, never()).confirmUser(123L, true);
  }

  @AfterEach
  void tearDown() {
    if (handler != null) {
      handler.destroy();
    }
  }

  @Test
  @DisplayName("默认关闭开场音频预热，应用启动时不调用云端 TTS")
  void shouldNotWarmupOpeningAudioByDefault() throws InterruptedException {
    VoiceInterviewProperties properties = new VoiceInterviewProperties();
    CountDownLatch ttsCalled = new CountDownLatch(1);
    lenient().when(ttsService.synthesize(anyString())).thenAnswer(invocation -> {
      ttsCalled.countDown();
      return new byte[0];
    });
    handler = newHandler(properties);

    assertThat(properties.isOpeningAudioWarmupEnabled()).isFalse();

    handler.warmupOpeningAudioCache();

    assertThat(ttsCalled.await(300, TimeUnit.MILLISECONDS)).isFalse();
  }

  @Test
  @DisplayName("显式开启开场音频预热后才调用云端 TTS")
  void shouldWarmupOpeningAudioWhenExplicitlyEnabled() throws InterruptedException {
    VoiceInterviewProperties properties = new VoiceInterviewProperties();
    properties.setOpeningAudioWarmupEnabled(true);
    properties.getOpening().setSkillQuestions(Map.of("java-backend", "你好，开始面试。"));
    properties.getOpening().setAlgorithmQuestion("");
    properties.getOpening().setBackendQuestion("");
    CountDownLatch ttsCalled = new CountDownLatch(1);
    when(ttsService.synthesize("你好，开始面试。")).thenAnswer(invocation -> {
      ttsCalled.countDown();
      return new byte[0];
    });
    handler = newHandler(properties);

    handler.warmupOpeningAudioCache();

    assertThat(ttsCalled.await(1, TimeUnit.SECONDS)).isTrue();
  }

  @Test
  @DisplayName("上一轮提交后到达的临时字幕不会推送到当前轮")
  void shouldIgnoreLatePartialAfterPreviousTurnWasSubmitted() throws Exception {
    WebSocketSession session = mock(WebSocketSession.class);
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    prepareSttState("49", session, true);

    invokeHandleSttResult("49", "这是上一轮回答", false);

    verify(session, never()).sendMessage(any(TextMessage.class));
  }

  @Test
  @DisplayName("上一轮处理完成后当前轮临时字幕可以正常推送")
  void shouldSendPartialForCurrentTurnWhenNotProcessing() throws Exception {
    WebSocketSession session = mock(WebSocketSession.class);
    when(session.isOpen()).thenReturn(true);
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    prepareSttState("49", session, false);

    invokeHandleSttResult("49", "这是当前轮回答", false);

    ArgumentCaptor<TextMessage> messageCaptor = ArgumentCaptor.forClass(TextMessage.class);
    verify(session).sendMessage(messageCaptor.capture());
    assertThat(messageCaptor.getValue().getPayload())
        .contains("\"type\":\"subtitle\"")
        .contains("这是当前轮回答");
  }

  @Test
  @DisplayName("缺少百炼密钥时只提示一次，定时检查和音频帧均不触发重连")
  void missingKeyStopsRetries() throws Exception {
    var session = mock(WebSocketSession.class);
    when(session.isOpen()).thenReturn(true);
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    prepareSttState("49", session, false);
    doAnswer(call -> {
      Consumer<Throwable> error = call.getArgument(4);
      error.accept(new QwenAsrService.MissingApiKeyException());
      return null;
    }).when(sttService).startTranscription(anyString(), any(), any(), any(), any());

    ReflectionTestUtils.invokeMethod(handler, "startDashScopeStt", "49", session);
    var scheduler = (ScheduledThreadPoolExecutor) ReflectionTestUtils.getField(handler, "utteranceMergeScheduler");
    assertThat(scheduler.getQueue()).isEmpty();
    ReflectionTestUtils.invokeMethod(handler, "checkAsrReadyOrRetry", "49", session, 0);
    ReflectionTestUtils.invokeMethod(handler, "handleUserAudio", "49", "AA==");

    var messages = ArgumentCaptor.forClass(TextMessage.class);
    verify(session).sendMessage(messages.capture());
    assertThat(messages.getValue().getPayload()).contains("请先配置百炼 ASR API Key");
    verify(sttService, never()).restartTranscription(anyString(), any(), any(), any(), any());
    verify(sttService, never()).sendAudio(anyString(), any());
  }

  @Test
  @DisplayName("语音连接暂未就绪时保留定时重连")
  void transientFailureStillRetries() throws Exception {
    var session = mock(WebSocketSession.class);
    when(session.isOpen()).thenReturn(true);
    handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
    prepareSttState("49", session, false);
    ReflectionTestUtils.invokeMethod(handler, "checkAsrReadyOrRetry", "49", session, 0);
    verify(sttService).restartTranscription(anyString(), any(), any(), any(), any());
    var messages = ArgumentCaptor.forClass(TextMessage.class);
    verify(session).sendMessage(messages.capture());
    assertThat(messages.getValue().getPayload()).contains("asr_reconnecting");
  }

  private VoiceInterviewWebSocketHandler newHandler(VoiceInterviewProperties properties) {
    return newHandler(properties, objectMapper);
  }

  private VoiceInterviewWebSocketHandler newHandler(
      VoiceInterviewProperties properties,
      ObjectMapper handlerObjectMapper) {
    return new VoiceInterviewWebSocketHandler(
        handlerObjectMapper,
        sttService,
        ttsService,
        llmService,
        interviewService,
        voiceContextCompressor,
        voiceHistoryLoader,
        properties,
        meterRegistryProvider,
        mock(LoginSessionService.class),
        recordings,
        mock(DynamicInterviewService.class)
    );
  }

  private void prepareSttState(
      String sessionId,
      WebSocketSession session,
      boolean processing) throws Exception {
    fieldMap("sessions").put(sessionId, session);

    Class<?> stateType = Class.forName(
        VoiceInterviewWebSocketHandler.class.getName() + "$SessionState");
    Constructor<?> constructor = stateType.getDeclaredConstructor();
    constructor.setAccessible(true);
    Object state = constructor.newInstance();
    Method isProcessing = stateType.getDeclaredMethod("isProcessing");
    isProcessing.setAccessible(true);
    ((AtomicBoolean) isProcessing.invoke(state)).set(processing);
    fieldMap("sessionStates").put(sessionId, state);
  }

  @Test
  @DisplayName("模型回复失败之前已经保存用户回答，不依赖 AI 回复写入")
  void persistsAnswerBeforeModelFailure() throws Exception {
    var properties = new VoiceInterviewProperties();
    properties.setLlmStreamingEnabled(false);
    handler = newHandler(properties, new ObjectMapper());
    var socket = mock(WebSocketSession.class);
    when(socket.isOpen()).thenReturn(true);
    prepareSttState("42", socket, false);
    Object state = fieldMap("sessionStates").get("42");
    ReflectionTestUtils.invokeMethod(state, "setAccumulatedText", "我的回答");
    var session = VoiceInterviewSessionEntity.builder().id(42L).build();
    when(interviewService.getSession(42L)).thenReturn(session);
    when(llmService.chat(anyString(), any(), any())).thenThrow(
        new BusinessException(ErrorCode.BAD_REQUEST, "模拟模型不可用"));
    ReflectionTestUtils.invokeMethod(handler, "triggerLlmResponse", "42", socket, state);
    var order = inOrder(interviewService, llmService);
    order.verify(interviewService).saveMessage("42", "我的回答", null);
    order.verify(llmService).chat(anyString(), any(), any());
    verify(recordings).finishAi("42", false);
    verify(interviewService, never()).saveMessage("42", "我的回答", "AI 回复");
  }

  private void invokeHandleSttResult(
      String sessionId,
      String text,
      boolean finalSegment) throws Exception {
    Method method = VoiceInterviewWebSocketHandler.class.getDeclaredMethod(
        "handleSttResult", String.class, String.class, boolean.class);
    method.setAccessible(true);
    method.invoke(handler, sessionId, text, finalSegment);
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> fieldMap(String fieldName) throws Exception {
    Field field = VoiceInterviewWebSocketHandler.class.getDeclaredField(fieldName);
    field.setAccessible(true);
    return (Map<String, Object>) field.get(handler);
  }
  @Nested
  @DisplayName("STT 日志隐私")
  class SttLogPrivacy {

    private final Logger handlerLogger =
        (Logger) LoggerFactory.getLogger(VoiceInterviewWebSocketHandler.class);
    private final ListAppender<ILoggingEvent> logAppender = new ListAppender<>();
    private ch.qos.logback.classic.Level originalLevel;

    @BeforeEach
    void setUpAppender() {
      originalLevel = handlerLogger.getLevel();
      handlerLogger.setLevel(ch.qos.logback.classic.Level.DEBUG);
      logAppender.start();
      handlerLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDownAppender() {
      handlerLogger.setLevel(originalLevel);
      handlerLogger.detachAppender(logAppender);
    }

    @Test
    @DisplayName("迟到与最终转写片段日志不包含转写原文，只记录长度")
    void shouldNotLogSttText() throws Exception {
      String lateMarker = "迟到转写敏感标记MARKER-STT-LATE-2e9b";
      String finalMarker = "最终转写敏感标记MARKER-STT-FINAL-c47a";
      WebSocketSession session = mock(WebSocketSession.class);
      when(session.isOpen()).thenReturn(true);
      handler = newHandler(new VoiceInterviewProperties(), new ObjectMapper());
      prepareSttState("51", session, true);

      invokeHandleSttResult("51", lateMarker, false);

      prepareSttState("52", session, false);
      invokeHandleSttResult("52", finalMarker, true);

      StringBuilder logs = new StringBuilder();
      for (ILoggingEvent event : logAppender.list) {
        logs.append(event.getFormattedMessage()).append('\n');
      }
      assertThat(logs.toString()).doesNotContain(lateMarker);
      assertThat(logs.toString()).doesNotContain(finalMarker);
      assertThat(logs.toString()).contains("textLength=" + lateMarker.length());
      assertThat(logs.toString()).contains("textLength=" + finalMarker.length());
    }
  }
}
