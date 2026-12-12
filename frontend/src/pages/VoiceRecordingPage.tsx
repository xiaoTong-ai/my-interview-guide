import AvatarPlaybackTimeline from '../components/AvatarPlaybackTimeline';
import DynamicInterviewHistory from '../components/DynamicInterviewHistory';
import VideoRecordingTimeline from '../components/VideoRecordingTimeline';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, FileText, Loader2, Mic, RefreshCw, Trash2 } from 'lucide-react';
import { recordingApi } from '../api/recording';
import { voiceInterviewApi, type InterviewMessage } from '../api/voiceInterview';
import type { RecordingTimeline } from '../types/recording';
import RecordingTurnAudio from '../components/RecordingTurnAudio';
import ConfirmDialog from '../components/ConfirmDialog';
import { ROUTES } from '../constants/routes';
import { formatDateTime } from '../utils/date';

const archiveLabels: Record<string, string> = {
  SAVED: '录音已保存', PENDING: '录音保存中', PARTIAL: '录音部分保存',
  FAILED: '录音保存失败', DELETED: '录音已删除', NONE: '未保存录音',
};
const turnLabels: Record<string, string> = {
  SUBMITTED: '已提交', GENERATED: '已生成', RECORDING: '进行中', INTERRUPTED: '已中断',
  PENDING_SUBMISSION: '提交尚未确认',
};

