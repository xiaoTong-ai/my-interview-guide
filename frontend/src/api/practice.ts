import { request } from './request';
import type { BookMaterials, BookPreference, BookUpdate, PracticeAttempt, PracticeMode, QuestionBookDetail, QuestionBookEntry, QuestionBookPage } from '../types/practice';
import type { ReviewSource } from '../types/review';

const base = '/api/question-book';
export const practiceApi = {
  list: (params: Record<string, string | number | boolean>, signal?: AbortSignal) => request.get<QuestionBookPage>(base, { params, signal }),
  preference: () => request.get<BookPreference>(`${base}/preferences`),
  updatePreference: (body: { autoCollect: boolean; scoreThreshold: number }) => request.put<BookPreference>(`${base}/preferences`, body),
  capabilities: () => request.get<{ maxAudioSeconds: number }>(`${base}/capabilities`),
  collect: (body: { kind: string; sessionId: string; questionKey: string; evaluationId?: string }) => request.post<QuestionBookEntry>(base, body),
  detail: (id: string, signal?: AbortSignal) => request.get<QuestionBookDetail>(`${base}/${encodeURIComponent(id)}`, { signal }),
  update: (id: string, body: BookUpdate) => request.put<void>(`${base}/${encodeURIComponent(id)}`, body),
  remove: (id: string) => request.delete<void>(`${base}/${encodeURIComponent(id)}`),
  create: (id: string, body: { requestId: string; mode: PracticeMode }) => request.post<PracticeAttempt>(`${base}/${encodeURIComponent(id)}/attempts`, body),
  attempt: (id: string) => request.get<PracticeAttempt>(`${base}/attempts/${encodeURIComponent(id)}`),
  submit: (id: string, body: { answer: string; knowledgeBaseIds: number[] }) => request.post<PracticeAttempt>(`${base}/attempts/${encodeURIComponent(id)}/submit`, body),
  retry: (id: string) => request.post<void>(`${base}/attempts/${encodeURIComponent(id)}/retry`),
  discard: (id: string) => request.delete<void>(`${base}/attempts/${encodeURIComponent(id)}`),
  upload: (id: string, blob: Blob) => { const data = new FormData(); data.append('file', blob, 'practice.wav'); return request.upload<PracticeAttempt>(`${base}/attempts/${encodeURIComponent(id)}/audio`, data); },
  audio: (id: string) => request.download(`${base}/attempts/${encodeURIComponent(id)}/audio`),
  sources: (id: string, index: number) => request.get<ReviewSource>(`${base}/attempts/${encodeURIComponent(id)}/sources/${index}`),
  materials: (id: string, knowledgeBaseIds: number[]) => request.post<BookMaterials>(`${base}/${encodeURIComponent(id)}/materials`, { knowledgeBaseIds }),
  material: (id: string, searchId: string, index: number) => request.get<ReviewSource>(`${base}/${encodeURIComponent(id)}/materials/${encodeURIComponent(searchId)}/${index}`),
};
