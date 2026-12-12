import type { ReviewAnalysis, ReviewQuestion, ReviewSource, ReviewVersion } from './review';

export type PracticeMode = 'TEXT' | 'VOICE';
export type Mastery = 'TODO' | 'IN_PROGRESS' | 'MASTERED';
export type QuestionType = 'BASIC' | 'PROJECT' | 'SYSTEM_DESIGN' | 'BEHAVIOR' | 'SCENARIO' | 'ALGORITHM';
export interface QuestionBookEntry {
  id: string; sourceKind: PracticeMode | 'ALGORITHM'; textSessionId: string | null; voiceSessionId: number | null;
  questionKey: string; question: string; questionType: QuestionType; reasons: string[]; topics: string[];
  favorite: boolean; automatic: boolean; mastery: Mastery; practiceCount: number;
  latestScore: number | null; createdAt: string; lastPracticedAt: string | null;
}
export interface QuestionBookPage { items: QuestionBookEntry[]; total: number; page: number; size: number }
export interface BookPreference { autoCollect: boolean; scoreThreshold: number; enabledAt: string | null }
export interface BookUpdate { favorite: boolean; mastery: Mastery; questionType: QuestionType; reasons: string[]; topics: string[] }
export interface PracticeComparisonPoint { point: string; previousQuote: string; currentQuote: string }
export interface PracticeComparison { resolved: PracticeComparisonPoint[]; remaining: PracticeComparisonPoint[]; note: string }
export interface PracticeAttempt {
  id: string; entryId: string; mode: PracticeMode; status: string; answer: string | null; originalTranscript: string | null;
  createdAt: string; submittedAt: string | null; provider: string | null; model: string | null; ruleVersion: string | null;
  audioStatus: string; audioDurationMs: number; audioError: string | null; asrStatus: string; asrError: string | null;
  error: string | null; analysis: ReviewAnalysis | null; comparisonStatus: string; comparison: PracticeComparison | null;
}
export interface QuestionBookDetail { entry: QuestionBookEntry; original: ReviewQuestion; context: ReviewQuestion[]; baseline: ReviewVersion | null; attempts: PracticeAttempt[] }
export interface BookMaterials { id: string; sources: ReviewSource[]; message: string }
