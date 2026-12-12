import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { dynamicInterviewApi } from '../api/dynamicInterview';
import type { DynamicCreateRequest, DynamicSession } from '../types/dynamicInterview';
import { ROUTES } from '../constants/routes';

export default function DynamicInterviewCreatePage() {
  const { requestId } = useParams<{ requestId: string }>();
  const location = useLocation();
  const navigate = useNavigate();
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const promise = useRef<Promise<DynamicSession> | null>(null);
  const config = (location.state as { dynamicConfig?: Omit<DynamicCreateRequest, 'requestId'> } | null)?.dynamicConfig;
  useEffect(() => {
    let active = true;
    if (!requestId || !config) { setError('未找到面试配置，请从模拟面试入口重新开始'); return; }
    promise.current ??= dynamicInterviewApi.create({ ...config, requestId });
    promise.current.then(data => {
      if (!active) return;
      if (data.state === 'COMPLETED') navigate('/interviews', { replace: true });
      else if (data.voiceSessionId != null) navigate('/voice-interview', {
        replace: true, state: { voiceSessionId: data.voiceSessionId, videoMode: config.kind === 'VIDEO' },
      });
      else navigate(ROUTES.dynamicSession(data.id), { replace: true });
    }).catch(err => { if (active) setError(err instanceof Error ? err.message : '创建失败，请重试'); });
    return () => { active = false; };
  }, [requestId, retry, navigate]);
  return <div className="mx-auto max-w-xl py-16 text-center">
    <h1 className="text-xl font-semibold">{error ? '动态面试创建失败' : '正在准备主问题与面试规则…'}</h1>
    {error && <p role="alert" className="mt-4 text-red-600">{error}</p>}
    {error && config && <button className="mt-5 rounded-full bg-primary-600 px-5 py-2 text-white" onClick={() => { promise.current = null; setError(''); setRetry(value => value + 1); }}>重试</button>}
    <Link to="/interview-hub" className="mt-5 block text-sm text-slate-500">返回面试配置</Link>
  </div>;
}
