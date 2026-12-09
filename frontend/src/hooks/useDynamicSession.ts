import { useCallback, useEffect, useRef, useState } from 'react';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import type { DynamicAction, DynamicSession, InterviewerStyle } from '../types/dynamicInterview';
import { createUuid } from '../utils/uuid';

export function useDynamicSession(id?: string, presence = true) {
  const [data, setData] = useState<DynamicSession | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [receivedAt, setReceivedAt] = useState(Date.now());
  const latest = useRef<DynamicSession | null>(null);
  const mutating = useRef(false);
  const alive = useRef(true);
  const submission = useRef<{ questionId: string; answer: string; requestId: string } | null>(null);
  const activeId = useRef(id);
  activeId.current = id;
  const accept = useCallback((value: DynamicSession) => {
    if (!alive.current || value.id !== activeId.current || latest.current && latest.current.id === value.id && latest.current.revision > value.revision) return;
    latest.current = value;
    setData(value);
    setReceivedAt(Date.now());
  }, []);
  const refresh = useCallback(async () => {
    if (!id) return;
    const value = await dynamicInterviewApi.get(id);
    accept(value);
  }, [id, accept]);

  useEffect(() => {
    alive.current = true;
    latest.current = null;
    setData(null);
    setError('');
    const controller = new AbortController();
    let timer: ReturnType<typeof setTimeout> | undefined;
    const poll = async () => {
      if (!id || controller.signal.aborted) return;
      try {
        const value = await dynamicInterviewApi.get(id, controller.signal);
        if (controller.signal.aborted) return;
        accept(value);
        if (presence && !['PAUSED', 'COMPLETED'].includes(value.state)) await dynamicInterviewApi.heartbeat(id);
        if (!controller.signal.aborted) setError('');
      } catch (err) {
        if (!controller.signal.aborted) setError(err instanceof Error ? err.message : '面试连接中断，正在重试');
      } finally {
        if (!controller.signal.aborted && latest.current?.state !== 'COMPLETED') timer = setTimeout(poll, 2000);
      }
    };
    void poll();
    return () => { alive.current = false; controller.abort(); if (timer) clearTimeout(timer); };
  }, [id, presence, accept]);

  const control = useCallback(async (action: DynamicAction, style?: InterviewerStyle) => {
    if (!id || !latest.current || mutating.current) return;
    mutating.current = true;
    setBusy(true);
    setError('');
    try {
      accept(await dynamicInterviewApi.control(id, {
        commandId: createUuid(), revision: latest.current.revision, action, style,
      }));
    } catch (err) {
      if (alive.current) setError(err instanceof Error ? err.message : '操作失败，请重试');
      await refresh().catch(() => undefined);
    } finally { mutating.current = false; if (alive.current) setBusy(false); }
  }, [id, accept, refresh]);

  const submit = useCallback(async (answer: string) => {
    const current = latest.current;
    if (!id || !current || mutating.current) return;
    if (!submission.current || submission.current.questionId !== current.currentQuestionId
      || submission.current.answer !== answer.trim()) {
      submission.current = { questionId: current.currentQuestionId, answer: answer.trim(), requestId: createUuid() };
    }
    mutating.current = true;
    setBusy(true);
    setError('');
    try {
      accept(await dynamicInterviewApi.answer(id, { ...submission.current, revision: current.revision }));
    } catch (err) {
      if (alive.current) setError(err instanceof Error ? err.message : '提交失败，请重试');
      await refresh().catch(() => undefined);
    } finally { mutating.current = false; if (alive.current) setBusy(false); }
  }, [id, accept, refresh]);
  return { data, error, busy, receivedAt, control, submit, refresh };
}
