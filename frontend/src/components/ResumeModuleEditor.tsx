import { Plus, Trash2, UserRound } from 'lucide-react';
import { useMemo, useState } from 'react';
import type { ResumeContent, ResumeEntry, ResumeLayout, ResumeSection } from '../types/resumeWorkbench';
import { blocksText, contentText, emptyEntry, entryBlocks, MODULES, parseResumeLayout, withLayout } from '../utils/resumeLayout';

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
  const [error, setError] = useState('');
  const [addingModule, setAddingModule] = useState(false);
  const [moduleTitle, setModuleTitle] = useState('');
  const commit = (next: ResumeLayout) => {
    try { onChange(withLayout(content, next)); setError(''); }
    catch (e) { setError(e instanceof Error ? e.message : '无法定位原文'); }
  };
  const sections = layout.sections.filter(s => s.kind === active);
  const module = MODULES.find(m => m.kind === active) ?? { kind: active, title: sections[0]?.title ?? '其他信息' };
  function changeEntry(sectionId: string, entryId: string, field: keyof ResumeEntry, value: string) {
    commit({ ...layout, sections: layout.sections.map(s => s.id !== sectionId ? s : { ...s, entries: s.entries.map(e => e.id === entryId ? { ...e, [field]: value } : e) }) });
  }
  function addEntry() {
    const first = sections[0];
    if (first && first.entries.length >= 100) { setError('每个模块最多 100 条经历。'); return; }
    if (!first && layout.sections.length >= 40) { setError('最多添加 40 个模块。'); return; }
    const next = first ? layout.sections.map(section => section.id === first.id
      ? { ...section, entries: [...section.entries, emptyEntry()] } : section)
      : [...layout.sections, { id: crypto.randomUUID(), kind: active, title: module.title, entries: [emptyEntry()] }];
    commit({ ...layout, sections: next });
  }
  function removeEntry(section: ResumeSection, entry: ResumeEntry) {
    if (!window.confirm('删除这条经历？已保存版本仍可从版本记录恢复。')) return;
    commit({ ...layout, sections: layout.sections.map(item => item.id === section.id
      ? { ...item, entries: item.entries.filter(value => value.id !== entry.id) } : item) });
  }
  function removeModule() {
    if (!window.confirm(`删除“${module.title}”模块及其全部条目？历史版本仍保留。`)) return;
    commit({ ...layout, sections: layout.sections.filter(section => section.kind !== active) }); onActive('basic');
  }
  function addModule() {
    if (!moduleTitle.trim()) return;
    if (layout.sections.length >= 40) { setError('最多添加 40 个模块。'); return; }
    const kind = `custom-${crypto.randomUUID().replace(/-/g, '')}`;
    commit({ ...layout, sections: [...layout.sections, { id: crypto.randomUUID(), kind, title: moduleTitle.trim(), entries: [emptyEntry()] }] });
    setAddingModule(false); setModuleTitle(''); onActive(kind);
  }
  const custom = layout.sections.filter(section => !MODULES.some(item => item.kind === section.kind));
  const detailed = ['education', 'work', 'projects', 'internship', 'research', 'campus'].includes(active) || active.startsWith('custom-');
  return <div className="rw-modules"><nav className="rw-module-tabs" aria-label="简历内容模块">
    <button className={active === 'basic' ? 'is-selected' : ''} onClick={() => onActive('basic')}>基本信息</button>
    {MODULES.map(m => <button key={m.kind} className={active === m.kind ? 'is-selected' : ''} onClick={() => onActive(m.kind)}>{m.title}</button>)}
    {custom.map(section => <button key={section.id} className={active === section.kind ? 'is-selected' : ''} onClick={() => onActive(section.kind)}>{section.title}</button>)}
  <button className={active === 'source' ? 'is-selected' : ''} onClick={() => onActive('source')}>原文编辑</button></nav><div className="rw-module-panel">{error && <div role="alert" className="rw-failure">{error}<button className="btn-secondary" onClick={() => onActive('source')}>原文编辑</button></div>}
    <div className="rw-module-heading"><div><h2>{active === 'basic' ? '基本信息' : active === 'source' ? '原文编辑' : module.title}</h2><p>{active === 'basic' ? '仅填写真实信息，未识别的原文保留在补充信息中。' : '按条目编辑，修改会同步到右侧预览。'}</p></div><div className="rw-module-actions"><button className="btn-secondary" onClick={() => setAddingModule(value => !value)}><Plus size={14}/>自定义模块</button>{active !== 'basic' && active !== 'source' && <><button className="btn-secondary" onClick={addEntry}><Plus size={14}/>新增条目</button>{sections.length > 0 && <button className="btn-icon" aria-label={`删除${module.title}模块`} onClick={removeModule}><Trash2 size={15}/></button>}</>}</div></div>
    {addingModule && <form className="rw-add-module" onSubmit={event => { event.preventDefault(); addModule(); }}><label htmlFor="rw-module-name">模块名称</label><input id="rw-module-name" maxLength={100} value={moduleTitle} onChange={event => setModuleTitle(event.target.value)} placeholder="例如：开源贡献"/><button className="btn-primary" disabled={!moduleTitle.trim()}>添加模块</button></form>}
    {active === 'source'  ? <div className="rw-form-field"><label htmlFor="resume-source-text">原稿正文（仅修改文字）</label><textarea id="resume-source-text" rows={24} maxLength={200000} value={contentText(content)} onChange={e => onChange({ ...content, documentText: e.target.value, layout: null })}/></div> : active === 'basic' ? <><div className="rw-profile-placeholder"><UserRound size={32}/><span>基本信息显示在简历顶部</span></div><div className="rw-form-grid">{basicFields.map(f => <div className="rw-form-field" key={f.key}><label htmlFor={`resume-basic-${f.key}`}>{f.label}</label><input id={`resume-basic-${f.key}`} maxLength={f.max} value={layout.basics[f.key]} onChange={e => commit({ ...layout, basics: { ...layout.basics, [f.key]: e.target.value } })}/></div>)}</div><div className="rw-form-field"><label htmlFor="resume-basic-notes">补充信息 / 未分类原文</label><textarea id="resume-basic-notes" maxLength={20000} rows={5} value={layout.basics.notes} onChange={e => commit({ ...layout, basics: { ...layout.basics, notes: e.target.value } })}/><small>无法可靠识别的文字在此保留，可核对后移入对应模块。</small></div></> : <>
      {sections.every(s => !s.entries.length) && <p className="rw-empty">暂无{module.title}，点击“新增条目”开始填写。</p>}
      {sections.map(section => section.entries.map((entry, index) => <section className="rw-entry" key={`${section.id}-${entry.id}`}><header><h3>{module.title} {index + 1}</h3><button className="btn-icon" aria-label={`删除${module.title}条目 ${index + 1}`} onClick={() => removeEntry(section, entry)}><Trash2 size={15}/></button></header>
        {detailed && <div className="rw-form-grid">{([
          ['title', active === 'education' ? '学校名称' : active === 'projects' ? '项目名称' : '单位 / 经历名称', 300],
          ['subtitle', active === 'education' ? '专业 / 学历 / 学位' : active === 'projects' ? '技术栈 / 项目角色' : '职位 / 角色', 500],
          ['startDate', '开始时间', 50], ['endDate', '结束时间', 50],
        ] as const).map(([key, label, max]) => <div className="rw-form-field" key={key}><label htmlFor={`${entry.id}-${key}`}>{label}</label><input id={`${entry.id}-${key}`} maxLength={max} value={entry[key]} onChange={e => changeEntry(section.id, entry.id, key, e.target.value)}/></div>)}</div>}
        {active === 'projects' ? <div className="rw-entry-blocks">
          {entryBlocks(entry.details).map((block, blockIndex, blocks) => <div className="rw-entry-block" key={blockIndex}>
            <header><strong>{block.title || '职责、项目描述与成果'}</strong><button className="btn-icon" aria-label={`删除${block.title || '内容'}块 ${index + 1}-${blockIndex + 1}`} onClick={() => {
              if (block.text.trim() && !window.confirm('删除这个内容块？')) return;
              changeEntry(section.id, entry.id, 'details', blocksText(blocks.filter((_, i) => i !== blockIndex)));
            }}><Trash2 size={14}/></button></header>
            <label className="sr-only" htmlFor={`${entry.id}-block-${blockIndex}`}>{block.title || '职责、项目描述与成果'}</label>
            <textarea id={`${entry.id}-block-${blockIndex}`} rows={5} maxLength={30000} value={block.text} onChange={event => changeEntry(section.id, entry.id, 'details', blocksText(blocks.map((item, i) => i === blockIndex ? { ...item, text: event.target.value } : item)))}/>
          </div>)}
          <div className="rw-block-add"><label htmlFor={`${entry.id}-add-block`}>添加内容块</label><select id={`${entry.id}-add-block`} value="" onChange={event => {
            if (!event.target.value) return;
            changeEntry(section.id, entry.id, 'details', blocksText([...entryBlocks(entry.details).filter(block => block.title || block.text.trim()), { title: event.target.value, text: '' }]));
          }}><option value="">选择内容块…</option>{['项目描述', '技术栈', '项目职责', '项目成果', '自定义内容'].map(title => <option key={title} value={title}>{title}</option>)}</select></div>
        </div> : <div className="rw-form-field"><label htmlFor={`${entry.id}-details`}>{active === 'education' ? '课程 / 荣誉 / 补充说明' : active === 'skills' ? '技能描述（每行一项）' : detailed ? '职责、项目描述与成果' : '内容描述'}</label><textarea id={`${entry.id}-details`} rows={detailed ? 7 : 10} maxLength={30000} value={entry.details} onChange={event => changeEntry(section.id, entry.id, 'details', event.target.value)}/></div>}

      </section>))}
    </>}
  </div></div>;
}
