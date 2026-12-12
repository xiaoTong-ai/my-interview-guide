import { Link } from 'react-router-dom';
import { ArrowRight, BookOpen, Check, FileText, Loader2, Mic, Video, RefreshCw } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { useHomeOverview } from '../hooks/useHomeOverview';
import { getHomeStats } from '../utils/homeOverview';
import { formatDateTime } from '../utils/date';
import { ROUTES } from '../constants/routes';

const modes = [
  { mode: 'text', name: '文字面试', description: '先写清楚，再说清楚。', icon: FileText },
  { mode: 'voice', name: '语音面试', description: '练习表达，找到对话节奏。', icon: Mic },
  { mode: 'video', name: '视频面试', description: '面对镜头，还原面试现场。', icon: Video },
] as const;

export default function HomePage() {
  const { user } = useAuth();
  const { sessions, resumeCount, questionCount, loading, failed, retry } = useHomeOverview();
  const stats = getHomeStats(sessions);
  const recordsIncomplete = failed.some(item => item.includes('面试记录'));
  const value = (input: number | null) => loading ? '…' : input ?? '—';
  return <div>
    <section className="home-hero">
      <div>
        <p className="mb-4 inline-flex items-center gap-2 rounded-full border border-primary-100 bg-primary-50 px-3 py-1 text-xs text-primary-700 dark:border-primary-800 dark:bg-primary-900/20 dark:text-primary-200"><span className="h-1 w-1 rounded-full bg-current" />你的面试练习空间</p>
        <h1>你好，{user?.displayName || '同学'}。<br />今天，也向理想的 Offer 迈进一步。</h1>
        <p className="mt-4 max-w-md text-sm leading-7 text-slate-500 dark:text-slate-400">不急着准备所有答案。选一个方向，把你真正做过的事情，认真讲清楚。</p>
        <div className="mt-6 flex flex-wrap gap-3"><Link to={ROUTES.interviewHub} className="btn-primary">开始一场模拟面试<ArrowRight className="h-4 w-4" /></Link><Link to={ROUTES.interviewHistory} className="btn-secondary">回看面试报告</Link></div>
      </div>
      <div className="home-path">
        <h2 className="mb-3 text-sm font-semibold">这次练习，为你而设</h2>
        {[
          { icon: Check, label: '关联一份简历', detail: loading ? '正在加载' : resumeCount === null ? '前往简历管理' : resumeCount ? `${resumeCount} 份简历已上传` : '从一份简历开始', route: ROUTES.resumeHistory },
          { icon: Mic, label: '和 AI 面试官对话', detail: '按你的节奏练习', route: ROUTES.interviewHub },
          { icon: BookOpen, label: '带着建议，再练一次', detail: '逐题找到改进点', route: ROUTES.questionBook },
        ].map(item => <Link key={item.label} to={item.route} className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-200/70 py-4 text-xs last:border-0 dark:border-slate-700"><span className="flex items-center gap-3"><span className="grid h-7 w-7 place-items-center rounded-full bg-primary-50 text-primary-700 dark:bg-primary-900/30 dark:text-primary-200"><item.icon className="h-3.5 w-3.5" /></span>{item.label}</span><span className="text-[11px] text-slate-500">{item.detail}</span></Link>)}
      </div>
    </section>
    {failed.length > 0 && <div role="alert" className="mt-6 flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-800 dark:border-amber-900 dark:bg-amber-900/20 dark:text-amber-200"><span>{failed.join('、')}暂时无法加载，已展示其余可用数据。</span><button type="button" onClick={retry} disabled={loading} className="inline-flex items-center gap-2 font-medium disabled:opacity-50"><RefreshCw className={'h-3.5 w-3.5 ' + (loading ? 'animate-spin' : '')} />重试</button></div>}
    <div className="home-grid">
      <div className="min-w-0">
        <h2 className="mb-5 text-lg font-semibold">选择适合你的练习方式</h2>
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">{modes.map(item => <Link key={item.mode} to={ROUTES.interviewHub} state={{ mode: item.mode }} className="home-mode"><span className="home-mode-icon"><item.icon className="h-[18px] w-[18px]" /></span><h3 className="text-sm font-semibold">{item.name}</h3><p className="mt-2 text-xs text-slate-500">{item.description}</p><span className="mt-5 flex items-center justify-between text-xs text-primary-700 dark:text-primary-300">开始练习<ArrowRight className="h-3.5 w-3.5" /></span></Link>)}</div>
        <section className="mt-8">
          <div className="mb-4 flex items-center justify-between gap-3"><h2 className="text-lg font-semibold">最近练习</h2><Link to={ROUTES.interviewHistory} className="text-xs text-primary-700 dark:text-primary-300">查看全部记录</Link></div>
          {loading ? <div role="status" className="flex items-center justify-center gap-2 py-12 text-sm text-slate-500"><Loader2 className="h-4 w-4 animate-spin" />正在加载练习记录</div> : !sessions.length ? <div className="rounded-xl border border-dashed border-slate-200 p-8 text-center dark:border-slate-700"><p className="text-sm text-slate-500">{recordsIncomplete ? '记录暂时无法加载，请重试。' : '还没有练习记录，从第一场模拟面试开始。'}</p><Link to={ROUTES.interviewHub} className="mt-4 inline-flex text-xs text-primary-700 dark:text-primary-300">选择练习方向<ArrowRight className="ml-2 h-4 w-4" /></Link></div> : <div className="border-t border-slate-200 dark:border-slate-700">{sessions.slice(0, 5).map(item => {
            const Icon = item.kind === 'TEXT' ? FileText : item.kind === 'VIDEO' ? Video : Mic;
            const live = ['IN_PROGRESS', 'PAUSED', 'CREATED'].includes(item.status);
            const destination = live ? (item.kind === 'TEXT' ? (item.sourceType === 'KNOWLEDGE_BASE' ? `/knowledgebase-interview/${item.sessionId}` : String(item.sessionId).startsWith('dyn-') ? ROUTES.dynamicSession(String(item.sessionId)) : ROUTES.interviewSession(String(item.sessionId))) : '/voice-interview') : item.kind === 'TEXT' ? ROUTES.interviewDetail(String(item.sessionId)) : ROUTES.voiceEvaluation(Number(item.sessionId));
            const evaluated = item.evaluateStatus === 'COMPLETED' || item.status === 'EVALUATED';
            return <Link key={item.id} to={destination} state={live && item.kind !== 'TEXT' ? { voiceSessionId: Number(item.sessionId), videoMode: item.kind === 'VIDEO' } : live && item.sourceType === 'KNOWLEDGE_BASE' ? { knowledgeBaseId: item.knowledgeBaseId } : undefined} className="flex items-center gap-3 border-b border-slate-200 py-4 transition-colors hover:bg-slate-50 dark:border-slate-700 dark:hover:bg-slate-800"><span className="grid h-9 w-9 shrink-0 place-items-center rounded-lg bg-slate-50 text-slate-500 dark:bg-slate-800"><Icon className="h-4 w-4" /></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-medium">{item.title}</span><span className="mt-1 block text-[11px] text-slate-500">{live ? '继续练习 · ' : '查看报告 · '}{item.kind === 'TEXT' ? '文字' : item.kind === 'VIDEO' ? '视频' : '语音'}面试 · {formatDateTime(item.createdAt)}</span></span><span className="text-right text-xs text-slate-500">{evaluated && item.score !== null ? <><span className="text-lg font-medium tabular-nums text-slate-900 dark:text-white">{item.score}</span><span className="ml-1 text-[11px]">/ 100</span></> : item.status === 'IN_PROGRESS' || item.status === 'PAUSED' ? '未结束' : item.evaluateStatus === 'FAILED' ? '评估失败' : '待评估'}</span><ArrowRight className="h-3.5 w-3.5 shrink-0 text-slate-400" /></Link>;
          })}</div>}
        </section>
      </div>
      <aside className="home-insights">
        <h2 className="text-sm font-semibold">练习概览</h2>
        <dl className="mt-2">{[
          ['本周练习', value(recordsIncomplete ? null : stats.weeklyCount), '场'],
          ['最近综合评分', value(recordsIncomplete ? null : stats.latestScore), '/ 100'],
          ['待巩固题目', value(questionCount), '道'],
        ].map(([label, count, unit]) => <div key={label} className="flex items-center justify-between gap-3 border-b border-slate-200 py-5 dark:border-slate-700"><dt className="text-xs text-slate-500">{label}</dt><dd className="text-2xl font-medium tabular-nums">{count}<span className="ml-2 text-[11px] font-normal text-slate-500">{unit}</span></dd></div>)}</dl>
        <div className="mt-6 rounded-lg border border-primary-100 bg-primary-50/40 p-4 dark:border-primary-900 dark:bg-primary-900/10"><h3 className="flex items-center gap-2 text-sm font-medium"><BookOpen className="h-4 w-4 text-primary-600" />让下一次回答更具体</h3><p className="my-3 text-xs leading-7 text-slate-500 dark:text-slate-400">先说明自己做了什么，再用真实的结果解释为什么有效。回看薄弱题，针对性地再练一次。</p><Link to={ROUTES.questionBook} className="inline-flex items-center gap-2 text-xs text-primary-700 dark:text-primary-300">打开薄弱题本<ArrowRight className="h-3.5 w-3.5" /></Link></div>
      </aside>
    </div>
  </div>;
}
