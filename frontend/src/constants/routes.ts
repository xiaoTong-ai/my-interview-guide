export const ROUTES = {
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
  voiceRecordings: 'voice-interview/:sessionId/recordings',
  interviewCreate: 'interview/create/:requestId',
  interviewSession: 'interview/session/:activeSessionId',
} as const;
