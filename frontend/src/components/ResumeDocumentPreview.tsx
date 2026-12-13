import type { ResumeContent } from '../types/resumeWorkbench';
import { parseResumeLayout } from '../utils/resumeLayout';
export default function ResumeDocumentPreview({ content }: { content: ResumeContent }) {
  const layout = parseResumeLayout(content); const b = layout.basics;
  return <><header className="rw-document-header">{b.name && <h2>{b.name}</h2>}<p>{[b.phone, b.email].filter(Boolean).join(' | ')}</p>{b.role && <p>求职意向：{b.role}</p>}<p>{[b.gender, b.age, b.location, b.website].filter(Boolean).join(' | ')}</p>{b.notes && <p className="rw-document-notes">{b.notes}</p>}</header>
    {layout.sections.filter(s => s.entries.some(e => e.title || e.subtitle || e.details || e.startDate || e.endDate)).map(section => <section className={`rw-document-section ${section.kind}`} key={section.id}><h3>{section.title}</h3>{section.entries.map(entry => <div className="rw-document-entry" key={entry.id}><div className="rw-document-entry-heading">{entry.title && <strong>{entry.title}</strong>}<span>{[entry.startDate, entry.endDate].filter(Boolean).join(' — ')}</span></div>{entry.subtitle && <p className="rw-document-subtitle">{entry.subtitle}</p>}{entry.details && (section.kind === 'skills' ? <ul>{entry.details.split('\n').filter(line => line.trim()).map((line, i) => <li key={i}>{line.replace(/^\s*[•·●-]\s*/, '')}</li>)}</ul> : <p className="rw-document-details">{entry.details}</p>)}</div>)}</section>)}
  </>;
}
