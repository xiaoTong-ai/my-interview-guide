export type ReviewKind = 'TEXT' | 'VOICE';
export interface ReviewQuestion {
  key: string; index: number; parentKey: string | null; question: string; answer: string | null;
  rawTranscript: string | null; category: string | null; voiceTurnId: number | null;
  referencePoints: string; provider: string | null; difficulty: string | null;
}
export interface ReviewFinding { category: string; quote: string | null; missingPoint: string | null; suggestion: string }
export interface ReviewEvidence { text: string; start: number; end: number; occurrences: number }
export interface ReviewSpeech {
  status: string; note: string; answerDurationMs: number | null; audioDurationMs: number | null;
  charactersPerMinute: number | null; activeSpeechMs: number | null; pauseCount: number | null;
  fillerCount: number | null; observedFillers: ReviewEvidence[]; repeatedExpressions: ReviewEvidence[];
}
export interface ReviewSource {
  knowledgeBaseId: number; documentName: string; chunkId: string; sourceId: string;
  chunkIndex: number | null; documentVersion: string; excerpt: string; reason: string; available: boolean;
}
export interface ReviewAnalysis {
  contentStatus: string; content: { score: number; summary: string; strengths: ReviewFinding[]; weaknesses: ReviewFinding[] } | null;
  speech: ReviewSpeech; materialsStatus: string; sources: ReviewSource[]; materialsNote: string;
}
export interface ReviewVersion {
  id: string; questionKey: string; version: number; status: string; evaluatedAnswer: string; corrected: boolean;
  provider: string | null; model: string | null; ruleVersion: string; createdAt: string; error: string | null;
  analysis: ReviewAnalysis | null;
}
export interface ReviewReport { kind: ReviewKind; sessionId: string; questions: ReviewQuestion[]; versions: ReviewVersion[] }
