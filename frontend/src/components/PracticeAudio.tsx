import { useEffect, useRef, useState } from 'react';
import { Play, Loader2 } from 'lucide-react';
import { practiceApi } from '../api/practice';

export default function PracticeAudio({ attemptId }: { attemptId: string }) {
  const [url, setUrl] = useState(''), [error, setError] = useState(''), [busy, setBusy] = useState(false);
  const generation = useRef(0);
  useEffect(() => { generation.current++; setUrl(''); setError(''); return () => { generation.current++; }; }, [attemptId]);
  useEffect(() => { return () => { if (url) URL.revokeObjectURL(url); }; }, [url]);
  const play = async () => {
    const token = generation.current; setBusy(true); setError('');
    try { const blob = await practiceApi.audio(attemptId); if (generation.current === token) setUrl(URL.createObjectURL(blob)); }
    catch (err) { if (generation.current === token) setError(err instanceof Error ? err.message : '读取录音失败'); }
    finally { if (generation.current === token) setBusy(false); }
  };
  return <div className="mt-3 text-sm">{url ? <audio controls autoPlay src={url} aria-label="单题练习录音播放器" /> : <button disabled={busy} onClick={() => void play()} className="flex items-center gap-1 text-primary-600">{busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <Play className="h-4 w-4" />}播放练习录音</button>}{error && <p role="alert" className="mt-2 text-red-600">{error}</p>}</div>;
}
