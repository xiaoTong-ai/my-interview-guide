import { useCallback, useEffect, useState } from 'react';
import { videoApi } from '../api/video';
import { videoQueue } from '../utils/videoQueue';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import type { VideoSegment, VideoTimeline } from '../types/video';
import type { DynamicQuestion } from '../types/dynamicInterview';
import ConfirmDialog from './ConfirmDialog';

const labels: Record<string, string> = { AWAITING_UPLOAD: '未确认上传，可能缺少画面', PENDING: '归档中', SAVED: '已保存', FAILED: '归档失败', DELETE_PENDING: '已撤销访问，清理中', DELETED: '视频已删除' };

function SegmentPlayer({ sessionId, segment, refresh }: { sessionId: number; segment: VideoSegment; refresh: () => void }) {
  const [url, setUrl] = useState(''), [error, setError] = useState(''), [busy, setBusy] = useState(false);
  useEffect(() => { setUrl(''); }, [segment.status]);
  useEffect(() => () => { if (url) URL.revokeObjectURL(url); }, [url]);
  const play = async () => {
    setBusy(true); setError('');
    try { const blob = await videoApi.media(sessionId, segment.id); setUrl(URL.createObjectURL(blob)); }
    catch (err) { setError(err instanceof Error ? err.message : '视频不可播放'); }
    finally { setBusy(false); }
  };
  const retry = async () => {
    setBusy(true); setError('');
    try { await videoApi.retry(sessionId, segment.id); refresh(); }
    catch (err) { setError(err instanceof Error ? err.message : '补传失败'); }
    finally { setBusy(false); }
  };
  return <div className="mt-3 rounded-xl border border-slate-200 p-3 dark:border-slate-700">
    <p className="text-xs text-slate-500">片段 · {(segment.durationMs / 1000).toFixed(1)} 秒 · {labels[segment.status] ?? segment.status} · {segment.cameraEnabled ? '摄像头开启' : '摄像头关闭，画面可能为黑屏'}</p>
    {segment.status === 'SAVED' && !url && <button disabled={busy} onClick={() => void play()} className="mt-2 text-sm text-primary-600">{busy ? '读取中…' : '播放本题视频片段'}</button>}
    {url && segment.status === 'SAVED' && <video aria-label="回答视频" src={url} controls playsInline preload="metadata" className="mt-2 max-h-96 w-full rounded-lg bg-black" />}
    {['FAILED', 'AWAITING_UPLOAD'].includes(segment.status) && <button disabled={busy} onClick={() => void retry()} className="mt-2 text-sm text-primary-600">重试服务器归档</button>}
    {(error || segment.error) && <p role="alert" className="mt-2 text-sm text-amber-700">{error || segment.error}</p>}
  </div>;
}

export default function VideoRecordingTimeline({ sessionId, ended }: { sessionId: number; ended: boolean }) {
  const [data, setData] = useState<VideoTimeline>(), [questions, setQuestions] = useState<DynamicQuestion[]>([]);
  const [error, setError] = useState(''), [confirm, setConfirm] = useState(false), [busy, setBusy] = useState(false);
  const [localCount, setLocalCount] = useState(0);
  const load = useCallback(async () => {
    try {
      const [timeline, dynamic] = await Promise.all([videoApi.timeline(sessionId), dynamicInterviewApi.voice(sessionId)]);
      setData(timeline); setQuestions(dynamic?.questions ?? []); setError('');
      setLocalCount((await videoQueue.list(sessionId)).length);
    } catch (err) { setError(err instanceof Error ? err.message : '视频记录读取失败'); }
  }, [sessionId]);
  useEffect(() => { void load(); const timer = setInterval(() => void load(), 5000); return () => clearInterval(timer); }, [load]);
  const transfer = async () => {
    setBusy(true);
    try {
      for (const row of await videoQueue.list(sessionId)) {
        await videoApi.reserve(sessionId, row.metadata); await videoApi.upload(sessionId, row.id, row.blob); await videoQueue.remove(row.id);
      }
      await load();
    } catch (err) { setError(err instanceof Error ? err.message : '补传失败'); }
    finally { setBusy(false); }
  };
  const remove = async () => {
    setBusy(true);
    try {
      await videoApi.remove(sessionId);
      for (const row of await videoQueue.list(sessionId)) await videoQueue.remove(row.id);
      setConfirm(false); await load();
    } catch (err) { setError(err instanceof Error ? err.message : '删除视频失败'); }
    finally { setBusy(false); }
  };
  if (data && !data.video) return null;
  return <section aria-label="逐题视频回放" className="mb-6 rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
    <div className="flex flex-wrap items-center justify-between gap-3"><h2 className="font-semibold">逐题视频回放</h2>
      {ended && data?.video && !data.mediaDeleted && <button disabled={busy} onClick={() => setConfirm(true)} className="text-sm text-red-600">删除本场视频</button>}</div>
    {error && <p role="alert" className="mt-3 text-sm text-amber-700">{error} <button onClick={() => void load()}>刷新重试</button></p>}
    {data?.mediaDeleted ? <p className="mt-3 text-sm text-slate-500">视频访问已撤销，后台清理中；问答文字与复盘仍保留。</p> : <>
      <p className="mt-3 text-xs leading-6 text-slate-500">默认保存 {data?.retentionDays ?? 30} 天。仅展示已确认片段；未上传、设备中断或突然关闭页面的画面可能缺失。内容评估不使用表情、人格或情绪判断。请自行检查光线、取景和声音。</p>
      {localCount > 0 && <button disabled={busy} onClick={() => void transfer()} className="mt-3 text-sm text-primary-600">补传本浏览器保留的 {localCount} 个片段</button>}
      {questions.map(question => {
        const clips = data?.segments.filter(segment => segment.questionId === question.id) ?? [];
        return <article key={question.id} id={`video-question-${question.id}`} className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-700">
          <h3 className="whitespace-pre-wrap text-sm font-semibold">{question.followUpRound ? '追问' : '主问题'}：{question.question}</h3>
          <a href={`#video-caption-${question.id}`} className="mt-2 inline-block text-xs text-primary-600">定位本题文字</a>
          <p id={`video-caption-${question.id}`} className="mt-2 whitespace-pre-wrap text-sm leading-7 text-slate-500">{question.answer || '没有已确认提交的回答；视频可能来自未提交或中断的作答。'}</p>
          {clips.map(segment => <SegmentPlayer key={segment.id} sessionId={sessionId} segment={segment} refresh={() => void load()} />)}
          {!clips.length && <p className="mt-2 text-xs text-amber-700">本题暂无已确认视频，不能恢复未保存画面。</p>}
        </article>;
      })}
    </>}
    <ConfirmDialog open={confirm} title="删除本场视频" message="视频删除后无法恢复，文字、录音及评估报告仍保留。" confirmText="确定删除" confirmVariant="danger" loading={busy} onConfirm={() => void remove()} onCancel={() => setConfirm(false)} />
  </section>;
}
