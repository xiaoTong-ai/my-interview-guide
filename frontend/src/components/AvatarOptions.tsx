import { useEffect, useState } from 'react';
import { Bot } from 'lucide-react';
import { avatarApi } from '../api/avatar';
import type { AvatarCatalog, AvatarSettings } from '../types/avatar';

export default function AvatarOptions({ value, onChange }: { value: AvatarSettings; onChange: (value: AvatarSettings) => void }) {
  const [catalog, setCatalog] = useState<AvatarCatalog>();
  const [error, setError] = useState('');
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    avatarApi.catalog().then(data => {
      if (!active) return;
      if (!Array.isArray(data.characters) || !Array.isArray(data.voices)) throw new Error('数字人配置暂不可用');
      setCatalog(data); setError('');
    }).catch(() => { if (active) setError('数字人配置暂不可用，可继续普通面试'); });
    return () => { active = false; };
  }, [attempt]);
  return <section aria-label="数字人配置" className="rounded-xl border border-slate-200 p-4 dark:border-slate-700">
    <label className="flex items-center gap-2 text-sm font-medium">
      <Bot className="h-4 w-4" />
      <input type="checkbox" checked={value.enabled} disabled={!value.enabled && (!catalog?.enabled || !catalog.characters.length)}
        onChange={e => onChange({ ...value, enabled: e.target.checked, character: catalog?.characters.some(o => o.id === value.character) ? value.character : catalog?.characters[0]?.id || value.character })} />启用数字人面试官
    </label>
    {error && <p role="status" className="mt-2 text-sm text-amber-700">{error} <button onClick={() => setAttempt(n => n + 1)}>重试</button></p>}
    {catalog && !catalog.enabled && <p className="mt-2 text-sm text-slate-500">平台暂未开放数字人</p>}
    {value.enabled && catalog && <div className="mt-4 grid grid-cols-2 gap-3" aria-label="选择面试官形象">
      {catalog.characters.map(option => <button key={option.id} type="button" aria-label={`选择${option.label}`} aria-pressed={value.character === option.id}
        onClick={() => onChange({ ...value, character: option.id })}
        className={`overflow-hidden rounded-xl border text-left ${value.character === option.id ? 'border-primary-500 bg-primary-50 dark:bg-primary-900/20' : 'border-slate-200 dark:border-slate-700'}`}>
        {['nova', 'atlas'].includes(option.id) && <img src={`/avatars/${option.id}.png`} alt={option.label} className="h-36 w-full object-contain bg-slate-200" />}
        <span className="block px-3 py-2 text-sm">{option.label}{value.character === option.id ? ' · 已选' : ''}</span>
      </button>)}
    </div>}
    {value.enabled && catalog && <div className="mt-3 flex flex-wrap gap-4 text-sm">
      <label>数字人形象 <select aria-label="数字人形象" value={value.character} onChange={e => onChange({ ...value, character: e.target.value })}
        className="rounded-lg border p-2 dark:bg-slate-800">{catalog.characters.map(o => <option key={o.id} value={o.id}>{o.label}</option>)}</select></label>
      <label>播报音色 <select aria-label="播报音色" value={value.voice} onChange={e => onChange({ ...value, voice: e.target.value })}
        className="rounded-lg border p-2 dark:bg-slate-800">{catalog.voices.map(o => <option key={o.id} value={o.id}>{o.label}</option>)}</select></label>
      <p className="w-full text-xs text-slate-500">形象、音色与提问风格独立设置；音色在本场面试中保持不变。</p>
    </div>}
  </section>;
}
