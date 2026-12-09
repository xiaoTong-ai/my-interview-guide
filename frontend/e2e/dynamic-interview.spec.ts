import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';
import type { DynamicSession } from '../src/types/dynamicInterview';

function initial(): DynamicSession {
  return { id: 'dyn-browser', voiceSessionId: null, state: 'ACTIVE', style: 'STANDARD',
    skillId: 'java-backend', difficulty: 'mid', revision: 0, mainNumber: 1, mainTotal: 3,
    maxFollowUps: 2, remainingSeconds: 300, graceSeconds: 0, error: null, currentQuestionId: 'q1', events: [],
    questions: [{ id: 'q1', rootQuestionId: null, triggerQuestionId: null, sequenceNum: 0, mainNumber: 1,
      followUpRound: 0, question: '请介绍你负责的项目。', category: 'PROJECT', answer: null, status: 'WAITING',
      style: 'STANDARD', decisionType: null, evidence: null, reason: null, provider: 'test', ruleVersion: 'S3-v1',
      createdAt: '2026-12-09T01:00:00Z', submittedAt: null }],
  };
}
async function setup(page: Page, state = initial()) {
  await mockAuthenticatedUser(page);
  const commands: Record<string, unknown>[] = [];
  const answers: Record<string, unknown>[] = [];
  let failAnswer = false;
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    if (path === '/api/auth/me') return route.fallback();
    const body = route.request().method() === 'POST' ? route.request().postDataJSON() : null;
    if (path.endsWith('/control')) {
      commands.push(body);
      if (body.action === 'STYLE') state.style = body.style;
      if (body.action === 'PAUSE') state.state = 'PAUSED';
      if (body.action === 'RESUME') state.state = 'ACTIVE';
      if (body.action === 'END') state.state = 'COMPLETED';
      if (body.action === 'RETRY') { state.state = 'DECIDING'; state.error = null; }
      if (body.action === 'SKIP') {
        state.questions[0].status = 'SKIPPED';
        state.currentQuestionId = 'q2'; state.mainNumber = 2;
        state.questions.push({ ...state.questions[0], id: 'q2', sequenceNum: 1, mainNumber: 2,
          question: '请解释数据库事务。', status: 'WAITING' });
      }
      state.revision++;
    }
    if (path.endsWith('/answers')) {
      answers.push(body);
      if (failAnswer) return route.fulfill({ json: { code: 500, message: '暂时无法保存，请重试', data: null } });
      state.questions[0].answer = body.answer;
      state.questions[0].status = 'SUBMITTED';
      state.state = 'DECIDING'; state.revision++;
    }
    const data = path.includes('/dynamic-interviews') ? state : path.includes('/skills')
      ? [{ id: 'java-backend', name: 'Java 后端', description: '后端开发', categories: [] }] : [];
    return route.fulfill({ json: { code: 200, message: 'success', data } });
  });
  return { state, commands, answers, failNextAnswer: () => { failAnswer = true; } };
}

test('提交一次回答后等待动态决策，主问题进度不按追问累加', async ({ page }) => {
  const fixture = await setup(page);
  await page.goto('/interview/dynamic/dyn-browser');
  await page.getByLabel('当前问题的回答').fill('我使用 Redis 缓存。');
  await page.getByRole('button', { name: '提交回答', exact: true }).click();
  await expect(page.getByRole('status')).toHaveText('回答已保存，正在决定下一步提问…');
  await expect(page.getByLabel('当前问题的回答')).toBeDisabled();
  await expect(page.getByText('主问题 1 / 3', { exact: true })).toBeVisible();
  expect(fixture.answers).toHaveLength(1);
  expect(fixture.answers[0]).toMatchObject({ questionId: 'q1', revision: 0, answer: '我使用 Redis 缓存。' });
});

