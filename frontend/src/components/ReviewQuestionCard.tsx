import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { BookOpen, Loader2, Mic, RefreshCw } from 'lucide-react';
import { reviewApi } from '../api/review';
import { knowledgeBaseApi } from '../api/knowledgebase';
import type { ReviewFinding, ReviewKind, ReviewQuestion, ReviewSource, ReviewVersion } from '../types/review';
import { ROUTES } from '../constants/routes';
import { formatDateTime } from '../utils/date';
import CollectQuestionButton from './CollectQuestionButton';

const labels: Record<string, string> = { PENDING: '等待分析', PROCESSING: '分析中', COMPLETED: '已完成', PARTIAL: '部分可用', FAILED: '分析失败' };
const duration = (ms: number | null) => ms == null ? '不可评估' : `${(ms / 1000).toFixed(1)} 秒`;

function Findings({ items }: { items: ReviewFinding[] }) {
  return <div className="space-y-3">{items.map((item, index) => <div key={index} className="rounded-xl bg-slate-50 p-4 dark:bg-slate-900/40">
    <p className="font-medium">{item.category}</p>
    {item.quote && <blockquote className="mt-2 whitespace-pre-wrap border-l-2 border-primary-300 pl-3 text-sm text-slate-600 dark:text-slate-300">原文：{item.quote}</blockquote>}
    {item.missingPoint && <p className="mt-2 text-sm text-amber-700 dark:text-amber-400">待补充的考察点：{item.missingPoint}</p>}
    <p className="mt-2 whitespace-pre-wrap text-sm leading-6">{item.suggestion}</p>
  </div>)}</div>;
}

