import { isTerminologyAdvice, normalizeTerminology } from './resumeTerminology.ts';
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
  竞赛经历: 'awards', 竞赛获奖: 'awards', 实习经历: 'internship', 实习经验: 'internship', 获奖经历: 'awards', 荣誉奖项: 'awards', 荣誉证书: 'awards', 获奖与证书: 'awards',
  自我评价: 'summary', 个人评价: 'summary', 个人简介: 'summary', 科研成果: 'research', 校园经历: 'campus', 其他信息: 'other',
};
const dateRange = /((?:19|20)\d{2}[.\-/年]\d{1,2}月?)\s*(?:(?=[至⾄]今|现在)|[至⾄]|—|–|~|-)\s*((?:19|20)\d{2}[.\-/年]\d{1,2}月?|[至⾄]今|现在)/;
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
    const kind = headings[title.normalize('NFKC')];
    if (kind) {
      current = { id: `section-${layout.sections.length}`, kind, title, entries: [] };
      layout.sections.push(current);
    } else if (current) {
      if (!current.entries.length) current.entries.push(emptyEntry(`${current.id}-0`));
      const last = current.entries[current.entries.length - 1];
      const dates = line.match(dateRange);
      const isHeading = ['education', 'projects', 'work', 'internship', 'research', 'campus'].includes(current.kind)
        && dates && line.trim().length < 180 && !/[。；;：:]/.test(line.replace(dates[0], ''));
      if (isHeading) {
        const preceding = last.details.split('\n').filter(value => value.trim());
        const residual = line.replace(dates[0], '').trim();
        const precedingTitle = !last.title && preceding.length === 1 && preceding[0].length <= 100
          && !/[。；;：:]/.test(preceding[0]);
        const entry = (last.details.trim() || last.title) && !precedingTitle ? emptyEntry(`${current.id}-${current.entries.length}`) : last;
        if (entry !== last) current.entries.push(entry);
        if (precedingTitle) {
          entry.title = preceding[0].trim(); entry.subtitle = residual; entry.details = '';
        } else {
          const parts = residual.split(/\s{2,}|\t+/).filter(Boolean);
          entry.title = parts.shift() ?? ''; entry.subtitle = parts.join('  ');
        }
        entry.startDate = dates[1]; entry.endDate = dates[2];
      } else if (!last.title && last.startDate && line.trim() && line.trim().length <= 100 && !/[。；;：:]/.test(line)) {
        last.title = line.trim();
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
  // A resume may label an internship under 工作经历. Only explicit internship wording changes its editor category.
  for (const section of [...layout.sections]) {
    if (section.kind !== 'work') continue;
    const internships = section.entries.filter(entry => /实习生|实习期间|实习岗位|实习经历|实习工程师/.test(
      [entry.title, entry.subtitle, entry.details].join(' ').normalize('NFKC')));
    if (!internships.length) continue;
    section.entries = section.entries.filter(entry => !internships.includes(entry));
    layout.sections.splice(layout.sections.indexOf(section) + 1, 0,
      { id: `${section.id}-internship`, kind: 'internship', title: section.title, entries: internships });
    if (!section.entries.length) layout.sections.splice(layout.sections.indexOf(section), 1);
  }
  const remaining = [...header]; const basic = layout.basics;
  const take = (pattern: RegExp, field: keyof typeof basic, group = 1) => {
    for (let i = 0; i < remaining.length; i++) {
      const match = remaining[i].match(pattern);
      if (match) { basic[field] = match[group]; remaining[i] = remaining[i].replace(match[0], ''); return; }
    }
  };
  take(/(?:^|[|｜])\s*姓名(?:\s*[：:]\s*|\s+)([^\s|｜]{1,30})/, 'name');
  if (!basic.name) {
    const i = remaining.findIndex(line => line.trim());
    if (i >= 0 && /^[\p{L}·.]{1,20}(?:\s+[男女])?$/u.test(remaining[i].trim())) {
      const tokens = remaining[i].trim().split(/\s+/); basic.name = tokens[0]; basic.gender = tokens[1] ?? ''; remaining[i] = '';
    }
  }
  take(/(?:[手⼿]机|电话|联系电话)\s*[：:]?\s*([+\d xX*\-]{3,30})/, 'phone');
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
/** Persist the complete editor model so additions, empty fields and repeated text retain their identity. */
export function withLayout(content: ResumeContent, layout: ResumeLayout): ResumeContent {
  return { ...content, name: layout.basics.name, role: layout.basics.role,
    contact: [layout.basics.phone, layout.basics.email].filter(value => value.trim()).join(' | '),
    documentText: serializeLayout(layout), layout };
}
export interface EntryBlock { title: string; text: string; }
export function entryBlocks(details: string): EntryBlock[] {
  const result: EntryBlock[] = []; let current: EntryBlock = { title: '', text: '' };
  for (const line of details.split('\n')) {
    const match = line.normalize('NFKC').match(/^(项目描述|项目简介|项目技术|技术栈|项目职责|主要工作|个人职责|项目成果|项目业绩|自定义内容)[：:]\s*(.*)$/);
    if (match) {
      if (current.title || current.text.trim()) result.push(current);
      current = { title: match[1], text: line.slice(line.search(/[：:]/) + 1).trimStart() };
    } else current.text += (current.text ? '\n' : '') + line;
  }
  if (current.title || current.text.trim() || !result.length) result.push(current);
  return result;
}
export function blocksText(blocks: EntryBlock[]): string {
  return blocks.map(block => block.title ? `${block.title}：\n${block.text}` : block.text).join('\n');
}
export function patchState(content: ResumeContent, suggestion: RewriteSuggestion): 'ready' | 'missing' | 'applied' | 'stale' {
  if (!suggestion.after || !suggestion.before) return 'missing';
  if (isTerminologyAdvice(suggestion.issue + ' ' + suggestion.missingInformation) && normalizeTerminology(contentText(content)) !== contentText(content)) return 'ready';
  const source = suggestion.field === 'documentText' ? contentText(content) : String(content[suggestion.field] ?? '');
  if (source.includes(suggestion.after)) return 'applied';
  if (source.includes(suggestion.before) && source.indexOf(suggestion.before) === source.lastIndexOf(suggestion.before)) return 'ready';
  return 'stale';
}
export function applyRewrite(content: ResumeContent, suggestion: RewriteSuggestion): ResumeContent {
  if (patchState(content, suggestion) !== 'ready') throw new Error('原文已修改或无法唯一定位，请重新生成改写');
  if (isTerminologyAdvice(suggestion.issue + ' ' + suggestion.missingInformation)) {
    const text = normalizeTerminology(contentText(content));
    if (text !== contentText(content)) { const next = { ...content, documentText: text, layout: null }; return withLayout(next, parseResumeLayout(next)); }
  }
  if (suggestion.field !== 'documentText') return { ...content, [suggestion.field]: String(content[suggestion.field]).replace(suggestion.before, suggestion.after), layout: null };
  const next = { ...content, documentText: contentText(content).replace(suggestion.before, () => suggestion.after), layout: null };
  return withLayout(next, parseResumeLayout(next));
}
