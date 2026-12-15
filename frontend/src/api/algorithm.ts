import { request } from './request';
import type { AlgorithmCapabilities, AlgorithmCatalogProgress, AlgorithmPage, AlgorithmProblem, AlgorithmProblemRequest, AlgorithmProgress, AlgorithmSubmission } from '../types/algorithm';
import type { ReviewSource } from '../types/review';
const base = '/api/algorithms';
export const algorithmApi = {
  capabilities: () => request.get<AlgorithmCapabilities>(`${base}/capabilities`),
  catalogProgress: () => request.get<AlgorithmCatalogProgress>(`${base}/catalog-progress`),
  list: (params: Record<string, string | number>) => request.get<AlgorithmPage>(base, { params }),
  get: (id: string) => request.get<AlgorithmProblem>(`${base}/${encodeURIComponent(id)}`),
  save: (id: string, data: AlgorithmProgress) => request.put<AlgorithmProgress>(`${base}/${id}/progress`, data),
  submit: (id: string, data: { requestId: string; code: string; mode: string; input: string | null }) => request.post<AlgorithmSubmission>(`${base}/${id}/submissions`, data),
  submission: (id: string) => request.get<AlgorithmSubmission>(`${base}/submissions/${id}`),
  history: (id: string) => request.get<AlgorithmSubmission[]>(`${base}/${id}/submissions`),
  clear: (id: string) => request.delete<void>(`${base}/${id}/submissions`),
  cancel: (id: string) => request.post<void>(`${base}/submissions/${id}/cancel`),
  collect: (id: string) => request.post<string>(`${base}/${id}/collect`),
  solution: (id: string) => request.get<{ code: string; explanation: string }>(`${base}/${id}/solution`),
  advice: (id: string, code: string, level: number, submissionId: string | null) => request.post<{ text: string; note: string }>(`${base}/${id}/advice`, { code, level, submissionId }),
  materials: (id: string, knowledgeBaseIds: number[]) => request.post<ReviewSource[]>(`${base}/${id}/materials`, { knowledgeBaseIds }),
  source: (id: string, knowledgeBaseIds: number[], source: ReviewSource) => request.post<ReviewSource>(`${base}/${id}/materials/open`, { knowledgeBaseIds, chunkId: source.chunkId, documentVersion: source.documentVersion }),
  create: (data: AlgorithmProblemRequest) => request.post<string>(base, data, { timeout: 300000 }),
};
