import assert from 'node:assert/strict';
import test from 'node:test';
import { buildHomeSessions, getHomeStats } from './homeOverview.ts';
import type { TextSessionMeta } from '../api/interview';
import type { SessionMeta } from '../api/voiceInterview';

const text = (changes: Partial<TextSessionMeta> = {}): TextSessionMeta => ({
  sessionId: '1', skillId: 'java', difficulty: 'mid', resumeId: null, totalQuestions: 6,
  status: 'EVALUATED', evaluateStatus: 'COMPLETED', evaluateError: null, overallScore: 0,
  sourceType: null, knowledgeBaseId: null, createdAt: '2026-12-12T10:00:00+08:00', completedAt: null, ...changes,
});
const voice = (changes: Partial<SessionMeta> = {}): SessionMeta => ({
  sessionId: 1, roleType: 'frontend', status: 'EVALUATED', currentPhase: 'COMPLETED',
  createdAt: '2026-12-12T11:00:00+08:00', updatedAt: '', messageCount: 2, ...changes,
});

test('首页合并文字和视频记录时保留独立标识，并按时间倒序排列', () => {
  const items = buildHomeSessions([text()], [voice({ mediaMode: 'VIDEO', overallScore: 82 })], []);
  assert.deepEqual(items.map(item => [item.id, item.kind, item.score]), [['voice-1', 'VIDEO', 82], ['text-1', 'TEXT', 0]]);
});

test('缺失或无效评分不能按零分显示，实际零分仍保留', () => {
  const items = buildHomeSessions([text()], [voice({ overallScore: NaN })], []);
  assert.equal(items[0].score, null);
  assert.equal(getHomeStats(items).latestScore, 0);
  assert.equal(getHomeStats(buildHomeSessions([], [voice()], [])).latestScore, null);
});

test('首页最近评分跳过未完成评估的会话', () => {
  const items = buildHomeSessions([text({ overallScore: 80 })], [voice({ status: 'COMPLETED', evaluateStatus: 'PROCESSING', overallScore: 99 })], []);
  assert.equal(getHomeStats(items).latestScore, 80);
});

test('本周练习仅包含本地周一至当前时刻，排除无效和未来时间', () => {
  const monday = new Date(2026, 11, 7, 0, 0, 0);
  const now = new Date(2026, 11, 12, 12, 0, 0);
  const dates = [monday, new Date(monday.getTime() - 1), now, new Date(now.getTime() + 1)];
  const items = buildHomeSessions(dates.map((date, i) => text({ sessionId: String(i), createdAt: date.toISOString() })), [voice({ createdAt: 'invalid' })], []);
  assert.equal(getHomeStats(items, now).weeklyCount, 2);
});
