import { useEffect, useState } from 'react';
import { recordingApi } from '../api/recording';
import type { TextTimeline } from '../types/recording';
import { formatDateTime } from '../utils/date';

export default function TextInterviewTimeline({ sessionId }: { sessionId: string }) {
  const [data, setData] = useState<TextTimeline | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    const controller = new AbortController();
    setData(null);
    setError('');
    recordingApi.textTimeline(sessionId, controller.signal).then(setData).catch(err => {
      if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '问答记录读取失败');
    });
    return () => controller.abort();
  }, [sessionId]);
  return <details className="mb-6 rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
    <summary className="cursor-pointer font-medium text-slate-800 dark:text-white">原始问答记录</summary>
    {error && <p role="alert" className="mt-3 text-red-600">{error}</p>}
    {!data && !error && <p className="mt-3 text-slate-500">正在读取记录…</p>}
    {data && <><p className="mt-3 text-xs text-slate-500">{data.configSnapshot}</p>
      {data.questions.map(item => <article key={item.questionIndex} id={`text-question-${item.questionIndex}`} className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-700">
        <p className="mb-2 text-xs text-slate-500">第 {item.questionIndex + 1} 题{item.followUp ? ' · 追问' : ''} · {item.status === 'SUBMITTED' ? '已提交' : item.status === 'SKIPPED' ? '已跳过' : '未作答'}
          {item.submittedAt && ` · ${formatDateTime(item.submittedAt)}`}</p>
        {item.parentQuestionIndex != null && <a href={`#text-question-${item.parentQuestionIndex}`} className="mb-2 inline-block text-xs text-primary-600">查看主问题</a>}
        <p className="whitespace-pre-wrap font-medium">{item.question}</p>
        <p className="mt-2 whitespace-pre-wrap text-slate-600 dark:text-slate-300">{item.answer || '未提交回答'}</p>
      </article>)}</>}
  </details>;
}
