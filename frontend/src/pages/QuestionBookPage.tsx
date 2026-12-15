import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { BookOpen, Loader2, Search, Star } from 'lucide-react';
import { practiceApi } from '../api/practice';
import type { BookPreference, QuestionBookPage as PageData } from '../types/practice';
import { masteryLabels, questionTypes, weaknessReasons } from '../constants/practice';
import { ROUTES } from '../constants/routes';

export default function QuestionBookPage() {
  const [data, setData] = useState<PageData | null>(null), [error, setError] = useState(''), [loading, setLoading] = useState(false);
  const [params, setParams] = useSearchParams();
  const query = { search: params.get('search') || '', type: params.get('type') || '', mastery: params.get('mastery') || '', reason: params.get('reason') || '', topic: params.get('topic') || '', favorite: params.get('favorite') === 'true', automatic: params.get('automatic') === 'true', page: Math.max(0, Number(params.get('page')) || 0) };
  const setQuery = (next: typeof query) => setParams(Object.fromEntries(Object.entries(next).map(([key, value]) => [key, String(value)])), { replace: true });
  const [preference, setPreference] = useState<BookPreference | null>(null), [prefError, setPrefError] = useState(''), [saving, setSaving] = useState(false);
  const [savedPreference, setSavedPreference] = useState<BookPreference | null>(null), [notice, setNotice] = useState('');
  useEffect(() => {
    let live = true;
    practiceApi.preference().then(value => { if (live) { setPreference(value); setSavedPreference(value); } }).catch(err => { if (live) setPrefError(err instanceof Error ? err.message : '读取设置失败'); });
    return () => { live = false; };
  }, []);
  useEffect(() => {
    const controller = new AbortController();
    const timer = setTimeout(() => {
      setLoading(true);
      practiceApi.list(query, controller.signal).then(value => { if (!controller.signal.aborted) { setData(value); setError(''); } })
        .catch(err => { if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '读取题本失败'); })
        .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    }, 250);
    return () => { clearTimeout(timer); controller.abort(); };
  }, [params]);
  const save = async () => {
    if (!preference) return;
    setSaving(true); setPrefError(''); setNotice('');
    try { const saved = await practiceApi.updatePreference(preference); setPreference(saved); setSavedPreference(saved); setNotice('收录设置已保存'); }
    catch (err) { setPrefError(err instanceof Error ? err.message : '保存设置失败'); }
    finally { setSaving(false); }
  };
  return <div className="mx-auto max-w-6xl pb-12">
    <header className="mb-6"><h1 className="flex items-center gap-3 app-page-title font-semibold"><BookOpen className="h-7 w-7 text-primary-500" />薄弱题本与重练</h1><p className="mt-2 text-sm text-slate-500">收藏面试问题，查资料、逐题练习，并查看自己的变化</p></header>
    <div className="mb-5 flex flex-wrap gap-3 rounded-xl border border-slate-200 bg-white p-4 text-sm dark:border-slate-700 dark:bg-slate-800">
      <label className="flex items-center gap-2"><Search className="h-4 w-4 text-slate-400" /><input aria-label="搜索题目" value={query.search} placeholder="搜索题目内容" maxLength={200} onChange={e => setQuery({ ...query, search: e.target.value, page: 0 })} className="w-44 bg-transparent outline-none" /></label>
      <select aria-label="筛选掌握状态" value={query.mastery} onChange={e => setQuery({ ...query, mastery: e.target.value, page: 0 })} className="rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600"><option value="">全部掌握状态</option>{Object.entries(masteryLabels).map(([key, name]) => <option key={key} value={key}>{name}</option>)}</select>
      <button type="button" className="text-primary-600" onClick={() => setQuery({ search: '', type: '', mastery: '', reason: '', topic: '', favorite: false, automatic: false, page: 0 })}>清空筛选</button>
      <details className="w-full"><summary className="cursor-pointer text-slate-600 dark:text-slate-300">更多筛选{[query.type, query.reason, query.topic, query.favorite, query.automatic].filter(Boolean).length ? `（${[query.type, query.reason, query.topic, query.favorite, query.automatic].filter(Boolean).length} 项已选）` : ''}</summary><div className="mt-3 flex flex-wrap items-center gap-3">
      <select aria-label="筛选问题类型" value={query.type} onChange={e => setQuery({ ...query, type: e.target.value, page: 0 })} className="rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600"><option value="">全部问题类型</option>{Object.entries(questionTypes).map(([key, name]) => <option key={key} value={key}>{name}</option>)}</select>
      <select aria-label="筛选薄弱原因" value={query.reason} onChange={e => setQuery({ ...query, reason: e.target.value, page: 0 })} className="rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600"><option value="">全部薄弱原因</option>{weaknessReasons.map(name => <option key={name}>{name}</option>)}</select>
      <input aria-label="筛选技术主题" placeholder="技术主题" maxLength={32} value={query.topic} onChange={e => setQuery({ ...query, topic: e.target.value, page: 0 })} className="w-32 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600" />
      <label className="flex items-center gap-2"><input type="checkbox" checked={query.favorite} onChange={e => setQuery({ ...query, favorite: e.target.checked, page: 0 })} />仅收藏</label>
      <label className="flex items-center gap-2"><input type="checkbox" checked={query.automatic} onChange={e => setQuery({ ...query, automatic: e.target.checked, page: 0 })} />自动收录</label>
      </div></details>
    </div>
    {error && <p role="alert" className="mb-4 text-red-600">{error}</p>}
    {loading && <Loader2 aria-label="加载题本中" className="mx-auto mb-4 h-7 w-7 animate-spin text-primary-500" />}
    <div className="space-y-3">{data?.items.map(entry => <Link key={entry.id} to={entry.sourceKind === 'ALGORITHM' ? `${ROUTES.algorithm(entry.questionKey)}?from=question-book&bookEntryId=${encodeURIComponent(entry.id)}&bookQuery=${encodeURIComponent(params.toString())}` : ROUTES.questionBookEntry(entry.id)} className="block rounded-xl border border-slate-200 bg-white p-5 transition-colors hover:border-primary-300 dark:border-slate-700 dark:bg-slate-800">
      <div className="mb-3 flex flex-wrap gap-2 text-xs text-slate-500"><span>{questionTypes[entry.questionType]}</span><span>· {masteryLabels[entry.mastery]}</span>{entry.favorite && <Star aria-label="已收藏" className="h-4 w-4 fill-amber-400 text-amber-400" />}<span className="ml-auto">{entry.automatic ? '自动薄弱题' : '手动收录'} · 已练 {entry.practiceCount} 次</span></div>
      <p className="font-medium leading-7">{entry.question}</p>
      <div className="mt-3 flex flex-wrap gap-2">{[...entry.reasons, ...entry.topics].map(tag => <span key={tag} className="rounded-lg bg-slate-50 px-2 py-1 text-xs text-slate-600 dark:bg-slate-700 dark:text-slate-300">{tag}</span>)}</div>
    </Link>)}</div>
    {data && !data.items.length && !loading && <div className="rounded-xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-500">暂无匹配题目。<Link to="/interviews" className="ml-2 text-primary-600">从面试复盘收藏题目</Link></div>}
    {data && <div className="mt-5 flex items-center justify-between text-sm text-slate-500"><span>共 {data.total} 道题</span><div className="flex gap-4"><button disabled={data.page <= 0 || loading} onClick={() => setQuery({ ...query, page: query.page - 1 })} className="disabled:opacity-40">上一页</button><span>第 {data.page + 1} 页</span><button disabled={(data.page + 1) * data.size >= data.total || loading} onClick={() => setQuery({ ...query, page: query.page + 1 })} className="disabled:opacity-40">下一页</button></div></div>}
    <div className="mt-6">    <details className="mb-5 rounded-xl border border-slate-200 bg-white p-4 dark:border-slate-700 dark:bg-slate-800">
      <summary className="cursor-pointer text-sm font-medium">面试问答自动收录{savedPreference ? `（${savedPreference.autoCollect ? '已开启' : '已关闭'}）` : ''}</summary><div className="mt-4">
      {preference && <div className="flex flex-wrap items-center gap-4 text-sm"><label className="flex items-center gap-2"><input type="checkbox" checked={preference.autoCollect} disabled={saving} onChange={e => setPreference({ ...preference, autoCollect: e.target.checked })} />开启面试问答自动收录</label>
        <label>收录内容得分低于 <input aria-label="自动收录分数阈值" type="number" min={1} max={100} value={preference.scoreThreshold} onChange={e => setPreference({ ...preference, scoreThreshold: Number(e.target.value) })} className="mx-2 w-16 rounded-lg border border-slate-200 bg-transparent p-2 dark:border-slate-600" />分的题目</label>
        <button disabled={saving || preference.scoreThreshold < 1 || preference.scoreThreshold > 100} onClick={() => void save()} className="rounded-full bg-primary-600 px-4 py-2 text-white disabled:opacity-50">{saving ? '保存中…' : '保存收录设置'}</button></div>}
      <p className="mt-3 text-xs leading-6 text-slate-500">开启后自动评估新完成面试的有效问答，并收录内容得分低于阈值的题目。不包含算法编程题；不补收历史评估，服务失败不计为低分，已移除题目不自动加入。</p>
      {notice && <p role="status" className="mt-2 text-sm text-primary-600">{notice}</p>}
      {prefError && <p role="alert" className="mt-2 text-sm text-red-600">{prefError}</p>}
    </div></details>
</div>
  </div>;
}
