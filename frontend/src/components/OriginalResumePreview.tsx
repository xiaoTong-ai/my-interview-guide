import { useEffect, useRef, useState } from 'react';
import { resumeWorkbenchApi } from '../api/resumeWorkbench';
import type { ResumeContent } from '../types/resumeWorkbench';

export default function OriginalResumePreview({ id, content, originalUrl, unmodified }: {
  id: number; content: ResumeContent; originalUrl: string; unmodified: boolean;
}) {
  const [url, setUrl] = useState('');
  const currentUrl = useRef('');
  useEffect(() => () => { if (currentUrl.current) URL.revokeObjectURL(currentUrl.current); }, []);
  const [error, setError] = useState('');
  const [pending, setPending] = useState(false);
  useEffect(() => {
    if (unmodified) { setError(''); setPending(false); return; }
    let cancelled = false; let blobUrl = '';
    setPending(true); setError('');
    const timer = setTimeout(() => {
      resumeWorkbenchApi.preview(id, content).then(blob => {
        blobUrl = URL.createObjectURL(blob);
        if (cancelled) URL.revokeObjectURL(blobUrl);
        else {
          if (currentUrl.current) URL.revokeObjectURL(currentUrl.current);
          currentUrl.current = blobUrl; setUrl(blobUrl);
        }
      }).catch(e => { if (!cancelled) setError(e instanceof Error ? e.message : '原模板预览生成失败'); })
        .finally(() => { if (!cancelled) setPending(false); });
    }, 700);
    return () => { cancelled = true; clearTimeout(timer); };
  }, [id, content, unmodified]);
  const visibleUrl = unmodified ? originalUrl : url || originalUrl;
  return <>
    <div className="rw-preview-mode" role="status">{pending ? '正在更新原模板文字…' : error ? '修改尚未渲染，下方显示上次可用的 PDF' : '沿用原稿样式 · 自动换行与分页'}</div>
    {error && <div className="rw-failure" role="alert">{error}</div>}
    <div className="rw-paper-wrap rw-source-wrap" tabIndex={0} aria-label="简历预览滚动区域">
      {visibleUrl ? <iframe title="原模板简历 PDF" className="rw-original-pdf" src={`${visibleUrl}#toolbar=0&navpanes=0`}/> : <div className="rw-empty">正在加载原稿…</div>}
    </div>
  </>;
}
