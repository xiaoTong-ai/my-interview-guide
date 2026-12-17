import { request } from './request';
import type { KnowledgeSpace, SaveKnowledgeSpace, StudyEntry } from '../types/knowledgeSpace';
import type { InterviewSession } from '../types/interview';
import type { KnowledgeBaseQuestion } from './knowledgebase';

export const knowledgeSpaceApi = {
  questions: (id: number, documentIds: number[]) => documentIds.length
    ? request.get<KnowledgeBaseQuestion[]>(`/api/knowledge-spaces/${id}/questions?documentIds=${documentIds.join(',')}`)
    : Promise.resolve<KnowledgeBaseQuestion[]>([]),
  startInterview: (id: number, documentIds: number[], difficulty: string, count: number) =>
    request.post<InterviewSession>(`/api/knowledge-spaces/${id}/interviews`, { documentIds, difficulty, count }),
  list: () => request.get<KnowledgeSpace[]>('/api/knowledge-spaces'),
  create: (data: SaveKnowledgeSpace) => request.post<KnowledgeSpace>('/api/knowledge-spaces', data),
  update: (id: number, data: SaveKnowledgeSpace) => request.put<KnowledgeSpace>(`/api/knowledge-spaces/${id}`, data),
  entries: (id: number) => request.get<StudyEntry[]>(`/api/knowledge-spaces/${id}/entries`),
  addEntry: (id: number, data: Pick<StudyEntry, 'kind' | 'title' | 'content'> & { questionId?: number }) =>
    request.post<StudyEntry>(`/api/knowledge-spaces/${id}/entries`, data),
  mastery: (id: number, entryId: number, mastered: boolean) =>
    request.put<StudyEntry>(`/api/knowledge-spaces/${id}/entries/${entryId}`, { mastered }),
};

