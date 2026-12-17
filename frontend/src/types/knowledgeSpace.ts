export interface KnowledgeSpace {
  id: number;
  name: string;
  description: string;
  documentIds: number[];
  updatedAt: string;
  version: number;
}
export interface StudyEntry {
  id: number;
  kind: 'NOTE' | 'REVIEW';
  title: string;
  content: string;
  questionId: number | null;
  mastered: boolean;
  createdAt: string;
}
export interface SaveKnowledgeSpace {
  name: string;
  description: string;
  documentIds: number[];
  version?: number;
}

