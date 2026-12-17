import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { ArrowLeft, ArrowRight, BookOpen, Bookmark, Check, ChevronDown, FileText, FolderOpen, Layers, Loader2, MessageSquare, Plus, RefreshCw, Search, Send, Settings2, Sparkles, Target, Upload, X } from 'lucide-react';
import { knowledgeBaseApi, type KnowledgeBaseItem, type KnowledgeBaseQuestion } from '../api/knowledgebase';
import { ragChatApi, type RagChatMessage, type RagChatSessionListItem } from '../api/ragChat';
import { knowledgeSpaceApi } from '../api/knowledgeSpace';
import type { KnowledgeSpace, StudyEntry } from '../types/knowledgeSpace';
import { ROUTES } from '../constants/routes';
import GenerateKnowledgeBaseQuestionsModal, { type GenerateQuestionsConfig } from '../components/knowledgebaseInterview/GenerateKnowledgeBaseQuestionsModal';
import { DIFFICULTY_OPTIONS } from '../constants/knowledgebaseInterview';
import './knowledge-workspace.css';

const errorText = (e: unknown) => e instanceof Error ? e.message : '操作失败，请重试';
const statusText = (d: KnowledgeBaseItem) => ({ COMPLETED: '已就绪', PENDING: '等待解析', PROCESSING: '解析中', FAILED: '解析失败' })[d.vectorStatus];
const sourceDivider = '参考片段（本次检索提供）：';
function splitEvidence(content: string) {
  const index = content.indexOf(sourceDivider);
  return index < 0 ? { body: content, sources: '' } : { body: content.slice(0, index).replace(/\n*---\s*$/, ''), sources: content.slice(index + sourceDivider.length) };
}

export default function KnowledgeWorkspacePage() {
  const [params, setParams] = useSearchParams();
  const location = useLocation();
  const [spaces, setSpaces] = useState<KnowledgeSpace[]>([]);
  const [documents, setDocuments] = useState<KnowledgeBaseItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [editor, setEditor] = useState<KnowledgeSpace | 'new' | null>(null);
  const load = async () => {
    setLoading(true); setError('');
    const results = await Promise.allSettled([knowledgeSpaceApi.list(), knowledgeBaseApi.getAllKnowledgeBases()]);
    if (results[0].status === 'fulfilled') setSpaces(results[0].value);
    if (results[1].status === 'fulfilled') setDocuments(results[1].value);
    const failure = results.find(r => r.status === 'rejected');
    if (failure?.status === 'rejected') setError(errorText(failure.reason));
    setLoading(false);
  };
  useEffect(() => { void load(); }, []);
  const space = spaces.find(s => s.id === Number(params.get('space')));
  const tab = params.get('tab') || (location.pathname === ROUTES.knowledgebaseInterview ? 'practice' : 'chat');
  const openSpace = (id: number, nextTab = tab) => setParams({ space: String(id), tab: nextTab });
  return <div className="kws">
    <aside className="kws-sidebar"><h2><BookOpen size={18}/>我的知识库</h2><button className="btn-secondary" onClick={() => setEditor('new')}><Plus size={16}/>新建知识库</button><p className="kws-label">学习空间</p>
      {spaces.map(s => <button key={s.id} className={'kws-library ' + (space?.id === s.id ? 'selected' : '')} onClick={() => openSpace(s.id)}><FolderOpen size={17}/><span>{s.name}<small>{s.documentIds.length} 份资料</small></span></button>)}
      <Link className="kws-files-link" to={ROUTES.knowledgebaseFiles}><Settings2 size={15}/>全部文件与分类管理</Link>
    </aside>
    <section className="kws-main">
      {error && <div role="alert" className="kws-error">{error}<button onClick={() => void load()}>重新加载</button></div>}
      {loading ? <div className="kws-empty"><Loader2 className="animate-spin"/>正在加载学习空间…</div> : space ? <SpaceWorkspace key={space.id + '-' + space.version} space={space} documents={documents} tab={tab} onTab={t => openSpace(space.id, t)} onEdit={() => setEditor(space)} onRefresh={load}/> : <>
        <div className="kws-heading"><div><h1>我的知识库</h1><p>围绕一个主题整理资料，学懂它，再练习表达。</p></div><button className="btn-primary" onClick={() => setEditor('new')}><Plus size={16}/>新建知识库</button></div>
        {!spaces.length ? <div className="kws-empty"><FolderOpen size={34}/><h2>把相关资料放在一起</h2><p>已有文件保持不变。新建一个知识库，选入资料即可开始问答和练习。</p><button className="btn-primary" onClick={() => setEditor('new')}>创建第一个知识库</button></div> : <div className="kws-space-grid">{spaces.map(s => <button className="kws-space-card" key={s.id} onClick={() => openSpace(s.id)}><FolderOpen size={26}/><h2>{s.name}</h2><p>{s.description || '进入知识库，开始问答与练习。'}</p><small>{s.documentIds.length} 份资料</small><span>进入学习空间 <ArrowRight size={16}/></span></button>)}</div>}
        <Link className="kws-files-link" to={ROUTES.knowledgebaseFiles}>查看已有的 {documents.length} 份文件 <ArrowRight size={15}/></Link>
      </>}
    </section>
    {editor && <SpaceEditor space={editor} documents={documents} onClose={() => setEditor(null)} onSaved={s => { setSpaces(all => [s, ...all.filter(v => v.id !== s.id)]); setEditor(null); openSpace(s.id); }}/>}
  </div>;
}

