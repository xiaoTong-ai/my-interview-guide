import { ArrowRight, CheckCircle2, Circle, FileStack, Loader2 } from 'lucide-react';
import { Link } from 'react-router-dom';
import { DIFFICULTY_OPTIONS, type useInterviewConfig } from '../hooks/useInterviewConfig';
import { ROUTES } from '../constants/routes';

interface InterviewPreparationSummaryProps {
  config: ReturnType<typeof useInterviewConfig>;
  onStart: () => void;
}

export default function InterviewPreparationSummary({ config, onStart }: InterviewPreparationSummaryProps) {
  const modeName = { text: '文字', voice: '语音', video: '视频' }[config.mode];
  const ready = !config.loadingSkills && !config.isCustomStartDisabled
    && (config.isCustomSkill || Boolean(config.selectedSkill));
  const resume = config.resumes.find(item => item.id === config.resumeId);

  return <aside className="workbench-panel h-fit border-t-2 border-t-primary-600 lg:sticky lg:top-6" aria-label="本次练习摘要">
    <h2 className="text-base font-semibold">本次练习</h2>
    <p className="mt-1 text-xs text-slate-500">为你的目标岗位做准备</p>
    <div className="my-5 rounded-lg border border-primary-100 bg-primary-50/40 p-4 dark:bg-primary-900/20">
      <p className="text-xs text-primary-600 dark:text-primary-400">目标岗位</p>
      <p className="mt-2 text-lg font-semibold text-slate-900 dark:text-white">{config.isCustomSkill ? '自定义岗位' : config.selectedSkill?.name || '请选择面试方向'}</p>
      <p className="mt-2 text-xs leading-relaxed text-slate-500">技术基础 · 项目经历 · 综合素质</p>
    </div>
    <dl className="space-y-4 text-xs">
      <div className="flex justify-between gap-3"><dt className="text-slate-500">面试方式</dt><dd>{modeName}面试</dd></div>
      <div className="flex justify-between gap-3"><dt className="text-slate-500">难度</dt><dd>{DIFFICULTY_OPTIONS.find(item => item.value === config.difficulty)?.label}</dd></div>
      <div className="flex justify-between gap-3"><dt className="text-slate-500">{config.mode === 'text' && !config.dynamicEnabled ? '题目数量' : '计划时长'}</dt><dd>{config.mode === 'text' && !config.dynamicEnabled ? `${config.questionCount} 题` : `${config.plannedDuration} 分钟`}</dd></div>
      <div className="flex justify-between gap-3"><dt className="shrink-0 text-slate-500">关联简历</dt><dd className="min-w-0 truncate" title={resume?.filename}>{resume?.filename || '暂未关联'}</dd></div>
    </dl>
    <button type="button" onClick={onStart} disabled={!ready} className="btn-primary mt-6 flex w-full items-center justify-center gap-2 rounded-full px-4 py-3 text-sm disabled:cursor-not-allowed disabled:opacity-50">
      {config.loadingSkills ? <Loader2 className="h-4 w-4 animate-spin" /> : <ArrowRight className="h-4 w-4" />}
      开始{modeName}面试
    </button>
    {!ready && <p role="status" className="mt-3 text-xs leading-relaxed text-amber-600 dark:text-amber-400">{config.loadingSkills ? '正在加载面试方向…' : config.isCustomSkill ? '请完成 JD 解析后开始练习' : '请选择可用的面试方向'}</p>}
    <div className="mt-6 border-t border-slate-100 pt-5 dark:border-slate-700">
      <h3 className="mb-3 text-xs font-semibold text-slate-600 dark:text-slate-300">你的准备清单</h3>
      <div className="flex items-center gap-2 py-2 text-xs text-slate-500">
        {resume ? <CheckCircle2 className="h-4 w-4 text-emerald-600" /> : <Circle className="h-4 w-4" />}
        {resume ? '已关联求职简历' : '可关联简历，练习更有针对性'}
      </div>
      <Link to={ROUTES.resumeHistory} className="flex items-center gap-2 py-2 text-xs text-primary-600 dark:text-primary-400"><FileStack className="h-4 w-4" />管理我的简历<ArrowRight className="ml-auto h-3 w-3" /></Link>
      <Link to={ROUTES.questionBook} className="flex items-center gap-2 py-2 text-xs text-primary-600 dark:text-primary-400"><Circle className="h-4 w-4" />复习薄弱题目<ArrowRight className="ml-auto h-3 w-3" /></Link>
    </div>
  </aside>;
}
