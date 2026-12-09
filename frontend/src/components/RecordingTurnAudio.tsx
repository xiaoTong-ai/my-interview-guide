import { useCallback, useEffect, useRef, useState } from 'react';
import { Loader2, Play, RotateCcw } from 'lucide-react';
import { recordingApi } from '../api/recording';
import type { RecordingClip } from '../types/recording';

export default function RecordingTurnAudio({ sessionId, clips, onRefresh }: {
  sessionId: number;
  clips: RecordingClip[];
  onRefresh: () => void;
}) {
  const [index, setIndex] = useState(0);
  const [url, setUrl] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const player = useRef<HTMLAudioElement>(null);
  const requestVersion = useRef(0);
  const continuePlayback = useRef(false);
  const clip = clips[index];
  useEffect(() => {
    setUrl('');
    setError('');
    requestVersion.current++;
    setBusy(false);
  }, [clip?.id, clip?.status]);
  useEffect(() => () => { if (url) URL.revokeObjectURL(url); }, [url]);
  useEffect(() => () => { requestVersion.current++; }, []);

  const play = useCallback(async () => {
    if (!clip || clip.status !== 'SAVED') return;
    const version = ++requestVersion.current;
    setBusy(true);
    setError('');
    try {
      const blob = await recordingApi.audio(sessionId, clip.id);
      if (version !== requestVersion.current) return;
      setUrl(URL.createObjectURL(blob));
    } catch (err) {
      if (version === requestVersion.current) setError(err instanceof Error ? err.message : '录音加载失败');
    } finally {
      if (version === requestVersion.current) setBusy(false);
    }
  }, [clip?.id, clip?.status, sessionId]);
  useEffect(() => {
    if (continuePlayback.current) {
      continuePlayback.current = false;
      void play();
    }
  }, [clip?.id, play]);
  const retry = async () => {
    setBusy(true);
    setError('');
    try {
      await recordingApi.retry(sessionId, clip.id);
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : '重试失败');
    } finally { setBusy(false); }
  };
  if (!clip) return null;
  return <div className="mt-3 space-y-2">
    <div className="flex flex-wrap items-center gap-3">
      <label className="text-sm text-slate-500">录音片段
        <select aria-label="选择录音片段" value={index} onChange={e => setIndex(Number(e.target.value))}
          className="ml-2 rounded-lg border border-slate-200 bg-white p-1.5 dark:bg-slate-800 dark:border-slate-600">
          {clips.map((item, i) => <option key={item.id} value={i}>
            {i + 1} / {clips.length} · {(item.durationMs / 1000).toFixed(1)} 秒{item.status !== 'SAVED' ? ' · 暂不可播放' : ''}
          </option>)}
        </select>
      </label>
      {clip.status === 'SAVED' && !url && <button onClick={play} disabled={busy}
        className="inline-flex items-center gap-1 rounded-lg bg-primary-50 px-3 py-1.5 text-sm text-primary-600 disabled:opacity-50">
        {busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Play className="h-4 w-4" />}播放录音
      </button>}
      {clip.retryable && <button onClick={retry} disabled={busy}
        className="inline-flex items-center gap-1 text-sm text-amber-600 disabled:opacity-50">
        <RotateCcw className="h-4 w-4" />重新归档
      </button>}
    </div>
    {url && <audio ref={player} src={url} controls autoPlay preload="metadata"
      aria-label="面试录音播放器" className="w-full max-w-lg"
      onError={() => setError('录音播放失败，请刷新后重试')}
      onEnded={() => {
        if (clips[index + 1]?.status === 'SAVED') {
          continuePlayback.current = true;
          setIndex(index + 1);
        }
      }} />}
    {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
    {!url && clip.error && <p className="text-sm text-amber-600">{clip.error}</p>}
  </div>;
}
