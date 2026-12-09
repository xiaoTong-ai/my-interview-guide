import { useEffect, useState } from 'react';
import { Clock, Pause, Play, SkipForward, RotateCcw, Volume2 } from 'lucide-react';
import type { DynamicAction, DynamicSession, InterviewerStyle } from '../types/dynamicInterview';
import ConfirmDialog from './ConfirmDialog';

export const STYLE_LABELS: Record<InterviewerStyle, string> = {
  GUIDED: '引导型', STANDARD: '标准型', CHALLENGING: '挑战型',
};
export default function DynamicInterviewControls({ data, busy, receivedAt, control, onRepeat }: {
  data: DynamicSession; busy: boolean; receivedAt: number;
  control: (action: DynamicAction, style?: InterviewerStyle) => Promise<void>;
  onRepeat?: () => void;
}) {
  const [now, setNow] = useState(Date.now());
  const [confirm, setConfirm] = useState<'END' | 'SKIP' | null>(null);
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer); }, []);
  const running = ['ACTIVE', 'DECIDING', 'FAILED', 'GRACE'].includes(data.state);
  const elapsed = running ? Math.max(0, Math.floor((now - receivedAt) / 1000)) : 0;
  const seconds = Math.max(0, (data.state === 'GRACE' ? data.graceSeconds : data.remainingSeconds) - elapsed);
  const current = data.questions.find(question => question.id === data.currentQuestionId);
  const closed = data.state === 'COMPLETED';
  return <section aria-label="动态面试控制" className="mb-5 rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <div className="text-sm text-slate-600 dark:text-slate-300">
        <strong className="text-slate-900 dark:text-white">主问题 {data.mainNumber} / {data.mainTotal}</strong>
        <span className="ml-3">本题追问 {current?.followUpRound ?? 0} / {data.maxFollowUps}</span>
        <span className="ml-3">已提交 {data.questions.filter(question => question.answer != null).length} 次</span>
      </div>
      <span className="flex items-center gap-1 text-sm"><Clock className="h-4 w-4" />
        {closed ? '已结束' : data.state === 'PAUSED' ? '计时已暂停' : data.state === 'GRACE' ? '当前回答提交宽限' : '剩余有效时间'}
        {!closed && ` ${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`}
      </span>
    </div>
    {!closed && <div className="mt-4 flex flex-wrap items-center gap-3 text-sm">
      <label>面试官风格
        <select aria-label="面试官风格" value={data.style} disabled={busy}
          onChange={event => void control('STYLE', event.target.value as InterviewerStyle)}
          className="ml-2 rounded-lg border border-slate-200 bg-white p-2 dark:border-slate-600 dark:bg-slate-700">
          {Object.entries(STYLE_LABELS).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
        </select>
      </label>
      {data.state === 'PAUSED' ? <button disabled={busy} onClick={() => void control('RESUME')} className="flex items-center gap-1 text-primary-600"><Play className="h-4 w-4" />恢复面试</button>
        : data.state !== 'GRACE' && <button disabled={busy} onClick={() => void control('PAUSE')} className="flex items-center gap-1"><Pause className="h-4 w-4" />暂停</button>}
      {onRepeat && ['ACTIVE', 'GRACE'].includes(data.state) && <button disabled={busy} onClick={onRepeat} className="flex items-center gap-1"><Volume2 className="h-4 w-4" />重复问题</button>}
      {!['PAUSED', 'GRACE'].includes(data.state) && <button disabled={busy} onClick={() => setConfirm('SKIP')} className="flex items-center gap-1"><SkipForward className="h-4 w-4" />下一主问题</button>}
      {data.state === 'FAILED' && <button disabled={busy} onClick={() => void control('RETRY')} className="flex items-center gap-1 text-primary-600"><RotateCcw className="h-4 w-4" />重试生成</button>}
      <button disabled={busy} onClick={() => setConfirm('END')} className="ml-auto text-red-600">结束面试</button>
    </div>}
    {data.state === 'DECIDING' && <p role="status" className="mt-3 text-sm text-primary-600">回答已保存，正在决定下一步提问…</p>}
    {data.state === 'GRACE' && <p role="status" className="mt-3 text-sm text-amber-600">面试时间已到，不再新增问题。请在宽限时间内提交当前回答。</p>}
    {data.error && <p role="alert" className="mt-3 text-sm text-red-600">{data.error}</p>}
    <ConfirmDialog open={confirm !== null} title={confirm === 'END' ? '结束动态面试' : '进入下一主问题'}
      message={confirm === 'END' ? '已保存的回答会进入评估，尚未提交的输入不会作为正式回答。' : '当前未提交的输入不会作为正式回答；正在生成的追问将失效。'}
      onCancel={() => setConfirm(null)} onConfirm={() => { const action = confirm; setConfirm(null); if (action) void control(action); }} loading={busy} />
  </section>;
}
