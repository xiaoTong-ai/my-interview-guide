import type { UnifiedInterviewConfig } from '../components/UnifiedInterviewModal';
import type { DynamicCreateRequest } from '../types/dynamicInterview';

export function dynamicConfig(config: UnifiedInterviewConfig): Omit<DynamicCreateRequest, 'requestId'> {
  return {
    avatar: config.mode === 'text' ? undefined : config.avatar,
    kind: config.mode === 'video' ? 'VIDEO' : config.mode === 'voice' ? 'VOICE' : 'TEXT', skillId: config.skillId,
    difficulty: config.difficulty, provider: config.llmProvider, resumeId: config.resumeId,
    mainQuestions: config.questionCount, durationMinutes: config.plannedDuration,
    maxFollowUps: config.maxFollowUps ?? 2, style: config.style ?? 'STANDARD',
    jdText: config.customJdText, customCategories: config.customCategories,
  };
}
