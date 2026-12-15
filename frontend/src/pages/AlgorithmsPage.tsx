import ConfirmDialog from '../components/ConfirmDialog';
import { practiceApi } from '../api/practice';
import LearningMaterialsEmpty from '../components/LearningMaterialsEmpty';
import AlgorithmCasesEditor from '../components/AlgorithmCasesEditor';
import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom';
import { Code2, Play, Send, Save, BookOpen, Plus, RefreshCw, Trash2 } from 'lucide-react';
import { algorithmApi } from '../api/algorithm';
import { knowledgeBaseApi } from '../api/knowledgebase';
import type { KnowledgeBaseItem } from '../api/knowledgebase';
import { ROUTES } from '../constants/routes';
import { createUuid } from '../utils/uuid';
import type { AlgorithmCapabilities, AlgorithmCatalogProgress, AlgorithmPage, AlgorithmProblem, AlgorithmProblemRequest, AlgorithmSubmission } from '../types/algorithm';
import type { ReviewSource } from '../types/review';

const difficultyLabels: Record<string, string> = { EASY: '简单', MEDIUM: '中等', HARD: '困难' };
const active = new Set(['QUEUED', 'COMPILING', 'RUNNING']);
const labels: Record<string, string> = { QUEUED: '排队中', COMPILING: '编译中', RUNNING: '运行中', ACCEPTED: '通过', WRONG_ANSWER: '答案错误', COMPILE_ERROR: '编译错误', RUNTIME_ERROR: '运行错误', TIME_LIMIT: '超过时间限制', MEMORY_LIMIT: '超过内存限制', OUTPUT_LIMIT: '超过输出限制', SYSTEM_ERROR: '判题服务失败（不计为答错）', CANCELLED: '已取消', RUN_COMPLETED: '运行完成' };
const css = 'rounded-lg border border-slate-200 px-3 py-2 dark:border-slate-600';
const button = `${css} inline-flex items-center gap-2 text-sm disabled:cursor-not-allowed disabled:bg-slate-100 disabled:text-slate-400 dark:disabled:bg-slate-800 disabled:opacity-60`;
const defaultProblem: AlgorithmProblemRequest = { title: '', difficulty: 'EASY', tags: '', description: '', starter: 'public class Main {\n  public static void main(String[] args) {\n  }\n}', samples: [{ input: '', output: '' }], tests: [{ input: '', output: '' }], referenceCode: '', explanation: '', source: '', license: '', published: false };

export default function AlgorithmsPage() {
  const { id } = useParams();
  return <AlgorithmContent key={id || 'list'} />;
}

