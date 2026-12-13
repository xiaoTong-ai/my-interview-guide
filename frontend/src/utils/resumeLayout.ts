import type { ResumeContent, ResumeEntry, ResumeLayout, ResumeSection, RewriteSuggestion } from '../types/resumeWorkbench';
export const MODULES = [
  { kind: 'education', title: '教育背景' }, { kind: 'work', title: '工作经历' },
  { kind: 'skills', title: '专业技能' }, { kind: 'projects', title: '项目经历' },
  { kind: 'internship', title: '实习经历' }, { kind: 'awards', title: '获奖与证书' },
  { kind: 'summary', title: '个人评价' }, { kind: 'research', title: '科研成果' },
  { kind: 'campus', title: '校园经历' }, { kind: 'other', title: '其他信息' },
];
const headings: Record<string, string> = {
  教育背景: 'education', 教育经历: 'education', 学历背景: 'education', 工作经历: 'work', 工作经验: 'work', 工作与项目经历: 'projects',
  专业技能: 'skills', 技能清单: 'skills', 技术技能: 'skills', 技能: 'skills', 项目经历: 'projects', 项目经验: 'projects',
  实习经历: 'internship', 实习经验: 'internship', 获奖经历: 'awards', 荣誉奖项: 'awards', 荣誉证书: 'awards', 获奖与证书: 'awards',
  自我评价: 'summary', 个人评价: 'summary', 个人简介: 'summary', 科研成果: 'research', 校园经历: 'campus', 其他信息: 'other',
};
const dateRange = /((?:19|20)\d{2}[.\-/年]\d{1,2}月?)\s*(?:至|—|–|~|-)\s*((?:19|20)\d{2}[.\-/年]\d{1,2}月?|至今|现在)/;
export function emptyEntry(id: string = crypto.randomUUID()): ResumeEntry { return { id, title: '', subtitle: '', startDate: '', endDate: '', details: '' }; }
export function contentText(content: ResumeContent): string {
  if (content.documentText != null) return content.documentText;
  return [content.name, content.role, content.contact, content.summary && `个人简介\n${content.summary}`, content.skills && `专业技能\n${content.skills}`, content.experience && `项目经历\n${content.experience}`, content.education && `教育背景\n${content.education}`, content.other].filter(Boolean).join('\n\n');
}
/** Conservative local extraction. Unrecognised text remains in notes/details. No model or inferred facts. */
export function parseResumeLayout(content: ResumeContent): ResumeLayout {
  if (content.layout) return structuredClone(content.layout);
  const lines = contentText(content).replace(/\r\n?/g, '\n').split('\n');
  const layout: ResumeLayout = { basics: { name: '', role: '', phone: '', email: '', gender: '', age: '', location: '', website: '', notes: '' }, sections: [] };
  let current: ResumeSection | null = null; const header: string[] = [];
  for (const line of lines) {
    const title = line.trim().replace(/^[一二三四五六七八九十\d]+[、.．)）]\s*/, '').replace(/[：:]$/, '').trim();
    const kind = headings[title];
    if (kind) {
      current = { id: `section-${layout.sections.length}`, kind, title, entries: [] };
      layout.sections.push(current);
    } else if (current) {
      if (!current.entries.length) current.entries.push(emptyEntry(`${current.id}-0`));
      const last = current.entries[current.entries.length - 1];
      const dates = line.match(dateRange);
      const isHeading = ['education', 'projects', 'work', 'internship', 'research', 'campus'].includes(current.kind)
        && dates && line.trim().length < 180;
      if (isHeading) {
        const preceding = last.details.split('\n').filter(line => line.trim());
        const separateTitle = !last.title && !line.replace(dates[0], '').trim() && preceding.length === 1 && preceding[0].length <= 80;
        const entry = (last.details.trim() || last.title) && !separateTitle ? emptyEntry(`${current.id}-${current.entries.length}`) : last;
        if (separateTitle) { entry.title = preceding[0]; entry.details = ''; }
        if (entry !== last) current.entries.push(entry);
        if (!entry.title) entry.title = line.replace(dates[0], '').trim(); entry.startDate = dates[1]; entry.endDate = dates[2];
      } else if (last.title && !last.subtitle && !last.details.trim() && /学院|本科|硕士|博士|学士|技术栈|担任|职位/.test(line)) {
        last.subtitle = line;
      } else last.details += (last.details ? '\n' : '') + line;
    } else header.push(line);
  }
  for (const section of layout.sections) {
    if (!['education', 'projects', 'work', 'internship', 'research', 'campus'].includes(section.kind)) continue;
    for (const entry of section.entries) {
      if (entry.title) continue;
      const text = entry.details.split('\n');
      const first = text.findIndex(line => line.trim());
      if (first >= 0 && text[first].trim().length <= 80 && !/[。；;]/.test(text[first])) {
        entry.title = text[first]; text.splice(first, 1); entry.details = text.join('\n');
      }
    }
  }
  const remaining = [...header]; const basic = layout.basics;
  const take = (pattern: RegExp, field: keyof typeof basic, group = 1) => {
    for (let i = 0; i < remaining.length; i++) {
      const match = remaining[i].match(pattern);
      if (match) { basic[field] = match[group]; remaining[i] = remaining[i].replace(match[0], ''); return; }
    }
  };
  take(/(?:姓名\s*[：:]?\s*)([^\s|｜]{1,30})/, 'name');
  if (!basic.name) {
    const i = remaining.findIndex(line => line.trim());
    if (i >= 0 && /^[\p{L}·.]{1,20}(?:\s+[男女])?$/u.test(remaining[i].trim())) {
      const tokens = remaining[i].trim().split(/\s+/); basic.name = tokens[0]; basic.gender = tokens[1] ?? ''; remaining[i] = '';
    }
  }
  take(/(?:手机|电话|联系电话)\s*[：:]?\s*([+\d xX*\-]{3,30})/, 'phone');
  if (!basic.phone) take(/(?<!\d)(1\d{10})(?!\d)/, 'phone');
  take(/(?:邮箱\s*[：:]?\s*)?([\w.+-]+@[\w.-]+\.[A-Za-z]{2,})/, 'email');
  take(/求职意向\s*[：:]?\s*([^\n|｜]+)/, 'role');
  take(/性别\s*[：:]?\s*([男女])/, 'gender');
  take(/年龄\s*[：:]?\s*(\d{1,3}岁?)/, 'age');
  take(/(?:所在地|现居地)\s*[：:]?\s*([^|｜\n]+)/, 'location');
  take(/(https?:\/\/[^\s|｜]+)/, 'website');
  basic.notes = remaining.filter(line => line.replace(/[\s|｜]/g, '')).join('\n');
  return layout;
}
export function serializeLayout(layout: ResumeLayout): string {
  const b = layout.basics; const blocks: string[] = [];
  if (b.name.trim()) blocks.push(b.name);
  const contacts = [b.phone, b.email].filter(s => s.trim()); if (contacts.length) blocks.push(contacts.join(' | '));
  if (b.role.trim()) blocks.push(`求职意向：${b.role}`);
  const extra = [b.gender.trim() && `性别：${b.gender}`, b.age.trim() && `年龄：${b.age}`, b.location.trim() && `所在地：${b.location}`, b.website].filter(Boolean);
  if (extra.length) blocks.push(extra.join(' | ')); if (b.notes.trim()) blocks.push(b.notes);
  for (const section of layout.sections) {
    const entries = section.entries.map(e => {
      const dates = [e.startDate, e.endDate].filter(s => s.trim()).join(' — ');
      const heading = [e.title, dates].filter(s => s.trim()).join('  ');
      return [heading, e.subtitle, e.details].filter(s => s.trim()).join('\n');
    }).filter(Boolean);
    if (entries.length) blocks.push(`${section.title}\n${entries.join('\n\n')}`);
  }
  return blocks.join('\n\n');
}
export function withLayout(content: ResumeContent, layout: ResumeLayout): ResumeContent {
  return { ...content, name: layout.basics.name, role: layout.basics.role, contact: [layout.basics.phone, layout.basics.email].filter(s => s.trim()).join(' | '), documentText: serializeLayout(layout), layout };
}
export function patchState(content: ResumeContent, suggestion: RewriteSuggestion): 'ready' | 'missing' | 'applied' | 'stale' {
  if (!suggestion.after || !suggestion.before) return 'missing';
  const source = suggestion.field === 'documentText' ? contentText(content) : String(content[suggestion.field] ?? '');
  if (source.includes(suggestion.after)) return 'applied';
  if (source.includes(suggestion.before) && source.indexOf(suggestion.before) === source.lastIndexOf(suggestion.before)) return 'ready';
  return 'stale';
}
export function applyRewrite(content: ResumeContent, suggestion: RewriteSuggestion): ResumeContent {
  if (patchState(content, suggestion) !== 'ready') throw new Error('原文已修改或无法唯一定位，请重新生成改写');
  if (suggestion.field !== 'documentText') return { ...content, [suggestion.field]: String(content[suggestion.field]).replace(suggestion.before, suggestion.after), layout: null };
  const updated = { ...content, documentText: contentText(content).replace(suggestion.before, suggestion.after), layout: null };
  if (!content.layout) return withLayout(updated, parseResumeLayout(updated));
  const layout = structuredClone(content.layout);
  for (const key of Object.keys(layout.basics) as (keyof typeof layout.basics)[]) {
    if (layout.basics[key].includes(suggestion.before)) {
      layout.basics[key] = layout.basics[key].replace(suggestion.before, suggestion.after);
      return withLayout(content, layout);
    }
  }
  for (const section of layout.sections) for (const entry of section.entries) {
    for (const key of ['title', 'subtitle', 'details', 'startDate', 'endDate'] as const) {
      if (entry[key].includes(suggestion.before)) {
        entry[key] = entry[key].replace(suggestion.before, suggestion.after);
        return withLayout(content, layout);
      }
    }
  }
  return withLayout(updated, parseResumeLayout(updated));
}
