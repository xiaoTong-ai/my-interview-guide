import { AlertCircle, X } from 'lucide-react';

export default function ActionFeedback({ message, onDismiss, onRetry }: {
  message: string;
  onDismiss: () => void;
  onRetry?: () => void;
}) {
  if (!message) return null;
  return <div role="alert" className="my-4 flex items-start gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700 dark:border-red-900 dark:bg-red-950/30 dark:text-red-200">
    <AlertCircle aria-hidden="true" className="mt-0.5 h-4 w-4 shrink-0" />
    <p className="min-w-0 flex-1 break-words">{message}</p>
    {onRetry && <button type="button" onClick={onRetry} className="shrink-0 underline underline-offset-4">重试</button>}
    <button type="button" aria-label="关闭操作提示" onClick={onDismiss} className="shrink-0 p-1"><X size={16} /></button>
  </div>;
}
