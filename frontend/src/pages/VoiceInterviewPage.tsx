import '../styles/video-interview.css';
import PauseInterviewDialog from '../components/PauseInterviewDialog';
import type { AvatarRendererHandle, RemotePlayback } from '../types/avatarRenderer';
import { mergeAvatarAudio } from '../utils/avatarAudio';
import AvatarInterviewer from '../components/AvatarInterviewer';
import { avatarApi } from '../api/avatar';
import { DEFAULT_AVATAR, type AvatarSettings, type PlaybackStatus } from '../types/avatar';
import DynamicVoiceControls from '../components/DynamicVoiceControls';
import VideoInterviewCapture from '../components/VideoInterviewCapture';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import type { DynamicSession } from '../types/dynamicInterview';
import { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { Clock, PhoneOff, AlertCircle, Bot, Mic, ArrowLeft, SendHorizonal } from 'lucide-react';
import { motion, AnimatePresence } from 'framer-motion';
import AudioRecorder from '../components/AudioRecorder';
import InterviewPageHeader from '../components/InterviewPageHeader';
import RealtimeSubtitle from '../components/RealtimeSubtitle';
import { skillApi, type SkillDTO } from '../api/skill';
import { getTemplateName } from '../utils/voiceInterview';
import { createUuid } from '../utils/uuid';
import {
  voiceInterviewApi,
  connectWebSocket,
  VoiceInterviewWebSocket,
} from '../api/voiceInterview';

type VoiceConfig = {
  avatar?: AvatarSettings;
  skillId: string;
  difficulty?: string;
  techEnabled: boolean;
  projectEnabled: boolean;
  hrEnabled: boolean;
  plannedDuration: number;
  resumeId?: number;
  llmProvider?: string;
};

export default function VoiceInterviewPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const entryState = (location.state as {
    voiceConfig?: VoiceConfig;
    voiceSessionId?: number;
    videoMode?: boolean;
  } | null) || {};
  const resumeSessionId = entryState.voiceSessionId;
  const rendererRef = useRef<AvatarRendererHandle>(null);
  const remoteReadyRef = useRef(false);
  const [remoteReady, setRemoteReady] = useState(false);
  const [remoteError, setRemoteError] = useState('');
  const [rendererAttempt, setRendererAttempt] = useState(0);
  const remoteChunkTurn = useRef<number>();
  const remoteChunks = useRef<{ turnId: number; chunks: string[]; bytes: number }>();
  const [avatar, setAvatar] = useState<AvatarSettings>(DEFAULT_AVATAR);
  const [transcriptOpen, setTranscriptOpen] = useState(false);
  const [avatarBusy, setAvatarBusy] = useState(false);
  const [audioNeedsGesture, setAudioNeedsGesture] = useState(false);
  const [playbackActive, setPlaybackActive] = useState(false);
  const [playbackNotice, setPlaybackNotice] = useState('');
  const analyserRef = useRef<AnalyserNode | null>(null);
  const avatarRef = useRef(DEFAULT_AVATAR);
  const playbackTelemetry = useRef(false);
  const sessionIdRef = useRef<number>();
  const attemptRef = useRef(createUuid());
  const fragmentRef = useRef(-1);
  const playbackEpoch = useRef(0);
  const blockedTurns = useRef(new Set<number>());
  const knownTurn = useRef<number>();
  const playbackQuestion = useRef<string>();
  const blockedQuestions = useRef(new Set<string>());
  const connectTimer = useRef<ReturnType<typeof setTimeout>>();
  const mediaSource = useRef<MediaElementAudioSourceNode>();
  const playbackEvents = useRef(Promise.resolve());
  const pendingEvents = useRef(0);
  const [videoMode, setVideoMode] = useState(!!entryState.videoMode);
  const [videoReady, setVideoReady] = useState(false);
  const [videoStream, setVideoStream] = useState<MediaStream>();
  const pendingVideoConnect = useRef<number>();
  const queryParams = new URLSearchParams(location.search);
  const urlSkillId = queryParams.get('skillId') || undefined;
  const urlDifficulty = queryParams.get('difficulty') || undefined;
  const urlDuration = Number(queryParams.get('duration') || queryParams.get('plannedDuration'));
  const queryVoiceConfig: VoiceConfig | undefined = urlSkillId
    ? {
        skillId: urlSkillId,
        difficulty: urlDifficulty,
        techEnabled: true,
        projectEnabled: true,
        hrEnabled: true,
        plannedDuration: Number.isFinite(urlDuration) && urlDuration > 0 ? urlDuration : 15,
      }
    : undefined;
  const presetVoiceConfig = resumeSessionId ? undefined : entryState.voiceConfig ?? queryVoiceConfig;
  const [sessionSkillId, setSessionSkillId] = useState<string>();

  const [pauseDialogOpen, setPauseDialogOpen] = useState(false);
  const [shortPaused, setShortPaused] = useState(false);
  const [isRecording, setIsRecording] = useState(false);
  useEffect(() => {
    if (!videoMode) return;
    const stop = () => setIsRecording(false);
    const hidden = () => { if (document.hidden) stop(); };
    window.addEventListener('offline', stop); document.addEventListener('visibilitychange', hidden);
    return () => { window.removeEventListener('offline', stop); document.removeEventListener('visibilitychange', hidden); };
  }, [videoMode]);
  const [currentTime, setCurrentTime] = useState(0);
  const [currentPhase, setCurrentPhase] = useState('INTRO');
  const [connectionStatus, setConnectionStatus] = useState<'disconnected' | 'connecting' | 'connected'>('disconnected');

  const [userText, setUserText] = useState('');
  const [aiText, setAiText] = useState('');
  const [messages, setMessages] = useState<{ role: 'user' | 'ai'; text: string; id: string }[]>([]);
  const [isAiSpeaking, setIsAiSpeaking] = useState(false);
  const [aiAudio, setAiAudio] = useState('');
  const [sessionId, setSessionId] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isAsrReady, setIsAsrReady] = useState(false);

  const [dynamicProgress, setDynamicProgress] = useState<DynamicSession | null>(null);
  const dynamicRef = useRef<DynamicSession | null>(null);
  const pendingAnswerRef = useRef<string>('');
  const [skills, setSkills] = useState<SkillDTO[]>([]);
  const effectiveSkillId = dynamicProgress?.skillId || sessionSkillId || presetVoiceConfig?.skillId;
  const templateName = effectiveSkillId ? getTemplateName(effectiveSkillId, skills) : '正在加载面试岗位…';

  // Refs
  const timerRef = useRef<NodeJS.Timeout | null>(null);
  const wsRef = useRef<VoiceInterviewWebSocket | null>(null);
  const audioPlayerRef = useRef<HTMLAudioElement>(null);
  const pauseTimeoutRef = useRef<NodeJS.Timeout | null>(null);
  useEffect(() => () => { if (pauseTimeoutRef.current) clearTimeout(pauseTimeoutRef.current); }, []);
  const autoStartRef = useRef(false);
  const endedByUserRef = useRef(false);
  const isAiSpeakingRef = useRef(false);
  const isAsrReadyRef = useRef(false);
  const isSubmittingRef = useRef(false);
  const aiAudioPendingRef = useRef(false);
  const lastAiCommittedTextRef = useRef('');
  const pendingAiTextCommitRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const audioPlaybackWatchdogRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  // Chunked audio playback refs
  const audioContextRef = useRef<AudioContext | null>(null);
  const chunkQueueRef = useRef<{ buffer: AudioBuffer; index: number }[]>([]);
  const isChunkPlayingRef = useRef(false);
  const chunkPlaybackSourceRef = useRef<AudioBufferSourceNode | null>(null);
  const drainCheckRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const playbackTurnRef = useRef<number | undefined>();
  const playbackStartedRef = useRef(0);
  const emitPlayback = useCallback((status: PlaybackStatus, fragmentIndex: number) => {
    const id = sessionIdRef.current, turnId = playbackTurnRef.current;
    if (!id || !turnId || !playbackTelemetry.current) return;
    if (pendingEvents.current >= 64) { setPlaybackNotice('播放过程记录待发送过多，部分事件未保存'); return; }
    const event = { id: createUuid(), attemptId: attemptRef.current, turnId, status, fragmentIndex,
      playedMs: playbackStartedRef.current ? Math.min(3600000, Date.now() - playbackStartedRef.current) : 0 };
    pendingEvents.current++;
    playbackEvents.current = playbackEvents.current.then(async () => {
      try { await avatarApi.record(id, event); }
      catch { try { await avatarApi.record(id, event); } catch { setPlaybackNotice('部分播放过程记录保存失败，问答与录音继续正常保存'); } }
    }).finally(() => { pendingEvents.current--; });
  }, []);
  const reportPlayback = useCallback((status: 'STARTED' | 'COMPLETED' | 'INTERRUPTED' | 'FAILED') => {
    if (!playbackTurnRef.current) return;
    emitPlayback(status, fragmentRef.current);
    if (status === 'STARTED') {
      if (playbackStartedRef.current) return;
      playbackStartedRef.current = Date.now();
    }
    wsRef.current?.sendControl('playback', {
      turnId: playbackTurnRef.current, status,
      playedMs: playbackStartedRef.current ? Date.now() - playbackStartedRef.current : 0,
    });
    if (status !== 'STARTED') {
      playbackTurnRef.current = undefined;
      playbackStartedRef.current = 0;
    }
  }, [emitPlayback]);
  // Ref to track latest aiText for async callbacks (avoids stale closure)
  const aiTextRef = useRef('');
  useEffect(() => { aiTextRef.current = aiText; }, [aiText]);
  useEffect(() => { isAsrReadyRef.current = isAsrReady; }, [isAsrReady]);

  const setAiSpeaking = useCallback((value: boolean) => {
    isAiSpeakingRef.current = value;
    setIsAiSpeaking(value);
  }, []);

  const setSubmitting = useCallback((value: boolean) => {
    isSubmittingRef.current = value;
    setIsSubmitting(value);
  }, []);

  const clearPendingAiTextCommit = useCallback(() => {
    if (pendingAiTextCommitRef.current) {
      clearTimeout(pendingAiTextCommitRef.current);
      pendingAiTextCommitRef.current = null;
    }
  }, []);

  const clearAudioPlaybackWatchdog = useCallback(() => {
    if (audioPlaybackWatchdogRef.current) {
      clearTimeout(audioPlaybackWatchdogRef.current);
      audioPlaybackWatchdogRef.current = null;
    }
  }, []);

  const commitAiMessage = useCallback((rawText: string) => {
    const normalized = (rawText || '').trim();
    if (!normalized || normalized === lastAiCommittedTextRef.current) {
      return;
    }
    setMessages(prev => {
      const last = prev[prev.length - 1];
      if (last?.role === 'ai' && last.text.trim() === normalized) {
        return prev;
      }
      return [
        ...prev,
        { role: 'ai', text: normalized, id: `ai-${Date.now()}-${Math.random().toString(36).slice(2, 8)}` }
      ];
    });
    lastAiCommittedTextRef.current = normalized;
    setAiText(prev => prev?.trim() === normalized ? '' : prev);
  }, []);

  const estimateWavDurationMs = useCallback((base64Wav: string) => {
    try {
      const binary = atob(base64Wav.slice(0, 128));
      const bytes = new Uint8Array(binary.length);
      for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
      }
      if (bytes.length < 44) {
        return 15_000;
      }
      const view = new DataView(bytes.buffer);
      const byteRate = view.getUint32(28, true);
      const dataSize = view.getUint32(40, true);
      if (byteRate <= 0 || dataSize <= 0) {
        return 15_000;
      }
      return Math.ceil((dataSize / byteRate) * 1000);
    } catch {
      return 15_000;
    }
  }, []);

  const finishAiPlayback = useCallback(() => {
    reportPlayback('INTERRUPTED');
    setPlaybackActive(false);
    aiAudioPendingRef.current = false;
    clearAudioPlaybackWatchdog();
    setAiSpeaking(false);
    setSubmitting(false);
    clearPendingAiTextCommit();
    commitAiMessage(aiTextRef.current.trim());
    setAiText('');
    setAiAudio('');
  }, [
    clearAudioPlaybackWatchdog,
    clearPendingAiTextCommit,
    commitAiMessage,
    setAiSpeaking,
    setSubmitting,
    reportPlayback,
  ]);

  const stopPlayback = useCallback(() => {
    rendererRef.current?.stop(); remoteChunks.current = undefined; remoteChunkTurn.current = undefined;
    playbackEpoch.current++;
    if (knownTurn.current) blockedTurns.current.add(knownTurn.current);
    reportPlayback('INTERRUPTED'); setPlaybackActive(false);
    audioPlayerRef.current?.pause();
    if (chunkPlaybackSourceRef.current) {
      chunkPlaybackSourceRef.current.onended = null;
      try { chunkPlaybackSourceRef.current.stop(); } catch (error) { console.debug('播放源已停止', error); }
      chunkPlaybackSourceRef.current = null;
    }
    chunkQueueRef.current = []; isChunkPlayingRef.current = false;
    if (drainCheckRef.current) { clearInterval(drainCheckRef.current); drainCheckRef.current = null; }
    aiAudioPendingRef.current = false;
    clearAudioPlaybackWatchdog(); clearPendingAiTextCommit();
    setAiAudio(''); setAiText(''); setAiSpeaking(false); setSubmitting(false);
  }, [reportPlayback, clearAudioPlaybackWatchdog, clearPendingAiTextCommit, setAiSpeaking, setSubmitting]);


  // --- Chunked audio playback via AudioContext ---
  const getAudioContext = useCallback(() => {
    if (!audioContextRef.current || audioContextRef.current.state === 'closed') {
      const ctx = new AudioContext({ sampleRate: 24000 });
      audioContextRef.current = ctx;
      const analyser = ctx.createAnalyser(); analyser.fftSize = 256;
      analyser.connect(ctx.destination); analyserRef.current = analyser;
    }
    return audioContextRef.current;
  }, []);

  const playNextChunk = useCallback(() => {
    if (chunkQueueRef.current.length === 0) {
      isChunkPlayingRef.current = false;
      return;
    }
    isChunkPlayingRef.current = true;
    const ctx = getAudioContext();
    const { buffer, index } = chunkQueueRef.current.shift()!;
    fragmentRef.current = index;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(analyserRef.current || ctx.destination);
    chunkPlaybackSourceRef.current = source;
    const epoch = playbackEpoch.current;
    if (ctx.state === 'suspended') setAudioNeedsGesture(true);
    source.onended = () => {
      if (epoch !== playbackEpoch.current) return;
      emitPlayback('COMPLETED', index);
      chunkPlaybackSourceRef.current = null;
      setPlaybackActive(false);
      playNextChunk();
    };
    void (ctx.state === 'suspended' ? ctx.resume() : Promise.resolve()).then(() => {
      if (epoch !== playbackEpoch.current) return;
      if (ctx.state !== 'running') throw new Error('音频尚未启用');
      source.start(0); setAudioNeedsGesture(false); setPlaybackActive(true); reportPlayback('STARTED');
    }).catch(() => {
      if (epoch !== playbackEpoch.current) return;
      setError('语音播放失败，可查看字幕或点击重复问题');
      reportPlayback('FAILED'); stopPlayback();
    });
  }, [getAudioContext, reportPlayback, emitPlayback, setAiSpeaking, setSubmitting, stopPlayback]);

  const scheduleChunkDrainCompletion = useCallback(() => {
    const startedAt = Date.now();
    const maxDrainWaitMs = 30_000;
    if (drainCheckRef.current) {
      clearInterval(drainCheckRef.current);
    }
    drainCheckRef.current = setInterval(() => {
      if (chunkQueueRef.current.length === 0 && !isChunkPlayingRef.current) {
        reportPlayback('COMPLETED');
        setPlaybackActive(false);
        clearInterval(drainCheckRef.current!);
        drainCheckRef.current = null;
        setAiSpeaking(false);
        setSubmitting(false);
        clearPendingAiTextCommit();
        commitAiMessage(aiTextRef.current.trim());
        setAiText('');
      } else if (Date.now() - startedAt > maxDrainWaitMs) {
        clearInterval(drainCheckRef.current!);
        drainCheckRef.current = null;
        reportPlayback('FAILED'); stopPlayback();
        setError('语音播放超时，可查看文字或重复问题');
      }
    }, 100);
  }, [clearPendingAiTextCommit, commitAiMessage, setAiSpeaking, setSubmitting, reportPlayback, stopPlayback]);

  const handleAudioChunk = useCallback((base64Wav: string, index: number, isLast: boolean) => {
    try {
      aiAudioPendingRef.current = false;
      clearPendingAiTextCommit();
      const binaryStr = atob(base64Wav);
      const bytes = new Uint8Array(binaryStr.length);
      for (let i = 0; i < binaryStr.length; i++) {
        bytes[i] = binaryStr.charCodeAt(i);
      }
      const pcmOffset = 44;
      const pcmData = new Int16Array(bytes.buffer, pcmOffset, (bytes.length - pcmOffset) / 2);
      const float32 = new Float32Array(pcmData.length);
      for (let i = 0; i < pcmData.length; i++) {
        float32[i] = pcmData[i] / 32768.0;
      }

      const ctx = getAudioContext();
      const audioBuffer = ctx.createBuffer(1, float32.length, 24000);
      audioBuffer.getChannelData(0).set(float32);

      chunkQueueRef.current.push({ buffer: audioBuffer, index });
      if (!isChunkPlayingRef.current) {
        playNextChunk();
      }

      setAiSpeaking(true);

      if (isLast) {
        scheduleChunkDrainCompletion();
      }
    } catch (e) {
      console.error('[ChunkAudio] Decode/play error:', e);
      reportPlayback('FAILED'); stopPlayback();
      setError('语音片段无法播放，可查看字幕或重复问题');
    }
  }, [getAudioContext, playNextChunk, scheduleChunkDrainCompletion, setAiSpeaking, setSubmitting, reportPlayback, stopPlayback]);


  useEffect(() => {
    const offline = () => { setIsRecording(false); stopPlayback(); };
    const hidden = () => { if (document.hidden) offline(); };
    window.addEventListener('offline', offline); document.addEventListener('visibilitychange', hidden);
    return () => { window.removeEventListener('offline', offline); document.removeEventListener('visibilitychange', hidden); };
  }, [stopPlayback]);

  // Load skills for template name display
  useEffect(() => {
    skillApi.listSkills().then(setSkills).catch(console.error);
  }, []);

  // Cleanup on unmount — 自动暂停未结束的 session
  useEffect(() => {
    return () => {
      stopPlayback();
      if (connectTimer.current) clearTimeout(connectTimer.current);
      mediaSource.current?.disconnect();
      if (timerRef.current) {
        clearInterval(timerRef.current);
      }
      if (wsRef.current) {
        wsRef.current.disconnect();
      }
      clearAudioPlaybackWatchdog();
      if (chunkPlaybackSourceRef.current) chunkPlaybackSourceRef.current.onended = null;
      audioContextRef.current?.close();
      if (drainCheckRef.current) {
        clearInterval(drainCheckRef.current);
        drainCheckRef.current = null;
      }
      clearPendingAiTextCommit();
      // 用户没有主动结束/暂停时，自动暂停 session
      const currentSessionId = sessionIdRef.current;
      if (currentSessionId && !endedByUserRef.current) {
        voiceInterviewApi.pauseSession(currentSessionId).catch(() => {});
      }
    };
  }, [clearAudioPlaybackWatchdog, clearPendingAiTextCommit, stopPlayback]);

  // Start interview timer
  useEffect(() => {
    if (sessionId && connectionStatus === 'connected') {
      startTimer();
    } else if (timerRef.current) {
      clearInterval(timerRef.current);
    }

    return () => {
      if (timerRef.current) {
        clearInterval(timerRef.current);
      }
    };
  }, [sessionId, connectionStatus]);

  // Auto-play audio when aiAudio changes
  useEffect(() => {
    if (aiAudio && audioPlayerRef.current) {
      const playPromise = audioPlayerRef.current.play();
      if (playPromise !== undefined) {
        playPromise.catch((error: DOMException) => {
          if (error.name === 'NotAllowedError') { setAudioNeedsGesture(true); setError('请点击启用声音后重复问题'); }
          else setError('语音播放失败，可查看字幕或重复问题');
          reportPlayback('FAILED'); finishAiPlayback();
        });
      }
    }
  }, [aiAudio, finishAiPlayback]);

  const startTimer = () => {
    timerRef.current = setInterval(() => {
      setCurrentTime((prev) => prev + 1);
    }, 1000);
  };

  const formatTime = (seconds: number) => {
    const mins = Math.floor(seconds / 60);
    const secs = seconds % 60;
    return `${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}`;
  };

  const getPhaseLabel = (phase: string) => {
    const phaseMap: Record<string, string> = {
      INTRO: '自我介绍',
      TECH: '技术问题',
      PROJECT: '项目深挖',
      HR: 'HR问题',
    };
    return phaseMap[phase] || phase;
  };

  // 手动提交回答：ASR 只负责生成可编辑文本，不自动触发 LLM
  const handleSubmitAnswer = useCallback(() => {
    if (!wsRef.current || !wsRef.current.isConnected()) {
      return;
    }
    if (dynamicRef.current && !['ACTIVE', 'GRACE'].includes(dynamicRef.current.state)) return;
    if (!userText.trim() || isAiSpeakingRef.current || isSubmitting) {
      return;
    }
    setIsRecording(false);
    setSubmitting(true);
    const text = userText.trim();
    if (!dynamicRef.current) setMessages(prev => [
      ...prev,
      { role: 'user', text, id: `user-${Date.now()}-${Math.random().toString(36).slice(2, 8)}` }
    ]);
    setUserText('');
    pendingAnswerRef.current = text;
    const dynamic = dynamicRef.current;
    wsRef.current.sendControl('submit', { text, submissionId: createUuid(),
      ...(dynamic ? { questionId: dynamic.currentQuestionId, revision: dynamic.revision } : {}),
    });
  }, [userText, isSubmitting, setSubmitting]);

  const fallbackRemoteAudio = useCallback((wav: string, turnId: number) => {
    if (knownTurn.current !== turnId || blockedTurns.current.has(turnId)) return;
    playbackTurnRef.current = turnId; fragmentRef.current = -1;
    setAiAudio(wav); setAiSpeaking(true);
    clearAudioPlaybackWatchdog();
    audioPlaybackWatchdogRef.current = setTimeout(finishAiPlayback, Math.min(125000, estimateWavDurationMs(wav) + 4000));
  }, [clearAudioPlaybackWatchdog, estimateWavDurationMs, finishAiPlayback, setAiSpeaking]);
  const remotePlayback = useCallback((status: RemotePlayback, turnId: number) => {
    if (turnId !== playbackTurnRef.current || blockedTurns.current.has(turnId)) return;
    reportPlayback(status);
    if (status === 'STARTED') { setPlaybackActive(true); setAiSpeaking(true); }
    else if (status === 'FAILED' && videoMode) {
      setIsRecording(false); setPlaybackNotice('人物播报未完成，请重新连接后重复问题');
    } else finishAiPlayback();
  }, [reportPlayback, setAiSpeaking, finishAiPlayback, videoMode]);
  const flushRemoteChunks = useCallback(() => {
    const buffered = remoteChunks.current; remoteChunks.current = undefined;
    if (!buffered?.chunks.length || blockedTurns.current.has(buffered.turnId)) return;
    try {
      const wav = mergeAvatarAudio(buffered.chunks);
      if (!rendererRef.current?.speak(wav, buffered.turnId)) fallbackRemoteAudio(wav, buffered.turnId);
    } catch { stopPlayback(); setError('人物播报音频无法合并，请查看文字或重复问题'); }
  }, [fallbackRemoteAudio, stopPlayback]);

  const createWebSocketHandlers = useCallback(() => ({
    onOpen: () => {
      setConnectionStatus('connected');
      setIsAsrReady(false);
    },
    onMessage: (message: { type: string; turnId?: number; questionId?: string }) => {
      if (!['audio', 'audio_chunk', 'text'].includes(message.type)) return;
      if (dynamicRef.current && ['PAUSED', 'COMPLETED', 'FAILED'].includes(dynamicRef.current.state)) return false;
      if (message.questionId && blockedQuestions.current.has(message.questionId)) return false;
      if (message.turnId && blockedTurns.current.has(message.turnId)) return false;
      if (message.turnId && knownTurn.current !== message.turnId) {
        if (knownTurn.current && message.turnId < knownTurn.current) return false;
        if (playbackTurnRef.current) stopPlayback();
        knownTurn.current = message.turnId; attemptRef.current = createUuid(); remoteChunkTurn.current = undefined;
      }
      if (message.questionId) playbackQuestion.current = message.questionId;
    },
    onSubtitle: (text: string, isFinal: boolean) => {
      // 上一轮提交后可能仍收到迟到的 ASR partial，不允许它覆盖下一轮输入区。
      if (!isFinal && (isSubmittingRef.current || isAiSpeakingRef.current)) {
        return;
      }
      // isFinal=true 由 triggerLlmResponse 触发，表示本轮用户回答已提交到 LLM
      if (isFinal && text.trim()) {
        pendingAnswerRef.current = '';
        setMessages(prev => {
          const last = prev[prev.length - 1];
          if (last?.role === 'user' && last.text.trim() === text.trim()) {
            return prev;
          }
          return [
            ...prev,
            { role: 'user', text: text.trim(), id: `user-${Date.now()}-${Math.random().toString(36).slice(2, 8)}` }
          ];
        });
        setUserText('');
      } else {
        setUserText(text);
      }
    },
    onAudioResponse: (audioData: string, text: string, turnId?: number) => {
      fragmentRef.current = -1;
      playbackTurnRef.current = turnId;
      const hasAudio = !!(audioData && audioData.length > 0);
      const normalized = (text || '').trim();
      if (hasAudio && turnId && remoteReadyRef.current) {
        clearPendingAiTextCommit(); clearAudioPlaybackWatchdog(); aiAudioPendingRef.current = false;
        setAiText(normalized); setAiAudio(''); setAiSpeaking(true);
        if (rendererRef.current?.speak(audioData, turnId)) return;
      }
      if (hasAudio) {
        clearPendingAiTextCommit();
        clearAudioPlaybackWatchdog();
        aiAudioPendingRef.current = false;
        setAiAudio(audioData);
        setAiText(normalized);
        setAiSpeaking(true);
        const durationMs = estimateWavDurationMs(audioData);
        audioPlaybackWatchdogRef.current = setTimeout(
          finishAiPlayback,
          Math.min(Math.max(durationMs + 1500, 4000), 60_000)
        );
        return;
      }
      setAiAudio('');
      setAiText(normalized);
      setAiSpeaking(false);
      if (!normalized) {
        setSubmitting(false);
        return;
      }
      clearPendingAiTextCommit();
      pendingAiTextCommitRef.current = setTimeout(() => {
        commitAiMessage(normalized);
        setSubmitting(false);
        setAiSpeaking(false);
        pendingAiTextCommitRef.current = null;
      }, 2500);
    },
    onTextResponse: (text: string, isFinal: boolean) => {
      const normalized = (text || '').trim();
      if (!normalized) {
        return;
      }
      aiAudioPendingRef.current = isFinal;
      setAiText(normalized);
      setAiSpeaking(true);
      if (!isFinal) {
        return;
      }

      clearPendingAiTextCommit();
      pendingAiTextCommitRef.current = setTimeout(() => {
        if (aiAudioPendingRef.current) {
          aiAudioPendingRef.current = false;
        }
        commitAiMessage(normalized);
        setSubmitting(false);
        setAiSpeaking(false);
        pendingAiTextCommitRef.current = null;
      }, 15000);
    },
    onClose: (event: { code: number }) => {
      stopPlayback();
      setConnectionStatus('disconnected');
      setIsAsrReady(false);
      clearPendingAiTextCommit();
      if (event.code !== 1000) {
        setError('连接已断开，请刷新页面重试');
      }
    },
    onError: () => {
      stopPlayback();
      clearPendingAiTextCommit();
      clearAudioPlaybackWatchdog();
      setError('WebSocket 连接错误，请检查网络后重试');
      setConnectionStatus('disconnected');
      setIsAsrReady(false);
    },
    onAudioChunk: (data: string, index: number, isLast: boolean, turnId?: number) => {
      playbackTurnRef.current = turnId;
      if (turnId && remoteReadyRef.current) {
        remoteChunkTurn.current = turnId;
        fragmentRef.current = -1; clearPendingAiTextCommit(); aiAudioPendingRef.current = false; setAiSpeaking(true);
        if (!remoteChunks.current || remoteChunks.current.turnId !== turnId) remoteChunks.current = { turnId, chunks: [], bytes: 0 };
        const buffer = remoteChunks.current;
        buffer.bytes += data.length;
        if (buffer.bytes > 12 * 1024 * 1024 || buffer.chunks.length >= 128) { stopPlayback(); setError('人物播报音频超过容量，请查看文字'); return; }
        buffer.chunks.push(data);
        if (isLast) flushRemoteChunks();
        return;
      }
      handleAudioChunk(data, index, isLast);
    },
    onControl: (action: string, message?: string) => {
      if (action === 'asr_ready') {
        setIsAsrReady(true);
        setError(null);
        return;
      }
      if (action === 'asr_reconnecting') {
        setIsAsrReady(false);
        if (message) {
          setError(message);
        }
        return;
      }
      if (action === 'audio_complete') {
        if (remoteReadyRef.current || remoteChunkTurn.current === knownTurn.current && remoteChunkTurn.current != null) { flushRemoteChunks(); return; }
        scheduleChunkDrainCompletion();
        return;
      }
      if (action === 'pause_timeout_warning' && message) {
        setError(message);
        return;
      }
      if (action === 'pause_timeout' && message) {
        setError(message);
        setConnectionStatus('disconnected');
        setIsAsrReady(false);
      }
    },
    onErrorMessage: (message: string) => {
      stopPlayback();
      setError(message || '语音面试服务异常，请稍后重试');
      setSubmitting(false);
      setAiSpeaking(false);
      if (pendingAnswerRef.current) { setUserText(pendingAnswerRef.current); pendingAnswerRef.current = ''; }
      if (message.includes('语音识别')) {
        setIsAsrReady(false);
      }
    },
  }), [
    clearAudioPlaybackWatchdog,
    clearPendingAiTextCommit,
    commitAiMessage,
    estimateWavDurationMs,
    stopPlayback,
    finishAiPlayback,
    handleAudioChunk,
    flushRemoteChunks,
    scheduleChunkDrainCompletion,
    setAiSpeaking,
    setSubmitting,
  ]);

  const connectWithHandlers = useCallback((sessionId: number) => {
    setIsAsrReady(false);
    if (connectTimer.current) clearTimeout(connectTimer.current);
    connectTimer.current = setTimeout(() => {
      try {
        wsRef.current?.disconnect();
        wsRef.current = connectWebSocket(sessionId, createWebSocketHandlers());
      } catch (error) {
        setError('无法建立 WebSocket 连接: ' + (error instanceof Error ? error.message : '未知错误'));
        setConnectionStatus('disconnected');
        setIsAsrReady(false);
      }
    }, 500);
  }, [createWebSocketHandlers]);

  const handlePhaseConfig = useCallback(async (config: {
    skillId: string;
    difficulty?: string;
    techEnabled: boolean;
    projectEnabled: boolean;
    hrEnabled: boolean;
    plannedDuration: number;
    resumeId?: number;
    llmProvider?: string;
    avatar?: AvatarSettings;
  }) => {
    setError(null);
    setConnectionStatus('connecting');
    setIsAsrReady(false);

    try {
      const session = await voiceInterviewApi.createSession({
        skillId: config.skillId,
        difficulty: config.difficulty,
        introEnabled: false,
        techEnabled: config.techEnabled,
        projectEnabled: config.projectEnabled,
        hrEnabled: config.hrEnabled,
        plannedDuration: config.plannedDuration,
        resumeId: config.resumeId,
        llmProvider: config.llmProvider,
        avatar: config.avatar,
      });

      setSessionId(session.sessionId);
      sessionIdRef.current = session.sessionId;
      avatarRef.current = session.avatar || DEFAULT_AVATAR; setAvatar(avatarRef.current);
      playbackTelemetry.current = avatarRef.current.enabled;
      setSessionSkillId(session.skillId || config.skillId || session.roleType);
      setCurrentPhase(session.currentPhase);

      if (session.mediaMode === 'VIDEO') {
        setVideoMode(true); pendingVideoConnect.current = session.sessionId;
      } else connectWithHandlers(session.sessionId);
    } catch (error) {
      const errorMessage = error instanceof Error ? error.message : '创建面试会话失败，请重试';
      setError(errorMessage);
      setConnectionStatus('disconnected');
      setIsAsrReady(false);
    }
  }, [connectWithHandlers]);

  const handleResumeSession = useCallback(async (id: number) => {
    setError(null);
    setConnectionStatus('connecting');
    setIsAsrReady(false);

    try {
      const [session, history] = await Promise.all([
        voiceInterviewApi.getSession(id).then(session => {
          if (session.status === 'COMPLETED') throw new Error('面试已结束，请到面试记录查看报告');
          return session.mediaMode === 'VIDEO' || session.status === 'IN_PROGRESS' ? session : voiceInterviewApi.resumeSession(id);
        }),
        voiceInterviewApi.getMessages(id),
      ]);
      setSessionId(session.sessionId);
      sessionIdRef.current = session.sessionId;
      avatarRef.current = session.avatar || DEFAULT_AVATAR; setAvatar(avatarRef.current);
      playbackTelemetry.current = avatarRef.current.enabled;
      setSessionSkillId(session.skillId || session.roleType);
      setCurrentPhase(session.currentPhase);

      if (session.startTime) {
        const elapsedSec = Math.floor((Date.now() - new Date(session.startTime).getTime()) / 1000);
        setCurrentTime(elapsedSec > 0 ? elapsedSec : 0);
      }

      const restored: { role: 'user' | 'ai'; text: string; id: string }[] = [];
      let pendingAi: { text: string; id: string } | null = null;
      for (const msg of history) {
        const aiText = msg.aiGeneratedText?.trim();
        const userText = msg.userRecognizedText?.trim();

        if (pendingAi) {
          restored.push({ role: 'ai', text: pendingAi.text, id: pendingAi.id });
          pendingAi = null;
          if (userText) {
            restored.push({ role: 'user', text: userText, id: `user-${msg.id}` });
          }
          if (aiText) {
            pendingAi = { text: aiText, id: `ai-${msg.id}` };
          }
          continue;
        }

        if (aiText && userText) {
          restored.push({ role: 'ai', text: aiText, id: `ai-${msg.id}` });
          restored.push({ role: 'user', text: userText, id: `user-${msg.id}` });
        } else if (aiText) {
          pendingAi = { text: aiText, id: `ai-${msg.id}` };
        } else if (userText) {
          restored.push({ role: 'user', text: userText, id: `user-${msg.id}` });
        }
      }
      if (pendingAi) {
        restored.push({ role: 'ai', text: pendingAi.text, id: pendingAi.id });
      }
      setMessages(restored);

      if (session.mediaMode === 'VIDEO') {
        setVideoMode(true); pendingVideoConnect.current = session.sessionId;
      } else connectWithHandlers(session.sessionId);
    } catch (error) {
      setError(error instanceof Error ? error.message : '恢复会话失败');
      setConnectionStatus('disconnected');
      setIsAsrReady(false);
    }
  }, [connectWithHandlers]);

  // Auto-start: 新建 or 恢复
  useEffect(() => {
    if (autoStartRef.current) return;

    if (presetVoiceConfig) {
      autoStartRef.current = true;
      handlePhaseConfig({
        skillId: presetVoiceConfig.skillId,
        difficulty: presetVoiceConfig.difficulty,
        techEnabled: presetVoiceConfig.techEnabled,
        projectEnabled: presetVoiceConfig.projectEnabled,
        hrEnabled: presetVoiceConfig.hrEnabled,
        plannedDuration: presetVoiceConfig.plannedDuration,
        resumeId: presetVoiceConfig.resumeId,
        llmProvider: presetVoiceConfig.llmProvider,
        avatar: presetVoiceConfig.avatar,
      });
    } else if (resumeSessionId) {
      autoStartRef.current = true;
      handleResumeSession(resumeSessionId);
    }
  }, [handlePhaseConfig, handleResumeSession, presetVoiceConfig, resumeSessionId]);

  // 麦克风音频持续发送给服务端做 ASR；仅 AI 播放时停发，避免回声进入识别
  const handleAudioData = (audioData: string) => {
    if (isAiSpeakingRef.current || isSubmittingRef.current) {
      return;
    }
    if (!isAsrReadyRef.current) {
      return;
    }
    if (wsRef.current && wsRef.current.isConnected()) {
      wsRef.current.sendAudio(audioData);
    } else {
      setError('未连接到服务器，请刷新页面重试');
    }
  };

  const handleSpeechStart = () => {};
  const handleSpeechEnd = () => {};

  const handlePause = async (type: 'short' | 'long') => {
    if (!sessionId) return;
    setPauseDialogOpen(false);
    stopPlayback();

    if (type === 'short') {
      setShortPaused(true);
      setIsRecording(false);
      if (pauseTimeoutRef.current) clearTimeout(pauseTimeoutRef.current);
      pauseTimeoutRef.current = setTimeout(() => {
        handleLongPause();
      }, 5 * 60 * 1000);
    } else {
      await handleLongPause();
    }
  };

  const handleLongPause = async () => {
    stopPlayback();
    endedByUserRef.current = true;
    if (pauseTimeoutRef.current) {
      clearTimeout(pauseTimeoutRef.current);
      pauseTimeoutRef.current = null;
    }
    if (isRecording) {
      setIsRecording(false);
    }
    if (!sessionId) return;
    try {
      await voiceInterviewApi.pauseSession(sessionId);
      wsRef.current?.disconnect();
      navigate('/interviews');
    } catch (error) {
      endedByUserRef.current = false;
      setError('暂停保存失败，请再次选择“离开并保存”重试');
    }
  };

  const handleEndInterview = async () => {
    stopPlayback();
    endedByUserRef.current = true;
    if (timerRef.current) {
      clearInterval(timerRef.current);
    }
    if (wsRef.current) {
      wsRef.current.disconnect();
    }
    if (sessionId) {
      try {
        await voiceInterviewApi.endSession(sessionId);
      } catch (error) {
        console.error('Failed to end session:', error);
      }
    }
    navigate('/interviews');
  };

  const handleCloseModal = () => {
    navigate('/history');
  };

  const onDynamicProgress = useCallback((data: DynamicSession) => {
    const previous = dynamicRef.current;
    if (previous?.currentQuestionId && previous.currentQuestionId !== data.currentQuestionId) {
      setIsRecording(false); blockedQuestions.current.add(previous.currentQuestionId);
      if (playbackQuestion.current !== data.currentQuestionId) stopPlayback();
    }
    dynamicRef.current = data;
    setDynamicProgress(data);
    const question = data.questions.find(item => item.id === data.currentQuestionId);
    if (question && previous?.currentQuestionId !== data.currentQuestionId && !isAiSpeakingRef.current) {
      commitAiMessage(question.question);
    }
    if (['PAUSED', 'FAILED', 'COMPLETED'].includes(data.state)) { setIsRecording(false); stopPlayback(); }
    if (data.state === 'ACTIVE' && previous?.state === 'PAUSED' && !wsRef.current?.isConnected()) {
      connectWithHandlers(data.voiceSessionId!);
    }
    if (data.state === 'COMPLETED') navigate('/interviews', { replace: true });
  }, [clearPendingAiTextCommit, clearAudioPlaybackWatchdog, setSubmitting, setAiSpeaking, connectWithHandlers, commitAiMessage, reportPlayback, stopPlayback, navigate]);
  useEffect(() => {
    if (!videoMode || !videoReady || !remoteError) return;
    setIsRecording(false); stopPlayback();
    const data = dynamicRef.current;
    if (data?.state === 'ACTIVE') void dynamicInterviewApi.control(data.id, {
      action: 'PAUSE', revision: data.revision, commandId: createUuid(),
    }).catch(() => setPlaybackNotice('人物连接中断，自动暂停失败，请手动暂停面试'));
  }, [videoMode, videoReady, remoteError, stopPlayback]);
  const dynamicCanAnswer = !dynamicProgress || ['ACTIVE', 'GRACE'].includes(dynamicProgress.state);
  // 提交按钮是否可用
  const canSubmit = dynamicCanAnswer && !!userText.trim() && !isAiSpeaking && !isSubmitting && connectionStatus === 'connected';
  const canRecord = dynamicCanAnswer && connectionStatus === 'connected' && isAsrReady && !isAiSpeaking && !isSubmitting
    && (!videoMode || videoReady && !!videoStream && (!avatar.enabled || remoteReady));
  const recorderHint = connectionStatus !== 'connected'
    ? '正在连接服务器...'
    : !isAsrReady
      ? '语音识别准备中...'
      : isAiSpeaking
        ? '面试官正在提问，请稍候...'
        : isSubmitting
          ? '正在思考...'
          : isRecording
            ? '正在聆听，说完后点击提交回答...'
            : '点击麦克风开始发言';
  const footerHint = isAiSpeaking
    ? '面试官正在提问，请稍候...'
    : isSubmitting
      ? '正在思考...'
      : connectionStatus !== 'connected'
        ? '正在连接服务器'
        : !isAsrReady
          ? '语音识别准备中'
          : isRecording
            ? '说完后点击提交回答'
            : '点击麦克风发言';

  if (!autoStartRef.current && !presetVoiceConfig && !resumeSessionId) {
    return (
      <div className="min-h-[60vh] flex items-center justify-center p-6">
        <div className="bg-white dark:bg-slate-800 rounded-xl border border-slate-100 dark:border-slate-700 shadow-sm p-8 text-center max-w-md w-full">
          <AlertCircle className="w-12 h-12 text-yellow-500 mx-auto mb-4" />
          <p className="text-slate-700 dark:text-slate-200 text-lg font-semibold mb-2">未检测到语音面试配置</p>
          <p className="text-slate-500 dark:text-slate-400 text-sm mb-6">请从面试记录或"语音面试"入口开始</p>
          <button
            onClick={handleCloseModal}
            className="px-6 py-2 bg-primary-600 text-white rounded-full hover:bg-primary-600 transition-colors"
          >
            返回重新开始
          </button>
        </div>
      </div>
    );
  }

  const dynamicControls = sessionId && (!videoMode || videoReady) && <DynamicVoiceControls sessionId={sessionId} connected={connectionStatus === 'connected'} onProgress={onDynamicProgress}
          onBeforeControl={action => { if (['SKIP', 'END'].includes(action) && dynamicRef.current?.currentQuestionId) blockedQuestions.current.add(dynamicRef.current.currentQuestionId); if (['PAUSE', 'SKIP', 'END'].includes(action)) { setIsRecording(false); stopPlayback(); } }}
          onRepeat={() => { const data = dynamicRef.current; if (data && !isAiSpeakingRef.current) { blockedQuestions.current.delete(data.currentQuestionId); wsRef.current?.sendControl('dynamic_repeat', { revision: data.revision, commandId: createUuid() }); } }} />;

  const currentVideoQuestion = dynamicProgress?.questions.find(question => question.id === dynamicProgress.currentQuestionId)?.question;
  const avatarPanel = <>
    {avatar.enabled ? <AvatarInterviewer key={rendererAttempt} autoConnect={videoMode} onConnectionError={setRemoteError} character={avatar.character} analyser={analyserRef}
                  sessionId={sessionId || undefined} rendererRef={rendererRef} onRemoteReady={value => { remoteReadyRef.current = value; setRemoteReady(value); }}
                  onRemotePlayback={remotePlayback} onRemoteFallback={fallbackRemoteAudio} onRemoteCancel={stopPlayback}
                  state={dynamicProgress?.state === 'COMPLETED' ? 'ENDED' : dynamicProgress?.state === 'PAUSED' ? 'PAUSED'
                    : playbackActive ? 'ASKING' : isSubmitting || isAiSpeaking ? 'THINKING' : isRecording ? 'LISTENING' : 'IDLE'}
                  busy={avatarBusy || videoMode} onDisable={() => {
                    const next = { ...avatar, enabled: false };
                    if (remoteReadyRef.current) stopPlayback();
                    setAvatar(next); // local switch is always immediate
                    if (!sessionId) return;
                    setAvatarBusy(true);
                    void avatarApi.update(sessionId, next).then(() => { avatarRef.current = next; })
                      .catch(() => setPlaybackNotice('本页已关闭数字人，配置保存失败，刷新后可能恢复'))
                      .finally(() => setAvatarBusy(false));
                  }} /> : (<motion.div
                  animate={isAiSpeaking ? { scale: [1, 1.05, 1] } : {}}
                  transition={{ repeat: Infinity, duration: 2 }}
                  className={`w-32 h-32 rounded-full border-4 flex items-center justify-center mb-6 transition-colors
                    ${isAiSpeaking
                      ? 'border-primary-500 bg-primary-50 dark:bg-primary-900/20'
                      : 'border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900/60'
                    }`}
                >
                  <Bot className={`w-14 h-14 ${isAiSpeaking ? 'text-primary-500' : 'text-slate-400 dark:text-slate-500'}`} />
                </motion.div>)}
  </>;

  const videoStage = sessionId ? (
<VideoInterviewCapture interviewer={avatarPanel} interviewerReady={!avatar.enabled || remoteReady} connectionError={remoteError}
          onRetryInterviewer={() => { setRemoteError(''); setRendererAttempt(n => n + 1); }}
          onUseVoice={() => {
            const id = pendingVideoConnect.current || sessionId;
            const next = { ...avatar, enabled: false }; setAvatar(next); avatarRef.current = next;
            stopPlayback(); setVideoMode(false);
            void avatarApi.update(id, next).catch(() => setPlaybackNotice('语音模式已启用，配置保存失败'));
            void dynamicInterviewApi.voice(id).then(async state => {
              if (state?.state === 'PAUSED') await dynamicInterviewApi.control(state.id, { action: 'RESUME', revision: state.revision, commandId: createUuid() });
              connectWithHandlers(id); pendingVideoConnect.current = undefined;
            }).catch(err => setError(err instanceof Error ? err.message : '语音面试启动失败'));
          }} onBeforeDeviceChange={() => { setIsRecording(false); stopPlayback(); }} sessionId={sessionId} questionId={dynamicProgress?.currentQuestionId}
          active={isRecording && canRecord} onStream={setVideoStream} onReady={() => {
            void getAudioContext().resume().catch(() => setAudioNeedsGesture(true));
            void rendererRef.current?.unlock?.().catch(() => setAudioNeedsGesture(true));
            const id = pendingVideoConnect.current || sessionId;
            if (!id) return;
            void dynamicInterviewApi.voice(id).then(async state => {
              if (state?.state === 'PAUSED') await dynamicInterviewApi.control(state.id, { action: 'RESUME', revision: state.revision, commandId: createUuid() });
              setVideoReady(true); connectWithHandlers(id); pendingVideoConnect.current = undefined;
            }).catch(err => setError(err instanceof Error ? err.message : '视频面试启动失败'));
          }} />
  ) : null;
  const questionPanel = <>
                {(playbackActive || isAiSpeaking) && <button className="mb-3 rounded-lg border px-3 py-2 text-sm" onClick={stopPlayback}>停止播报</button>}
                {audioNeedsGesture && <button className="mb-3 rounded-full bg-primary-600 px-3 py-2 text-sm text-white" onClick={() => {
                  void Promise.all([getAudioContext().resume(), rendererRef.current?.unlock?.()]).then(() => { setAudioNeedsGesture(false); setError(null); })
                    .catch(() => setError('声音启用失败，请检查浏览器设置，可继续查看文字'));
                }}>启用声音</button>}
                {!dynamicProgress && connectionStatus === 'connected' && <button disabled={isAiSpeaking || isSubmitting}
                  className="mb-3 rounded-lg border px-3 py-2 text-sm disabled:opacity-50" onClick={() => wsRef.current?.sendControl('repeat_question')}>重复问题</button>}
                {playbackNotice && <p role="status" className="mb-3 text-sm text-amber-700">{playbackNotice}</p>}



                <div className="w-full max-w-2xl min-h-[130px] rounded-xl bg-slate-50 dark:bg-slate-900/60 border border-slate-200 dark:border-slate-700 px-6 py-5 text-center flex items-center justify-center">
                  <AnimatePresence mode="wait">
                    {isAiSpeaking || aiText || videoMode && currentVideoQuestion ? (
                      <motion.p
                        data-testid="voice-current-ai-text"
                        key="ai-active"
                        initial={{ opacity: 0, y: 10 }}
                        animate={{ opacity: 1, y: 0 }}
                        exit={{ opacity: 0 }}
                        className="text-lg md:text-xl font-medium text-slate-800 dark:text-slate-100 leading-relaxed"
                      >
                        {videoMode ? currentVideoQuestion || aiText || '正在准备问题…' : aiText || '思考中...'}
                      </motion.p>
                    ) : userText ? (
                      <motion.p
                        data-testid="voice-current-user-text"
                        key="user-active"
                        initial={{ opacity: 0, y: 10 }}
                        animate={{ opacity: 1, y: 0 }}
                        exit={{ opacity: 0 }}
                        className="text-lg md:text-xl font-medium text-primary-600 dark:text-primary-300 italic leading-relaxed"
                      >
                        {userText}
                      </motion.p>
                    ) : (
                      <motion.p
                        key="idle"
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        className="text-slate-500 dark:text-slate-400"
                      >
                        {recorderHint}
                      </motion.p>
                    )}
                  </AnimatePresence>
                </div>
                {videoMode && <div className="video-live-answer" aria-live="polite"><p className="text-xs text-slate-500 mb-2">{isRecording ? '正在识别你的回答' : '当前回答'}</p><p>{userText || '开始回答后，识别文字会显示在这里。'}</p></div>}

  </>;
  const answerControls = (
            <div className="video-answer-controls bg-white dark:bg-slate-800 rounded-xl border border-slate-100 dark:border-slate-700 shadow-sm p-5">
              {videoMode && dynamicControls}
              <div className="flex flex-wrap items-center justify-center gap-6">
                {shortPaused && <div role="status" className="text-sm text-slate-600 dark:text-slate-300">已短暂停，5 分钟后保存并离开。<button type="button" className="ml-2 text-primary-600 underline" onClick={() => { if (pauseTimeoutRef.current) clearTimeout(pauseTimeoutRef.current); pauseTimeoutRef.current = null; setShortPaused(false); }}>恢复面试</button></div>}
                <PauseInterviewDialog open={pauseDialogOpen} onClose={() => setPauseDialogOpen(false)} onPause={mode => void handlePause(mode)} />
                {!dynamicProgress && <button
                  onClick={() => setPauseDialogOpen(true)}
                  disabled={connectionStatus !== 'connected'}
                  className="px-4 py-2 rounded-xl bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-200 hover:bg-slate-200 dark:hover:bg-slate-600 transition-colors disabled:opacity-50"
                  title="暂停"
                >
                  暂停
                </button>}

                <AudioRecorder
                  inputStream={videoMode ? videoStream : undefined}
                  isRecording={isRecording}
                  disabled={!isRecording && !canRecord}
                  onRecordingChange={recording => { if (recording && pauseTimeoutRef.current) { clearTimeout(pauseTimeoutRef.current); pauseTimeoutRef.current = null; setShortPaused(false); } setIsRecording(recording); }}
                  onAudioData={handleAudioData}
                  onSpeechStart={handleSpeechStart}
                  onSpeechEnd={handleSpeechEnd}
                />

                <button
                  data-testid="voice-submit-answer"
                  onClick={handleSubmitAnswer}
                  disabled={!canSubmit}
                  className={`px-5 py-2.5 rounded-xl font-medium text-sm transition-all ${
                    canSubmit
                      ? 'bg-primary-500 text-white hover:bg-primary-600 shadow-md '
                      : 'bg-slate-100 dark:bg-slate-700 text-slate-400 dark:text-slate-500 cursor-not-allowed'
                  }`}
                  title="提交回答"
                >
                  <span className="inline-flex items-center gap-1.5">
                    <SendHorizonal className="w-4 h-4" />
                    提交回答
                  </span>
                </button>

                <button
                  hidden={!!dynamicProgress}
                  data-testid="voice-end-interview"
                  onClick={handleEndInterview}
                  disabled={connectionStatus !== 'connected'}
                  className="px-4 py-2 rounded-xl bg-red-50 dark:bg-red-900/30 text-red-600 dark:text-red-300 hover:bg-red-100 dark:hover:bg-red-900/50 transition-colors disabled:opacity-50"
                  title="结束面试"
                >
                  <span className="inline-flex items-center gap-1">
                    <PhoneOff className="w-4 h-4" />
                    结束
                  </span>
                </button>
              </div>
              <p className="text-center text-xs text-slate-500 dark:text-slate-400 mt-3">
                {footerHint}
              </p>
            </div>
  );

  return (
    <div className={`pb-10 ${videoMode ? 'video-interview-workspace' : ''}`}>
      <div className="max-w-7xl mx-auto">
        <InterviewPageHeader
          title={videoMode ? '视频模拟面试' : '语音模拟面试'}
          subtitle="实时语音对话，面试官会根据你的回答持续追问"
          icon={<Mic className="w-6 h-6 text-white" />}
        />

        {!videoMode && dynamicControls}
        {error && (
          <div className="mb-6 bg-red-50 dark:bg-red-900/20 border border-red-200 dark:border-red-800 text-red-600 dark:text-red-300 px-4 py-3 rounded-xl flex items-center gap-2">
            <AlertCircle className="w-4 h-4" />
            <span className="text-sm">{error}</span>
          </div>
        )}

        {videoMode ? (
        <div className="video-room">
          <div className="video-room-stage">{sessionId && videoStage}</div>
          <aside className="video-room-side">
            <div className="video-room-tabs" role="group" aria-label="面试内容">
              <button aria-pressed={!transcriptOpen} onClick={() => setTranscriptOpen(false)}>当前问题</button>
              <button aria-pressed={transcriptOpen} onClick={() => setTranscriptOpen(true)}>对话记录</button>
            </div>
            <div className="video-room-question" hidden={transcriptOpen}>
              <p className="text-xs text-primary-600 mb-3">{dynamicProgress ? `第 ${dynamicProgress.mainNumber} / ${dynamicProgress.mainTotal} 题` : '当前问题'}</p>
              {questionPanel}
            </div>
            <div className="video-room-record" hidden={!transcriptOpen}>
              <RealtimeSubtitle messages={messages} userText={userText} aiText={aiText} isAiSpeaking={isAiSpeaking} />
            </div>
          </aside>
          <div className="video-room-controls">{answerControls}</div>
        </div>
        ) : (
        <div className="interview-columns grid grid-cols-1 xl:grid-cols-3 gap-6">
          <div className="xl:col-span-2 space-y-6">
            <div className="workbench-panel">
              <div className="flex items-center justify-between mb-6 flex-wrap gap-3">
                <div className="flex items-center gap-3">
                  <button
                    onClick={() => navigate('/interviews')}
                    className="w-9 h-9 rounded-lg bg-slate-100 dark:bg-slate-700 text-slate-600 dark:text-slate-300 hover:bg-slate-200 dark:hover:bg-slate-600 transition-colors flex items-center justify-center"
                    title="返回面试记录"
                  >
                    <ArrowLeft className="w-4 h-4" />
                  </button>
                  <div>
                    <h2 className="text-lg font-semibold text-slate-900 dark:text-white">{templateName}</h2>
                    <div className="flex items-center gap-2 mt-1">
                      <span className="text-xs px-2 py-0.5 bg-primary-100 dark:bg-primary-900/40 text-primary-600 dark:text-primary-300 rounded-full">
                        {getPhaseLabel(currentPhase)}
                      </span>
                      <span className="text-xs text-slate-500 dark:text-slate-400">
                        {connectionStatus === 'connected'
                          ? isAsrReady ? '语音识别就绪' : '语音识别准备中'
                          : connectionStatus === 'connecting' ? '连接中' : '连接断开'}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="flex items-center gap-2 px-3 py-2 rounded-xl bg-slate-100 dark:bg-slate-700 text-slate-700 dark:text-slate-200">
                  <Clock className="w-4 h-4" />
                  <span className="font-mono text-sm tabular-nums">{formatTime(currentTime)}</span>
                </div>
              </div>

              <div className="interview-main flex flex-col items-center justify-center py-6">
                {avatarPanel}
                {(playbackActive || isAiSpeaking) && <button className="mb-3 rounded-lg border px-3 py-2 text-sm" onClick={stopPlayback}>停止播报</button>}
                {audioNeedsGesture && <button className="mb-3 rounded-full bg-primary-600 px-3 py-2 text-sm text-white" onClick={() => {
                  void Promise.all([getAudioContext().resume(), rendererRef.current?.unlock?.()]).then(() => { setAudioNeedsGesture(false); setError(null); })
                    .catch(() => setError('声音启用失败，请检查浏览器设置，可继续查看文字'));
                }}>启用声音</button>}
                {!dynamicProgress && connectionStatus === 'connected' && <button disabled={isAiSpeaking || isSubmitting}
                  className="mb-3 rounded-lg border px-3 py-2 text-sm disabled:opacity-50" onClick={() => wsRef.current?.sendControl('repeat_question')}>重复问题</button>}
                {playbackNotice && <p role="status" className="mb-3 text-sm text-amber-700">{playbackNotice}</p>}


                <div className="w-full max-w-2xl min-h-[130px] rounded-xl bg-slate-50 dark:bg-slate-900/60 border border-slate-200 dark:border-slate-700 px-6 py-5 text-center flex items-center justify-center">
                  <AnimatePresence mode="wait">
                    {isAiSpeaking || aiText || videoMode && currentVideoQuestion ? (
                      <motion.p
                        data-testid="voice-current-ai-text"
                        key="ai-active"
                        initial={{ opacity: 0, y: 10 }}
                        animate={{ opacity: 1, y: 0 }}
                        exit={{ opacity: 0 }}
                        className="text-lg md:text-xl font-medium text-slate-800 dark:text-slate-100 leading-relaxed"
                      >
                        {videoMode ? currentVideoQuestion || aiText || '正在准备问题…' : aiText || '思考中...'}
                      </motion.p>
                    ) : userText ? (
                      <motion.p
                        data-testid="voice-current-user-text"
                        key="user-active"
                        initial={{ opacity: 0, y: 10 }}
                        animate={{ opacity: 1, y: 0 }}
                        exit={{ opacity: 0 }}
                        className="text-lg md:text-xl font-medium text-primary-600 dark:text-primary-300 italic leading-relaxed"
                      >
                        {userText}
                      </motion.p>
                    ) : (
                      <motion.p
                        key="idle"
                        initial={{ opacity: 0 }}
                        animate={{ opacity: 1 }}
                        className="text-slate-500 dark:text-slate-400"
                      >
                        {recorderHint}
                      </motion.p>
                    )}
                  </AnimatePresence>
                </div>
                {videoMode && <div className="video-live-answer" aria-live="polite"><p className="text-xs text-slate-500 mb-2">{isRecording ? '正在识别你的回答' : '当前回答'}</p><p>{userText || '开始回答后，识别文字会显示在这里。'}</p></div>}
              </div>
            </div>

            {answerControls}

          </div>

          {videoMode && <button className="video-transcript-toggle" aria-expanded={transcriptOpen} onClick={() => setTranscriptOpen(value => !value)}>{transcriptOpen ? '收起对话记录' : '展开对话记录'}</button>}
          <div data-open={transcriptOpen} className="video-transcript h-[520px] md:h-[560px] xl:h-[calc(100vh-240px)] xl:max-h-[760px] bg-white dark:bg-slate-800 rounded-xl border border-slate-100 dark:border-slate-700 shadow-sm overflow-hidden">
            <RealtimeSubtitle
              messages={messages}
              userText={userText}
              aiText={aiText}
              isAiSpeaking={isAiSpeaking}
            />
          </div>
        </div>
        )}
      </div>

      {aiAudio && (
        <audio
          ref={audioPlayerRef}
          src={`data:audio/wav;base64,${aiAudio}`}
          onEnded={() => {
            reportPlayback('COMPLETED');
            finishAiPlayback();
          }}
          onPlaying={() => {
            try {
              const ctx = getAudioContext();
              if (mediaSource.current?.mediaElement !== audioPlayerRef.current) {
                mediaSource.current?.disconnect();
                mediaSource.current = ctx.createMediaElementSource(audioPlayerRef.current!);
                mediaSource.current.connect(analyserRef.current || ctx.destination);
              }
              void ctx.resume();
            } catch (error) { console.debug('音频分析已连接或不可用', error); }
            setAudioNeedsGesture(false); reportPlayback('STARTED'); setPlaybackActive(true); setAiSpeaking(true);
          }}
          onPause={() => setPlaybackActive(false)}
          onError={() => { reportPlayback('FAILED'); finishAiPlayback(); setError('语音无法播放，可查看字幕或重复问题'); }}
          autoPlay
          style={{ display: 'none' }}
        />
      )}
    </div>
  );
}
