import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, BookOpen, Loader2, RefreshCw } from 'lucide-react';
import { reviewApi } from '../api/review';
import { knowledgeBaseApi, type KnowledgeBaseItem } from '../api/knowledgebase';
import type { ReviewKind, ReviewReport } from '../types/review';
import ReviewQuestionCard from '../components/ReviewQuestionCard';
import { createUuid } from '../utils/uuid';
import { ROUTES } from '../constants/routes';

export default function InterviewReviewPage() {
  const { kind: value, sessionId = '' } = useParams();
  const kind: ReviewKind = value === 'VOICE' ? 'VOICE' : 'TEXT';
  const valid = value === 'TEXT' || value === 'VOICE';
  const [data, setData] = useState<ReviewReport | null>(null);
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBaseItem[]>([]);
  const [selected, setSelected] = useState<number[]>([]);
  const [kbSearch, setKbSearch] = useState('');
  const [readyOnly, setReadyOnly] = useState(false);
  const [error, setError] = useState('');
  const [kbError, setKbError] = useState('');
  const [busy, setBusy] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [refreshKey, setRefreshKey] = useState(0);
  const alive = useRef(true);
  const operation = useRef(false);
  const requests = useRef(new Map<string, { body: string; requestId: string }>());
  const context = useRef(`${kind}/${sessionId}`);
  context.current = `${kind}/${sessionId}`;

  useEffect(() => {
    alive.current = true;
    setData(null); setSelected([]); setError(''); requests.current.clear();
    return () => { alive.current = false; };
  }, [kind, sessionId]);
  useEffect(() => {
    let active = true;
    knowledgeBaseApi.getAllKnowledgeBases().then(items => { if (active) { setKnowledgeBases(items); setKbError(''); } })
      .catch(err => { if (active) setKbError(err instanceof Error ? err.message : '知识库读取失败'); });
    return () => { active = false; };
  }, []);
  useEffect(() => {
    if (!valid) { setError('复盘地址无效'); return; }
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      setRefreshing(true);
      try {
        const result = await reviewApi.report(kind, sessionId, controller.signal);
        if (!controller.signal.aborted) {
          setData(result); setError('');
          if (result.versions.some(v => ['PENDING', 'PROCESSING'].includes(v.status))) timer = setTimeout(load, 2500);
        }
      } catch (err) { if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '读取复盘失败'); }
      finally { if (!controller.signal.aborted) setRefreshing(false); }
    };
    void load();
    return () => { controller.abort(); clearTimeout(timer); };
  }, [kind, sessionId, valid, refreshKey]);

  const evaluate = useCallback(async (key: string, correctedTranscript?: string) => {
    if (operation.current) return;
    operation.current = true; setBusy(true); setError('');
    const content = JSON.stringify({ correctedTranscript, knowledgeBaseIds: selected });
    const startedFor = `${kind}/${sessionId}`;
    let attempt = requests.current.get(key);
    if (!attempt || attempt.body !== content) { attempt = { body: content, requestId: createUuid() }; requests.current.set(key, attempt); }
    try {
      await reviewApi.evaluate(kind, sessionId, key, { requestId: attempt.requestId, knowledgeBaseIds: selected, correctedTranscript });
      if (context.current === startedFor) requests.current.delete(key);
      if (alive.current && context.current === startedFor) setRefreshKey(n => n + 1);
    } catch (err) { if (alive.current && context.current === startedFor) setError(err instanceof Error ? err.message : '提交复盘任务失败，请重试'); }
    finally { operation.current = false; if (alive.current) setBusy(false); }
  }, [kind, sessionId, selected]);

  const latest = data?.questions.map(q => data.versions.filter(v => v.questionKey === q.key).sort((a, b) => b.version - a.version)[0]);
  const reliable = latest?.filter(v => v?.analysis?.content) ?? [];
  return <div className="mx-auto max-w-6xl pb-12">
    <div className="mb-6 flex flex-wrap items-center justify-between gap-3">
      <div className="flex items-center gap-3"><Link to="/interviews" aria-label="返回面试记录"><ArrowLeft className="h-5 w-5" /></Link><div><h1 className="app-page-title font-semibold">面试复盘与学习资料</h1><p className="mt-1 text-sm text-slate-500">逐题查看依据、改进建议与报告版本</p></div></div>
      <button disabled={refreshing} onClick={() => setRefreshKey(n => n + 1)} className="flex items-center gap-2 text-sm text-primary-600"><RefreshCw className={`h-4 w-4 ${refreshing ? 'animate-spin' : ''}`} />刷新复盘</button>
    </div>
    {error && <p role="alert" className="mb-4 rounded-xl bg-red-50 p-4 text-red-700">{error}</p>}
    {!data && refreshing && <Loader2 aria-label="加载复盘中" className="mx-auto h-8 w-8 animate-spin text-primary-500" />}
    {data && <>
      <div className="mb-5 grid grid-cols-1 gap-3 sm:grid-cols-3">{[['已提交', `${data.questions.filter(q => q.answer?.trim()).length} / ${data.questions.length}`], ['可用内容复盘', reliable.length], ['待改进事项', reliable.reduce((n, v) => n + (v?.analysis?.content?.weaknesses.length ?? 0), 0)]].map(([label, count]) => <div key={label} className="workbench-stat"><p className="text-xs text-slate-500">{label}</p><p className="mt-2 text-xl font-semibold">{count}</p></div>)}</div>
      <details className="workbench-panel mb-6"><summary className="cursor-pointer text-sm font-medium">复盘参考资料（已选 {selected.length} / 10）</summary>
        <h2 className="mt-4 flex items-center gap-2 font-medium"><BookOpen className="h-4 w-4" />选择本次复盘可检索的个人知识库</h2>
        <p className="mt-2 text-xs text-slate-500">最多选择 10 个，下一次生成或重评时生效。内容分数与表达指标分别展示。</p>
        {kbError && <p className="mt-3 text-sm text-amber-600">{kbError}</p>}
        <div className="mt-3 flex flex-wrap gap-3"><input aria-label="搜索复盘知识库" placeholder="搜索知识库" value={kbSearch} onChange={event => setKbSearch(event.target.value)} className="rounded-lg border border-slate-200 bg-transparent p-2 text-sm dark:border-slate-600" /><label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={readyOnly} onChange={event => setReadyOnly(event.target.checked)} />仅显示已就绪</label></div>
        <div className="mt-3 flex max-h-48 flex-wrap gap-3 overflow-y-auto">{knowledgeBases.filter(kb => kb.name.toLowerCase().includes(kbSearch.toLowerCase()) && (!readyOnly || kb.vectorStatus === 'COMPLETED')).map(kb => <label key={kb.id} className="flex items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-sm dark:border-slate-600"><input type="checkbox" checked={selected.includes(kb.id)} disabled={busy || kb.vectorStatus !== 'COMPLETED' || selected.length >= 10 && !selected.includes(kb.id)}
          onChange={event => setSelected(ids => event.target.checked ? [...ids, kb.id] : ids.filter(id => id !== kb.id))} />{kb.name}{kb.vectorStatus !== 'COMPLETED' ? '（尚未就绪）' : ''}</label>)}</div>
        {!knowledgeBases.length && !kbError && <Link to={ROUTES.knowledgebaseUpload} className="mt-3 inline-block text-sm text-primary-600">上传学习笔记</Link>}
      </details>
      {!data.questions.length && <p className="rounded-xl bg-white p-5 text-sm text-slate-500 dark:bg-slate-800">暂无可关联的逐题问答。历史语音记录可在“问答与录音”页面查看已有文字。</p>}
      <div className="space-y-5">{data.questions.map(question => <ReviewQuestionCard key={question.key} question={question} kind={kind} sessionId={sessionId} busy={busy} evaluate={evaluate}
        versions={data.versions.filter(v => v.questionKey === question.key).sort((a, b) => b.version - a.version)} />)}</div>
    </>}
  </div>;
}