function SpaceEditor({ space, documents, onClose, onSaved }: { space: KnowledgeSpace | 'new'; documents: KnowledgeBaseItem[]; onClose: () => void; onSaved: (space: KnowledgeSpace) => void }) {
  const [name, setName] = useState(space === 'new' ? '' : space.name);
  const [description, setDescription] = useState(space === 'new' ? '' : space.description || '');
  const [ids, setIds] = useState<number[]>(space === 'new' ? [] : space.documentIds);
  const [keyword, setKeyword] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const save = async () => {
    setSaving(true); setError('');
    try {
      const data = { name: name.trim(), description, documentIds: ids, version: space === 'new' ? undefined : space.version };
      onSaved(space === 'new' ? await knowledgeSpaceApi.create(data) : await knowledgeSpaceApi.update(space.id, data));
    } catch (e) { setError(errorText(e)); } finally { setSaving(false); }
  };
  return <div className="kws-overlay"><section className="kws-dialog" role="dialog" aria-modal="true" aria-label="编辑知识库" onKeyDown={e => { if (e.key === 'Escape' && !saving) onClose(); }}>
    <div className="kws-heading"><h2>{space === 'new' ? '新建知识库' : '编辑知识库与资料'}</h2><button aria-label="关闭" disabled={saving} onClick={onClose}><X size={20}/></button></div>
    <label>知识库名称<input autoFocus maxLength={100} value={name} onChange={e => setName(e.target.value)} placeholder="例如：Agent 开发与工程实践"/></label>
    <label>简介<textarea maxLength={500} value={description} onChange={e => setDescription(e.target.value)} placeholder="这组资料的学习目标"/></label>
    <div className="kws-heading"><h3>选择资料 · 已选 {ids.length}</h3><Link to={ROUTES.knowledgebaseUpload}>上传新资料</Link></div>
    <input aria-label="筛选可选资料" placeholder="搜索已有文件" value={keyword} onChange={e => setKeyword(e.target.value)}/>
    <div className="kws-options">{documents.filter(d => d.name.includes(keyword) || d.originalFilename.includes(keyword)).map(d => <label key={d.id}><input type="checkbox" checked={ids.includes(d.id)} onChange={() => setIds(all => all.includes(d.id) ? all.filter(v => v !== d.id) : [...all, d.id])}/><span>{d.name}<small>{statusText(d)}</small></span></label>)}</div>
    {error && <p role="alert" className="kws-error">{error}</p>}
    <div className="kws-actions"><button className="btn-secondary" disabled={saving} onClick={onClose}>取消</button><button className="btn-primary" disabled={!name.trim() || saving || ids.length > 100} onClick={() => void save()}>{saving ? '保存中…' : '保存知识库'}</button></div>
  </section></div>;
}

