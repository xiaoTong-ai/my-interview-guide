import { request } from './request';
import type { DynamicAction, DynamicCreateRequest, DynamicSession, InterviewerStyle } from '../types/dynamicInterview';

const base = '/api/dynamic-interviews';
export const dynamicInterviewApi = {
  create: (data: DynamicCreateRequest) => request.post<DynamicSession>(base, data, { timeout: 180000 }),
  get: (id: string, signal?: AbortSignal) => request.get<DynamicSession>(`${base}/${encodeURIComponent(id)}`, { signal }),
  voice: (voiceId: number) => request.get<DynamicSession | null>(`${base}/voice/${voiceId}`),
  answer: (id: string, data: { questionId: string; requestId: string; revision: number; answer: string }) =>
    request.post<DynamicSession>(`${base}/${encodeURIComponent(id)}/answers`, data),
  control: (id: string, data: { commandId: string; revision: number; action: DynamicAction; style?: InterviewerStyle }) =>
    request.post<DynamicSession>(`${base}/${encodeURIComponent(id)}/control`, data),
  heartbeat: (id: string) => request.post<void>(`${base}/${encodeURIComponent(id)}/heartbeat`),
};
