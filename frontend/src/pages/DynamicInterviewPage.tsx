import { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { Send, Loader2 } from 'lucide-react';
import { useDynamicSession } from '../hooks/useDynamicSession';
import DynamicInterviewControls from '../components/DynamicInterviewControls';

export default function DynamicInterviewPage() {
  const { id } = useParams<{ id: string }>();
  const { data, error, busy, receivedAt, control, submit } = useDynamicSession(id);
  const [answer, setAnswer] = useState('');
  const navigate = useNavigate();
  const current = data?.questions.find(question => question.id === data.currentQuestionId);
  useEffect(() => { setAnswer(''); }, [current?.id]);
  useEffect(() => { if (current?.answer != null) setAnswer(''); }, [current?.answer]);
  useEffect(() => { if (data?.state === 'COMPLETED') navigate('/interviews', { replace: true }); }, [data?.state, navigate]);
  useEffect(() => {
    if (data?.voiceSessionId != null) navigate('/voice-interview', { replace: true, state: { voiceSessionId: data.voiceSessionId } });
  }, [data?.voiceSessionId, navigate]);
  const canAnswer = !!current && current.answer == null && !busy && ['ACTIVE', 'GRACE'].includes(data?.state ?? '');
  return <div className="mx-auto max-w-4xl pb-10">
    <div className="mb-5 flex items-center justify-between"><h1 className="app-page-title font-semibold">动态模拟面试</h1><Link to="/interviews" className="text-sm text-slate-500">面试记录</Link></div>
    {error && <p role="alert" className="mb-4 rounded-xl bg-red-50 p-3 text-red-700">{error}</p>}
    {!data && !error && <Loader2 className="mx-auto h-8 w-8 animate-spin" />}
    {data && <>
      <DynamicInterviewControls data={data} busy={busy} receivedAt={receivedAt} control={control} />
      <div className="space-y-4">
        {data.questions.map(question => <article key={question.id} className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
          <p className="mb-2 text-xs text-primary-600">主问题 {question.mainNumber}{question.followUpRound > 0 ? ` · 追问 ${question.followUpRound}` : ''}</p>
          <p className="whitespace-pre-wrap font-medium leading-7">{question.question}</p>
          {question.answer != null && <p className="mt-4 whitespace-pre-wrap rounded-xl bg-primary-50 p-4 text-slate-700">{question.answer}</p>}
          {question.status === 'SKIPPED' && <p className="mt-2 text-xs text-slate-400">已跳过</p>}
        </article>)}
      </div>
      <form className="sticky bottom-0 mt-5 rounded-xl border border-slate-200 bg-white p-4 shadow-sm dark:border-slate-700 dark:bg-slate-800"
        onSubmit={event => { event.preventDefault(); if (canAnswer && answer.trim()) void submit(answer); }}>
        <label htmlFor="dynamic-answer" className="mb-2 block text-sm font-medium">当前问题的回答</label>
        <textarea id="dynamic-answer" value={answer} onChange={event => setAnswer(event.target.value)} disabled={!canAnswer}
          maxLength={20000} rows={4} placeholder={data.state === 'PAUSED' ? '恢复面试后继续作答' : '输入回答，提交后由面试官决定下一步提问'}
          className="w-full rounded-xl border border-slate-200 bg-transparent p-3 disabled:opacity-60 dark:border-slate-600"
          onKeyDown={event => { if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) { event.preventDefault(); if (canAnswer && answer.trim()) void submit(answer); } }} />
        <button disabled={!canAnswer || !answer.trim()} className="mt-3 flex items-center gap-2 rounded-full bg-primary-600 px-5 py-2.5 text-white disabled:opacity-50"><Send className="h-4 w-4" />提交回答</button>
      </form>
    </>}
  </div>;
}
