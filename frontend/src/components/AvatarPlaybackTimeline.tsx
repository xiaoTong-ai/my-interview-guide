import { useEffect, useState } from 'react';
import { avatarApi } from '../api/avatar';
import type { AvatarPlaybackEvent } from '../types/avatar';
const labels = { STARTED: '开始播放', COMPLETED: '播放结束', INTERRUPTED: '已打断', FAILED: '播放失败' };
export default function AvatarPlaybackTimeline({ sessionId }: { sessionId: number }) {
  const [events, setEvents] = useState<AvatarPlaybackEvent[]>([]);
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    avatarApi.timeline(sessionId).then(data => { if (active && Array.isArray(data)) { setEvents(data); setError(''); } })
      .catch(() => { if (active) setError('播放过程记录读取失败'); });
    return () => { active = false; };
  }, [sessionId, attempt]);
  if (!events.length && !error) return null;
  return <details className="my-4 rounded-xl border p-4"><summary>面试官播放过程记录</summary>
    <p className="my-2 text-xs text-slate-500">来自客户端播放事件；未记录不代表已播放。片段序号对应语音分段，不表示逐词字幕时间。</p>
    {error && <p role="alert">{error} <button onClick={() => setAttempt(n => n + 1)}>重试</button></p>}
    <ol className="max-h-72 space-y-2 overflow-auto text-sm">{events.map(e => <li key={e.id}>
      <strong>{labels[e.status]}</strong> · {e.fragmentIndex < 0 ? '完整音频' : `片段 ${e.fragmentIndex + 1}`} · {(e.playedMs / 1000).toFixed(1)} 秒
      <p className="text-slate-500">{e.text || '本轮提问文本不可用'}</p>
    </li>)}</ol>
  </details>;
}
