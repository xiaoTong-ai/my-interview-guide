import { useEffect, useRef, useState } from 'react';
import type { PracticeAttempt } from '../types/practice';
import type { ReviewSource } from '../types/review';
import { practiceApi } from '../api/practice';
import { attemptStatuses } from '../constants/practice';
import { formatDateTime } from '../utils/date';
import PracticeAudio from './PracticeAudio';

export default function PracticeAttemptCard({ attempt, number, busy, retry }: { attempt: PracticeAttempt; number: number; busy: boolean; retry: (id: string) => void }) {
  const [source, setSource] = useState<ReviewSource | null>(null), [error, setError] = useState('');
  const alive = useRef(true);
  useEffect(() => { alive.current = true; return () => { alive.current = false; }; }, []);
  const open = async (index: number) => {
    setError(''); setSource(null);
    try { const value = await practiceApi.sources(attempt.id, index); if (alive.current) setSource(value); }
    catch (err) { if (alive.current) setError(err instanceof Error ? err.message : '资料读取失败'); }
  };
  const canRetry = attempt.status === 'FAILED' || attempt.status === 'PARTIAL' && !attempt.analysis?.content;
  return <article className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800" id={`attempt-${attempt.id}`}>
    <div className="flex flex-wrap items-center gap-3 text-sm"><h3 className="font-semibold">第 {number} 次练习 · {attempt.mode === 'VOICE' ? '语音作答' : '文字作答'}</h3><span className="text-slate-500">{attemptStatuses[attempt.status] ?? attempt.status}</span><time className="ml-auto text-xs text-slate-500">{formatDateTime(attempt.submittedAt ?? attempt.createdAt)}</time></div>
    <p className="mt-3 whitespace-pre-wrap rounded-xl bg-slate-50 p-4 text-sm leading-7 dark:bg-slate-900/40">{attempt.answer}</p>
    {attempt.originalTranscript && attempt.originalTranscript !== attempt.answer && <details className="mt-3 text-sm text-slate-500"><summary className="cursor-pointer">原始语音转写</summary><p className="mt-2 whitespace-pre-wrap">{attempt.originalTranscript}</p></details>}
    {attempt.mode === 'VOICE' && <><p className="mt-3 text-xs text-slate-500">录音：{attempt.audioStatus === 'SAVED' ? `已保存 ${(attempt.audioDurationMs / 1000).toFixed(1)} 秒` : attempt.audioStatus === 'DELETED' ? '已删除' : '暂不可用'} · 转写：{attempt.asrStatus === 'COMPLETED' ? '完成' : attempt.asrStatus === 'PARTIAL' ? '部分可用，请核对' : '未完整识别，可查看已提交文字'}</p>{attempt.audioStatus === 'SAVED' && <PracticeAudio attemptId={attempt.id} />}</>}
    {attempt.error && <p role="alert" className="mt-3 text-sm text-amber-700 dark:text-amber-400">{attempt.error}</p>}
    {canRetry && <button disabled={busy} onClick={() => retry(attempt.id)} className="mt-3 text-sm text-primary-600">重试本次评估</button>}
    {attempt.analysis?.content && <section className="mt-4"><h4 className="font-medium">内容评估 <span className="ml-2 text-primary-600">{attempt.analysis.content.score} 分</span></h4><p className="mt-2 whitespace-pre-wrap text-sm leading-7">{attempt.analysis.content.summary}</p>
      {[...attempt.analysis.content.strengths, ...attempt.analysis.content.weaknesses].map((finding, i) => <div key={i} className="mt-3 rounded-xl bg-slate-50 p-3 text-sm dark:bg-slate-900/40"><p className="font-medium">{finding.category}</p>{finding.quote && <blockquote className="mt-2 border-l-2 border-primary-300 pl-3">原文：{finding.quote}</blockquote>}{finding.missingPoint && <p className="mt-2 text-amber-700 dark:text-amber-400">待补充：{finding.missingPoint}</p>}<p className="mt-2 leading-6">{finding.suggestion}</p></div>)}
    </section>}
    {attempt.analysis && !attempt.analysis.content && <p className="mt-3 text-sm text-slate-500">暂无可靠评分，不计为零分，也不会自动标记为已掌握。</p>}
    {attempt.mode === 'VOICE' && attempt.analysis?.speech && <p className="mt-3 text-xs leading-6 text-slate-500">整段语速：{attempt.analysis.speech.charactersPerMinute == null ? '不可评估' : `${attempt.analysis.speech.charactersPerMinute} 字/分钟`}。{attempt.analysis.speech.note}</p>}
    {attempt.comparison && <section className="mt-4 border-t border-slate-100 pt-4 dark:border-slate-700"><h4 className="font-medium">与原始或首次有效回答对比（AI 分析）</h4><p className="mt-2 text-xs text-slate-500">{attempt.comparison.note}</p>
      {[['已补齐', attempt.comparison.resolved], ['仍待改进', attempt.comparison.remaining]] .map(([label, points]) => <div key={String(label)} className="mt-3"><h5 className="text-sm font-medium">{String(label)}</h5>{(points as typeof attempt.comparison.resolved).map((point, i) => <div key={i} className="mt-2 text-sm leading-7"><p>{point.point}</p>{point.previousQuote && <p className="text-slate-500">之前：“{point.previousQuote}”</p>}{point.currentQuote && <p className="text-primary-600">本次：“{point.currentQuote}”</p>}</div>)}</div>)}
    </section>}
    {attempt.comparisonStatus === 'FAILED' && <p className="mt-3 text-xs text-amber-600">本次对比未完成或依据不足；不影响已保存的回答和评分。</p>}
    {attempt.comparisonStatus === 'NO_WEAK_POINTS' && <p className="mt-3 text-xs text-slate-500">参考回答没有已记录的薄弱点，本次不生成补齐判断。</p>}
    {attempt.analysis && <section className="mt-4"><h4 className="text-sm font-medium">本次学习资料</h4><p className="mt-1 text-xs text-slate-500">{attempt.analysis.materialsNote}</p>{attempt.analysis.sources.map((item, index) => <button key={`${item.chunkId}-${index}`} disabled={!item.available} onClick={() => void open(index)} className="mt-2 mr-4 text-sm text-primary-600 disabled:text-slate-400">{item.documentName}{item.available ? ' · 查看原文' : ' · 已失效'}</button>)}</section>}
    {source && <div role="region" aria-label="练习资料原文" className="mt-3 whitespace-pre-wrap rounded-xl bg-primary-50 p-4 text-sm leading-7 dark:bg-primary-950/30">{source.available ? source.excerpt : source.reason}</div>}
    {error && <p role="alert" className="mt-3 text-sm text-red-600">{error}</p>}
    <p className="mt-4 text-xs text-slate-400">{attempt.provider ?? '模型未确定'} / {attempt.model ?? '—'} · {attempt.ruleVersion ?? '待评估'}</p>
  </article>;
}
