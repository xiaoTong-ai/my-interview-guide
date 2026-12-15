import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { Camera, CameraOff, RefreshCw, Settings, Video } from 'lucide-react';
import { Link } from 'react-router-dom';
import { videoApi } from '../api/video';
import { videoQueue } from '../utils/videoQueue';
import { createUuid } from '../utils/uuid';
import type { PendingVideo } from '../types/video';
import { ROUTES } from '../constants/routes';

const mime = () => ['video/webm;codecs=vp8,opus', 'video/webm;codecs=vp9,opus', 'video/webm']
  .find(value => typeof MediaRecorder !== 'undefined' && MediaRecorder.isTypeSupported(value));

function DeviceDialog({ children, onClose }: { children: ReactNode; onClose?: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const node = dialog.current;
    node?.showModal();
    return () => node?.close();
  }, []);
  return <dialog ref={dialog} className="video-device-dialog" aria-label="视频设备检测"
    onCancel={event => { event.preventDefault(); onClose?.(); }}>{children}</dialog>;
}

export default function VideoInterviewCapture({ sessionId, questionId, active, onReady, onStream, interviewer, onBeforeDeviceChange, interviewerReady = true, connectionError, onRetryInterviewer, onUseVoice }: {
  interviewerReady?: boolean; connectionError?: string; onRetryInterviewer?: () => void; onUseVoice?: () => void;
  interviewer?: ReactNode; onBeforeDeviceChange?: () => void;
  sessionId: number; questionId?: string; active: boolean;
  onReady: () => void; onStream: (stream: MediaStream | undefined) => void;
}) {
  const [stream, setStream] = useState<MediaStream>();
  const [devices, setDevices] = useState<MediaDeviceInfo[]>([]);
  const [camera, setCamera] = useState(''), [microphone, setMicrophone] = useState('');
  const [ready, setReady] = useState(false), [cameraOn, setCameraOn] = useState(true);
  const [error, setError] = useState(''), [pending, setPending] = useState(0), [uploading, setUploading] = useState(false);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [checking, setChecking] = useState(false), [soundChecked, setSoundChecked] = useState(false);
  const preview = useRef<HTMLVideoElement>(null), media = useRef<MediaStream>();
  const live = useRef(true), acquiring = useRef(false), busy = useRef(false), sequence = useRef(0);
  const stopped = useRef(false), started = useRef(false), recorder = useRef<MediaRecorder>();

  const uploadPending = useCallback(async () => {
    if (busy.current) return;
    busy.current = true; if (live.current) setUploading(true);
    try {
      const queue = await videoQueue.list(sessionId);
      if (!queue.length) return;
      const timeline = await videoApi.timeline(sessionId);
      if (timeline.mediaDeleted) {
        for (const row of queue) await videoQueue.remove(row.id);
        stopped.current = true;
        if (live.current) { setPending(0); setReady(false); setError('本场视频已删除，停止补传'); }
        return;
      }
      for (const row of queue) {
        await videoApi.reserve(sessionId, row.metadata);
        await videoApi.upload(sessionId, row.id, row.blob);
        await videoQueue.remove(row.id);
      }
      if (live.current) { setPending((await videoQueue.list(sessionId)).length); setError(''); }
    } catch (err) {
      if (live.current) {
        setPending((await videoQueue.list(sessionId)).length);
        setError(err instanceof Error ? err.message : '上传失败，已保存片段可补传');
      }
    } finally { busy.current = false; if (live.current) setUploading(false); }
  }, [sessionId]);

  useEffect(() => {
    live.current = true;
    void videoQueue.list(sessionId).then(rows => { if (live.current) setPending(rows.length); }).catch(err => { if (live.current) setError(String(err)); });
    window.addEventListener('online', uploadPending);
    const retry = setInterval(() => { if (navigator.onLine) void uploadPending(); }, 15000);
    return () => {
      live.current = false; clearInterval(retry); window.removeEventListener('online', uploadPending);
      media.current?.getTracks().forEach(track => track.stop());
    };
  }, [sessionId, uploadPending]);
  useEffect(() => { if (preview.current) preview.current.srcObject = stream ?? null; }, [stream]);
  useEffect(() => {
    const warn = (event: BeforeUnloadEvent) => { if (recorder.current?.state === 'recording' || pending) { event.preventDefault(); event.returnValue = ''; } };
    window.addEventListener('beforeunload', warn); return () => window.removeEventListener('beforeunload', warn);
  }, [pending]);

  const inspect = async () => {
    if (acquiring.current) return;
    onBeforeDeviceChange?.();
    acquiring.current = true; setChecking(true); setError('');
    try {
      if (!mime() || !navigator.mediaDevices?.getUserMedia) throw new Error('当前环境不支持视频录制，请使用 HTTPS 或本机新版 Chrome/Edge');
      const next = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 640 }, height: { ideal: 360 }, frameRate: { ideal: 20, max: 24 }, ...(camera ? { deviceId: { exact: camera } } : {}) },
        audio: { echoCancellation: true, noiseSuppression: true, ...(microphone ? { deviceId: { exact: microphone } } : {}) },
      });
      if (!live.current) { next.getTracks().forEach(track => track.stop()); return; }
      media.current?.getTracks().forEach(track => track.stop()); media.current = next; setStream(next); onStream(next);
      next.getTracks().forEach(track => track.addEventListener('ended', () => {
        if (live.current && media.current === next) { setError('采集设备已断开；当前画面可能缺失，请暂停并重新检测设备'); stopped.current = true; setReady(false); onStream(undefined); }
      }));
      setDevices(await navigator.mediaDevices.enumerateDevices()); setCameraOn(true);
    } catch (err) { setError(err instanceof Error ? err.message : '无法访问摄像头或麦克风'); }
    finally { acquiring.current = false; if (live.current) setChecking(false); }
  };
  const sound = async () => {
    try {
      const audio = new AudioContext(), tone = audio.createOscillator(), gain = audio.createGain();
      gain.gain.value = 0.1; tone.connect(gain); gain.connect(audio.destination); await audio.resume();
      tone.start(); tone.stop(audio.currentTime + 0.3); tone.onended = () => { void audio.close(); }; setSoundChecked(true);
    } catch { setError('声音播放检测失败，请检查浏览器和系统音量'); }
  };

  useEffect(() => {
    if (!ready || !stream || !active || !questionId) return;
    let cancelled = false, timer: ReturnType<typeof setTimeout>;
    const record = () => {
      if (cancelled || stopped.current) return;
      const type = mime(); if (!type) return;
      const chunks: Blob[] = [], begin = performance.now(), queuedAt = Date.now();
      const current = new MediaRecorder(stream, { mimeType: type, videoBitsPerSecond: 650000, audioBitsPerSecond: 64000 });
      recorder.current = current; started.current = true;
      const index = sequence.current++, id = createUuid();
      current.ondataavailable = event => { if (event.data.size) chunks.push(event.data); };
      current.onerror = () => { setError('录制中断，未产生的画面无法恢复，请暂停并检查设备'); stopped.current = true; };
      current.onstop = () => {
        const blob = new Blob(chunks, { type: 'video/webm' });
        const durationMs = Math.min(30000, Math.max(1, Math.round(performance.now() - begin)));
        void (async () => {
          try {
            if (!blob.size) { if (live.current) setError('本次录制没有产生可保存片段'); return; }
            const sha256 = Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', await blob.arrayBuffer()))).map(n => n.toString(16).padStart(2, '0')).join('');
            const row: PendingVideo = { id, sessionId, queuedAt, blob, metadata: { id, questionId, segmentIndex: index, cameraEnabled: cameraOn, durationMs, byteSize: blob.size, sha256 } };
            const queued = await videoQueue.list(sessionId);
            if (queued.reduce((bytes, value) => bytes + value.blob.size, blob.size) > 128 * 1024 * 1024) { stopped.current = true; throw new Error('本地待上传视频达到128MB，请暂停并补传'); }
            await videoQueue.put(row); if (live.current) setPending(queued.length + 1);
            void uploadPending();
          } catch (err) { stopped.current = true; if (live.current) setError(err instanceof Error ? err.message : '本地片段保存失败'); }
        })();
        if (!cancelled && !stopped.current) record();
      };
      current.start(); timer = setTimeout(() => { if (current.state === 'recording') current.stop(); }, 10000);
    };
    record();
    return () => { cancelled = true; clearTimeout(timer); if (recorder.current?.state === 'recording') recorder.current.stop(); };
  }, [ready, stream, active, questionId, cameraOn, sessionId, uploadPending]);

  useEffect(() => { if (ready && !interviewerReady) setSettingsOpen(true); }, [ready, interviewerReady]);

  const toggleCamera = () => {
    stream?.getVideoTracks().forEach(track => { track.enabled = !cameraOn; }); setCameraOn(value => !value);
  };
  return <section aria-label="视频设备与录制" className="video-stage w-full rounded-xl border border-slate-200 bg-white dark:border-slate-700 dark:bg-slate-800">
    <div className="video-stage-heading"><h2 className="flex items-center gap-2 text-sm font-medium"><Video className="h-4 w-4" />{ready ? '面试现场' : '准备面试'}</h2>
      <span className="text-xs text-slate-500">{ready ? '设备已就绪' : '请确认设备'}</span></div>
    <div className="video-stage-screens">
      <div className="video-interviewer-screen">{interviewer}</div>
      <div className="video-self-screen">
        <div className="video-self-heading"><strong>我</strong><span>{ready ? '本地预览' : '设备检测'}</span></div>
        <div className="video-self-viewport"><video ref={preview} autoPlay muted playsInline aria-label="摄像头预览" />
        {!stream && <p className="video-preview-placeholder">点击“检测 / 应用设备”开启本地预览</p>}
        {!cameraOn && <p className="video-preview-placeholder"><CameraOff className="h-6 w-6 mx-auto mb-2" />摄像头已关闭</p>}
        </div>
        <div className="video-self-status"><span><i />{active ? '正在回答' : '麦克风待命'}</span><span>{!stream ? '摄像头待检测' : cameraOn ? '摄像头已开启' : '摄像头已关闭'}</span></div>
      </div>
    </div>
    <div className="video-stage-details">
    {(!ready || settingsOpen) && <DeviceDialog onClose={ready ? () => setSettingsOpen(false) : undefined}>
      <h2 className="text-lg font-semibold mb-3">开始前，确认一下设备</h2>
      <video autoPlay muted playsInline aria-label="设备检测预览" ref={node => { if (node) node.srcObject = stream ?? null; }} className="h-40 w-full rounded-lg bg-slate-900 object-contain" /><p className="mt-3 text-sm text-slate-500">检测会开启本地摄像头和麦克风预览；确认开始后才按回答录制、上传。请检查画面、光线和声音。</p>
      <div className="mt-3 flex flex-wrap gap-3"><label>摄像头 <select aria-label="摄像头设备" value={camera} onChange={e => setCamera(e.target.value)}><option value="">默认摄像头</option>{devices.filter(d => d.kind === 'videoinput').map(d => <option key={d.deviceId} value={d.deviceId}>{d.label}</option>)}</select></label>
        <label>麦克风 <select aria-label="麦克风设备" value={microphone} onChange={e => setMicrophone(e.target.value)}><option value="">默认麦克风</option>{devices.filter(d => d.kind === 'audioinput').map(d => <option key={d.deviceId} value={d.deviceId}>{d.label}</option>)}</select></label></div>
      <div className="mt-3 rounded-lg bg-slate-50 p-3 text-sm dark:bg-slate-900" role="status">
        {interviewerReady ? '面试官已就绪，可以开始' : connectionError ? `真人面试官连接失败：${connectionError}` : '正在准备真人面试官，请稍候…'}
        {connectionError && !interviewerReady && <div className="mt-2 flex gap-4"><button onClick={onRetryInterviewer} className="text-primary-600">重试连接</button><button onClick={onUseVoice} className="text-primary-600">切换语音面试</button></div>}
      </div>
      <div className="mt-4 flex flex-wrap gap-3"><button disabled={checking} onClick={() => void inspect()} className="rounded-lg border px-4 py-2 disabled:opacity-50">{checking ? '检测中…' : '检测 / 应用设备'}</button><button onClick={() => void sound()} className="rounded-lg border px-4 py-2">播放测试音</button>
        <button disabled={!stream || !soundChecked || checking || !interviewerReady} onClick={() => { stopped.current = false; setReady(true); setSettingsOpen(false); onReady(); }} className="rounded-full bg-primary-600 px-4 py-2 text-white disabled:opacity-50">已检查设备，确认开始</button></div>
      {error && <p role="alert" className="mt-3 text-sm text-amber-700">{error}</p>}
      {!started.current && pending > 0 && <button disabled={uploading} onClick={() => void uploadPending()} className="mt-3 text-sm text-primary-600">补传上次保留的 {pending} 个片段</button>}
      <Link to={ROUTES.interviewHub} className="mt-3 inline-block text-sm text-primary-600">返回配置，切换语音或文字</Link>
      {ready && <button className="ml-4 text-sm" onClick={() => setSettingsOpen(false)}>关闭设置</button>}
    </DeviceDialog>}
    {ready && <div className="mt-3 flex flex-wrap items-center gap-4 text-sm"><span role="status">{active && !stopped.current ? '正在录制回答' : '未录制'} · {uploading ? '正在上传' : `待补传 ${pending} 段`}</span>
      <button aria-expanded={settingsOpen} onClick={() => { onBeforeDeviceChange?.(); setSettingsOpen(value => !value); }} className="flex items-center gap-1"><Settings className="h-4 w-4" />设备设置</button>
      <button onClick={toggleCamera} className="flex items-center gap-1">{cameraOn ? <CameraOff className="h-4 w-4" /> : <Camera className="h-4 w-4" />}{cameraOn ? '关闭摄像头' : '开启摄像头'}</button>
      <button disabled={uploading} onClick={() => { stopped.current = false; void uploadPending(); }} className="flex items-center gap-1"><RefreshCw className="h-4 w-4" />补传已保存片段</button>
      <Link to={ROUTES.voiceRecordings(sessionId)} className="text-primary-600">查看已确认视频</Link></div>}
    <p className="mt-3 text-xs text-slate-500">刷新后仅恢复已保存片段；突然关闭页面可能丢失正在录制的最多10秒。关闭摄像头会保存黑屏与音轨，不影响内容评分。</p>
    {ready && !settingsOpen && error && <p role="alert" className="mt-3 text-sm text-amber-700">{error}</p>}
    {ready && !settingsOpen && !started.current && pending > 0 && <button disabled={uploading} onClick={() => void uploadPending()} className="mt-3 text-sm text-primary-600">补传上次保留的 {pending} 个片段</button>}
    </div>
  </section>;
}
