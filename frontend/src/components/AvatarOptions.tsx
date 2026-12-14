import { useEffect, useRef, useState } from 'react';
import { Bot } from 'lucide-react';
import { avatarApi } from '../api/avatar';
import type { AvatarCatalog, AvatarSettings } from '../types/avatar';

export default function AvatarOptions({ value, onChange, required = false }: { required?: boolean; value: AvatarSettings; onChange: (value: AvatarSettings) => void }) {
  const audio = useRef<HTMLAudioElement>();
  const [previewing, setPreviewing] = useState('');
  const [previewError, setPreviewError] = useState('');
  const previewEpoch = useRef(0);
  useEffect(() => () => { previewEpoch.current++; audio.current?.pause(); }, []);
  useEffect(() => { if (!value.enabled) { previewEpoch.current++; audio.current?.pause(); setPreviewing(''); } }, [value.enabled]);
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
  const choose = (character: string) => {
    previewEpoch.current++; audio.current?.pause(); setPreviewing(''); setPreviewError('');
    const option = catalog?.characters.find(item => item.id === character);
    onChange({ ...value, character, voice: option?.voice || 'default' });
  };
  const preview = async () => {
    const epoch = ++previewEpoch.current;
    audio.current?.pause(); setPreviewing('正在准备试听…'); setPreviewError('');
    try {
      const wav = await avatarApi.preview(value.character);
      if (epoch !== previewEpoch.current) return;
      const player = new Audio(`data:audio/wav;base64,${wav}`); audio.current = player;
      player.onended = () => { if (epoch === previewEpoch.current) setPreviewing(''); };
      player.onerror = () => { if (epoch === previewEpoch.current) { setPreviewing(''); setPreviewError('音色播放失败，请重试'); } };
      await player.play();
      if (epoch === previewEpoch.current) setPreviewing('正在试听…');
    } catch { if (epoch === previewEpoch.current) { setPreviewing(''); setPreviewError('音色试听暂不可用，请重试'); } }
  };
  return <section aria-label="数字人配置" className="rounded-xl border border-slate-200 p-4 dark:border-slate-700">
    <label className="flex items-center gap-2 text-sm font-medium">
      <Bot className="h-4 w-4" />
      {!required && <input type="checkbox" checked={value.enabled} disabled={!value.enabled && (!catalog?.enabled || !catalog.characters.length)}
        onChange={e => { const option = catalog?.characters.find(o => o.id === value.character) || catalog?.characters[0]; onChange({ ...value, enabled: e.target.checked, character: option?.id || value.character, voice: option?.voice || 'default' }); }} />}{required ? '选择真人面试官' : '启用数字人面试官'}
    </label>
    {error && <p role="status" className="mt-2 text-sm text-amber-700">{error} <button onClick={() => setAttempt(n => n + 1)}>重试</button></p>}
    {catalog && !catalog.enabled && <p className="mt-2 text-sm text-slate-500">平台暂未开放数字人</p>}
    {value.enabled && catalog && <div className="mt-4 grid grid-cols-2 gap-3" aria-label="选择面试官形象">
      {catalog.characters.map(option => <button key={option.id} type="button" aria-label={`选择${option.label}`} aria-pressed={value.character === option.id}
        onClick={() => choose(option.id)}
        className={`overflow-hidden rounded-xl border text-left ${value.character === option.id ? 'border-primary-500 bg-primary-50 dark:bg-primary-900/20' : 'border-slate-200 dark:border-slate-700'}`}>
        {['nova', 'atlas'].includes(option.id) && <img src={`/avatars/${option.id}.png`} alt={option.label} className="h-36 w-full object-contain bg-slate-200" />}
        <span className="block px-3 py-2 text-sm">{option.label}{value.character === option.id ? ' · 已选' : ''}<span className="mt-1 block text-xs text-slate-500">{option.voiceLabel}</span></span>
      </button>)}
    </div>}
    {value.enabled && catalog && <div className="mt-3 flex flex-wrap gap-4 text-sm">
      <label>数字人形象 <select aria-label="数字人形象" value={value.character} onChange={e => choose(e.target.value)}
        className="rounded-lg border p-2 dark:bg-slate-800">{catalog.characters.map(o => <option key={o.id} value={o.id}>{o.label}</option>)}</select></label>
      <span className="self-center">配套音色：{catalog.characters.find(o => o.id === value.character)?.voiceLabel || '形象默认音色'}</span>
      <button type="button" disabled={!!previewing} onClick={() => void preview()} className="rounded-full border px-3 py-2 disabled:opacity-50">{previewing || '试听音色'}</button>
      {previewError && <p role="alert" className="w-full text-sm text-amber-700">{previewError} <button type="button" onClick={() => void preview()}>重新试听</button></p>}
      <p className="w-full text-xs text-slate-500">选择形象将自动匹配对应音色，本场面试保持一致。</p>
    </div>}
  </section>;
}
