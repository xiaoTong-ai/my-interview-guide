import { request, API_BASE_URL } from './request';
import type { AvatarRendererInfo } from '../types/avatarRenderer';
const base = (session: number) => `/api/voice-interview/sessions/${session}/avatar/renderer`;
const runtime = (session: number, id: string) => `${base(session)}/${encodeURIComponent(id)}`;
export const avatarRendererApi = {
  info: (session: number) => request.get<AvatarRendererInfo>(base(session)),
  open: (session: number) => request.post<string>(base(session), undefined, { timeout: 120000 }),
  ice: (session: number, id: string) => request.get<RTCConfiguration>(`${runtime(session, id)}/ice`),
  offer: (session: number, id: string, sdp: string) => request.post<RTCSessionDescriptionInit>(`${runtime(session, id)}/offer`, { sdp }),
  start: (session: number, id: string) => request.post<void>(`${runtime(session, id)}/start`, undefined, { timeout: 120000 }),
  heartbeat: (session: number, id: string) => request.post<void>(`${runtime(session, id)}/heartbeat`),
  interrupt: (session: number, id: string) => request.post<void>(`${runtime(session, id)}/interrupt`),
  close: (session: number, id: string) => request.delete<void>(runtime(session, id)),
  events: (session: number, id: string) => new EventSource(`${API_BASE_URL}${runtime(session, id)}/events`, { withCredentials: true }),
  audio: (session: number, id: string, turnId: number, commandId: string, blob: Blob, signal: AbortSignal) => {
    const form = new FormData(); form.append('file', blob, 'question.wav');
    form.append('turnId', String(turnId)); form.append('commandId', commandId);
    return request.post<void>(`${runtime(session, id)}/audio`, form, { signal, timeout: 30000 });
  },
};
