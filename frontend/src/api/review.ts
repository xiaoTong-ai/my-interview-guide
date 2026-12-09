import { request } from './request';
import type { ReviewKind, ReviewReport, ReviewSource, ReviewVersion } from '../types/review';

export const reviewApi = {
  report: (kind: ReviewKind, id: string, signal?: AbortSignal) =>
    request.get<ReviewReport>(`/api/reviews/${kind}/${encodeURIComponent(id)}`, { signal }),
  evaluate: (kind: ReviewKind, id: string, key: string, body: { requestId: string; knowledgeBaseIds: number[]; correctedTranscript?: string }) =>
    request.post<ReviewVersion>(`/api/reviews/${kind}/${encodeURIComponent(id)}/questions/${encodeURIComponent(key)}/evaluations`, body),
  source: (id: string, index: number) => request.get<ReviewSource>(`/api/reviews/evaluations/${encodeURIComponent(id)}/sources/${index}`),
};
