import { useEffect, useRef } from 'react';

export default function PauseInterviewDialog({ open, onClose, onPause }: {
  open: boolean;
  onClose: () => void;
  onPause: (mode: 'short' | 'long') => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (open && !element?.open) element?.showModal();
    if (!open && element?.open) element.close();
  }, [open]);
  return <dialog ref={dialog} onCancel={onClose} onClose={onClose} aria-labelledby="pause-title" className="m-auto w-[calc(100%-32px)] max-w-md rounded-xl border border-slate-200 bg-white p-6 text-slate-800 backdrop:bg-black/40 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100">
    <h2 id="pause-title" className="text-lg font-semibold">暂停面试</h2>
    <p className="mt-3 text-sm leading-7 text-slate-500 dark:text-slate-300">短暂停会停止录音，5 分钟后自动保存并离开。也可以现在离开，稍后从面试记录继续。</p>
    <div className="mt-6 flex flex-wrap gap-3">
      <button type="button" className="btn-secondary" onClick={() => onPause('short')}>短暂停（5分钟）</button>
      <button type="button" className="btn-secondary" onClick={() => onPause('long')}>离开并保存</button>
      <button type="button" autoFocus className="btn-primary" onClick={onClose}>继续面试</button>
    </div>
  </dialog>;
}
