import { useState } from 'react';
import { Link } from 'react-router-dom';
import { BookmarkPlus, Loader2 } from 'lucide-react';
import { practiceApi } from '../api/practice';
import { ROUTES } from '../constants/routes';

export default function CollectQuestionButton({ kind, sessionId, questionKey, evaluationId }: {
  kind: string; sessionId: string; questionKey: string; evaluationId?: string;
}) {
  const [entryId, setEntryId] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const collect = async () => {
    if (busy) return;
    setBusy(true); setError('');
    try { setEntryId((await practiceApi.collect({ kind, sessionId, questionKey, evaluationId })).id); }
    catch (err) { setError(err instanceof Error ? err.message : '收录失败，请重试'); }
    finally { setBusy(false); }
  };
  return <div className="flex flex-wrap items-center gap-2 text-sm">
    {entryId ? <Link to={ROUTES.questionBookEntry(entryId)} className="text-primary-600">已收录，去单题练习</Link>
      : <button disabled={busy} onClick={() => void collect()} className="flex items-center gap-1 text-primary-600 disabled:opacity-50">{busy ? <Loader2 className="h-4 w-4 animate-spin" /> : <BookmarkPlus className="h-4 w-4" />}收藏到题本</button>}
    {error && <span role="alert" className="text-red-600">{error}</span>}
  </div>;
}
