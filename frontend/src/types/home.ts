export interface HomeSession {
  id: string;
  sessionId: string | number;
  kind: 'TEXT' | 'VOICE' | 'VIDEO';
  title: string;
  sourceType?: string | null;
  knowledgeBaseId?: number | null;
  status: string;
  evaluateStatus: string | null;
  score: number | null;
  createdAt: string;
}
