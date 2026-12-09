import { request } from './request';
import type { RecordingTimeline, TextTimeline } from '../types/recording';

const base = (sessionId: number) => `/api/voice-interview/sessions/${sessionId}/recordings`;

export const recordingApi = {
  timeline: (sessionId: number, signal?: AbortSignal) =>
    request.get<RecordingTimeline>(base(sessionId), { signal }),
  audio: (sessionId: number, clipId: string) =>
    request.download(`${base(sessionId)}/${encodeURIComponent(clipId)}/audio`),
  retry: (sessionId: number, clipId: string) =>
    request.post<void>(`${base(sessionId)}/${encodeURIComponent(clipId)}/retry`),
  deleteMedia: (sessionId: number) => request.delete<void>(base(sessionId)),
  textTimeline: (sessionId: string, signal?: AbortSignal) =>
    request.get<TextTimeline>(`/api/interview/sessions/${encodeURIComponent(sessionId)}/timeline`, { signal }),
};