function AlgorithmContent() {
  const { id } = useParams(); const navigate = useNavigate(); const [search] = useSearchParams();
  const fromBook = search.get('from') === 'question-book';
  const bookEntryId = fromBook ? search.get('bookEntryId') : null;
  const returnTo = fromBook ? `${ROUTES.questionBook}?${search.get('bookQuery') || ''}` : ROUTES.algorithms;
  const [confirmRemoval, setConfirmRemoval] = useState(false);
  const [page, setPage] = useState<AlgorithmPage>();
  const [query, setQuery] = useState({ q: search.get('q') || '', difficulty: '', state: 'ALL', scope: 'ALL', category: '', page: 0 });
  const [problem, setProblem] = useState<AlgorithmProblem>(); const [code, setCode] = useState('');
  const [input, setInput] = useState(''); const [custom, setCustom] = useState(false);
  const [history, setHistory] = useState<AlgorithmSubmission[]>([]); const [result, setResult] = useState<AlgorithmSubmission>();
  const [enabled, setEnabled] = useState(false); const [busy, setBusy] = useState(false);
  const [capabilities, setCapabilities] = useState<AlgorithmCapabilities>();
  const [checking, setChecking] = useState(false);
  const [catalogProgress, setCatalogProgress] = useState<AlgorithmCatalogProgress>();
  const [error, setError] = useState(''); const [notice, setNotice] = useState('');
  const [advice, setAdvice] = useState(''); const [solution, setSolution] = useState<{ code: string; explanation: string }>();
  const [kbLoaded, setKbLoaded] = useState(false); const [kbError, setKbError] = useState('');
  const [kb, setKb] = useState<number[]>([]); const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBaseItem[]>([]);
  const [sources, setSources] = useState<ReviewSource[]>([]);
  const [openedSource, setOpenedSource] = useState<ReviewSource>();
  const [creating, setCreating] = useState(false); const [newProblem, setNewProblem] = useState(defaultProblem);
  const [samples, setSamples] = useState(JSON.stringify(defaultProblem.samples, null, 2));
  const [tests, setTests] = useState(JSON.stringify(defaultProblem.tests, null, 2));
  const request = useRef<{ signature: string; id: string }>();
  const generation = useRef(0);
  const message = (e: unknown) => e instanceof Error ? e.message : '操作失败，请重试';
  async function checkJudge() {
    setChecking(true);
    try { const c = await algorithmApi.capabilities(); setCapabilities(c); setEnabled(c.ready); }
    catch (e) { setEnabled(false); setError(message(e)); }
    finally { setChecking(false); }
  }
  useEffect(() => {
    void checkJudge();
    const timer = setInterval(() => void checkJudge(), 30000);
    return () => clearInterval(timer);
  }, []);
  useEffect(() => { void algorithmApi.catalogProgress().then(setCatalogProgress).catch(() => setCatalogProgress(undefined)); }, [result?.status]);
  useEffect(() => { void knowledgeBaseApi.getAllKnowledgeBases().then(setKnowledgeBases).catch(e => setKbError(message(e))).finally(() => setKbLoaded(true)); }, []);
  useEffect(() => {
    const token = ++generation.current; setError(''); setNotice(''); setResult(undefined); setAdvice(''); setSolution(undefined); setSources([]);
    if (!id) {
      setProblem(undefined); void algorithmApi.list(query).then(p => { if (generation.current === token) setPage(p); }).catch(e => { if (generation.current === token) setError(message(e)); });
    } else {
      setProblem(undefined);
      void Promise.all([algorithmApi.get(id), algorithmApi.history(id)]).then(([p, h]) => {
        if (generation.current !== token) return;
        setProblem(p); setCode(p.progress.draft || p.starter); setHistory(h); setResult(h.find(s => active.has(s.status)));
      }).catch(e => { if (generation.current === token) setError(message(e)); });
    }
    return () => { generation.current++; };
  }, [id, query]);
  useEffect(() => {
    if (!result || !active.has(result.status)) return;
    let disposed = false, polling = false;
    const timer = setInterval(() => {
      if (polling) return; polling = true;
      void algorithmApi.submission(result.id).then(s => {
        if (disposed) return; setResult(s); setHistory(h => [s, ...h.filter(x => x.id !== s.id)]);
      }).catch(e => { if (!disposed) setError(message(e)); }).finally(() => { polling = false; });
    }, 1500);
    return () => { disposed = true; clearInterval(timer); };
  }, [result?.id, result?.status]);
  async function action(work: () => Promise<void>) {
    setBusy(true); setError(''); setNotice(''); try { await work(); } catch (e) { setError(message(e)); } finally { setBusy(false); }
  }
  async function submit(mode: string) {
    if (!id) return;
    const data = { code, mode, input: mode === 'RUN' && custom ? input : null };
    const signature = JSON.stringify({ id, ...data });
    if (request.current?.signature !== signature) request.current = { signature, id: createUuid() };
    const submission = await algorithmApi.submit(id, { ...data, requestId: request.current.id });
    setResult(submission); setHistory(h => [submission, ...h.filter(s => s.id !== submission.id)]);
    // A finished attempt with identical code can be explicitly submitted again.
    request.current = undefined;
  }
  function readCases(value: string) {
    let parsed;
    try { parsed = JSON.parse(value); } catch { throw new Error('测试用例 JSON 格式错误，请检查引号、逗号及换行转义'); }
    if (!Array.isArray(parsed) || !parsed.length || !parsed.every(item => item && typeof item.input === 'string' && typeof item.output === 'string')) throw new Error('至少填写一组测试用例，输入与预期输出必须为字符串');
    return parsed;
  }
  async function save() {
    if (!id || !problem) return;
    const progress = await algorithmApi.save(id, { ...problem.progress, draft: code });
    setProblem({ ...problem, progress }); setNotice('草稿与掌握状态已保存');
  }
  return <div className="mx-auto max-w-7xl p-6 text-slate-800 dark:text-slate-100">
    {openedSource && <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-5"><section role="dialog" aria-label="学习资料原文片段" className="max-h-[80vh] w-full max-w-2xl overflow-auto rounded-xl bg-white p-6 dark:bg-slate-800"><button className="float-right" onClick={() => setOpenedSource(undefined)}>关闭原文</button><h2 className="font-semibold">{openedSource.documentName}</h2><p className="mt-4 whitespace-pre-wrap leading-7">{openedSource.excerpt}</p></section></div>}
    <header className="mb-6 flex items-center justify-between"><div><h1 className="flex items-center gap-2 app-page-title font-semibold"><Code2 />算法题练习</h1><p className="mt-2 text-sm text-slate-500">Java 编码、真实判题与逐次重练</p></div><Link to={ROUTES.questionBook} className={button}><BookOpen size={16} />薄弱题本</Link></header>
    {error && <p role="alert" className="mb-4 rounded-lg bg-red-50 p-3 text-red-700">{error}</p>}
    {notice && <p role="status" className="mb-4 text-emerald-600">{notice}</p>}
    {!enabled && <div role="status" className="mb-4 flex items-center justify-between gap-3 rounded-lg bg-amber-50 p-3 text-sm text-amber-800"><span>{capabilities?.message || '正在检测判题服务…'}</span><button className={button} disabled={checking} onClick={() => void checkJudge()}><RefreshCw size={16} />{checking ? '检测中' : '重新检测'}</button></div>}
    {!id && catalogProgress && <div className="mb-5 flex items-center gap-4 text-sm"><button className="text-primary-600" onClick={() => setQuery({ ...query, scope: 'HOT100', page: 0 })}>Hot100 · 已通过 {catalogProgress.solved} / {catalogProgress.total}</button><progress aria-label="Hot100 完成进度" max={catalogProgress.total || 100} value={catalogProgress.solved} /></div>}
    {!id ? <>
      <div className="mb-5 flex flex-wrap gap-3"><input aria-label="搜索算法题" className={css} value={query.q} onChange={e => setQuery({ ...query, q: e.target.value, page: 0 })} placeholder="题目或算法标签" />
        <select aria-label="难度" className={css} value={query.difficulty} onChange={e => setQuery({ ...query, difficulty: e.target.value, page: 0 })}>{[['', '全部难度'], ['EASY', '简单'], ['MEDIUM', '中等'], ['HARD', '困难']].map(([v, n]) => <option key={v} value={v}>{n}</option>)}</select>
        <select aria-label="练习状态" className={css} value={query.state} onChange={e => setQuery({ ...query, state: e.target.value, page: 0 })}>{[['ALL', '全部状态'], ['TODO', '未通过'], ['SOLVED', '已通过'], ['FAVORITE', '已收藏'], ['WEAK', '薄弱题']].map(([v, n]) => <option key={v} value={v}>{n}</option>)}</select>
        <select aria-label="题目来源" className={css} value={query.scope} onChange={e => setQuery({ ...query, scope: e.target.value, page: 0 })}>{[['ALL', '全部题目'], ['HOT100', 'LeetCode Hot100'], ['PUBLIC', '公共题'], ['MINE', '我的题目']].map(([v, n]) => <option key={v} value={v}>{n}</option>)}</select>
        <select aria-label="算法分类" className={css} value={query.category} onChange={e => setQuery({ ...query, category: e.target.value, page: 0 })}><option value="">全部分类</option>{catalogProgress?.categories?.map(c => <option key={c} value={c}>{c}</option>)}</select>
        <button onClick={() => setCreating(!creating)} className={button}><Plus size={16} />录入题目</button></div>
      {creating && <form className="mb-6 grid gap-3 rounded-xl border border-slate-200 dark:border-slate-700 p-5" onSubmit={e => { e.preventDefault(); void action(async () => {
        const token = generation.current;
        const key = await algorithmApi.create({ ...newProblem, samples: readCases(samples), tests: readCases(tests) });
        if (generation.current === token) navigate(ROUTES.algorithm(key));
      }); }}><h2 className="font-semibold">录入个人题目（参考解通过所有用例后保存）</h2>
        {(['title', 'tags', 'source', 'license'] as const).map(key => <label key={key}>{({ title: '题目标题', tags: '算法标签', source: '来源', license: '授权说明' })[key]}<input required className={`${css} ml-3`} value={newProblem[key]} onChange={e => setNewProblem({ ...newProblem, [key]: e.target.value })} /></label>)}
        <label>题目难度<select className={`${css} ml-3`} value={newProblem.difficulty} onChange={e => setNewProblem({ ...newProblem, difficulty: e.target.value })}><option value="EASY">简单</option><option value="MEDIUM">中等</option><option value="HARD">困难</option></select></label>
        {(['description', 'starter', 'referenceCode', 'explanation'] as const).map(key => <label key={key}>{({ description: '题面与输入输出约束', starter: '起始代码', referenceCode: '参考解代码', explanation: '题解' })[key]}<textarea required className={`${css} block w-full font-mono`} rows={4} value={newProblem[key]} onChange={e => setNewProblem({ ...newProblem, [key]: e.target.value })} /></label>)}
        <AlgorithmCasesEditor label="样例" value={samples} onChange={setSamples} />
        <AlgorithmCasesEditor label="隐藏测试" value={tests} onChange={setTests} />
        <label><input type="checkbox" checked={newProblem.published} onChange={e => setNewProblem({ ...newProblem, published: e.target.checked })} /> 发布公共题（仅管理员）</label>
        <button disabled={busy || !enabled} className={button}>{busy ? '验证参考解中…' : '验证并保存题目'}</button>
      </form>}
      <div className="grid gap-3">{page?.items.map(p => <Link key={p.id} to={ROUTES.algorithm(p.id)} className="rounded-xl border border-slate-200 dark:border-slate-700 bg-white p-5 dark:bg-slate-800"><h2 className="font-semibold">{p.title}</h2><p className="mt-2 text-sm text-slate-500">{difficultyLabels[p.difficulty] || p.difficulty} · {p.tags} · {p.published ? '公共题' : '个人题'}{p.progress.favorite ? ' · 已收藏' : ''}{p.progress.weak ? ' · 薄弱题' : ''}</p></Link>)}</div>
      {page && !page.items.length && <p className="p-8 text-center text-slate-500">暂无匹配题目</p>}
      <div className="mt-5 flex justify-between"><span>共 {page?.total ?? 0} 题</span><div className="flex gap-3"><button className={button} disabled={!query.page} onClick={() => setQuery({ ...query, page: query.page - 1 })}>上一页</button><button className={button} disabled={!page || (query.page + 1) * 20 >= page.total} onClick={() => setQuery({ ...query, page: query.page + 1 })}>下一页</button></div></div>
    </> : problem && <>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Link to={returnTo} className="text-primary-600">{fromBook ? '返回薄弱题本' : '返回题库'}</Link>
        {bookEntryId && <button type="button" disabled={busy} onClick={() => setConfirmRemoval(true)} className="flex min-h-10 items-center gap-1 text-sm text-red-600 disabled:cursor-not-allowed disabled:opacity-50"><Trash2 className="h-4 w-4" />移出题本</button>}
      </div>
      <ConfirmDialog open={confirmRemoval} title="移出题本" message="确定将本题移出薄弱题本？算法题库中的题目、代码草稿和提交记录会保留。" confirmText="确定移除" confirmVariant="danger" loading={busy} onCancel={() => { if (!busy) setConfirmRemoval(false); }} onConfirm={() => {
        if (busy || !bookEntryId) return;
        void action(async () => { await practiceApi.remove(bookEntryId); navigate(returnTo); }).finally(() => setConfirmRemoval(false));
      }} />
      <div className="mt-4 grid gap-5 xl:grid-cols-2"><section className="rounded-xl border border-slate-200 dark:border-slate-700 bg-white p-5 dark:bg-slate-800"><h2 className="text-xl font-semibold">{problem.title}</h2><p className="my-2 text-sm text-slate-500">{difficultyLabels[problem.difficulty] || problem.difficulty} · {problem.tags} · 题目版本 {problem.version}</p><p className="whitespace-pre-wrap leading-7">{problem.description}</p>
        {problem.samples.map((s, i) => <div key={i} className="mt-5"><h3 className="font-medium">样例 {i + 1}</h3><p>输入</p><pre className="overflow-auto rounded-lg bg-slate-100 p-3 dark:bg-slate-900">{s.input}</pre><p>输出</p><pre className="overflow-auto rounded-lg bg-slate-100 p-3 dark:bg-slate-900">{s.output}</pre></div>)}<p className="mt-5 text-xs text-slate-500">来源：{problem.source.startsWith('https://') ? <a href={problem.source} target="_blank" rel="noopener noreferrer" className="text-primary-600">{problem.number ? '力扣原题' : '题目来源'}</a> : problem.source} · 授权：{problem.license}</p>
      </section><section className="rounded-xl border border-slate-200 dark:border-slate-700 bg-white p-5 dark:bg-slate-800"><div className="mb-3 flex flex-wrap gap-3"><select aria-label="编程语言" className={css}><option>Java 25</option></select><button className={button} disabled={busy} onClick={() => void action(save)}><Save size={16} />保存草稿</button></div>
        <textarea aria-label="Java代码编辑器" spellCheck={false} maxLength={32000} rows={12} className="w-full resize-y rounded-lg bg-slate-950 p-4 font-mono text-sm leading-6 text-slate-100" value={code} onChange={e => setCode(e.target.value)} />
        <p className="my-2 text-xs text-slate-500">{problem.executionMode === 'METHOD' ? '按模板实现方法；链表和树节点由平台提供。自定义输入使用 JSON 参数数组。' : '主类 Main；使用标准输入输出。'} 保存草稿后可跨设备恢复。</p>
        <label className="text-sm"><input type="checkbox" checked={custom} onChange={e => setCustom(e.target.checked)} /> 使用自定义输入</label>{custom && <textarea aria-label="自定义输入" maxLength={8192} className={`${css} my-2 block w-full font-mono`} value={input} onChange={e => setInput(e.target.value)} />}
        <div className="sticky bottom-3 z-10 mt-3 flex flex-wrap gap-3 rounded-xl border border-slate-200 bg-white p-3 dark:bg-slate-800"><button className={button} disabled={busy || !enabled || !code.trim() || !!result && active.has(result.status)} onClick={() => void action(() => submit('RUN'))}><Play size={16} />运行样例 / 自定义输入</button><button className={`${button} bg-primary-500 text-white`} disabled={busy || !enabled || !code.trim() || !!result && active.has(result.status)} onClick={() => void action(() => submit('SUBMIT'))}><Send size={16} />正式提交</button></div>
        {result && <div role="status" className="mt-4 rounded-lg border p-3"><strong>{labels[result.status] || result.status}</strong>{result.total > 0 ? <p>{result.passed} / {result.total} 个用例</p> : <p>尚未完成用例执行</p>}{result.status === 'SYSTEM_ERROR' && <><p className="mt-2 text-sm">请检查判题服务和 Docker 是否启动，稍后重试。排查编号：{result.id}</p><button className={button} disabled={busy} onClick={() => void action(() => submit(result.mode))}>重新判题</button></>}{result.output != null && <pre className="max-h-56 overflow-auto whitespace-pre-wrap">{result.output}</pre>}{result.diagnostic && <pre className="max-h-56 overflow-auto whitespace-pre-wrap text-red-600">{result.diagnostic}</pre>}{active.has(result.status) && <button className={button} onClick={() => void action(async () => { await algorithmApi.cancel(result.id); setResult(await algorithmApi.submission(result.id)); })}>取消判题</button>}</div>}
      </section></div>
      <section className="mt-5 flex flex-wrap items-center gap-4 rounded-xl border border-slate-200 dark:border-slate-700 p-4"><label><input type="checkbox" checked={problem.progress.favorite} onChange={e => setProblem({ ...problem, progress: { ...problem.progress, favorite: e.target.checked } })} /> 收藏</label><label><input type="checkbox" checked={problem.progress.weak} onChange={e => setProblem({ ...problem, progress: { ...problem.progress, weak: e.target.checked } })} /> 薄弱题</label><select aria-label="掌握状态" className={css} value={problem.progress.mastery} onChange={e => setProblem({ ...problem, progress: { ...problem.progress, mastery: e.target.value } })}><option value="TODO">待练习</option><option value="IN_PROGRESS">练习中</option><option value="MASTERED">已掌握</option></select><button className={button} disabled={busy} onClick={() => void action(save)}>保存状态</button><button className={button} disabled={busy} onClick={() => void action(async () => { await algorithmApi.collect(id); setNotice('已收录到薄弱题本，可从题本返回编码练习'); })}>收录薄弱题本</button></section>
      <section className="mt-5 rounded-xl border border-slate-200 dark:border-slate-700 p-5"><h2 className="font-semibold">提示与学习资料</h2><div className="my-3 flex flex-wrap gap-3">{[1, 2, 3].map(level => <button key={level} className={button} disabled={busy || !code.trim()} onClick={() => void action(async () => { const a = await algorithmApi.advice(id, code, level, result?.id || null); setAdvice(a.text + '\n' + a.note); })}>第 {level} 级提示</button>)}<button className={button} disabled={busy} onClick={() => void action(async () => setSolution(await algorithmApi.solution(id)))}>查看参考解（正式提交后）</button></div>{advice && <p className="whitespace-pre-wrap leading-7">{advice}</p>}{solution && <details open><summary>参考解与思路</summary><p>{solution.explanation}</p><pre className="overflow-auto whitespace-pre-wrap">{solution.code}</pre></details>}
        {kbError && <p role="alert">{kbError}</p>}{kbLoaded && !kbError && !knowledgeBases.length && <LearningMaterialsEmpty />}<fieldset className="mt-4"><legend className="text-sm font-medium">选择个人知识库</legend><div className="my-2 flex flex-wrap gap-3">{knowledgeBases.map(k => <label key={k.id} className="text-sm"><input type="checkbox" checked={kb.includes(k.id)} onChange={e => { setKb(e.target.checked ? [...kb, k.id] : kb.filter(x => x !== k.id)); setSources([]); }} /> {k.name}</label>)}</div></fieldset><button className={button} disabled={busy || !kb.length} onClick={() => void action(async () => { const s = await algorithmApi.materials(id, kb); setSources(s); if (!s.length) setNotice('个人知识库中暂无相关资料'); })}>检索学习资料</button>{sources.map(s => <blockquote key={s.chunkId} className="mt-3 border-l-2 pl-3"><strong>{s.documentName}</strong><p className="whitespace-pre-wrap text-sm">{s.excerpt}</p><button className="mt-2 text-primary-600" disabled={busy} onClick={() => void action(async () => { setOpenedSource(undefined); setOpenedSource(await algorithmApi.source(id, kb, s)); })}>打开原文片段</button></blockquote>)}
      </section>
      <section className="mt-5 rounded-xl border border-slate-200 dark:border-slate-700 p-5"><div className="flex justify-between"><h2 className="font-semibold">最近 100 次提交</h2><button className="text-sm text-red-600" disabled={busy} onClick={() => { if (window.confirm('清除本题的个人代码草稿、收藏状态与全部提交记录？题目本身会保留。')) void action(async () => { await algorithmApi.clear(id); const p = await algorithmApi.get(id); setProblem(p); setCode(p.starter); setHistory([]); setResult(undefined); setSolution(undefined); setAdvice(''); request.current = undefined; setNotice('个人练习记录已清除'); }); }}>清除我的练习记录</button></div>{history.map(s => <div key={s.id} className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t pt-3 text-sm"><span>{new Date(s.createdAt).toLocaleString()} · {s.mode === 'SUBMIT' ? '正式提交' : '运行'} · {labels[s.status] || s.status} · {s.passed}/{s.total} · v{s.problemVersion}</span><div className="flex gap-3"><button onClick={() => setResult(s)}>查看结果</button><button onClick={() => { setCode(s.code); setNotice('已载入旧提交代码，修改后可再次提交'); }}>基于此版本修改</button></div></div>)}</section>
    </>}
  </div>;
}
