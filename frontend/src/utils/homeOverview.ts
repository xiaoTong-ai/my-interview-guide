import type { TextSessionMeta } from '../api/interview';
import type { SessionMeta } from '../api/voiceInterview';
import type { SkillDTO } from '../api/skill';
import type { HomeSession } from '../types/home';

export function buildHomeSessions(text: TextSessionMeta[], voice: SessionMeta[], skills: SkillDTO[]): HomeSession[] {
  const names = new Map(skills.map(skill => [skill.id, skill.name]));
  const finiteScore = (score: number | null | undefined) => typeof score === 'number' && Number.isFinite(score) ? score : null;
  return [
    ...text.map(item => ({ id: `text-${item.sessionId}`, sessionId: item.sessionId, kind: 'TEXT' as const,
      sourceType: item.sourceType, knowledgeBaseId: item.knowledgeBaseId,
      title: names.get(item.skillId) || item.skillId || '自定义方向', status: item.status,
      evaluateStatus: item.evaluateStatus, score: finiteScore(item.overallScore), createdAt: item.createdAt })),
    ...voice.map(item => ({ id: `voice-${item.sessionId}`, sessionId: item.sessionId,
      kind: item.mediaMode === 'VIDEO' ? 'VIDEO' as const : 'VOICE' as const,
      title: names.get(item.roleType) || item.roleType || '自定义方向', status: item.status,
      evaluateStatus: item.evaluateStatus ?? null, score: finiteScore(item.overallScore), createdAt: item.createdAt })),
  ].sort((a, b) => (Date.parse(b.createdAt) || 0) - (Date.parse(a.createdAt) || 0));
}

export function getHomeStats(sessions: HomeSession[], now = new Date()) {
  const monday = new Date(now);
  monday.setHours(0, 0, 0, 0);
  monday.setDate(monday.getDate() - (monday.getDay() + 6) % 7);
  const latest = sessions.find(item => (item.evaluateStatus === 'COMPLETED' || item.status === 'EVALUATED')
    && item.score !== null && Number.isFinite(item.score));
  return {
    weeklyCount: sessions.filter(item => Date.parse(item.createdAt) >= monday.getTime() && Date.parse(item.createdAt) <= now.getTime()).length,
    latestScore: latest?.score ?? null,
  };
}
