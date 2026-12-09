export interface RecordingClip {
  id: string;
  segmentIndex: number;
  status: string;
  durationMs: number;
  error: string | null;
  retryable: boolean;
}

export interface RecordingTurn {
  id: number;
  parentTurnId: number | null;
  sequenceNum: number;
  speaker: 'USER' | 'AI';
  phase: string;
  originalText: string | null;
  submittedText: string | null;
  status: string;
  startedAt: string;
  endedAt: string | null;
  archiveStatus: string;
  error: string | null;
  configSnapshot: string;
  playbackStatus: string | null;
  playedMs: number | null;
  clips: RecordingClip[];
}

export interface RecordingTimeline {
  legacy: boolean;
  turns: RecordingTurn[];
}

export interface TextTimeline {
  sessionId: string;
  configSnapshot: string;
  questions: {
    questionIndex: number;
    parentQuestionIndex: number | null;
    followUp: boolean;
    question: string;
    answer: string | null;
    status: string;
    submittedAt: string | null;
  }[];
}