export default function ReviewQuestionCard({ question, versions, kind, sessionId, busy, evaluate }: {
  question: ReviewQuestion; versions: ReviewVersion[]; kind: ReviewKind; sessionId: string;
  busy: boolean; evaluate: (key: string, corrected?: string) => Promise<void>;
}) {
  const [selected, setSelected] = useState('');
  const [correcting, setCorrecting] = useState(false);
  const [transcript, setTranscript] = useState(question.answer ?? '');
  const [source, setSource] = useState<ReviewSource | null>(null);
  const [sourceError, setSourceError] = useState('');
  const [opening, setOpening] = useState(false);
  const sourceGeneration = useRef(0);
  const version = versions.find(v => v.id === selected) ?? versions[0];
  const analysis = version?.analysis;
  const pending = versions.some(v => ['PENDING', 'PROCESSING'].includes(v.status));
  useEffect(() => {
    sourceGeneration.current++;
    setSource(null); setSourceError(''); setOpening(false);
    return () => { sourceGeneration.current++; };
  }, [version?.id]);
  const openSource = async (index: number) => {
    const generation = ++sourceGeneration.current;
    setOpening(true); setSourceError(''); setSource(null);
    try {
      const result = await reviewApi.source(version.id, index);
      if (generation === sourceGeneration.current) setSource(result);
    }
    catch (error) { if (generation === sourceGeneration.current) setSourceError(error instanceof Error ? error.message : '资料暂不可访问'); }
    finally { if (generation === sourceGeneration.current) setOpening(false); }
  };
  const latestPrior = versions.find(v => v.id !== version?.id && v.version < (version?.version ?? 0) && v.analysis?.content);
  const downloadSource = async () => {
    if (!source?.available) return;
    setOpening(true); setSourceError('');
    try {
      const blob = await knowledgeBaseApi.downloadKnowledgeBase(source.knowledgeBaseId);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url; anchor.download = source.documentName;
      anchor.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (error) { setSourceError(error instanceof Error ? error.message : '下载资料失败'); }
    finally { setOpening(false); }
  };
  const comparable = latestPrior && latestPrior.model === version?.model && latestPrior.provider === version?.provider
    && latestPrior.ruleVersion === version?.ruleVersion;
  return <article id={`review-question-${question.key}`} className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
    <div className="mb-3 flex flex-wrap items-center gap-3">
      <span className="text-sm font-medium text-primary-600">第 {question.index + 1} 题{question.parentKey ? ' · 追问' : ''}</span>
      {question.category && <span className="text-xs text-slate-500">{question.category}</span>}
      {version && <span className="ml-auto text-xs text-slate-500">{labels[version.status] ?? version.status}</span>}
    </div>
    {question.parentKey && <a href={`#review-question-${question.parentKey}`} className="mb-3 inline-block text-xs text-primary-600">查看主问题</a>}
    <h2 className="whitespace-pre-wrap font-semibold leading-7">{question.question || '未保存可靠的问题文字'}</h2>
    <details className="mt-4 rounded-xl bg-slate-50 p-4 dark:bg-slate-900/40" open>
      <summary className="cursor-pointer text-sm font-medium">原始回答</summary>
      <p className="mt-2 whitespace-pre-wrap text-sm leading-7">{question.answer || '未提交回答，不生成评分或薄弱原因'}</p>
      {question.rawTranscript && question.rawTranscript !== question.answer && <p className="mt-3 whitespace-pre-wrap text-xs text-slate-500">原始 ASR 转写：{question.rawTranscript}</p>}
    </details>
    {kind === 'VOICE' && question.voiceTurnId != null && <Link to={`${ROUTES.voiceRecordings(Number(sessionId))}#turn-${question.voiceTurnId}`} className="mt-3 inline-flex items-center gap-1 text-sm text-primary-600"><Mic className="h-4 w-4" />查看对应录音</Link>}
    <div className="mt-4 flex flex-wrap items-center gap-3">
      <button disabled={busy || pending || !question.answer?.trim() || !question.question?.trim()}
        onClick={() => void evaluate(question.key)} className="flex items-center gap-2 rounded-full bg-primary-600 px-4 py-2 text-sm text-white disabled:opacity-50">
        {pending ? <Loader2 className="h-4 w-4 animate-spin" /> : <RefreshCw className="h-4 w-4" />}{version ? '重新评估' : '生成本题复盘'}</button>
      {kind === 'VOICE' && question.answer && <button className="text-sm text-primary-600" onClick={() => setCorrecting(!correcting)}>校正转写后重评</button>}
      <CollectQuestionButton kind={kind} sessionId={sessionId} questionKey={question.key} evaluationId={version?.id} />
      {versions.length > 0 && <label className="ml-auto text-sm">报告版本 <select aria-label={`第 ${question.index + 1} 题报告版本`} value={version?.id ?? ''} onChange={event => setSelected(event.target.value)} className="ml-2 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600">
        {versions.map(v => <option key={v.id} value={v.id}>v{v.version}{v.corrected ? ' · 校正转写' : ''} · {labels[v.status] ?? v.status}</option>)}
      </select></label>}
    </div>
    {correcting && <div className="mt-4 space-y-3 rounded-xl border border-slate-200 p-4 dark:border-slate-600">
      <label className="block text-sm" htmlFor={`corrected-${question.key}`}>校正识别错误（原始回答和旧报告会保留）</label>
      <textarea id={`corrected-${question.key}`} maxLength={20000} value={transcript} onChange={event => setTranscript(event.target.value)} rows={5} className="w-full rounded-lg border border-slate-200 bg-transparent p-3 dark:border-slate-600" />
      <button disabled={busy || pending || !transcript.trim()} onClick={() => void evaluate(question.key, transcript)} className="rounded-full bg-primary-600 px-4 py-2 text-sm text-white disabled:opacity-50">保存校正并重评</button>
    </div>}
    {version?.error && <p role="alert" className="mt-4 text-sm text-amber-700 dark:text-amber-400">{version.error}</p>}
    {version && <p className="mt-4 text-xs text-slate-500">v{version.version} · {formatDateTime(version.createdAt)} · {version.provider ?? '模型待确定'} / {version.model ?? '—'} · {version.ruleVersion}</p>}
    {version?.corrected && <details className="mt-3 text-sm"><summary className="cursor-pointer">本版本使用的校正转写</summary><p className="mt-2 whitespace-pre-wrap leading-7">{version.evaluatedAnswer}</p></details>}
    {analysis && <div className="mt-5 space-y-5">
      <section><h3 className="mb-3 font-semibold">内容复盘 {analysis.content ? <span className="ml-2 text-primary-600">{analysis.content.score} 分</span> : <span className="ml-2 text-sm text-slate-500">暂无可靠评分</span>}</h3>
        {analysis.content && <><p className="mb-4 whitespace-pre-wrap text-sm leading-7">{analysis.content.summary}</p>
          {latestPrior && <p className="mb-4 text-xs text-slate-500">上一可用版本：{latestPrior.analysis?.content?.score} 分。{comparable ? '模型与规则相同，可结合原文查看变化；模型分数仅供参考。' : '模型或规则不同，分数不直接比较。'}</p>}
          {analysis.content.strengths.length > 0 && <><h4 className="mb-2 text-sm font-medium">优势与依据</h4><Findings items={analysis.content.strengths} /></>}
          {analysis.content.weaknesses.length > 0 && <><h4 className="mb-2 mt-4 text-sm font-medium">优先改进</h4><Findings items={analysis.content.weaknesses} /></>}
        </>}
      </section>
      <section><h3 className="mb-3 font-semibold">表达与录音指标</h3>
        <dl className="grid grid-cols-2 gap-3 text-sm lg:grid-cols-3">
          {[['回答时长', duration(analysis.speech.answerDurationMs)], ['归档音频时长', duration(analysis.speech.audioDurationMs)],
            ['整段语速', analysis.speech.charactersPerMinute == null ? '不可评估' : `${analysis.speech.charactersPerMinute} 字/分钟`],
            ['有效发声时长', duration(analysis.speech.activeSpeechMs)], ['停顿次数', analysis.speech.pauseCount ?? '不可评估'], ['口头禅总数', analysis.speech.fillerCount ?? '不可评估']].map(([name, value]) => <div key={name} className="rounded-xl bg-slate-50 p-3 dark:bg-slate-900/40"><dt className="text-xs text-slate-500">{name}</dt><dd className="mt-1 font-medium">{value}</dd></div>)}
        </dl><p className="mt-3 text-xs leading-6 text-slate-500">{analysis.speech.note}</p>
        {analysis.speech.observedFillers.length > 0 && <div className="mt-3 text-sm"><h4 className="font-medium">转写中实际出现的候选词</h4>{analysis.speech.observedFillers.map((item, i) => <p key={i} className="mt-1">“{item.text}” · 字符 {item.start + 1}–{item.end}</p>)}</div>}
        {analysis.speech.repeatedExpressions.length > 0 && <div className="mt-3 text-sm"><h4 className="font-medium">文字重复片段</h4>{analysis.speech.repeatedExpressions.map((item, i) => <p key={i} className="mt-1">“{item.text}” · {item.occurrences} 次</p>)}</div>}
      </section>
      <section><h3 className="mb-2 flex items-center gap-2 font-semibold"><BookOpen className="h-4 w-4" />个人知识库学习资料</h3>
        <p className="text-xs text-slate-500">{analysis.materialsNote}</p>
        {analysis.sources.map((item, index) => <div key={`${item.chunkId}-${index}`} className="mt-3 rounded-xl border border-slate-200 p-3 dark:border-slate-600">
          <p className="text-sm font-medium">{item.documentName}{item.chunkIndex != null ? ` · 第 ${item.chunkIndex + 1} 个片段` : ''}</p>
          <p className="mt-1 text-xs text-slate-500">{item.reason}</p>
          <button disabled={!item.available || opening} onClick={() => void openSource(index)} className="mt-2 text-sm text-primary-600 disabled:text-slate-400">{item.available ? '查看原文片段' : '资料已失效'}</button>
        </div>)}
        {sourceError && <p role="alert" className="mt-3 text-sm text-red-600">{sourceError}</p>}
        {source && <div className="mt-3 rounded-xl bg-primary-50 p-4 dark:bg-primary-950/30" role="region" aria-label="学习资料原文">
          <p className="text-sm font-medium">{source.documentName}</p>
          <p className="mt-2 whitespace-pre-wrap text-sm leading-7">{source.available ? source.excerpt : source.reason}</p>
          {source.available && <button disabled={opening} onClick={() => void downloadSource()} className="mt-3 inline-block text-sm text-primary-600">下载原始资料</button>}
        </div>}
      </section>
    </div>}
  </article>;
}
