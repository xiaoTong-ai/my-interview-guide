import { request } from './request';
import type { VideoTimeline, VideoUpload } from '../types/video';
const base = (session: number) => `/api/voice-interview/sessions/${session}/video`;
export const videoApi = {
  timeline: (session: number) => request.get<VideoTimeline>(base(session)),
  reserve: (session: number, metadata: VideoUpload) => request.post<string>(base(session), metadata),
  upload: (session: number, id: string, blob: Blob) => {
    const data = new FormData(); data.append('file', blob, 'answer.webm');
    return request.post<void>(`${base(session)}/${encodeURIComponent(id)}/upload`, data);
  },
  retry: (session: number, id: string) => request.post<void>(`${base(session)}/${encodeURIComponent(id)}/retry`),
  media: (session: number, id: string) => request.download(`${base(session)}/${encodeURIComponent(id)}/media`),
  remove: (session: number) => request.delete<void>(base(session)),
};
