import LearningMaterialsEmpty from '../components/LearningMaterialsEmpty';
import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, BookOpen, Loader2, Mic, RefreshCw, Send, Trash2 } from 'lucide-react';
import { practiceApi } from '../api/practice';
import { knowledgeBaseApi, type KnowledgeBaseItem } from '../api/knowledgebase';
import type { BookMaterials, BookUpdate, PracticeMode, QuestionBookDetail } from '../types/practice';
import type { ReviewSource } from '../types/review';
import { masteryLabels, questionTypes, weaknessReasons } from '../constants/practice';
import { ROUTES } from '../constants/routes';
import { createUuid } from '../utils/uuid';
import { usePracticeRecorder } from '../hooks/usePracticeRecorder';
import AudioRecorder from '../components/AudioRecorder';
import PracticeAttemptCard from '../components/PracticeAttemptCard';
import PracticeAudio from '../components/PracticeAudio';
import ConfirmDialog from '../components/ConfirmDialog';

export default function QuestionPracticePage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const [data, setData] = useState<QuestionBookDetail | null>(null), [error, setError] = useState('');
  const [refreshKey, setRefreshKey] = useState(0), [busy, setBusy] = useState(false), [confirm, setConfirm] = useState(false);
  const [metadata, setMetadata] = useState<BookUpdate | null>(null), [topics, setTopics] = useState('');
  const [activeId, setActiveId] = useState<string>(), [answer, setAnswer] = useState('');
  const [kbLoaded, setKbLoaded] = useState(false);
  const [knowledgeBases, setKnowledgeBases] = useState<KnowledgeBaseItem[]>([]), [selected, setSelected] = useState<number[]>([]), [kbError, setKbError] = useState('');
  const [maxAudioSeconds, setMaxAudioSeconds] = useState(300), [materialResults, setMaterialResults] = useState<BookMaterials | null>(null);
  const [source, setSource] = useState<ReviewSource | null>(null), [notice, setNotice] = useState('');
  const currentId = useRef(id), alive = useRef(true), mutating = useRef(false), dirty = useRef(false);
  const metadataDirty = useRef(false);
  const createRequest = useRef<{ mode: PracticeMode; requestId: string }>();
  currentId.current = id;
  const drafts = data?.attempts.filter(a => a.status === 'DRAFT') ?? [];
  const draft = activeId ? drafts.find(a => a.id === activeId) : drafts[drafts.length - 1];
  const recorder = usePracticeRecorder(draft?.id, maxAudioSeconds);

  useEffect(() => {
    alive.current = true; setData(null); setError(''); setActiveId(undefined); setMetadata(null);
    setMaterialResults(null); setSource(null); setAnswer(''); setNotice(''); setSelected([]); setBusy(false);
    createRequest.current = undefined; mutating.current = false;
    metadataDirty.current = false;
    return () => { alive.current = false; };
  }, [id]);
  useEffect(() => {
    const controller = new AbortController(); let timer: ReturnType<typeof setTimeout>;
    const load = async () => {
      try {
        const result = await practiceApi.detail(id, controller.signal);
        if (controller.signal.aborted) return;
        setData(result);
        if (result.attempts.some(a => a.status === 'PENDING' || a.status === 'DRAFT' && (a.audioStatus === 'PENDING' || a.asrStatus === 'PENDING'))) timer = setTimeout(load, 2500);
      } catch (err) { if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '读取练习失败'); }
    };
    void load();
    return () => { controller.abort(); clearTimeout(timer); };
  }, [id, refreshKey]);
  useEffect(() => {
    let live = true;
    knowledgeBaseApi.getAllKnowledgeBases().then(items => { if (live) setKnowledgeBases(items); })
      .catch(err => { if (live) setKbError(err instanceof Error ? err.message : '知识库读取失败'); }).finally(() => { if (live) setKbLoaded(true); });
    practiceApi.capabilities().then(value => { if (live) setMaxAudioSeconds(value.maxAudioSeconds); }).catch(() => undefined);
    return () => { live = false; };
  }, []);
  useEffect(() => {
    if (!data?.entry || metadataDirty.current) return;
    setMetadata({ favorite: data.entry.favorite, mastery: data.entry.mastery, questionType: data.entry.questionType, reasons: data.entry.reasons, topics: data.entry.topics });
    setTopics(data.entry.topics.join('，'));
  }, [data?.entry]);
  useEffect(() => { if (data?.entry.sourceKind === 'ALGORITHM') navigate(ROUTES.algorithm(data.entry.questionKey), { replace: true }); }, [data?.entry, navigate]);
  useEffect(() => { setAnswer(''); dirty.current = false; }, [draft?.id]);
  useEffect(() => { if (!dirty.current && draft?.originalTranscript) setAnswer(draft.originalTranscript); }, [draft?.id, draft?.originalTranscript]);

  const execute = useCallback(async (action: () => Promise<unknown>, after?: () => void) => {
    if (mutating.current) return;
    const startedFor = id; mutating.current = true; setBusy(true); setError(''); setNotice('');
    try {
      await action();
      if (alive.current && startedFor === currentId.current) { after?.(); setRefreshKey(n => n + 1); }
    } catch (err) { if (alive.current && startedFor === currentId.current) { setError(err instanceof Error ? err.message : '操作失败，请重试'); setRefreshKey(n => n + 1); } }
    finally { if (startedFor === currentId.current) { mutating.current = false; if (alive.current) setBusy(false); } }
  }, [id]);

  const create = (mode: PracticeMode) => {
    if (!createRequest.current || createRequest.current.mode !== mode) createRequest.current = { mode, requestId: createUuid() };
    const request = createRequest.current;
    void execute(async () => { const value = await practiceApi.create(id, request); if (currentId.current === id) { setActiveId(value.id); createRequest.current = undefined; } });
  };
  const saveMetadata = () => {
    if (!metadata) return;
    const body = { ...metadata, topics: topics.split(/[,，]/).map(s => s.trim()).filter(Boolean) };
    void execute(() => practiceApi.update(id, body), () => { metadataDirty.current = false; setNotice('分类和掌握状态已保存'); });
  };
  const editMetadata = (changes: Partial<BookUpdate>) => { metadataDirty.current = true; setMetadata(value => value ? { ...value, ...changes } : value); };
  const searchMaterials = () => void execute(async () => {
    const value = await practiceApi.materials(id, selected);
    if (currentId.current === id) { setMaterialResults(value); setSource(null); }
  });
  const openMaterial = (index: number) => void execute(async () => {
    if (!materialResults) return;
    const value = await practiceApi.material(id, materialResults.id, index);
    if (currentId.current === id) setSource(value);
  });
  const downloadMaterial = () => void execute(async () => {
    if (!source?.available) return;
    const file = await knowledgeBaseApi.downloadKnowledgeBase(source.knowledgeBaseId);
    if (currentId.current !== id || !alive.current) return;
    const url = URL.createObjectURL(file), link = document.createElement('a'); link.href = url; link.download = source.documentName; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
  });
  const completed = data?.attempts.filter(a => a.submittedAt).sort((a, b) => Date.parse(a.submittedAt!) - Date.parse(b.submittedAt!)) ?? [];
  const first = completed[0], recent = completed[completed.length - 1];
  const comparisons = data ? [
    { name: '原始回答', answer: data.baseline?.evaluatedAnswer ?? data.original.answer, score: data.baseline?.analysis?.content?.score,
      provider: data.baseline?.provider, model: data.baseline?.model, rule: data.baseline?.ruleVersion },
    { name: '首次练习', answer: first?.answer, score: first?.analysis?.content?.score, provider: first?.provider, model: first?.model, rule: first?.ruleVersion },
    { name: '最近练习', answer: recent?.answer, score: recent?.analysis?.content?.score, provider: recent?.provider, model: recent?.model, rule: recent?.ruleVersion },
  ] : [];
  const savedVoice = draft?.mode === 'VOICE' && draft.audioStatus === 'SAVED';
  const voiceReady = draft?.mode !== 'VOICE' || savedVoice && ['COMPLETED', 'FAILED', 'PARTIAL'].includes(draft?.asrStatus ?? '');

  return <div className="mx-auto max-w-6xl pb-12">
    <div className="mb-5 flex flex-wrap items-center justify-between gap-3"><Link to={ROUTES.questionBook} className="flex items-center gap-2 text-sm text-slate-500"><ArrowLeft className="h-4 w-4" />返回薄弱题本</Link><div className="flex gap-4 text-sm"><button onClick={() => setRefreshKey(n => n + 1)} className="flex items-center gap-1 text-primary-600"><RefreshCw className="h-4 w-4" />刷新</button>{data && <button onClick={() => setConfirm(true)} className="flex items-center gap-1 text-red-600"><Trash2 className="h-4 w-4" />移出题本</button>}</div></div>
    {error && <p role="alert" className="mb-4 rounded-xl bg-red-50 p-4 text-red-700">{error}</p>}
    {notice && <p role="status" className="mb-4 text-sm text-emerald-600">{notice}</p>}
    {!data && !error && <Loader2 aria-label="读取题目中" className="mx-auto h-8 w-8 animate-spin text-primary-500" />}
    {data && <>
      <section className="rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
        <h1 className="whitespace-pre-wrap text-xl font-semibold leading-8">{data.entry.question}</h1>
        <p className="mt-2 text-xs text-slate-500">{data.entry.automatic ? '可靠复盘自动收录' : '手动收藏'} · 已提交 {data.entry.practiceCount} 次练习</p>
        {data.entry.questionType === 'ALGORITHM' && <Link className="mt-3 block text-primary-600" to={ROUTES.algorithms + '?q=' + encodeURIComponent(data.entry.topics[0] || '')}>查找相关算法编码练习</Link>}
        {data.entry.textSessionId || data.entry.voiceSessionId ? <Link to={ROUTES.interviewReview(data.entry.sourceKind === 'VOICE' ? 'VOICE' : 'TEXT', data.entry.textSessionId ?? data.entry.voiceSessionId!)} className="mt-3 inline-block text-sm text-primary-600">查看原面试复盘</Link> : <p className="mt-3 text-xs text-slate-500">原面试记录已删除，题目快照和独立练习仍可使用。</p>}
        <details className="mt-4 text-sm"><summary className="cursor-pointer font-medium">原面试问题组与回答上下文</summary><div className="mt-3 space-y-3">{data.context.map(q => <div key={q.key} className="rounded-xl bg-slate-50 p-4 dark:bg-slate-900/40"><p className="whitespace-pre-wrap font-medium">{q.parentKey ? '追问：' : '主问题：'}{q.question}</p><p className="mt-2 whitespace-pre-wrap leading-7 text-slate-500">{q.answer || '原面试未作答'}</p></div>)}</div></details>
      </section>
      {metadata && <section className="mt-5 rounded-xl border border-slate-200 bg-white p-5 text-sm dark:border-slate-700 dark:bg-slate-800">
        <h2 className="mb-3 font-semibold">分类与掌握状态</h2><div className="flex flex-wrap items-center gap-4">
          <label>问题类型 <select aria-label="问题类型" value={metadata.questionType} onChange={e => editMetadata({ questionType: e.target.value as BookUpdate['questionType'] })} className="ml-2 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600">{Object.entries(questionTypes).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
          <label>掌握状态 <select aria-label="掌握状态" value={metadata.mastery} onChange={e => editMetadata({ mastery: e.target.value as BookUpdate['mastery'] })} className="ml-2 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600">{Object.entries(masteryLabels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
          <label className="flex items-center gap-2"><input type="checkbox" checked={metadata.favorite} onChange={e => editMetadata({ favorite: e.target.checked })} />收藏</label>
        </div><div className="mt-4 flex flex-wrap gap-3">{weaknessReasons.map(reason => <label key={reason} className="flex items-center gap-2"><input type="checkbox" checked={metadata.reasons.includes(reason)} onChange={e => editMetadata({ reasons: e.target.checked ? [...metadata.reasons, reason] : metadata.reasons.filter(r => r !== reason) })} />{reason}</label>)}</div>
        <label className="mt-4 block">技术主题（逗号分隔，最多10个）<input aria-label="技术主题" maxLength={330} value={topics} onChange={e => { metadataDirty.current = true; setTopics(e.target.value); }} className="mt-2 w-full rounded-xl border border-slate-200 bg-transparent p-3 dark:border-slate-600" /></label>
        <p className="mt-2 text-xs text-slate-500">是否掌握由你确认，单次 AI 得分不会自动改变掌握状态。</p>
        <button disabled={busy} onClick={saveMetadata} className="mt-3 rounded-full bg-primary-600 px-4 py-2 text-white disabled:opacity-50">保存分类与状态</button>
      </section>}
      <section className="mt-5 rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
        <h2 className="flex items-center gap-2 font-semibold"><BookOpen className="h-4 w-4" />学习资料</h2><p className="mt-2 text-xs text-slate-500">选择个人知识库，先复习资料，再在下方重练。</p>
        {kbError && <p className="mt-2 text-sm text-amber-600">{kbError}</p>}
        {kbLoaded && !kbError && !knowledgeBases.length && <LearningMaterialsEmpty />}<div className="mt-3 flex flex-wrap gap-3">{knowledgeBases.map(kb => <label key={kb.id} className="flex items-center gap-2 text-sm"><input type="checkbox" checked={selected.includes(kb.id)} disabled={busy || kb.vectorStatus !== 'COMPLETED' || selected.length >= 10 && !selected.includes(kb.id)} onChange={e => setSelected(ids => e.target.checked ? [...ids, kb.id] : ids.filter(value => value !== kb.id))} />{kb.name}</label>)}</div>
        <button disabled={busy || !selected.length} onClick={searchMaterials} className="mt-3 rounded-lg border border-primary-200 px-4 py-2 text-sm text-primary-600 disabled:opacity-50">查找学习资料</button>
        {materialResults && <div className="mt-3 text-sm"><p className="text-xs text-slate-500">{materialResults.message}</p>{materialResults.sources.map((item, index) => <button key={`${item.chunkId}-${index}`} disabled={busy || !item.available} onClick={() => openMaterial(index)} className="mt-3 mr-4 text-primary-600">{item.documentName}{item.chunkIndex != null ? ` · 片段 ${item.chunkIndex + 1}` : ''} · 查看原文</button>)}</div>}
        {source && <div role="region" aria-label="题本学习资料原文" className="mt-3 rounded-xl bg-primary-50 p-4 text-sm dark:bg-primary-950/30"><p className="font-medium">{source.documentName}</p><p className="mt-2 whitespace-pre-wrap leading-7">{source.available ? source.excerpt : source.reason}</p>{source.available && <button disabled={busy} onClick={downloadMaterial} className="mt-3 text-primary-600">下载原始资料</button>}</div>}
      </section>
      <section className="mt-5 rounded-xl border border-slate-200 bg-white p-5 dark:border-slate-700 dark:bg-slate-800">
        <h2 className="font-semibold">单题重练</h2><div className="mt-3 flex flex-wrap gap-3"><button disabled={busy || recorder.recording} onClick={() => create('TEXT')} className="rounded-full bg-primary-600 px-4 py-2 text-sm text-white disabled:opacity-50">新建文字练习</button><button disabled={busy || recorder.recording} onClick={() => create('VOICE')} className="flex items-center gap-1 rounded-xl border border-primary-200 px-4 py-2 text-sm text-primary-600 disabled:opacity-50"><Mic className="h-4 w-4" />新建语音练习</button></div>
        {drafts.length > 1 && <label className="mt-3 block text-sm">继续未完成练习 <select aria-label="未完成练习" value={draft?.id ?? ''} disabled={busy || recorder.recording} onChange={e => setActiveId(e.target.value)} className="ml-2 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600">{drafts.map((a, i) => <option key={a.id} value={a.id}>{a.mode === 'VOICE' ? '语音' : '文字'}草稿 {i + 1}</option>)}</select></label>}
        {draft && <div className="mt-5 space-y-4 rounded-xl border border-slate-200 p-4 dark:border-slate-600">
          <p className="text-sm font-medium">当前：{draft.mode === 'VOICE' ? '语音作答' : '文字作答'}</p>
          {draft.mode === 'VOICE' && <>
            <p className="text-xs text-slate-500">单次最长 {maxAudioSeconds} 秒。停止录音后上传并识别，核对转写后提交。</p>
            {draft.audioStatus === 'NONE' && <><AudioRecorder key={draft.id} isRecording={recorder.recording} onRecordingChange={recorder.onRecordingChange} onAudioData={recorder.onAudioData} disabled={busy} /><p className="text-center text-xs text-slate-500">已录制 {recorder.seconds.toFixed(1)} 秒</p>{recorder.preview && <audio controls src={recorder.preview} aria-label="待上传练习录音" />}<button disabled={busy || recorder.recording || !recorder.blob || recorder.seconds < 0.1} onClick={() => void execute(() => practiceApi.upload(draft.id, recorder.blob!))} className="rounded-full bg-primary-600 px-4 py-2 text-sm text-white disabled:opacity-50">上传录音并识别</button></>}
            {draft.audioStatus !== 'NONE' && <p className="text-sm text-slate-500">录音：{draft.audioStatus === 'SAVED' ? '已保存' : draft.audioStatus === 'FAILED' ? '保存失败' : '保存中'}；转写：{draft.asrStatus === 'COMPLETED' ? '已完成，请核对' : draft.asrStatus === 'FAILED' ? '失败，可重试或手动填写' : draft.asrStatus === 'PARTIAL' ? '部分可用，请核对' : '处理中'}</p>}
            {(draft.audioError || draft.asrError) && <p className="text-sm text-amber-600">{draft.audioError || draft.asrError}</p>}
            {(draft.audioStatus === 'FAILED' || draft.asrStatus === 'FAILED') && <button disabled={busy} onClick={() => void execute(() => practiceApi.retry(draft.id))} className="text-sm text-primary-600">重试录音处理</button>}
            {savedVoice && <PracticeAudio attemptId={draft.id} />}
            {draft.originalTranscript && <details className="text-sm text-slate-500"><summary className="cursor-pointer">原始识别文本</summary><p className="mt-2 whitespace-pre-wrap">{draft.originalTranscript}</p></details>}
          </>}
          <label className="block text-sm font-medium" htmlFor="practice-answer">{draft.mode === 'VOICE' ? '核对并确认本次转写' : '本次练习回答'}</label>
          <textarea id="practice-answer" value={answer} onChange={e => { dirty.current = true; setAnswer(e.target.value); }} maxLength={20000} rows={7} disabled={busy || recorder.recording} className="w-full rounded-xl border border-slate-200 bg-transparent p-3 text-sm leading-7 disabled:opacity-50 dark:border-slate-600" />
          <p className="text-xs text-slate-500">提交后会保存本次回答。未提交的文字刷新后不会保留。</p>
          <div className="flex flex-wrap items-center gap-4"><button disabled={busy || recorder.recording || !voiceReady || !answer.trim()} onClick={() => void execute(() => practiceApi.submit(draft.id, { answer, knowledgeBaseIds: selected }), () => setNotice('回答已保存，评估进度与结果显示在练习历史中'))} className="flex items-center gap-2 rounded-full bg-primary-600 px-5 py-2.5 text-sm text-white disabled:opacity-50"><Send className="h-4 w-4" />提交本次练习</button><button disabled={busy || recorder.recording} onClick={() => void execute(() => practiceApi.discard(draft.id), () => setActiveId(undefined))} className="text-sm text-slate-500">移除本次草稿</button></div>
        </div>}
      </section>
      <section className="mt-5"><h2 className="mb-3 font-semibold">原始、首次与最近一次回答</h2><p className="mb-3 text-xs leading-6 text-slate-500">仅在同题、同模型和同评分规则下参考分数变化；规则或模型不同不直接比较分数。补齐判断以对应引用为依据，不能代替你的掌握确认。</p>
        <div className="grid gap-3 lg:grid-cols-3">{comparisons.map(item => <div key={item.name} className="rounded-xl border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800"><h3 className="text-sm font-medium">{item.name} <span className="ml-2 text-primary-600">{item.score == null ? '暂无评分' : `${item.score} 分`}</span></h3><p className="mt-3 max-h-64 overflow-y-auto whitespace-pre-wrap text-sm leading-7 text-slate-600 dark:text-slate-300">{item.answer || '暂无已提交回答'}</p><p className="mt-3 break-words text-xs text-slate-400">{item.provider ?? '—'} / {item.model ?? '—'} · {item.rule ?? '—'}</p></div>)}</div>
      </section>
      <section className="mt-6"><h2 className="mb-3 font-semibold">练习历史</h2><div className="space-y-4">{completed.map((attempt, i) => <PracticeAttemptCard key={attempt.id} attempt={attempt} number={i + 1} busy={busy} retry={attemptId => void execute(() => practiceApi.retry(attemptId))} />)}</div>{!completed.length && <p className="text-sm text-slate-500">完成一次作答后，将在这里保存独立回答和评估。</p>}</section>
    </>}
    <ConfirmDialog open={confirm} title="移出题本" message="本题及练习将不再可访问，关联录音会清理。原面试记录不受影响。" confirmText="确定移除" confirmVariant="danger" loading={busy} onCancel={() => setConfirm(false)} onConfirm={() => void execute(() => practiceApi.remove(id), () => navigate(ROUTES.questionBook))} />
  </div>;
}
