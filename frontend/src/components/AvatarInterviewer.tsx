import { Component, lazy, Suspense, useCallback, useEffect, useState, type ReactNode, type RefObject } from 'react';
import { Bot, Sparkles, X } from 'lucide-react';
import OpenTalkingRenderer from './OpenTalkingRenderer';
import type { AvatarRendererHandle, RemotePlayback } from '../types/avatarRenderer';
import { avatarApi } from '../api/avatar';
import type { AvatarState } from '../types/avatar';

const Figure = lazy(() => import('./AvatarFigure'));
const labels: Record<AvatarState, string> = { IDLE: '待机', ASKING: '正在提问', LISTENING: '正在聆听', THINKING: '正在思考', PAUSED: '已暂停', ENDED: '已结束' };
class RenderBoundary extends Component<{ children: ReactNode; fallback: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  componentDidCatch(error: Error) { console.warn('数字人已降级', error); }
  render() { return this.state.failed ? this.props.fallback : this.props.children; }
}
export default function AvatarInterviewer({ character, state, analyser, onDisable, busy, sessionId, rendererRef, onRemoteReady, onRemotePlayback, onRemoteFallback, onRemoteCancel }: {
  sessionId?: number; rendererRef?: RefObject<AvatarRendererHandle>;
  onRemoteReady?: (ready: boolean) => void; onRemotePlayback?: (status: RemotePlayback, turn: number) => void;
  onRemoteFallback?: (wav: string, turn: number) => void;
  onRemoteCancel?: () => void;
  character: string; state: AvatarState; analyser: RefObject<AnalyserNode | null>; onDisable: () => void; busy: boolean;
}) {
  const [remote, setRemote] = useState(false);
  const [fallback, setFallback] = useState(false);
  const [ready, setReady] = useState(false);
  const [available, setAvailable] = useState(false);
  const handleReady = useCallback(() => setReady(true), []);
  const handleFailure = useCallback(() => setFallback(true), []);
  useEffect(() => {
    let active = true;
    avatarApi.catalog().then(catalog => {
      if (!active) return;
      if (!catalog.enabled || !catalog.characters.some(option => option.id === character)) setFallback(true);
      else setAvailable(true);
    }).catch(() => { if (active) setFallback(true); });
    return () => { active = false; };
  }, [character]);
  useEffect(() => { const timer = setTimeout(() => { if (!ready || !available) setFallback(true); }, 5000); return () => clearTimeout(timer); }, [ready, available]);
  const placeholder = <div className="text-center"><Bot className="mx-auto h-24 w-24 text-slate-400" /><p role="status" className="mt-2 text-sm text-amber-700">数字人暂不可用，已切换头像，可继续面试</p></div>;
  const male = character === 'atlas';
  return <section aria-label="数字人面试官" data-state={state} className="mb-5 w-full overflow-hidden rounded-2xl border border-slate-200 bg-white dark:border-slate-700 dark:bg-slate-900">
    <div className="flex items-center justify-between gap-3 border-b border-slate-100 px-4 py-3 dark:border-slate-800">
      <div className="flex items-center gap-2"><span className="flex h-8 w-8 items-center justify-center rounded-xl bg-primary-50 text-primary-600 dark:bg-primary-950"><Sparkles className="h-4 w-4" /></span>
        <div><p className="text-sm font-semibold text-slate-900 dark:text-white">{male ? '远山' : '星澜'} <span className="ml-1 text-xs font-normal text-slate-400">面试官</span></p>
          <p className="text-[11px] text-slate-500">{remote ? 'OpenTalking · 人物视频' : '本地轻量形象'}</p></div>
      </div>
      <button disabled={busy} onClick={onDisable} aria-label="关闭数字人" title="关闭数字人" className="rounded-lg p-2 text-slate-400 hover:bg-slate-100 hover:text-slate-700 disabled:opacity-50"><X className="h-4 w-4" /></button>
    </div>
    <div className="relative isolate h-[370px] overflow-hidden bg-slate-950 sm:h-[410px]">
      <div aria-hidden="true" className="absolute inset-0 bg-[radial-gradient(ellipse_at_50%_25%,#516573_0%,#263944_40%,#13232e_100%)]" />
      <div aria-hidden="true" className="absolute inset-y-0 left-[12%] w-px bg-white/10" /><div aria-hidden="true" className="absolute inset-y-0 right-[12%] w-px bg-white/10" />
      <div aria-hidden="true" className="absolute -right-8 top-10 h-56 w-16 rotate-12 rounded-full bg-amber-100/15 blur-2xl" />
      <div className={remote ? 'hidden' : 'absolute inset-0 flex items-end justify-center pt-4'}>
        {fallback ? <div className="self-center p-6 text-white">{placeholder}</div> : <RenderBoundary fallback={placeholder}><Suspense fallback={<p role="status" className="self-center text-sm text-white">数字人加载中…</p>}>
          <Figure character={character} state={state} speaking={state === 'ASKING'} analyser={analyser} onReady={handleReady} onFailure={handleFailure} />
        </Suspense></RenderBoundary>}
      </div>
      <div className="absolute left-4 top-4 z-20 flex items-center gap-1.5 rounded-full border border-white/15 bg-slate-950/50 px-2.5 py-1 text-[10px] font-medium tracking-wider text-slate-200 backdrop-blur">
        <span className={`h-1.5 w-1.5 rounded-full ${state === 'PAUSED' ? 'bg-amber-400' : 'bg-emerald-400'}`} />{remote ? 'LIVE VIDEO' : 'INTERVIEW STUDIO'}
      </div>
      <div className="pointer-events-none absolute inset-x-0 bottom-0 h-24 bg-gradient-to-t from-slate-950/95 to-transparent" />
      {sessionId && <OpenTalkingRenderer ref={rendererRef} sessionId={sessionId}
        onReady={value => { setRemote(value); onRemoteReady?.(value); }}
        onPlayback={(status, turn) => onRemotePlayback?.(status, turn)} onFallback={(wav, turn) => onRemoteFallback?.(wav, turn)} onCancel={() => onRemoteCancel?.()} />}
    </div>
    <div className="flex items-center justify-between gap-3 px-4 py-3">
      <span role="status" className="flex items-center gap-2 text-sm font-medium text-slate-700 dark:text-slate-200"><span className={`h-2 w-2 rounded-full ${state === 'ASKING' ? 'bg-primary-500' : state === 'LISTENING' ? 'bg-emerald-500' : 'bg-slate-300'}`} />{labels[state]}</span>
      <div aria-hidden="true" className="flex h-5 items-center gap-1">{[8, 15, 20, 12, 18, 9].map((height, i) => <span key={i} className={`w-0.5 rounded-full ${state === 'ASKING' ? 'bg-primary-400 motion-safe:animate-pulse' : 'bg-slate-300 dark:bg-slate-600'}`} style={{ height: state === 'ASKING' ? height : 3, animationDelay: `${i * 120}ms` }} />)}</div>
    </div>
  </section>;
}
