export const ROUTES = {
  interviewHub: '/interview-hub',
  questionBook: '/question-book',
  questionBookEntry: (id: string) => `/question-book/${encodeURIComponent(id)}`,
  interviewReview: (kind: 'TEXT' | 'VOICE', sessionId: string | number) => `/interviews/review/${kind}/${encodeURIComponent(sessionId)}`,
  voiceRecordings: (sessionId: number) => `/voice-interview/${sessionId}/recordings`,
  voiceEvaluation: (sessionId: number) => `/voice-interview/${sessionId}/evaluation`,
  dynamicCreate: (requestId: string) => `/interview/dynamic/create/${requestId}`,
  dynamicSession: (id: string) => `/interview/dynamic/${id}`,
  login: '/login',
  profile: '/profile',
  interview: '/interview',
  interviewCreate: (requestId: string) => `/interview/create/${requestId}`,
  interviewSession: (sessionId: string) => `/interview/session/${sessionId}`,
  resumeUpload: '/upload',
  resumeHistory: '/history',
  knowledgebaseUpload: '/knowledgebase/upload',
} as const;

export const ROUTE_PATTERNS = {
  questionBook: 'question-book',
  questionBookEntry: 'question-book/:id',
  interviewReview: 'interviews/review/:kind/:sessionId',
  voiceRecordings: 'voice-interview/:sessionId/recordings',
  interviewCreate: 'interview/create/:requestId',
  interviewSession: 'interview/session/:activeSessionId',
} as const;
