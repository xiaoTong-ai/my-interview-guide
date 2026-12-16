import { request, resolveBlobDownload } from './request';
import type { ResumeDraftRequest, ResumeRevision, ResumeContent, AnalysisAdvice } from '../types/resumeWorkbench';
const path = (id: number) => `/api/resumes/${id}/workbench`;
// StrictMode 的重复挂载共用同一次旧首版修复请求，避免重复创建版本。
const originalRequests = new Map<string, Promise<ResumeRevision>>();
export const resumeWorkbenchApi = {
  open: (id: number) => request.post<ResumeRevision>(path(id), undefined, { timeout: 300000 }),
  fromOriginal: (id: number, baseRevision: number) => {
    const key = `${id}:${baseRevision}`;
    const existing = originalRequests.get(key);
    if (existing) return existing;
    const pending = request.post<ResumeRevision>(`${path(id)}/from-original`, undefined,
      { params: { baseRevision } }).finally(() => originalRequests.delete(key));
    originalRequests.set(key, pending);
    return pending;
  },
  repairText: (id: number, baseRevision: number) => request.post<ResumeRevision>(`${path(id)}/repair-text`, undefined, { params: { baseRevision } }),
  preview: async (id: number, content: ResumeContent) => {
    const response = await request.getInstance().post<Blob>(`${path(id)}/preview`, content,
      { responseType: 'blob', skipResultTransform: true });
    return resolveBlobDownload(response.data);
  },
  original: (id: number) => request.download(`${path(id)}/original`),
  rewrite: (id: number, revision: number, suggestionIndex: number, contentRevision: number, expectedAdvice: AnalysisAdvice) => request.post<ResumeRevision>(`${path(id)}/versions/${revision}/rewrite`, { expectedAdvice }, { params: { suggestionIndex, contentRevision }, timeout: 15000 }),
  version: (id: number, revision: number) => request.get<ResumeRevision>(`${path(id)}/versions/${revision}`),
  get: (id: number) => request.get<ResumeRevision>(path(id)),
  save: (id: number, body: ResumeDraftRequest) => request.put<ResumeRevision>(path(id), body),
  versions: (id: number) => request.get<ResumeRevision[]>(`${path(id)}/versions`),
  analyze: (id: number, revision: number) => request.post<void>(`${path(id)}/versions/${revision}/analyze`),
  export: (id: number, revision: number, format: 'pdf' | 'docx') => request.download(`${path(id)}/versions/${revision}/export`, { params: { format } }),
};
