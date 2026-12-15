import React from 'react';
import dayjs from 'dayjs';
import { Link } from 'react-router-dom';
import { ROUTES } from '../../constants/routes';
import type { InterviewSchedule, InterviewStatus } from '../../types/interviewSchedule';
import { InterviewListItem } from './InterviewListItem';

interface ScheduleListProps {
  interviews: InterviewSchedule[];
  onAdd: () => void;
  onEdit: (interview: InterviewSchedule) => void;
  onDelete: (id: number) => void;
  onStatusChange: (id: number, status: InterviewStatus) => void;
}

export const ScheduleList: React.FC<ScheduleListProps> = ({ interviews = [], onAdd, onEdit, onDelete, onStatusChange }) => {
  const [now, setNow] = React.useState(() => dayjs());
  React.useEffect(() => {
    const timer = window.setInterval(() => setNow(dayjs()), 60_000);
    return () => window.clearInterval(timer);
  }, []);
  const sorted = [...interviews].sort((a, b) => a.interviewTime.localeCompare(b.interviewTime));
  const active = (item: InterviewSchedule) => ['PENDING', 'RESCHEDULED'].includes(item.status);
  const next = sorted.find(item => active(item) && dayjs(item.interviewTime).isAfter(now));
  const prepareLink = (item: InterviewSchedule) => (
    <Link className="inline-block rounded-full border border-blue-200 px-4 py-2 text-sm text-blue-700 dark:text-blue-300"
      to={ROUTES.interviewHub} state={{ scheduleContext: { companyName: item.companyName, position: item.position, roundNumber: item.roundNumber } }}>
      开始准备
    </Link>
  );
  const groups = new Map<string, InterviewSchedule[]>();
  sorted.forEach(item => {
    const time = dayjs(item.interviewTime);
    const end = time.add(item.durationMinutes ?? 30, 'minute');
    const label = !active(item) ? '历史记录'
      : end.isBefore(now) ? '时间已过，待确认'
      : time.isSame(now, 'day') ? '今天'
      : time.isBefore(now.startOf('day').add(7, 'day')) ? '未来七天' : '更晚';
    groups.set(label, [...(groups.get(label) ?? []), item]);
  });
  return <div className="space-y-6">
    {next && <section className="rounded-xl border border-blue-200 bg-blue-50 p-6 dark:border-slate-700 dark:bg-slate-800">
      <p className="mb-2 text-sm text-slate-600 dark:text-slate-300">下一场面试 · {dayjs(next.interviewTime).format('M月D日 HH:mm')}</p>
      <h2 className="mb-2 text-lg font-semibold">{next.companyName} · {next.position}</h2>
      <p className="mb-4 text-sm text-slate-600 dark:text-slate-300">第 {next.roundNumber} 轮 · 预计 {next.durationMinutes ?? 30} 分钟</p>
      {prepareLink(next)}
    </section>}
    {sorted.length === 0 && <section className="rounded-xl border border-slate-200 p-10 text-center dark:border-slate-700">
      <h2 className="mb-2 text-lg font-semibold">还没有面试安排</h2>
      <p className="mb-5 text-sm text-slate-500">粘贴面试邀请提取安排，或手动填写公司、岗位和时间。</p>
      <button onClick={onAdd} className="rounded-full bg-blue-600 px-5 py-2 text-white">粘贴邀请或手动添加</button>
    </section>}
    {['今天', '未来七天', '更晚', '时间已过，待确认', '历史记录'].filter(label => groups.has(label)).map(label => <section key={label}>
      <h2 className="mb-3 text-lg font-semibold">{label} <span className="text-sm font-normal text-slate-500">{groups.get(label)!.length} 场</span></h2>
      <div className="space-y-3">{groups.get(label)!.map(item => <div key={item.id}>
        <InterviewListItem interview={item} onEdit={() => onEdit(item)} onDelete={() => onDelete(item.id)} onStatusChange={status => onStatusChange(item.id, status)} />
        {active(item) && <div className="mt-2">{prepareLink(item)}</div>}
      </div>)}</div>
    </section>)}
  </div>;
};
