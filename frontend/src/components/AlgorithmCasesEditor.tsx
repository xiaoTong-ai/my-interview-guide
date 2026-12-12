import { useState } from 'react';
import type { AlgorithmCase } from '../types/algorithm';

export default function AlgorithmCasesEditor({ label, value, onChange }: {
  label: string; value: string; onChange: (value: string) => void;
}) {
  const [advanced, setAdvanced] = useState(false);
  let cases: AlgorithmCase[] = [];
  let invalid = false;
  try {
    const parsed: unknown = JSON.parse(value);
    if (!Array.isArray(parsed) || !parsed.every(item => item && typeof item.input === 'string' && typeof item.output === 'string')) throw new Error('invalid');
    cases = parsed;
  } catch { invalid = true; }
  const update = (next: AlgorithmCase[]) => onChange(JSON.stringify(next, null, 2));
  return <fieldset className="rounded-xl border border-slate-200 p-4 dark:border-slate-700">
    <legend className="px-2 text-sm font-medium">{label}</legend>
    <label className="flex items-center gap-2 text-xs text-slate-500"><input type="checkbox" checked={advanced} onChange={event => setAdvanced(event.target.checked)} />高级模式：直接编辑 JSON</label>
    {advanced || invalid ? <label className="mt-3 block text-sm">{label} JSON<textarea aria-describedby={`${label}-format`} className="mt-2 block w-full rounded-lg border border-slate-200 bg-transparent p-3 font-mono text-sm dark:border-slate-600" rows={4} value={value} onChange={event => onChange(event.target.value)} /><span id={`${label}-format`} className="mt-2 block text-xs text-slate-500">格式：[{`{"input":"1 2","output":"3"}`} ]。input 和 output 均为字符串，可使用 \n 表示换行。</span>{invalid && <span role="alert" className="text-xs text-red-600">请使用包含 input 与 output 字符串的 JSON 数组。</span>}</label> : <div className="mt-4 space-y-4">
      {cases.map((item, index) => <div key={index} className="grid gap-3 sm:grid-cols-2">
        <label className="text-sm">{label} {index + 1} 输入<textarea rows={3} className="mt-2 block w-full rounded-lg border border-slate-200 bg-transparent p-3 font-mono dark:border-slate-600" value={item.input} onChange={event => update(cases.map((entry, i) => i === index ? { ...entry, input: event.target.value } : entry))} /></label>
        <label className="text-sm">{label} {index + 1} 预期输出<textarea rows={3} className="mt-2 block w-full rounded-lg border border-slate-200 bg-transparent p-3 font-mono dark:border-slate-600" value={item.output} onChange={event => update(cases.map((entry, i) => i === index ? { ...entry, output: event.target.value } : entry))} /></label>
        <button type="button" disabled={cases.length <= 1} className="text-left text-xs text-red-600 disabled:cursor-not-allowed disabled:text-slate-400" onClick={() => update(cases.filter((_, i) => i !== index))}>移除{label} {index + 1}</button>
      </div>)}
      <button type="button" className="btn-secondary" onClick={() => update([...cases, { input: '', output: '' }])}>添加{label}</button>
    </div>}
  </fieldset>;
}
