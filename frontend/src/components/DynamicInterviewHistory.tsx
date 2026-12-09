import { useEffect, useState } from 'react';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import type { DynamicSession } from '../types/dynamicInterview';
import { STYLE_LABELS } from './DynamicInterviewControls';

const EVENT_LABELS: Record<string, string> = {
  CREATE: '开始面试', ANSWER: '提交回答', PAUSE: '暂停', RESUME: '恢复', SKIP: '换题', END: '结束',
  STYLE: '切换风格', RETRY: '重新生成', REPEAT: '重复问题', ADVANCE: '推进主问题', COMPLETED: '完成面试', DISCONNECTED: '连接中断',
};
const CATEGORY_LABELS: Record<string, string> = { DETAIL: '细节核实', PRINCIPLE: '原理理解', TRADEOFF: '方案取舍', SCENARIO: '场景迁移' };

export default function DynamicInterviewHistory({ id }: { id: string }) {
  const [data, setData] = useState<DynamicSession | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    const controller = new AbortController();
    dynamicInterviewApi.get(id, controller.signal).then(setData).catch(err => {
      if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '追问依据读取失败');
    });
    return () => controller.abort();
  }, [id]);
  return <details className="mb-5 rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
    <summary className="cursor-pointer font-semibold">动态追问记录与依据</summary>
    {error && <p role="alert" className="mt-3 text-red-600">{error}</p>}
    {data?.questions.map(question => <article id={`dynamic-${question.id}`} key={question.id} className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-700">
      <p className="mb-2 text-xs text-slate-500">主问题 {question.mainNumber}{question.followUpRound ? ` · 追问 ${question.followUpRound}` : ''} · {STYLE_LABELS[question.style]} · {question.ruleVersion}</p>
      <p className="font-medium">{question.question}</p>
      {question.triggerQuestionId && <a href={`#dynamic-${question.triggerQuestionId}`} className="mt-2 inline-block text-xs text-primary-600">查看触发本次追问的回答</a>}
      {question.evidence && <blockquote className="mt-2 border-l-2 border-primary-300 pl-3 text-sm text-slate-500">依据原文：{question.evidence}</blockquote>}
      {question.reason && <p className="mt-2 text-sm text-slate-500">追问原因：{question.reason}</p>}
      {question.decisionType && <p className="mt-2 text-xs text-slate-500">追问类型：{CATEGORY_LABELS[question.decisionType] ?? question.decisionType}</p>}
      <p className="mt-3 whitespace-pre-wrap text-sm">{question.answer ?? (question.status === 'SKIPPED' ? '已跳过，未提交回答' : '未提交回答')}</p>
    </article>)}
    {data && <details className="mt-4 text-sm text-slate-500"><summary>面试操作记录</summary>
      {data.events.map((event, index) => <p key={index} className="mt-1">{new Date(event.createdAt).toLocaleString()} · {EVENT_LABELS[event.action] ?? event.action}
        {['STYLE', 'ADVANCE', 'COMPLETED', 'DISCONNECTED'].includes(event.action) && ` · ${STYLE_LABELS[event.detail as keyof typeof STYLE_LABELS] ?? event.detail}`}</p>)}
    </details>}
  </details>;
}
