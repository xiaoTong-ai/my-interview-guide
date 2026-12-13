import { Plus, Trash2, UserRound } from 'lucide-react';
import { useMemo } from 'react';
import type { ResumeContent, ResumeEntry, ResumeLayout, ResumeSection } from '../types/resumeWorkbench';
import { emptyEntry, MODULES, parseResumeLayout, withLayout } from '../utils/resumeLayout';

const basicFields: { key: keyof ResumeLayout['basics']; label: string; max: number }[] = [
  { key: 'name', label: '姓名', max: 100 }, { key: 'phone', label: '电话', max: 100 },
  { key: 'email', label: '邮箱', max: 200 }, { key: 'role', label: '求职意向', max: 200 },
  { key: 'gender', label: '性别', max: 30 }, { key: 'age', label: '年龄', max: 30 },
  { key: 'location', label: '所在地', max: 100 }, { key: 'website', label: '个人主页', max: 1000 },
];
export default function ResumeModuleEditor({ content, onChange, active, onActive }: {
  content: ResumeContent; onChange: (content: ResumeContent) => void; active: string; onActive: (section: string) => void;
}) {
  const layout = useMemo(() => parseResumeLayout(content), [content]);
  const commit = (next: ResumeLayout) => onChange(withLayout(content, next));
  const sections = layout.sections.filter(s => s.kind === active);
  const module = MODULES.find(m => m.kind === active) ?? { kind: active, title: '其他信息' };
  function changeEntry(sectionId: string, entryId: string, field: keyof ResumeEntry, value: string) {
    commit({ ...layout, sections: layout.sections.map(s => s.id !== sectionId ? s : { ...s, entries: s.entries.map(e => e.id === entryId ? { ...e, [field]: value } : e) }) });
  }
  function add() {
    if (sections.length) commit({ ...layout, sections: layout.sections.map(s => s.id === sections[0].id ? { ...s, entries: [...s.entries, emptyEntry()] } : s) });
    else commit({ ...layout, sections: [...layout.sections, { id: crypto.randomUUID(), kind: active, title: module.title, entries: [emptyEntry()] }] });
  }
  function remove(section: ResumeSection, entry: ResumeEntry) {
    if ((entry.title || entry.details || entry.subtitle) && !window.confirm('删除这条经历？保存后仍可从版本记录恢复。')) return;
    commit({ ...layout, sections: layout.sections.map(s => s.id === section.id ? { ...s, entries: s.entries.filter(e => e.id !== entry.id) } : s) });
  }
  const detailed = ['education', 'work', 'projects', 'internship', 'research', 'campus'].includes(active);
  return <div className="rw-modules"><nav className="rw-module-tabs" aria-label="简历内容模块">
    <button className={active === 'basic' ? 'is-selected' : ''} onClick={() => onActive('basic')}>基本信息</button>
    {MODULES.map(m => <button key={m.kind} className={active === m.kind ? 'is-selected' : ''} onClick={() => onActive(m.kind)}>{m.title}</button>)}
  </nav><div className="rw-module-panel">
    <div className="rw-module-heading"><div><h2>{active === 'basic' ? '基本信息' : module.title}</h2><p>{active === 'basic' ? '仅填写真实信息，未识别的原文保留在补充信息中。' : '按条目编辑，修改会同步到右侧预览。'}</p></div>{active !== 'basic' && <button className="btn-secondary" onClick={add}><Plus size={15}/>新增条目</button>}</div>
    {active === 'basic' ? <><div className="rw-profile-placeholder"><UserRound size={32}/><span>基本信息显示在简历顶部</span></div><div className="rw-form-grid">{basicFields.map(f => <div className="rw-form-field" key={f.key}><label htmlFor={`resume-basic-${f.key}`}>{f.label}</label><input id={`resume-basic-${f.key}`} maxLength={f.max} value={layout.basics[f.key]} onChange={e => commit({ ...layout, basics: { ...layout.basics, [f.key]: e.target.value } })}/></div>)}</div><div className="rw-form-field"><label htmlFor="resume-basic-notes">补充信息 / 未分类原文</label><textarea id="resume-basic-notes" maxLength={20000} rows={5} value={layout.basics.notes} onChange={e => commit({ ...layout, basics: { ...layout.basics, notes: e.target.value } })}/><small>无法可靠识别的文字在此保留，可核对后移入对应模块。</small></div></> : <>
      {sections.every(s => !s.entries.length) && <p className="rw-empty">暂无{module.title}，可新增条目；空模块不会出现在简历中。</p>}
      {sections.map(section => section.entries.map((entry, index) => <section className="rw-entry" key={`${section.id}-${entry.id}`}><header><h3>{section.title} {index + 1}</h3><button className="btn-icon" aria-label={`删除${section.title}条目 ${index + 1}`} onClick={() => remove(section, entry)}><Trash2 size={15}/></button></header>
        {detailed && <div className="rw-form-grid">{([
          ['title', active === 'education' ? '学校名称' : active === 'projects' ? '项目名称' : '单位 / 经历名称', 300],
          ['subtitle', active === 'education' ? '专业 / 学历 / 学位' : active === 'projects' ? '技术栈 / 项目角色' : '职位 / 角色', 500],
          ['startDate', '开始时间', 50], ['endDate', '结束时间', 50],
        ] as const).map(([key, label, max]) => <div className="rw-form-field" key={key}><label htmlFor={`${entry.id}-${key}`}>{label}</label><input id={`${entry.id}-${key}`} maxLength={max} value={entry[key]} onChange={e => changeEntry(section.id, entry.id, key, e.target.value)}/></div>)}</div>}
        <div className="rw-form-field"><label htmlFor={`${entry.id}-details`}>{active === 'education' ? '课程 / 荣誉 / 补充说明' : active === 'skills' ? '技能描述（每行一项）' : detailed ? '职责、项目描述与成果' : '内容描述'}</label><textarea id={`${entry.id}-details`} rows={detailed ? 7 : 10} maxLength={30000} value={entry.details} onChange={e => changeEntry(section.id, entry.id, 'details', e.target.value)}/></div>
      </section>))}
    </>}
  </div></div>;
}
