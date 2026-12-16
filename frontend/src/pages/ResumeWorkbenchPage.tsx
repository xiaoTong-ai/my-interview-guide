import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, Check, Download, Eye, FileText, History, Loader2, PencilLine, RefreshCw, Save, Sparkles, Undo2, X } from 'lucide-react';
import ActionFeedback from '../components/ActionFeedback';
import ResumeModuleEditor from '../components/ResumeModuleEditor';
import OriginalResumePreview from '../components/OriginalResumePreview';
import { isTerminologyAdvice } from '../utils/resumeTerminology.ts';
import { applyRewrite, patchState, contentText } from '../utils/resumeLayout';
import { resumeWorkbenchApi as api } from '../api/resumeWorkbench';
import { historyApi, type ResumeDetail } from '../api/history';
import { type ResumeContent, type ResumeRevision, type AnalysisAdvice } from '../types/resumeWorkbench';
import { ROUTES } from '../constants/routes';
import '../styles/resume-workbench.css';

export default function ResumeWorkbenchPage() {
  const { resumeId } = useParams();
  const id = Number(resumeId);
  const navigate = useNavigate();
  const [originalUrl, setOriginalUrl] = useState('');
  const [originalError, setOriginalError] = useState('');
  const [originalRetry, setOriginalRetry] = useState(0);
  const [original, setOriginal] = useState<ResumeDetail | null>(null);
  const [snapshot, setSnapshot] = useState<ResumeRevision | null>(null);
  const snapshotRef = useRef<ResumeRevision | null>(null);
  const [content, setContent] = useState<ResumeContent | null>(null);
  const [template, setTemplate] = useState<'blue' | 'classic'>('blue');
  const [accepted, setAccepted] = useState<string[]>([]);
  const [versions, setVersions] = useState<ResumeRevision[]>([]);
  const [reference, setReference] = useState<ResumeRevision | null>(null);
  const [tab, setTab] = useState<'edit' | 'suggestions' | 'history' | 'original'>('edit');
  const [active, setActive] = useState(0);
  const [editModule, setEditModule] = useState('basic');
  const [notice, setNotice] = useState('');
  const [pollError, setPollError] = useState('');
  useEffect(() => { document.querySelector('.rw-editor-body')?.scrollTo({ top: 0 }); }, [tab, editModule]);
  const [undo, setUndo] = useState<ResumeContent[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState('');
  const [error, setError] = useState('');
  const [saveError, setSaveError] = useState('');
  const [saving, setSaving] = useState(false);
  const savePromise = useRef<Promise<ResumeRevision | null> | null>(null);
  const draftRef = useRef({ content, template, accepted });
  draftRef.current = { content, template, accepted };
  const [analyzing, setAnalyzing] = useState<number[]>([]);
  const analyzingRef = useRef<number[]>([]);
  analyzingRef.current = analyzing;
  const [exportOpen, setExportOpen] = useState(false);
  const [restore, setRestore] = useState<ResumeRevision | null>(null);
  const mounted = useRef(true);
  const applySnapshot = useCallback((value: ResumeRevision) => {
    snapshotRef.current = value; setSnapshot(value);
    setContent(value.content); setTemplate(value.template); setAccepted(value.accepted);
  }, []);
  const refreshHistory = useCallback(async () => {
    const rows = await api.versions(id);
    if (!mounted.current) return;
    setVersions(rows); setReference(rows.find(row => row.analysis !== null) ?? null);
  }, [id]);
  const reportKey = reference ? `${reference.revision}:${JSON.stringify(reference.analysis)}` : '';
  useEffect(() => { setActive(0); }, [reportKey]);
  const load = useCallback(async () => {
    setLoading(true); setError('');
    try {
      const [detail, rows] = await Promise.all([historyApi.getResumeDetail(id), api.versions(id)]);
      if (!mounted.current) return;
      setOriginal(detail); setVersions(rows); setReference(rows.find(row => row.analysis !== null) ?? null);
      setAnalyzing(rows.filter(row => ['PENDING', 'PROCESSING'].includes(row.status)).map(row => row.revision));
      if (rows.length) {
        // 修复旧版 AI 初始化的首版草稿，旧快照保留在历史中。
        const latest = rows[0].revision === 1 && rows[0].content.documentText == null
          ? await api.fromOriginal(id, rows[0].revision) : rows[0];
        if (mounted.current) { applySnapshot(latest); setReference(latest.analysis ? latest : rows.find(row => row.analysis !== null) ?? null); }
      }
    } catch (e) { if (mounted.current) setError(e instanceof Error ? e.message : '加载失败'); }
    finally { if (mounted.current) setLoading(false); }
  }, [id, applySnapshot]);
  useEffect(() => {
    if (!original?.filename.toLowerCase().endsWith('.pdf')) return;
    let active = true; let url = '';
    setOriginalUrl(''); setOriginalError('');
    api.original(id).then(blob => {
      url = URL.createObjectURL(blob);
      if (active) setOriginalUrl(url); else URL.revokeObjectURL(url);
    }).catch(e => { if (active) setOriginalError(e instanceof Error ? e.message : '原稿预览加载失败'); });
    return () => { active = false; if (url) URL.revokeObjectURL(url); };
  }, [id, original?.filename, originalRetry]);
  useEffect(() => { mounted.current = true; void load(); return () => { mounted.current = false; }; }, [load]);
  useEffect(() => {
    if (!exportOpen && !restore) return;
    const previous = document.activeElement as HTMLElement | null;
    const dialog = document.querySelector<HTMLElement>('.rw-overlay [role="dialog"]');
    const focusable = () => Array.from(dialog?.querySelectorAll<HTMLElement>('button:not(:disabled), a[href], input, select, textarea, [tabindex="0"]') ?? []);
    focusable()[0]?.focus();
    const handler = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !busy) { setExportOpen(false); setRestore(null); }
      if (event.key !== 'Tab') return;
      const items = focusable(); const first = items[0]; const last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last?.focus(); }
      else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first?.focus(); }
    };
    document.addEventListener('keydown', handler);
    return () => { document.removeEventListener('keydown', handler); previous?.focus(); };
  }, [exportOpen, restore, busy]);
  const dirty = !!content && !!snapshot && (JSON.stringify(content) !== JSON.stringify(snapshot.content)
    || template !== snapshot.template || JSON.stringify(accepted) !== JSON.stringify(snapshot.accepted));
  useEffect(() => {
    if (!dirty) return;
    const handler = (event: BeforeUnloadEvent) => { event.preventDefault(); };
    const navigation = (event: MouseEvent) => {
      const link = event.target instanceof Element ? event.target.closest('a[href]') : null;
      if (link && !link.getAttribute('href')?.startsWith('#') && !window.confirm('还有未保存的修改，确定离开吗？')) {
        event.preventDefault(); event.stopPropagation();
      }
    };
    window.addEventListener('beforeunload', handler);
    document.addEventListener('click', navigation, true);
    return () => { window.removeEventListener('beforeunload', handler); document.removeEventListener('click', navigation, true); };
  }, [dirty]);
  async function save(): Promise<ResumeRevision | null> {
    if (savePromise.current && !await savePromise.current) return null;
    const draft = draftRef.current;
    const base = snapshotRef.current;
    if (!draft.content || !base) return null;
    if (JSON.stringify(draft.content) === JSON.stringify(base.content) && draft.template === base.template
        && JSON.stringify(draft.accepted) === JSON.stringify(base.accepted)) return base;
    // 多个按钮共用正在进行的保存；网络等待期间的新输入继续保存，不能覆盖或遗漏。
    if (savePromise.current) return save();
    setSaving(true); setSaveError('');
    const pending = api.save(id, { baseRevision: base.revision, content: draft.content, template: draft.template, accepted: draft.accepted })
      .then(result => {
        if (mounted.current) { snapshotRef.current = result; setSnapshot(result); }
        return result;
      }).catch(e => { if (mounted.current) setSaveError(e instanceof Error ? e.message : '保存失败'); return null; });
    savePromise.current = pending;
    try {
      const result = await pending;
      savePromise.current = null;
      if (!result || !mounted.current) return result;
      return await save();
    } finally { if (savePromise.current === pending) savePromise.current = null; if (mounted.current) setSaving(false); }
  }
  useEffect(() => {
    if (!dirty || saving || saveError || busy) return;
    const timer = setTimeout(() => { void save(); }, 1000);
    return () => clearTimeout(timer);
  });
  useEffect(() => {
    if (!analyzing.length) return;
    let cancelled = false; let inFlight = false;
    const timer = setInterval(async () => {
      if (inFlight) return;
      inFlight = true;
      try {
        const results = await Promise.all(analyzing.map(revision => api.version(id, revision)));
        if (cancelled) return;
        for (const result of results) {
          if (result.revision === snapshotRef.current?.revision) { snapshotRef.current = result; setSnapshot(result); }
          if (!['PENDING', 'PROCESSING'].includes(result.status)) {
            setAnalyzing(items => items.filter(revision => revision !== result.revision));
            if (result.status === 'FAILED') setError(`版本 ${result.revision} 分析失败：${result.error || '请重试'}`);
          }
        }
        if (results.some(result => !['PENDING', 'PROCESSING'].includes(result.status))) await refreshHistory();
      } catch (e) { if (!cancelled) setError(e instanceof Error ? e.message : '获取分析进度失败'); }
      finally { inFlight = false; }
    }, 4000);
    return () => { cancelled = true; clearInterval(timer); };
  }, [id, analyzing, refreshHistory]);
  async function create() {
    setBusy('parse'); setError('');
    try { const result = await api.open(id); applySnapshot(result); setReference(result.analysis ? result : null); }
    catch (e) { setError(e instanceof Error ? e.message : '创建草稿失败'); }
    finally { setBusy(''); }
  }
  async function restartOriginal() {
    if (!snapshot || !window.confirm('将原稿载入新的编辑版本，当前修改会被替换；已有版本仍保留。是否继续？')) return;
    setBusy('original'); setError('');
    try {
      const result = await api.fromOriginal(id, snapshot.revision);
      applySnapshot(result); setReference(result.analysis ? result : null); setUndo([]);
      setTab('edit');
    } catch (e) { setError(e instanceof Error ? e.message : '载入原稿失败'); }
    finally { setBusy(''); }
  }
  async function rewrite(index = active) {
    const advice = reference?.analysis?.suggestions?.[index];
    if (!reference || !advice) return;
    setBusy('rewrite'); setError(''); setPollError(''); setNotice('');
    try {
      const current = await save(); if (!current) return;
      const result = await api.rewrite(id, reference.revision, index, current.revision, advice);
      setReference(row => row && row.revision > result.revision ? row : result);
      if (result.revision === snapshotRef.current?.revision) { snapshotRef.current = result; setSnapshot(result); }
    } catch (e) {
      setError(e instanceof Error ? e.message : '提交改写失败，请重试');
      if (e instanceof Error && e.message.includes('分析建议已更新')) {
        try { await refreshHistory(); }
        catch (refreshError) { setError(refreshError instanceof Error ? refreshError.message : '刷新建议失败，请重试'); }
      }
    }
    finally { setBusy(''); }
  }
  useEffect(() => {
    if (!reference || !['PENDING', 'PROCESSING'].includes(reference.rewriteTask?.status ?? '')) return;
    let cancelled = false; let inFlight = false;
    const poll = async () => {
      const deadline = reference.rewriteTask?.expiresAt;
      if (deadline && Date.parse(deadline) <= Date.now()) {
        setReference(row => row ? { ...row, rewriteTask: { ...row.rewriteTask!, status: 'FAILED', error: '生成超时，请重试或自行编辑' } } : row);
        return;
      }
      if (inFlight) return; inFlight = true;
      try {
        const result = await api.version(id, reference.revision);
        if (cancelled) return;
        setPollError(''); setReference(row => row && row.revision > result.revision ? row : result);
        if (result.revision === snapshotRef.current?.revision) { snapshotRef.current = result; setSnapshot(result); }
        if (result.rewriteTask?.status === 'COMPLETED') setNotice('改写已生成，请查看修改前后内容后采纳。');
      } catch (e) { if (!cancelled) setPollError(e instanceof Error ? e.message : '获取进度失败，正在重试'); }
      finally { inFlight = false; }
    };
    const timer = setInterval(() => void poll(), 2000);
    return () => { cancelled = true; clearInterval(timer); };
  }, [id, reference?.revision, reference?.rewriteTask?.status]);
  async function adopt(suggestion: Parameters<typeof applyRewrite>[1]) {
    if (!content) return;
    setBusy('adopt'); setError('');
    try {
      const next = applyRewrite(content, suggestion);
      await api.preview(id, next);
      if (JSON.stringify(draftRef.current.content) !== JSON.stringify(content)) {
        setNotice('预览期间内容已更新，请重新确认后采纳。'); return;
      }
      setUndo(items => [...items.slice(-49), content]); setContent(next);
      setAccepted(items => [...new Set([...items, suggestion.id])]);
      setNotice('已采纳，原模板文字已更新。');
    } catch (e) { setError(e instanceof Error ? e.message : '采纳失败，请重试'); }
    finally { setBusy(''); }
  }
  async function repairText() {
    setBusy('repair'); setError('');
    try {
      const current = await save(); if (!current) return;
      const result = await api.repairText(id, current.revision);
      applySnapshot(result);
      setOriginal(await historyApi.getResumeDetail(id));
      setNotice('已依据原文件字体映射恢复可验证字符，历史版本仍保留。');
    } catch (e) { setError(e instanceof Error ? e.message : '字符恢复失败'); }
    finally { setBusy(''); }
  }
  async function analyze() {
    setBusy('analyze'); setError('');
    try {
      const current = await save(); if (!current) return;
      if (analyzingRef.current.includes(current.revision)) { setNotice(`版本 ${current.revision} 正在分析，可继续编辑。`); return; }
      await api.analyze(id, current.revision);
      setAnalyzing(items => [...new Set([...items, current.revision])]);
      setNotice(`已开始分析版本 ${current.revision}，可以继续修改简历。`);
      setTab('suggestions');
    } catch (e) { setError(e instanceof Error ? e.message : '提交分析失败'); }
    finally { setBusy(''); }
  }
  async function download(format: 'pdf' | 'docx') {
    setBusy(format); setError('');
    try {
      const current = await save(); if (!current) return;
      const blob = await api.export(id, current.revision, format);
      const url = URL.createObjectURL(blob); const link = document.createElement('a');
      link.href = url; link.download = `简历-版本${current.revision}.${format}`;
      link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000); setExportOpen(false);
    } catch (e) { setError(e instanceof Error ? e.message : '导出失败，请重试'); }
    finally { setBusy(''); }
  }
  function back() {
    if (dirty && !window.confirm('还有未保存的修改，确定离开吗？')) return;
    navigate(ROUTES.resumeDetail(id));
  }
  if (loading) return <div className="rw-loading"><Loader2 className="animate-spin"/>正在加载简历…</div>;
  if (!content || !snapshot) return <section className="workbench-panel"><button className="btn-secondary" onClick={back}><ArrowLeft size={16}/>返回简历详情</button><h1 className="mt-6 text-2xl font-semibold">创建可编辑的简历草稿</h1><p className="my-4 text-sm text-slate-500">原样载入简历正文，不使用 AI 改写、补充或调整顺序。</p>{!original?.resumeText && <p className="my-4 text-sm text-slate-500">尚无可用的原稿文本，请返回简历详情确认解析状态。</p>}<ActionFeedback message={error} onDismiss={() => setError('')} onRetry={() => void load()}/><button className="btn-primary" disabled={!!busy || !original?.resumeText} onClick={() => void create()}>{busy ? <Loader2 className="animate-spin" size={16}/> : <Sparkles size={16}/>}{busy ? '正在载入原稿…' : '创建编辑草稿'}</button></section>;
  const analysisAdvice = reference?.analysis?.suggestions ?? (original?.analyses[0]?.suggestions ?? []) as AnalysisAdvice[];
  const suggestions = analysisAdvice.map((advice, index) => {
    const generated = reference?.suggestions.find(item => item.suggestionIndex === index) ?? reference?.suggestions.find(item => item.suggestionIndex == null && item.issue === advice.issue);
    return { ...advice, id: generated?.id ?? `advice-${reference?.revision ?? 'original'}-${index}`, field: generated?.field ?? (content.documentText != null ? 'documentText' : 'other') as keyof ResumeContent,
      before: generated?.before ?? '', after: generated?.after ?? '', missingInformation: generated?.missingInformation ?? advice.recommendation };
  });
  const unmodified = content.documentText != null && content.documentText === original?.resumeText;
  const isPdf = !!original?.filename.toLowerCase().endsWith('.pdf');
  const suggestion = suggestions[active];
  const stale = dirty || reference?.revision !== snapshot.revision;
  const rewriteRunning = ['PENDING', 'PROCESSING'].includes(reference?.rewriteTask?.status ?? '');
  const currentRewrite = reference?.rewriteTask?.suggestionIndex === active;
  const canGenerate = !busy && !rewriteRunning && !!reference?.analysis;
  const state = suggestion ? patchState(content, suggestion) : 'missing';
  const adviceModule = suggestion?.category.includes('项目') ? 'projects' : suggestion?.category.includes('技能') ? 'skills' : suggestion?.category.includes('教育') ? 'education' : 'basic';
  return <div className="resume-workbench">
    <div className="rw-breadcrumb"><Link to={ROUTES.resumeHistory}>简历管理</Link><span>›</span><button onClick={back}>简历详情</button><span>› 在线优化</span></div>
    <header className="rw-heading"><div><button className="btn-icon" aria-label="返回简历详情" onClick={back}><ArrowLeft size={18}/></button><div><h1>简历优化</h1><p>{original?.filename} · 版本 {snapshot.revision}</p></div></div><div className="rw-actions"><span role="status">{saving ? '正在保存…' : saveError ? '保存失败' : dirty ? '有未保存的修改' : '已保存至服务器'}</span><button className="btn-secondary" disabled={saving || !!busy} onClick={async () => { setError(''); try { await refreshHistory(); setTab('history'); } catch (e) { setError(e instanceof Error ? e.message : '获取版本失败'); } }}><History size={16}/>版本记录</button><button className="btn-primary" disabled={saving || !!busy} onClick={() => setExportOpen(true)}><Download size={16}/>导出简历</button></div></header>
    {notice && <div className="rw-success" role="status">{notice}<button onClick={() => setNotice('')} aria-label="关闭成功提示"><X size={14}/></button></div>}
    {contentText(content).includes('\uFFFD') && <div className="rw-failure" role="alert"><span>正文含未识别字符，可从原文件字体映射重新恢复数字。无法验证的字符请对照原稿校正。</span><button className="btn-secondary" disabled={saving || !!busy} onClick={() => void repairText()}>修复数字解析</button><button className="btn-secondary" onClick={() => setTab('original')}>校对原文</button></div>}
    <ActionFeedback message={error} onDismiss={() => setError('')}/>
    <ActionFeedback message={saveError} onDismiss={() => setSaveError('')} onRetry={() => void save()}/>
    {saveError && <button className="btn-secondary mb-4" onClick={() => { if (window.confirm('请先复制未保存的内容。重新加载会丢弃当前修改，是否继续？')) { setSaveError(''); void load(); } }}>重新加载服务器版本</button>}
    <div className="rw-context"><div><Sparkles size={20}/><div><strong>把建议，变成下一份更好的简历。</strong><p>{analyzing.length ? `版本 ${analyzing.join('、')} 正在分析，可继续修改简历。` : reference ? stale ? `内容已更新，当前建议来自版本 ${reference.revision}。可继续修改，也可随时重新分析。` : reference.analysis?.summary : '尚无分析报告，可以直接编辑，也可分析获取改进建议。'}</p></div></div><div>{reference?.analysis && <span className="rw-score" title={`版本 ${reference.revision} 的评估`} aria-label={`版本 ${reference.revision} ${stale ? '历史' : '当前'}评分 ${reference.analysis.overallScore} 分`}>{reference.analysis.overallScore}<small> / 100{stale ? ' · 历史评分' : ''}</small></span>}<button className="btn-secondary" disabled={!!busy || (!dirty && analyzing.includes(snapshot.revision))} onClick={() => void analyze()}><RefreshCw size={15}/>{!dirty && analyzing.includes(snapshot.revision) ? '正在分析' : '重新分析'}</button></div></div>
    {snapshot.status === 'FAILED' && <div role="alert" className="rw-failure"><span>{snapshot.error || '分析失败，草稿已保留'}</span><button className="btn-secondary" disabled={saving || !!busy} onClick={() => void analyze()}>重试分析</button></div>}
    <div className="rw-workspace"><section className="rw-editor"><div className="rw-tabs">{([['suggestions', 'AI 优化建议', Sparkles], ['edit', '编辑内容', PencilLine], ['original', '校对原文', FileText]] as const).map(([key, title, Icon]) => <button key={key} className={tab === key ? 'is-selected' : ''} onClick={() => setTab(key)}><Icon size={15}/>{title}</button>)}</div><div className="rw-editor-body" tabIndex={0} aria-label="简历编辑滚动区域">
    {tab === 'edit' && <ResumeModuleEditor content={content} active={editModule} onActive={setEditModule} onChange={next => { setUndo(items => [...items.slice(-49), content]); setContent(next); }}/>}
    {tab === 'original' && <><h2>原稿文本</h2><p className="rw-muted">请核对姓名、日期、项目、工作经历和联系方式。原稿未被修改。</p>{<button className="btn-secondary mt-4" disabled={saving || !!busy} onClick={() => void restartOriginal()}>从原稿重新开始</button>}<div className="rw-original">{original?.resumeText || '原稿暂无可用文本'}</div></>}
    {tab === 'suggestions' && <>
      <div className="rw-section-title"><h2>简历分析 · 改进建议</h2><small>{suggestions.length} 条建议</small></div>
      <p className="rw-muted">{reference ? `建议来自版本 ${reference.revision}，可基于最新内容连续修改多处，无需每次重新分析。` : '以下建议来自原稿的简历分析。'}</p>
      {!suggestions.length && <div className="rw-empty">暂无改进建议，可重新分析当前版本。</div>}
      {rewriteRunning && <div className="rw-progress" role="status"><Loader2 className="animate-spin" size={16}/><span>正在生成第 {(reference?.rewriteTask?.suggestionIndex ?? 0) + 1} 条建议的改写，可切换查看其他模块；超时会显示重试入口。</span></div>}
      {pollError && <p role="alert" className="rw-muted">{pollError}，系统会继续查询。</p>}
      {reference?.rewriteTask?.status === 'FAILED' && <div className="rw-failure" role="alert"><span>{reference.rewriteTask.error || '生成失败，请重试'}</span><button className="btn-secondary" disabled={!canGenerate} onClick={() => { const index = reference.rewriteTask?.suggestionIndex ?? active; setActive(index); void rewrite(index); }}>重试生成</button></div>}
      <div className="rw-suggestions">{suggestions.map((item, i) => <button key={`${i}-${item.id}`} className={active === i ? 'is-selected' : ''} onClick={() => setActive(i)}><span>{accepted.includes(item.id) ? <Check size={16}/> : String(i + 1).padStart(2, '0')}</span><div><small>{item.category} · {item.priority}</small><strong>{item.issue}</strong></div></button>)}</div>
      {suggestion && <div className="rw-review"><h2>{suggestion.issue}</h2><div className="rw-advice"><small>简历分析的改进建议</small><p>{suggestion.recommendation}</p></div>
        {suggestion.after && <><div className="rw-before"><small>修改前（定位原文片段）</small><p>{suggestion.before}</p></div><div className="rw-after"><small>建议改为</small><p>{suggestion.after}</p></div></>}
        <p className="rw-muted">{state === 'ready' ? isTerminologyAdvice(suggestion.issue + ' ' + suggestion.missingInformation) ? '采纳后将统一全文相关术语，覆盖各模块的重复出现位置。' : '已定位原文，可以采纳；只替换上面的片段，其他内容保留。' : state === 'applied' ? '此建议已应用，可在编辑内容中继续调整。' : state === 'stale' ? '相关原文已变化或无法唯一定位，请重新生成当前改写，无需重新分析整份简历。' : rewriteRunning && currentRewrite ? '当前建议正在生成改写。' : '尚未生成候选内容，请先生成当前建议的改写；需要补充事实的建议请自行编辑。'}</p>
        {!canGenerate && !rewriteRunning && state !== 'ready' && <p className="rw-muted">{!reference?.analysis ? '请先完成一次简历分析；之后可连续修改。' : ''}</p>}
        <div className="rw-rewrite-controls"><button className="btn-secondary" disabled={!canGenerate} onClick={() => void rewrite()}>{rewriteRunning && currentRewrite ? '正在生成…' : suggestion.after ? '重新生成当前改写' : '生成当前建议的改写'}</button></div>
        <div className="rw-review-actions"><button className="btn-secondary" onClick={() => { setEditModule(adviceModule); setTab('edit'); }}>自行编辑</button><button className="btn-primary" disabled={state !== 'ready' || !!busy} onClick={() => void adopt(suggestion)}><Check size={16}/>{state === 'applied' ? '已采纳' : '采纳此建议'}</button></div>
      </div>}
    </>}
    {tab === 'history' && <><h2>版本记录</h2><p className="rw-muted">恢复内容后会生成新版本，保留既有记录。</p>{versions.map(row => <div className="rw-version" key={row.id}><div><strong>版本 {row.revision}</strong><p>{new Date(row.createdAt).toLocaleString('zh-CN', { hour12: false })} · {row.analysis ? `${row.analysis.overallScore} 分` : '未评估'}</p></div><button className="btn-secondary" disabled={row.revision === snapshot.revision || saving || !!busy} onClick={() => setRestore(row)}>恢复内容</button></div>)}</>}
    </div><footer className="rw-editor-footer"><span>原稿保留，放心修改</span><div><button className="btn-secondary" disabled={!undo.length || !!busy} onClick={() => { setContent(undo[undo.length - 1]); setUndo(items => items.slice(0, -1)); setAccepted([]); }}><Undo2 size={14}/>撤销</button><button className="btn-secondary" disabled={saving || !!busy} onClick={() => void save().then(result => { if (result) setNotice('当前修改已保存至服务器。'); })}><Save size={14}/>{saving ? '保存中…' : dirty ? '保存' : '已保存'}</button></div></footer></section>
    <section className="rw-preview"><header><span><Eye size={16}/>实时预览</span><span>原稿模板</span></header>
      {isPdf ? <OriginalResumePreview id={id} content={content} originalUrl={originalUrl} unmodified={unmodified}/>
        : <div className="rw-empty">当前文件格式暂不支持保留模板编辑，请使用 PDF 原稿。</div>}
      {originalError && <div className="rw-failure" role="alert">{originalError}<button className="btn-secondary" onClick={() => setOriginalRetry(n => n + 1)}>重试加载原稿</button></div>}
      <footer>预览与 PDF 导出使用相同样式，内容调整后自动换行、分页。</footer></section></div>
    {restore && <div className="rw-overlay"><section role="dialog" aria-modal="true" aria-labelledby="rw-restore"><h2 id="rw-restore">恢复版本 {restore.revision} 的内容？</h2><p>当前未保存的修改将被替换，恢复后另存为新版本。</p><div><button className="btn-secondary" onClick={() => setRestore(null)}>取消</button><button className="btn-primary" onClick={() => { setUndo(items => [...items, content]); setContent(restore.content); setTemplate(restore.template); setAccepted(restore.accepted); setRestore(null); setTab('edit'); }}>恢复到编辑区</button></div></section></div>}
    {exportOpen && <div className="rw-overlay"><section role="dialog" aria-modal="true" aria-labelledby="rw-export"><button className="btn-icon rw-close" aria-label="关闭导出" disabled={!!busy} onClick={() => setExportOpen(false)}><X size={18}/></button><h2 id="rw-export">导出当前简历</h2><p>导出前会保存当前修改。请核实个人信息、经历和日期。</p>{error && <p role="alert">{error}</p>}{saveError && <p role="alert">{saveError}</p>}<button className="btn-secondary rw-export-option" disabled={saving || !!busy} onClick={() => void download('pdf')}><FileText size={18}/>{busy === 'pdf' ? '正在生成…' : '下载 PDF 文档'}</button><button className="btn-secondary rw-export-option" disabled={saving || !!busy} onClick={() => void download('docx')}><FileText size={18}/>{busy === 'docx' ? '正在生成…' : '下载可编辑 Word 文档 (.docx)'}</button><small>Word 文档可继续编辑；需使用原稿同款字体，分页可能与 PDF 不同。</small></section></div>}
  </div>;
}
