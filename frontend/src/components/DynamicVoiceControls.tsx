import { useEffect, useState } from 'react';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import { useDynamicSession } from '../hooks/useDynamicSession';
import type { DynamicSession } from '../types/dynamicInterview';
import DynamicInterviewControls from './DynamicInterviewControls';

export default function DynamicVoiceControls({ sessionId, connected, onProgress, onRepeat, onBeforeControl }: {
  onBeforeControl?: (action: import('../types/dynamicInterview').DynamicAction) => void;
  sessionId: number; connected: boolean;
  onProgress: (data: DynamicSession) => void; onRepeat: () => void;
}) {
  const [id, setId] = useState<string>();
  const [lookupError, setLookupError] = useState('');
  const [attempt, setAttempt] = useState(0);
  const { data, busy, error, receivedAt, control } = useDynamicSession(id, connected);
  useEffect(() => {
    let active = true;
    dynamicInterviewApi.voice(sessionId).then(value => {
      if (active) { setId(value?.id); setLookupError(''); }
    }).catch(err => { if (active) setLookupError(err instanceof Error ? err.message : '读取动态规则失败'); });
    return () => { active = false; };
  }, [sessionId, attempt]);
  useEffect(() => { if (data) onProgress(data); }, [data, onProgress]);
  return <>
    {lookupError && <p role="alert" className="mb-3 text-sm text-red-600">{lookupError} <button onClick={() => setAttempt(value => value + 1)}>重试读取</button></p>}
    {error && <p role="alert" className="mb-3 text-sm text-red-600">{error}</p>}
    {data && <DynamicInterviewControls data={data} busy={busy} receivedAt={receivedAt} control={async (action, style) => { onBeforeControl?.(action); await control(action, style); }} onRepeat={connected ? onRepeat : undefined} />}
  </>;
}
