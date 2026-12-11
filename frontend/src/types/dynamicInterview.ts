import type { CategoryDTO } from '../api/skill';

export type InterviewerStyle = 'GUIDED' | 'STANDARD' | 'CHALLENGING';
export type DynamicAction = 'PAUSE' | 'RESUME' | 'SKIP' | 'END' | 'RETRY' | 'STYLE' | 'REPEAT';
export interface DynamicCreateRequest {
  avatar?: import('./avatar').AvatarSettings;
  requestId: string;
  kind: 'TEXT' | 'VOICE' | 'VIDEO';
  skillId: string;
  difficulty: string;
  provider?: string;
  resumeId?: number;
  mainQuestions: number;
  durationMinutes: number;
  maxFollowUps: number;
  style: InterviewerStyle;
  customCategories?: CategoryDTO[];
  jdText?: string;
}
export interface DynamicQuestion {
  id: string;
  rootQuestionId: string | null;
  triggerQuestionId: string | null;
  sequenceNum: number;
  mainNumber: number;
  followUpRound: number;
  question: string;
  category: string;
  answer: string | null;
  status: string;
  style: InterviewerStyle;
  decisionType: string | null;
  evidence: string | null;
  reason: string | null;
  provider: string | null;
  ruleVersion: string;
  createdAt: string;
  submittedAt: string | null;
}
export interface DynamicSession {
  id: string;
  voiceSessionId: number | null;
  state: 'ACTIVE' | 'DECIDING' | 'FAILED' | 'PAUSED' | 'GRACE' | 'COMPLETED';
  style: InterviewerStyle;
  skillId: string;
  difficulty: string;
  revision: number;
  mainNumber: number;
  mainTotal: number;
  maxFollowUps: number;
  remainingSeconds: number;
  graceSeconds: number;
  error: string | null;
  currentQuestionId: string;
  questions: DynamicQuestion[];
  events: { action: string; detail: string; revision: number; createdAt: string }[];
}
