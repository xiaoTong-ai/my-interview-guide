import { request } from './request';
import type { AvatarCatalog, AvatarSettings, AvatarPlaybackRequest, AvatarPlaybackEvent } from '../types/avatar';
const path = (id: number) => `/api/voice-interview/sessions/${id}/avatar`;
export const avatarApi = {
  preview: (character: string) => request.post<string>(`/api/avatars/${encodeURIComponent(character)}/preview`),
  catalog: () => request.get<AvatarCatalog>('/api/avatars'),
  read: (id: number) => request.get<AvatarSettings>(path(id)),
  update: (id: number, settings: AvatarSettings) => request.put<AvatarSettings>(path(id), settings),
  record: (id: number, event: AvatarPlaybackRequest) => request.post<void>(`${path(id)}/events`, event),
  timeline: (id: number) => request.get<AvatarPlaybackEvent[]>(`${path(id)}/events`),
};