export default function VoiceRecordingPage() {
  const { sessionId: value } = useParams<{ sessionId: string }>();
  const sessionId = Number(value);
  const [timeline, setTimeline] = useState<RecordingTimeline | null>(null);
  const [legacy, setLegacy] = useState<InterviewMessage[]>([]);
  const [dynamicId, setDynamicId] = useState<string>();
  const [dynamicError, setDynamicError] = useState('');
  useEffect(() => {
    let active = true;
    setDynamicId(undefined);
    dynamicInterviewApi.voice(sessionId).then(data => { if (active) { setDynamicId(data?.id); setDynamicError(''); } })
      .catch(err => { if (active) setDynamicError(err instanceof Error ? err.message : '读取动态追问依据失败，请刷新重试'); });
    return () => { active = false; };
  }, [sessionId]);
  const [ended, setEnded] = useState(false);
  const [error, setError] = useState('');
  const [refreshing, setRefreshing] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [deleting, setDeleting] = useState(false);

  const load = useCallback(async (signal?: AbortSignal) => {
    if (!Number.isSafeInteger(sessionId) || sessionId <= 0) {
      setError('面试记录地址无效');
      return;
    }
    setRefreshing(true);
    try {
      const [data, session] = await Promise.all([
        recordingApi.timeline(sessionId, signal), voiceInterviewApi.getSession(sessionId),
      ]);
      if (signal?.aborted) return;
      setTimeline(data);
      setEnded(['COMPLETED', 'ENDED'].includes(session.status));
      if (data.legacy) {
        const messages = await voiceInterviewApi.getMessages(sessionId);
        if (!signal?.aborted) setLegacy(messages);
      }
      setError('');
    } catch (err) {
      if (!signal?.aborted) setError(err instanceof Error ? err.message : '读取问答记录失败');
    } finally { if (!signal?.aborted) setRefreshing(false); }
  }, [sessionId]);

  useEffect(() => {
    const controller = new AbortController();
    setTimeline(null);
    setLegacy([]);
    void load(controller.signal);
    return () => controller.abort();
  }, [load]);
  useEffect(() => {
    if (!timeline || (ended && !timeline.turns.some(t => t.archiveStatus === 'PENDING'))) return;
    const controller = new AbortController();
    const timer = setTimeout(() => void load(controller.signal), 5000);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [timeline, ended, load]);

  const deleteMedia = async () => {
    setDeleting(true);
    try {
      await recordingApi.deleteMedia(sessionId);
      setConfirm(false);
      await load();
    } catch (err) { setError(err instanceof Error ? err.message : '删除录音失败'); }
    finally { setDeleting(false); }
  };

  return <div className="mx-auto max-w-5xl pb-12">
    {dynamicError && <p role="alert" className="mb-3 text-sm text-red-600">{dynamicError}</p>}
    {dynamicId && <DynamicInterviewHistory id={dynamicId} />}
    <AvatarPlaybackTimeline sessionId={sessionId} /><VideoRecordingTimeline sessionId={sessionId} ended={ended} />
    <div className="mb-6 flex flex-wrap items-center justify-between gap-4">
      <div className="flex items-center gap-3">
        <Link to="/interviews" aria-label="返回面试记录" className="rounded-lg p-2 hover:bg-slate-100 dark:hover:bg-slate-700"><ArrowLeft className="h-5 w-5" /></Link>
        <div><h1 className="app-page-title font-semibold text-slate-900 dark:text-white">面试问答与录音</h1>
          <p className="mt-1 text-sm text-slate-500">语音面试 #{value}</p></div>
      </div>
      <div className="flex flex-wrap items-center gap-3 text-sm">
        <button onClick={() => void load()} disabled={refreshing} className="flex items-center gap-1 disabled:opacity-50"><RefreshCw className={`h-4 w-4 ${refreshing ? 'animate-spin' : ''}`} />刷新</button>
        <Link to={ROUTES.voiceEvaluation(sessionId)} className="flex items-center gap-1 text-primary-600"><FileText className="h-4 w-4" />评估报告</Link>
        <Link to={ROUTES.interviewReview('VOICE', sessionId)} className="text-primary-600">逐题复盘与学习资料</Link>
        {ended && timeline?.turns.some(t => t.clips.length > 0 && t.archiveStatus !== 'DELETED') &&
          <button onClick={() => setConfirm(true)} className="flex items-center gap-1 text-red-600"><Trash2 className="h-4 w-4" />删除录音</button>}
      </div>
    </div>
    {error && <div role="alert" className="mb-4 rounded-xl bg-red-50 p-4 text-red-700">{error}</div>}
    {!timeline && refreshing && <Loader2 aria-label="读取记录中" className="mx-auto h-8 w-8 animate-spin text-primary-500" />}
    {timeline?.turns[0]?.configSnapshot && <p className="mb-5 text-sm text-slate-500">{timeline.turns[0].configSnapshot}</p>}
    <div className="space-y-4">
      {timeline?.turns.map(turn => <article key={turn.id} id={`turn-${turn.id}`}
        className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
        <div className="mb-3 flex flex-wrap items-center gap-2 text-sm">
          <span className={`rounded-full px-3 py-1 font-medium ${turn.speaker === 'AI' ? 'bg-primary-50 text-primary-700' : 'bg-primary-50 text-primary-700'}`}>
            {turn.speaker === 'AI' ? '面试官' : '我的回答'}</span>
          <span className="text-slate-500">{turnLabels[turn.status] ?? turn.status}</span>
          <time className="ml-auto text-xs text-slate-400">{formatDateTime(turn.startedAt)}{turn.endedAt ? ` — ${formatDateTime(turn.endedAt)}` : ''}</time>
        </div>
        {turn.parentTurnId && <a href={`#turn-${turn.parentTurnId}`} className="mb-2 inline-block text-xs text-primary-600">查看关联的上一轮内容</a>}
        <p className="whitespace-pre-wrap leading-7 text-slate-800 dark:text-slate-100">{turn.submittedText || turn.originalText || '此片段未保存文字内容'}</p>
        {turn.originalText && turn.submittedText && turn.originalText !== turn.submittedText && <details className="mt-3 text-sm text-slate-500">
          <summary className="cursor-pointer">原始语音识别文本</summary><p className="mt-2 whitespace-pre-wrap">{turn.originalText}</p></details>}
        <div className="mt-4 flex items-center gap-1.5 text-xs text-slate-500"><Mic className="h-3.5 w-3.5" />{archiveLabels[turn.archiveStatus] ?? turn.archiveStatus}</div>
        {turn.speaker === 'AI' && <div className="mt-2 text-xs text-slate-400">
          {turn.playbackStatus === 'COMPLETED' ? '已播放完成' : turn.playbackStatus === 'INTERRUPTED' ? '播放已中断' : turn.playbackStatus === 'FAILED' ? '播放失败' : '尚未确认完整播放'}<details className="mt-1"><summary className="cursor-pointer">播放状态来源</summary><span>以上状态来自面试时浏览器上报的播放事件，不代表服务端独立验证了完整收听。</span></details>
        </div>}
        {turn.error && <p className="mt-2 text-sm text-amber-600">{turn.error}</p>}
        {turn.archiveStatus !== 'DELETED' && <RecordingTurnAudio sessionId={sessionId} clips={turn.clips} onRefresh={() => void load()} />}
      </article>)}
      {timeline?.legacy && <div className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
        <p className="mb-4 text-sm text-amber-600">该记录未保存录音。以下为已有文字记录。</p>
        {legacy.map(message => <article key={message.id} className="space-y-2 border-t border-slate-100 py-4 dark:border-slate-700">
          {message.aiGeneratedText && <p className="whitespace-pre-wrap"><strong>面试官：</strong>{message.aiGeneratedText}</p>}
          {message.userRecognizedText && <p className="whitespace-pre-wrap"><strong>我的回答：</strong>{message.userRecognizedText}</p>}
        </article>)}
        {!legacy.length && <p className="text-slate-500">暂无已保存的问答内容。</p>}
      </div>}
    </div>
    <ConfirmDialog open={confirm} title="删除本场面试录音" message="删除后无法恢复。问答文字和评估报告将保留。" confirmText="确定删除" confirmVariant="danger"
      loading={deleting} onConfirm={() => void deleteMedia()} onCancel={() => { if (!deleting) setConfirm(false); }} />
  </div>;
}
