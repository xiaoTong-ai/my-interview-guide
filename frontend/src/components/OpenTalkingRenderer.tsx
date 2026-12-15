import { forwardRef, useCallback, useEffect, useImperativeHandle, useRef, useState } from 'react';
import { Video, RefreshCw } from 'lucide-react';
import { avatarRendererApi } from '../api/avatarRenderer';
import { createUuid } from '../utils/uuid';
import { wavBytes } from '../utils/avatarAudio';
import type { AvatarRendererHandle, AvatarRendererInfo, RemotePlayback } from '../types/avatarRenderer';

interface Props {
  sessionId: number;
  autoConnect?: boolean;
  onConnectionError?: (message: string) => void;
  onReady: (ready: boolean) => void;
  onPlayback: (status: RemotePlayback, turnId: number) => void;
  onFallback: (wav: string, turnId: number) => void;
  onCancel: () => void;
}
export default forwardRef<AvatarRendererHandle, Props>(function OpenTalkingRenderer(props, ref) {
  const [info, setInfo] = useState<AvatarRendererInfo>();
  const [status, setStatus] = useState<'local' | 'connecting' | 'ready'>('local');
  const [message, setMessage] = useState('');
  const autoAttempt = useRef(false);
  const video = useRef<HTMLVideoElement>(null);
  const latest = useRef(props); latest.current = props;
  const alive = useRef(true), generation = useRef(0), ready = useRef(false);
  const connectionGeneration = useRef(0), runtimeSession = useRef<number>();
  const runtime = useRef<string>(), peer = useRef<RTCPeerConnection>(), events = useRef<EventSource>();
  const controller = useRef<AbortController>(), heartbeat = useRef<ReturnType<typeof setInterval>>();
  const watchdog = useRef<ReturnType<typeof setTimeout>>();
  const audioContext = useRef<AudioContext>(), frame = useRef(0);
  const pending = useRef<{ wav: string; turnId: number; started: boolean; accepted: boolean; durationMs: number; startedAt?: number; lastSoundAt?: number; ended: boolean; speechId?: string }>();
  const queue = useRef(Promise.resolve());
  const cancelPending = useCallback(() => {
    generation.current++; controller.current?.abort(); controller.current = undefined;
    pending.current = undefined;
    if (watchdog.current) clearTimeout(watchdog.current);
    if (video.current) { video.current.muted = true; if (!latest.current.autoConnect) video.current.pause(); }
  }, []);
  const dispose = useCallback(() => {
    connectionGeneration.current++;
    cancelPending(); ready.current = false; latest.current.onReady(false);
    events.current?.close(); events.current = undefined;
    if (heartbeat.current) clearInterval(heartbeat.current);
    cancelAnimationFrame(frame.current); void audioContext.current?.close().catch(() => {}); audioContext.current = undefined;
    peer.current?.getReceivers().forEach(receiver => receiver.track.stop()); peer.current?.close(); peer.current = undefined;
    if (video.current) video.current.srcObject = null;
    const id = runtime.current, session = runtimeSession.current;
    runtime.current = undefined; runtimeSession.current = undefined;
    if (id && session != null) void avatarRendererApi.close(session, id).catch(error => console.warn('数字人连接将在租约过期后清理', error));
  }, [cancelPending]);
  const fail = useCallback((reason: string) => {
    const backup = pending.current;
    dispose();
    if (!alive.current) return;
    setStatus('local'); setMessage(latest.current.autoConnect ? `${reason}，请重试或切换语音面试` : `${reason}，已回到本地形象与原语音`);
    latest.current.onConnectionError?.(reason);
    // A partially played turn must never restart automatically from the beginning.
    if (backup && latest.current.autoConnect) latest.current.onPlayback('FAILED', backup.turnId);
    else if (backup && !backup.started) latest.current.onFallback(backup.wav, backup.turnId);
    else if (backup) latest.current.onPlayback('FAILED', backup.turnId);
  }, [dispose]);
  useEffect(() => {
    alive.current = true;
    avatarRendererApi.info(props.sessionId).then(value => { if (alive.current && typeof value.enabled === 'boolean') setInfo(value); })
      .catch(() => { if (alive.current) { setMessage('真人视频配置读取失败，请重试'); latest.current.onConnectionError?.('真人视频配置读取失败'); } });
    return () => { alive.current = false; autoAttempt.current = false; dispose(); };
  }, [props.sessionId, dispose]);
  useImperativeHandle(ref, () => ({
    async unlock() { if (video.current) { video.current.muted = false; await video.current.play(); } await audioContext.current?.resume(); },
    stop() {
      cancelPending();
      const id = runtime.current;
      if (id && ready.current) queue.current = queue.current.catch(() => {}).then(() => {
        if (runtime.current === id) return avatarRendererApi.interrupt(latest.current.sessionId, id);
      }).catch(() => { if (runtime.current === id) fail('真人数字人打断失败'); });
    },
    speak(wav, turnId) {
      const id = runtime.current;
      if (!ready.current || !id) return false;
      cancelPending(); const token = generation.current;
      pending.current = { wav, turnId, started: false, accepted: false, durationMs: 1000, ended: false };
      const abort = new AbortController(); controller.current = abort;
      watchdog.current = setTimeout(() => { if (generation.current === token) fail('真人数字人播放等待超时'); }, 45000);
      queue.current = queue.current.catch(() => {}).then(async () => {
        if (token !== generation.current) return;
        const data = wavBytes(wav);
        if (pending.current) pending.current.durationMs = Math.max(1000, (data.length - 44) / 48);
        await avatarRendererApi.audio(latest.current.sessionId, id, turnId, createUuid(), new Blob([data as BlobPart], { type: 'audio/wav' }), abort.signal);
        if (token !== generation.current || !video.current || !pending.current) return;
        pending.current.accepted = true;
        video.current.muted = false;
        await video.current.play();
      }).catch(() => { if (token === generation.current) fail('真人数字人播报失败'); });
      return true;
    },
  }), [cancelPending, fail]);

  const connect = useCallback(async () => {
    if (status === 'connecting') return;
    dispose(); latest.current.onConnectionError?.(''); setStatus('connecting'); setMessage('正在建立人物视频连接…');
    const token = ++connectionGeneration.current;
    const current = () => alive.current && connectionGeneration.current === token;
    let created: string | undefined;
    try {
      created = await avatarRendererApi.open(props.sessionId);
      if (!current()) { void avatarRendererApi.close(props.sessionId, created).catch(error => console.warn('迟到数字人连接等待后台清理', error)); return; }
      runtime.current = created;
      runtimeSession.current = props.sessionId;
      // QuickTalk session creation may return while its local model is still initializing.
      await avatarRendererApi.start(props.sessionId, created);
      if (!current()) return;
      const config = await avatarRendererApi.ice(props.sessionId, created);
      if (!current()) return;
      const pc = new RTCPeerConnection({ iceServers: config.iceServers || [], iceTransportPolicy: config.iceTransportPolicy }); peer.current = pc;
      const stream = new MediaStream(); video.current!.srcObject = stream;
      let analysing = false;
      pc.ontrack = event => {
        if (!current() || peer.current !== pc) return;
        stream.addTrack(event.track);
        if (event.track.kind === 'audio' && !analysing) {
          analysing = true;
          const ctx = new AudioContext(); audioContext.current = ctx;
          const analyser = ctx.createAnalyser(); analyser.fftSize = 256;
          ctx.createMediaStreamSource(new MediaStream([event.track])).connect(analyser);
          void ctx.resume();
          const samples = new Uint8Array(256);
          const sample = () => {
            const item = pending.current;
            analyser.getByteTimeDomainData(samples);
            const level = Math.sqrt(samples.reduce((sum, n) => sum + ((n - 128) / 128) ** 2, 0) / samples.length);
            if (item && item.accepted && !item.started && level > 0.003 && video.current && !video.current.paused) {
              item.started = true; item.startedAt = performance.now(); item.lastSoundAt = item.startedAt;
              if (watchdog.current) clearTimeout(watchdog.current);
              watchdog.current = setTimeout(() => {
                if (pending.current === item) fail('真人数字人播放结束等待超时');
              }, item.durationMs + 15000);
              latest.current.onPlayback('STARTED', item.turnId);
            }
            // Server completion means media was sent, not that the browser played its tail.
            if (item?.started) {
              const now = performance.now();
              if (level > 0.003 || video.current?.paused || ctx.state !== 'running') item.lastSoundAt = now;
              if (item.ended && ctx.state === 'running' && !video.current?.paused
                  && now - item.startedAt! >= item.durationMs
                  && now - (item.lastSoundAt ?? now) >= 900) {
                if (watchdog.current) clearTimeout(watchdog.current);
                pending.current = undefined;
                if (video.current && latest.current.autoConnect) video.current.muted = true;
                latest.current.onPlayback('COMPLETED', item.turnId);
              }
            }
            if (peer.current === pc) frame.current = requestAnimationFrame(sample);
          }; frame.current = requestAnimationFrame(sample);
        }
        void video.current?.play().catch(() => { if (alive.current) setMessage('请点击视频播放按钮启用声音'); });
      };
      pc.onconnectionstatechange = () => {
        if (['failed', 'closed', 'disconnected'].includes(pc.connectionState) && peer.current === pc) fail('人物视频连接已中断');
      };
      pc.addTransceiver('video', { direction: 'recvonly' }); pc.addTransceiver('audio', { direction: 'recvonly' });
      await pc.setLocalDescription(await pc.createOffer());
      if (pc.iceGatheringState !== 'complete') await new Promise<void>(resolve => {
        const timer = setTimeout(done, 8000);
        function done() { clearTimeout(timer); pc.removeEventListener('icegatheringstatechange', changed); resolve(); }
        function changed() { if (pc.iceGatheringState === 'complete') done(); }
        pc.addEventListener('icegatheringstatechange', changed);
      });
      if (!current()) return;
      await pc.setRemoteDescription(await avatarRendererApi.offer(props.sessionId, created, pc.localDescription!.sdp));
      const source = avatarRendererApi.events(props.sessionId, created); events.current = source;
      const speechEvent = (event: Event, ended: boolean) => {
        const item = pending.current;
        if (source !== events.current || !item) return;
        try {
          const data = JSON.parse((event as MessageEvent).data || '{}');
          const turn = data.turnId ?? data.turn_id;
          if (turn != null && String(turn) !== String(item.turnId)) return;
          const speechId = data.speech_id;
          if (ended) {
            if (speechId && item.speechId && speechId !== item.speechId) return;
            item.ended = true;
          } else if (speechId) item.speechId = speechId;
        } catch { /* Malformed completion must not unlock recording. Watchdog reports failure. */ }
      };
      source.addEventListener('speech.started', event => speechEvent(event, false));
      source.addEventListener('speech.ended', event => speechEvent(event, true));
      source.addEventListener('pipeline.error', () => { if (source === events.current) fail('人物渲染异常'); });
      source.addEventListener('error', event => { if (source === events.current && event instanceof MessageEvent && event.data) fail('人物渲染异常'); });
      source.onerror = () => { if (source === events.current && source.readyState === EventSource.CLOSED) fail('人物状态连接已关闭'); };
      await new Promise<void>((resolve, reject) => {
        const timer = setTimeout(() => { pc.removeEventListener('connectionstatechange', changed); reject(new Error('视频连接超时')); }, 15000);
        const changed = () => { if (pc.connectionState === 'connected') { clearTimeout(timer); pc.removeEventListener('connectionstatechange', changed); resolve(); } };
        pc.addEventListener('connectionstatechange', changed); changed();
      });
      if (!current()) return;
      // Connection establishment alone does not guarantee a decoded video frame.
      await new Promise<void>((resolve, reject) => {
        const node = video.current!;
        const deadline = setTimeout(() => { cleanup(); reject(new Error('人物首帧加载超时')); }, 15000);
        const check = () => { if (node.readyState >= 2 && node.videoWidth > 0) { cleanup(); resolve(); } };
        function cleanup() { clearTimeout(deadline); node.removeEventListener('loadeddata', check); node.removeEventListener('resize', check); }
        node.addEventListener('loadeddata', check); node.addEventListener('resize', check); check();
      });
      if (!current()) return;
      ready.current = true; latest.current.onReady(true); setStatus('ready'); setMessage('真人面试官已就绪');
      heartbeat.current = setInterval(() => {
        if (current() && runtime.current === created) void avatarRendererApi.heartbeat(props.sessionId, created!)
          .catch(() => { if (current() && runtime.current === created) fail('人物连接已过期'); });
      }, 30000);
    } catch (error) { if (current()) fail(error instanceof Error ? error.message : '真人数字人连接失败'); }
  }, [dispose, fail, props.sessionId, status]);
  useEffect(() => {
    if (!props.autoConnect || !info || autoAttempt.current) return;
    autoAttempt.current = true;
    if (info.enabled) void connect();
    else { setMessage(info.message || '真人服务未启用'); latest.current.onConnectionError?.(info.message || '真人服务未启用'); }
  }, [props.autoConnect, info, connect]);
  return <div className="contents">
    <video ref={video} aria-label="OpenTalking 真人数字人" playsInline autoPlay muted controls={status === 'ready' && !props.autoConnect}
      className="avatar-remote-video absolute inset-0 h-full w-full object-contain bg-slate-950" style={{ opacity: status === 'ready' ? 1 : 0 }} />
    <div className="avatar-connection-panel absolute bottom-4 left-4 right-4 z-20 flex flex-wrap items-center justify-center gap-2 text-xs">
      {status === 'ready' ? !props.autoConnect && <button onClick={() => { latest.current.onCancel(); dispose(); setStatus('local'); setMessage('已切换本地形象'); }} className="rounded-full border border-white/20 bg-slate-900/80 px-3 py-2 text-white">切换本地形象</button>
        : !props.autoConnect && <button disabled={status === 'connecting'} onClick={() => { if (info?.enabled) void connect(); else { autoAttempt.current = false; void avatarRendererApi.info(props.sessionId).then(setInfo).catch(() => setMessage('配置读取失败，请重试')); } }}
          className="flex items-center gap-1 rounded-full border border-white/20 bg-slate-900/80 px-3 py-2 text-white disabled:opacity-50">
          {status === 'connecting' ? <RefreshCw className="h-3 w-3 animate-spin" /> : <Video className="h-3 w-3" />}{props.autoConnect ? status === 'connecting' ? '正在准备真人面试官' : '重试连接' : '连接真人数字人'}</button>}
      {status === 'connecting' && !props.autoConnect && <button onClick={() => { dispose(); setStatus('local'); setMessage('已取消人物连接，可继续本地面试'); }}
        className="rounded-full border border-white/20 bg-slate-900/80 px-3 py-2 text-white">取消连接</button>}
      <span hidden={props.autoConnect && status === 'ready'} role="status" className="max-w-sm text-center text-slate-300">{message || info?.message || '当前使用本地形象'}</span>
    </div>
  </div>;
});