function SpaceWorkspace({ space, documents, tab, onTab, onEdit, onRefresh }: { space: KnowledgeSpace; documents: KnowledgeBaseItem[]; tab: string; onTab: (tab: string) => void; onEdit: () => void; onRefresh: () => Promise<void> }) {
  const navigate = useNavigate();
  const available = documents.filter(d => space.documentIds.includes(d.id));
  const [selected, setSelected] = useState(available.filter(d => d.vectorStatus === 'COMPLETED').map(d => d.id));
  const [drawer, setDrawer] = useState<'scope' | 'evidence' | null>(null);
  const [evidence, setEvidence] = useState('');
  const [entries, setEntries] = useState<StudyEntry[]>([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [keyword, setKeyword] = useState('');
  const [notice, setNotice] = useState('');
  const [questions, setQuestions] = useState<KnowledgeBaseQuestion[]>([]);
  const [questionsLoading, setQuestionsLoading] = useState(false);
  const [questionError, setQuestionError] = useState('');
  const [mode, setMode] = useState<'practice' | 'interview'>('practice');
  const [difficulty, setDifficulty] = useState('mid');
  const [count, setCount] = useState(3);
  const [practice, setPractice] = useState<KnowledgeBaseQuestion[]>([]);
  const [step, setStep] = useState(0);
  const [answer, setAnswer] = useState('');
  const [revealed, setRevealed] = useState(false);
  const [hint, setHint] = useState(false);
  const [generate, setGenerate] = useState<KnowledgeBaseItem | null>(null);
  const [generationError, setGenerationError] = useState('');
  const [scopeVersion, setScopeVersion] = useState(0);
  const [followup, setFollowup] = useState('');
  const current = practice[step];
  const entryLoad = async () => {
    try { setEntries(await knowledgeSpaceApi.entries(space.id)); } catch (e) { setError(errorText(e)); }
  };
  useEffect(() => { void entryLoad(); }, [space.id]);
  const loadQuestions = async () => {
    setQuestionsLoading(true); setQuestionError('');
    try { setQuestions(await knowledgeSpaceApi.questions(space.id, selected)); }
    catch (e) { setQuestionError(errorText(e)); setQuestions([]); }
    setQuestionsLoading(false);
  };
  const selectedKey = selected.join(',');
  useEffect(() => {
    let cancelled = false;
    setQuestionsLoading(true); setQuestionError('');
    knowledgeSpaceApi.questions(space.id, selected)
      .then(list => { if (!cancelled) setQuestions(list); })
      .catch(e => { if (!cancelled) { setQuestionError(errorText(e)); setQuestions([]); } })
      .finally(() => { if (!cancelled) setQuestionsLoading(false); });
    return () => { cancelled = true; };
  }, [selectedKey]);
  const saveEntry = async (kind: StudyEntry['kind'], title: string, content: string, questionId?: number) => {
    setBusy(true); setError('');
    try {
      const entry = await knowledgeSpaceApi.addEntry(space.id, { kind, title: title.slice(0, 300), content, questionId });
      setEntries(all => [entry, ...all]); setNotice(kind === 'NOTE' ? '已保存笔记' : '已加入待巩固');
    } catch (e) { setError(errorText(e)); } finally { setBusy(false); }
  };
  const eligible = questions.filter(q => q.difficulty === difficulty);
  const start = async () => {
    if (!selected.length || !eligible.length) return;
    setError('');
    if (mode === 'practice') {
      setPractice([...eligible].sort(() => Math.random() - .5).slice(0, count));
      setStep(0); setAnswer(''); setRevealed(false); setHint(false);
    } else {
      setBusy(true);
      try {
        const session = await knowledgeSpaceApi.startInterview(space.id, selected, difficulty, Math.min(count, eligible.length));
        navigate(ROUTES.knowledgeSpaceInterview(session.sessionId, space.id), { state: { knowledgeBaseId: selected[0] } });
      } catch (e) { setError(errorText(e)); } finally { setBusy(false); }
    }
  };
  const doGenerate = async (config: GenerateQuestionsConfig) => {
    if (!generate) return;
    setBusy(true); setGenerationError('');
    try { await knowledgeBaseApi.generateQuestions(generate.id, config); setGenerate(null); setNotice('生成任务已提交，可在题目管理中查看进度并启用题目'); await onRefresh(); }
    catch (e) { setGenerationError(errorText(e)); } finally { setBusy(false); }
  };
  return <>
    <div className="kws-heading"><div><h1>{space.name}</h1><p>{space.description || '从自己的资料出发，理解知识，练习表达。'}</p></div><button className="btn-secondary" onClick={() => setDrawer('scope')}><Layers size={16}/>{selected.length} 份资料<ChevronDown size={14}/></button></div>
    <div className="kws-tabs" role="tablist" aria-label="知识库功能">{[{ id: 'chat', name: '学习问答', icon: MessageSquare }, { id: 'practice', name: '面试练习', icon: Target }, { id: 'documents', name: '资料', icon: FileText }, { id: 'notes', name: '学习记录', icon: Bookmark }].map(t => <button role="tab" aria-selected={tab === t.id} key={t.id} onClick={() => onTab(t.id)} className={tab === t.id ? 'selected' : ''}><t.icon size={16}/>{t.name}</button>)}</div>
    {notice && <div role="status" className="kws-notice">{notice}<button aria-label="关闭提示" onClick={() => setNotice('')}><X size={15}/></button></div>}
    {error && <div role="alert" className="kws-error">{error}<button onClick={() => { setError(''); void entryLoad(); }}>重试加载记录</button></div>}
    {space.documentIds.length > available.length && <div className="kws-notice">部分关联资料已删除，请编辑知识库重新选择资料。</div>}
    <div hidden={tab !== 'chat'}><WorkspaceChat key={scopeVersion} ids={selected} spaceId={space.id} prefill={followup} onSources={() => setDrawer('scope')} onEvidence={s => { setEvidence(s); setDrawer('evidence'); }} onSave={(title, content) => void saveEntry('NOTE', title, content)} onPractice={() => onTab('practice')} saving={busy}/></div>
    {tab === 'practice' && <div className="kws-practice">
      {current ? <>
        <div className="kws-heading"><button onClick={() => setPractice([])}><ArrowLeft size={16}/>结束专项练习</button><small>第 {step + 1} / {practice.length} 题</small></div><progress value={step + 1} max={practice.length}/>
        <small>{current.knowledgeBaseName} / {current.category}</small><h2 className="kws-question">{current.question}</h2>
        <label>你的回答<textarea value={answer} onChange={e => setAnswer(e.target.value)} placeholder="说明你的思路和判断依据…" disabled={revealed}/></label>
        {!revealed ? <><div className="kws-actions"><button onClick={() => setHint(!hint)}><Sparkles size={15}/>{hint ? '收起提示' : '查看思考提示'}</button><button className="btn-primary" disabled={!answer.trim()} onClick={() => setRevealed(true)}>提交并对照参考</button></div>{hint && <p className="kws-hint">{current.topicSummary || '先解释核心概念，再结合场景说明选择依据与限制。'}</p>}</> : <>
          <section className="kws-reference"><h3>对照参考，检查遗漏</h3><p>本练习提供题库参考，不生成自动评分。可对照要点判断需要补学的内容。</p><ReactMarkdown remarkPlugins={[remarkGfm]}>{current.referenceAnswer || '这道题暂未维护参考答案。'}</ReactMarkdown>{current.keyPoints.length > 0 && <ul>{current.keyPoints.map(k => <li key={k}>{k}</li>)}</ul>}{current.sourceContext && <button onClick={() => { setEvidence(current.sourceContext!); setDrawer('evidence'); }}>查看题目来源 <ArrowRight size={14}/></button>}</section>
          <div className="kws-actions"><button disabled={busy || entries.some(e => e.questionId === current.id && e.kind === 'REVIEW' && !e.mastered)} onClick={() => void saveEntry('REVIEW', current.question, '我的回答：\n' + answer + '\n\n参考答案：\n' + (current.referenceAnswer || '') + '\n\n资料依据：\n' + (current.sourceContext || ''), current.id)}><Bookmark size={15}/>标记待巩固</button><button className="btn-primary" onClick={() => { if (step + 1 === practice.length) { setPractice([]); onTab('notes'); setNotice('本轮练习结束，已标记的知识点可在学习记录中复习'); } else { setStep(s => s + 1); setAnswer(''); setRevealed(false); setHint(false); } }}>{step + 1 === practice.length ? '完成练习' : '下一题'}<ArrowRight size={15}/></button></div>
        </>}
      </> : <>
        <h2>学会了，也要说得清楚。</h2><p>专项练习逐题对照参考；模拟面试连续作答，结束后由 AI 统一评估。</p>
        <div className="kws-mode-grid">{[{ id: 'practice' as const, title: '专项练习', text: '一题一答，答后对照参考。适合查漏补缺，边练边学。', icon: Target }, { id: 'interview' as const, title: '模拟面试', text: '从所选资料的题库组卷，结束后统一评估，保留真实面试记录。', icon: MessageSquare }].map(m => <button key={m.id} aria-pressed={mode === m.id} className={'kws-mode ' + (mode === m.id ? 'selected' : '')} onClick={() => setMode(m.id)}><m.icon size={25}/><h3>{m.title}</h3><p>{m.text}</p></button>)}</div>
        <div className="kws-config"><label>难度<select value={difficulty} onChange={e => setDifficulty(e.target.value)}>{DIFFICULTY_OPTIONS.map(d => <option key={d.value} value={d.value}>{d.label}</option>)}</select></label><label>练习题量<select value={count} onChange={e => setCount(Number(e.target.value))}>{[1, 3, 5, 10].map(n => <option key={n} value={n}>{n} 道</option>)}</select></label></div>
        {questionError ? <div role="alert" className="kws-error">题目加载失败：{questionError}<button onClick={() => void loadQuestions()}>重新加载题目</button></div> : <div className="kws-heading"><div><strong>{questionsLoading ? '正在读取题目…' : '本次可练 ' + Math.min(count, eligible.length) + ' 道'}</strong><p>{selected.length} 份资料 · 当前难度有 {eligible.length} 道启用题目{eligible.length < count ? '，将按现有题量开始' : ''}</p></div><button className="btn-primary" disabled={busy || questionsLoading || !!questionError || !eligible.length} onClick={() => void start()}>{busy ? '创建中…' : '开始' + (mode === 'practice' ? '专项练习' : '模拟面试')}<ArrowRight size={15}/></button></div>}
        {!questionsLoading && !eligible.length && !questionError && <div className="kws-hint">当前范围还没有符合难度的启用题目。可以在下方生成题目，审核后启用；也可以调整资料或难度。</div>}
        <details className="kws-management"><summary>题目维护与生成</summary>{available.map(d => <div className="kws-document" key={d.id}><FileText size={17}/><span>{d.name}<small>{d.questionGenStatus === 'PROCESSING' || d.questionGenStatus === 'QUEUED' ? '题目生成中' : '维护参考答案与启用状态'}</small></span><button disabled={busy || d.vectorStatus !== 'COMPLETED' || ['QUEUED', 'PROCESSING'].includes(d.questionGenStatus)} onClick={() => setGenerate(d)}>生成题目</button><Link to={ROUTES.knowledgeSpaceQuestions(d.id, space.id)}>管理题目</Link></div>)}</details>
      </>}
    </div>}
    {tab === 'documents' && <div className="kws-documents"><div className="kws-heading"><div><h2>学习有据可查。</h2><p>问答与练习共享这一组资料，文件可在多个学习空间复用。</p></div><button className="btn-primary" onClick={onEdit}><Plus size={16}/>管理关联资料</button></div><div className="kws-heading"><label className="kws-search"><Search size={16}/><input aria-label="搜索资料" placeholder="搜索资料名称" value={keyword} onChange={e => setKeyword(e.target.value)}/></label><button className="btn-secondary" onClick={() => void onRefresh()}><RefreshCw size={15}/>刷新状态</button></div>
      {available.filter(d => d.name.includes(keyword) || d.originalFilename.includes(keyword)).map(d => <div key={d.id} className="kws-document"><FileText size={20}/><span><strong>{d.name}</strong><small>{d.originalFilename} · {(d.fileSize / 1024).toFixed(1)} KB</small>{d.vectorError && <small className="kws-danger">{d.vectorError}</small>}</span><small>{statusText(d)}</small>{d.vectorStatus === 'FAILED' && <button disabled={busy} onClick={async () => { setBusy(true); try { await knowledgeBaseApi.revectorize(d.id); await onRefresh(); } catch (e) { setError(errorText(e)); } finally { setBusy(false); } }}>重试解析</button>}<button disabled={busy} onClick={async () => { setBusy(true); try { const blob = await knowledgeBaseApi.downloadKnowledgeBase(d.id); const url = URL.createObjectURL(blob); const a = document.createElement('a'); a.href = url; a.download = d.originalFilename; a.click(); window.setTimeout(() => URL.revokeObjectURL(url), 1000); } catch (e) { setError(errorText(e)); } finally { setBusy(false); } }}>下载原文</button></div>)}
      {!available.length && <div className="kws-empty">还没有关联资料。<button onClick={onEdit}>选择已有资料</button></div>}<Link className="kws-files-link" to={ROUTES.knowledgebaseUpload}><Upload size={15}/>上传新资料</Link>
    </div>}
    {tab === 'notes' && <div className="kws-records"><h2>让每次学习留下积累。</h2><p>保存的笔记与待巩固知识点会保留在当前知识库。</p>{!entries.length && <div className="kws-empty">还没有学习记录。从问答保存笔记，或在专项练习中标记待巩固。</div>}{entries.map(e => <article className="kws-entry" key={e.id}><small>{e.kind === 'NOTE' ? '学习笔记' : e.mastered ? '已巩固' : '待巩固'} · {new Date(e.createdAt).toLocaleDateString('zh-CN')}</small><h3>{e.title}</h3><details><summary>查看内容</summary><ReactMarkdown remarkPlugins={[remarkGfm]}>{e.content}</ReactMarkdown></details><div className="kws-actions"><button onClick={() => { setFollowup('请结合资料解释这个知识点，并帮助我改进回答：' + e.title); onTab('chat'); }}>回到问答补学 <ArrowRight size={14}/></button>{e.kind === 'REVIEW' && <button disabled={busy} onClick={async () => { setBusy(true); try { const updated = await knowledgeSpaceApi.mastery(space.id, e.id, !e.mastered); setEntries(all => all.map(v => v.id === e.id ? updated : v)); } catch (err) { setError(errorText(err)); } finally { setBusy(false); } }}><Check size={15}/>{e.mastered ? '重新标记待巩固' : '标记已巩固'}</button>}</div></article>)}</div>}
    {drawer && <div className="kws-overlay" onClick={() => setDrawer(null)}><aside className="kws-drawer" role="dialog" aria-modal="true" aria-label={drawer === 'scope' ? '选择学习资料' : '资料依据'} onClick={e => e.stopPropagation()} onKeyDown={e => { if (e.key === 'Escape') setDrawer(null); }}><div className="kws-heading"><h2>{drawer === 'scope' ? '本次学习的资料' : '资料依据'}</h2><button autoFocus aria-label="关闭侧栏" onClick={() => setDrawer(null)}><X size={20}/></button></div>{drawer === 'scope' ? <><p>仅已就绪的资料可参与问答与练习。更改范围将开启新对话。</p>{available.map(d => <label className="kws-source" key={d.id}><input type="checkbox" disabled={d.vectorStatus !== 'COMPLETED'} checked={selected.includes(d.id)} onChange={() => { setSelected(all => all.includes(d.id) ? all.filter(v => v !== d.id) : [...all, d.id]); setScopeVersion(v => v + 1); setPractice([]); }}/><span>{d.name}<small>{statusText(d)}</small></span></label>)}<button className="btn-secondary" onClick={() => { setDrawer(null); onEdit(); }}>调整知识库关联资料</button></> : <><p>以下为实际检索提供的片段或题目保存的来源上下文；检索到片段不代表答案每一句都已被验证。</p><ReactMarkdown remarkPlugins={[remarkGfm]}>{evidence}</ReactMarkdown></>}</aside></div>}
    <GenerateKnowledgeBaseQuestionsModal open={!!generate} knowledgeBaseName={generate?.name || ''} submitting={busy} error={generationError} onClose={() => { if (!busy) setGenerate(null); }} onSubmit={doGenerate}/>
  </>;
}

function WorkspaceChat({ ids, spaceId, prefill, onSources, onEvidence, onSave, onPractice, saving }: { ids: number[]; spaceId: number; prefill: string; onSources: () => void; onEvidence: (sources: string) => void; onSave: (title: string, content: string) => void; onPractice: () => void; saving: boolean }) {
  const [sessions, setSessions] = useState<RagChatSessionListItem[]>([]);
  const [sessionId, setSessionId] = useState<number | null>(null);
  const [messages, setMessages] = useState<RagChatMessage[]>([]);
  const [input, setInput] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [historyOpen, setHistoryOpen] = useState(false);
  const alive = useRef(true);
  const abort = useRef<AbortController | null>(null);
  const bottom = useRef<HTMLDivElement>(null);
  useEffect(() => { alive.current = true; return () => { alive.current = false; abort.current?.abort(); }; }, []);
  useEffect(() => { if (prefill) setInput(prefill); }, [prefill]);
  const loadSessions = async () => { try { const all = await ragChatApi.listSessions(); if (alive.current) setSessions(all.filter(s => s.knowledgeBaseIds?.length && s.knowledgeBaseIds.every(id => ids.includes(id)))); } catch (e) { if (alive.current) setError(errorText(e)); } };
  useEffect(() => { void loadSessions(); }, [spaceId]);
  useEffect(() => { bottom.current?.scrollIntoView({ block: 'nearest' }); }, [messages]);
  const ask = async (question = input) => {
    if (!question.trim() || busy || !ids.length) return;
    setBusy(true); setError(''); setInput('');
    abort.current = new AbortController();
    let activeSession = sessionId;
    try {
      if (!activeSession) { const session = await ragChatApi.createSession(ids, question.slice(0, 60)); activeSession = session.id; if (alive.current) setSessionId(session.id); }
      const user: RagChatMessage = { id: Date.now(), type: 'user', content: question, createdAt: new Date().toISOString() };
      const assistant: RagChatMessage = { ...user, id: user.id + 1, type: 'assistant', content: '' };
      if (alive.current) setMessages(all => [...all, user, assistant]);
      let content = '';
      const update = () => { if (alive.current) setMessages(all => all.map(m => m.id === assistant.id ? { ...m, content } : m)); };
      if (!alive.current) return;
      await ragChatApi.sendMessageStream(activeSession, question, chunk => { content += chunk; update(); }, () => { update(); void loadSessions(); }, e => { if (alive.current) setError(errorText(e)); }, abort.current.signal);
    } catch (e) { if (alive.current) { setError(errorText(e)); setInput(question); } } finally { if (alive.current) setBusy(false); }
  };
  const prompts = ['请解释这些资料中的核心概念，并给出来源依据', '这些资料之间有哪些联系和不同？', '基于资料，面试官可能追问哪些工程决策？'];
  return <div className="kws-chat"><div className="kws-heading"><small>基于已选的 {ids.length} 份资料回答</small><div className="kws-inline"><button disabled={busy} onClick={() => setHistoryOpen(!historyOpen)}>对话历史<ChevronDown size={14}/></button><button disabled={busy} onClick={() => { setMessages([]); setSessionId(null); setError(''); }}><Plus size={15}/>新对话</button></div></div>
    {historyOpen && <div className="kws-chat-history">{!sessions.length && <small>当前资料范围下还没有对话。</small>}{sessions.map(s => <button key={s.id} disabled={busy} onClick={async () => { setBusy(true); setError(''); try { const detail = await ragChatApi.getSessionDetail(s.id); if (alive.current) { setSessionId(s.id); setMessages(detail.messages); setHistoryOpen(false); } } catch (e) { setError(errorText(e)); } finally { if (alive.current) setBusy(false); } }}>{s.title}<small>{s.messageCount} 条消息</small></button>)}</div>}
    <div className="kws-chat-scroll" aria-live="polite">{!messages.length ? <div className="kws-welcome"><BookOpen size={30}/><h2>从一个好问题开始。</h2><p>解释一个概念、比较两种方案，或为下一场面试做准备。<br/>回答基于已选资料，资料不足时会说明。</p><div className="kws-prompts">{prompts.map(q => <button key={q} disabled={!ids.length || busy} onClick={() => void ask(q)}>{q}<ArrowRight size={15}/></button>)}</div>{!ids.length && <button className="btn-secondary" onClick={onSources}>选择已就绪的资料</button>}</div> : messages.map((m, index) => { const parsed = splitEvidence(m.content); return <article key={m.id} className={m.type === 'user' ? 'kws-user-message' : 'kws-assistant-message'}>{m.type === 'assistant' && <small className="kws-ai-label"><Sparkles size={15}/>学习助手</small>}<ReactMarkdown remarkPlugins={[remarkGfm]}>{parsed.body || (busy ? '正在查阅资料…' : '未收到回答，请重试。')}</ReactMarkdown>{m.type === 'assistant' && m.content && !busy && <div className="kws-message-actions"><button disabled={saving} onClick={() => onSave(messages[index - 1]?.content || '学习笔记', m.content)}><Bookmark size={14}/>保存笔记</button>{parsed.sources && <button onClick={() => onEvidence(parsed.sources)}><FileText size={14}/>查看检索依据</button>}<button onClick={onPractice}><Target size={14}/>进入专项练习</button></div>}</article>; })}<div ref={bottom}/></div>
    {error && <div role="alert" className="kws-error">{error}<button disabled={busy} onClick={() => void loadSessions()}>重试加载历史</button></div>}
    <form className="kws-composer" onSubmit={e => { e.preventDefault(); void ask(); }}><textarea aria-label="向知识库提问" value={input} disabled={busy} onChange={e => setInput(e.target.value)} onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); void ask(); } }} placeholder="想弄懂哪个知识点？向你的资料提问…"/><div className="kws-heading"><button type="button" disabled={busy} onClick={onSources}><Layers size={14}/>{ids.length} 份资料<ChevronDown size={13}/></button><button className="btn-primary" disabled={busy || !ids.length || !input.trim()} aria-label="发送问题">{busy ? <Loader2 size={17} className="animate-spin"/> : <Send size={17}/>}</button></div></form><small className="kws-disclaimer">AI 回答可能存在偏差，请结合原文核验。Enter 发送，Shift + Enter 换行。</small>
  </div>;
}