test('暂停、恢复、风格切换和换题需要正确版本且不提交输入草稿', async ({ page }) => {
  const fixture = await setup(page);
  await page.goto('/interview/dynamic/dyn-browser');
  await page.getByLabel('面试官风格', { exact: true }).selectOption('GUIDED');
  await page.getByRole('button', { name: '暂停', exact: true }).click();
  await expect(page.getByLabel('当前问题的回答')).toBeDisabled();
  await page.getByRole('button', { name: '恢复面试' }).click();
  await page.getByLabel('当前问题的回答').fill('尚未提交的草稿');
  await page.getByRole('button', { name: '下一主问题' }).click();
  await page.getByRole('button', { name: '确定', exact: true }).click();
  await expect(page.getByText('请解释数据库事务。', { exact: true })).toBeVisible();
  await expect(page.getByLabel('当前问题的回答')).toHaveValue('');
  expect(fixture.commands.map(command => command.action)).toEqual(['STYLE', 'PAUSE', 'RESUME', 'SKIP']);
  expect(fixture.commands.map(command => command.revision)).toEqual([0, 1, 2, 3]);
  expect(fixture.answers).toHaveLength(0);
});

test('提交失败保留输入，重试使用同一提交编号', async ({ page }) => {
  const fixture = await setup(page);
  fixture.failNextAnswer();
  await page.goto('/interview/dynamic/dyn-browser');
  await page.getByLabel('当前问题的回答').fill('需要保留的回答');
  await page.getByRole('button', { name: '提交回答', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('暂时无法保存，请重试');
  await expect(page.getByLabel('当前问题的回答')).toHaveValue('需要保留的回答');
  await page.getByRole('button', { name: '提交回答', exact: true }).click();
  await expect.poll(() => fixture.answers.length).toBe(2);
  expect(fixture.answers[0].requestId).toBe(fixture.answers[1].requestId);
});

test('到时宽限不提供换题操作，仍可提交当前回答', async ({ page }) => {
  const data = initial(); data.state = 'GRACE'; data.remainingSeconds = 0; data.graceSeconds = 60;
  await setup(page, data);
  await page.goto('/interview/dynamic/dyn-browser');
  await expect(page.getByRole('status')).toContainText('不再新增问题');
  await expect(page.getByRole('button', { name: '下一主问题' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '暂停', exact: true })).toHaveCount(0);
  await page.getByLabel('当前问题的回答').fill('宽限期间的回答');
  await expect(page.getByRole('button', { name: '提交回答', exact: true })).toBeEnabled();
});

test('模型失败后显示回答已保存与重试入口', async ({ page }) => {
  const data = initial(); data.state = 'FAILED'; data.error = '回答已保存，可重试生成'; data.questions[0].answer = '已保存的回答';
  const fixture = await setup(page, data);
  await page.goto('/interview/dynamic/dyn-browser');
  await expect(page.getByText('已保存的回答', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '重试生成' }).click();
  expect(fixture.commands[0].action).toBe('RETRY');
  await expect(page.getByRole('status')).toContainText('正在决定下一步');
});

test('创建入口提供文字和语音共用的风格、追问上限与主问题配置', async ({ page }) => {
  await setup(page);
  await page.goto('/interview-hub');
  await expect(page.getByLabel('动态追问模式')).not.toBeChecked();
  await page.getByLabel('动态追问模式').check();
  await page.getByLabel('初始面试官风格').selectOption('CHALLENGING');
  await page.getByLabel('每题最多追问').selectOption('3');
  await page.getByLabel('主问题数量').selectOption('3');
  await page.getByLabel('有效面试时长').selectOption('5');
  await page.getByRole('button', { name: '开始文字面试', exact: true }).click();
  await expect(page).toHaveURL(/\/interview\/dynamic\/dyn-browser$/);
});

test('旧的继续面试链接能恢复动态会话', async ({ page }) => {
  await setup(page);
  await page.goto('/interview/session/dyn-browser');
  await expect(page).toHaveURL(/\/interview\/dynamic\/dyn-browser$/);
  await expect(page.getByLabel('当前问题的回答')).toBeEnabled();
});
