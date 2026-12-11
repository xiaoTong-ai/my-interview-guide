import type { useInterviewConfig } from '../hooks/useInterviewConfig';
import type { InterviewerStyle } from '../types/dynamicInterview';
import { STYLE_LABELS } from './DynamicInterviewControls';

export default function DynamicInterviewOptions({ config }: { config: ReturnType<typeof useInterviewConfig> }) {
  const guidedSession = config.mode === 'video' || config.mode === 'voice' && config.avatar.enabled;
  return <section className="rounded-xl border border-primary-100 bg-primary-50/50 p-4 dark:border-slate-700 dark:bg-slate-900/40">
    <label className="flex cursor-pointer items-center gap-2 text-sm font-semibold">
      <input type="checkbox" checked={config.dynamicEnabled || guidedSession} disabled={guidedSession} onChange={event => config.setDynamicEnabled(event.target.checked)} />
      动态追问模式
    </label>
    <p className="mt-2 text-xs text-slate-500">{guidedSession ? '本模式按题进行；可将每题最多追问设为0，仅回答主问题。' : '根据每次回答追问细节、原理、取舍或场景；关闭时使用原有面试流程。'}</p>
    {(config.dynamicEnabled || guidedSession) && <div className="mt-4 grid grid-cols-2 gap-4 text-sm">
      <label>面试官风格<select aria-label="初始面试官风格" value={config.style} onChange={event => config.setStyle(event.target.value as InterviewerStyle)} className="mt-1 block w-full rounded-lg border border-slate-200 bg-white p-2 dark:bg-slate-700">
        {Object.entries(STYLE_LABELS).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label>
      <label>每题最多追问<select aria-label="每题最多追问" value={config.maxFollowUps} onChange={event => config.setMaxFollowUps(Number(event.target.value))} className="mt-1 block w-full rounded-lg border border-slate-200 bg-white p-2 dark:bg-slate-700">
        {[0, 1, 2, 3].map(value => <option key={value} value={value}>{value} 轮</option>)}
      </select></label>
      <label>主问题数量<select aria-label="主问题数量" value={config.questionCount} onChange={event => config.setQuestionCount(Number(event.target.value))} className="mt-1 block w-full rounded-lg border border-slate-200 bg-white p-2 dark:bg-slate-700">
        {[3, 6, 8, 10, 12].map(value => <option key={value} value={value}>{value} 题</option>)}
      </select></label>
      <label>有效面试时长<select aria-label="有效面试时长" value={config.plannedDuration} onChange={event => config.setPlannedDuration(Number(event.target.value))} className="mt-1 block w-full rounded-lg border border-slate-200 bg-white p-2 dark:bg-slate-700">
        {[5, 15, 20, 30, 45, 60].map(value => <option key={value} value={value}>{value} 分钟</option>)}
      </select></label>
      <p className="col-span-2 text-xs text-slate-500">主问题与追问分别计数，暂停和断线期间停止计时；风格可在面试中调整，从下一次提问生效，评分标准保持一致。</p>
    </div>}
  </section>;
}
