import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

async function setupInterview(page: Page, options: {
  index?: number;
  status?: string;
  lostResponse?: boolean;
  failSubmission?: boolean;
} = {}) {
  await mockAuthenticatedUser(page);
  let index = options.index ?? 10;
  let status = options.status ?? 'IN_PROGRESS';
  let submissions = 0;
  const questions = Array.from({ length: 12 }, (_, questionIndex) => ({
    questionIndex, question: `测试问题 ${questionIndex + 1}`, type: 'JAVA',
    category: questionIndex % 2 ? 'Java（追问）' : 'Java', isFollowUp: questionIndex % 2 === 1,
    parentQuestionIndex: questionIndex % 2 ? questionIndex - 1 : null,
    userAnswer: questionIndex < index ? `已提交回答 ${questionIndex + 1}` : null,
  }));
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/') || path.startsWith('/api/auth/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path.endsWith('/final-12/answers')) {
      submissions++;
      expect(route.request().postDataJSON().questionIndex).toBe(index);
      if (options.failSubmission) return route.fulfill({ json: { code: 500, message: '回答保存失败', data: null } });
      index++;
      status = index === 12 ? 'COMPLETED' : 'IN_PROGRESS';
      if (options.lostResponse) return route.fulfill({ status: 503, body: '响应中断' });
      return ok({ hasNextQuestion: index < 12, nextQuestion: questions[index] ?? null,
        currentIndex: index, totalQuestions: 12 });
    }
    if (path === '/api/interview/sessions/final-12') return ok({
      sessionId: 'final-12', resumeText: '', totalQuestions: 12,
      currentQuestionIndex: index, questions, status,
    });
    if (path === '/api/interview/sessions' && route.request().method() === 'POST') return ok({
      sessionId: 'final-12', resumeText: '', totalQuestions: 12,
      currentQuestionIndex: index, questions, status,
    });
    if (path === '/api/interview/sessions') return ok([]);
    return ok([]);
  });
  return () => submissions;
}

test('重复打开已完成的创建请求时，不能被创建成功导航带回答题页', async ({ page }) => {
  await setupInterview(page, { index: 12, status: 'EVALUATED' });
  await page.goto('/interview/create/existing-request-12');
  await expect(page).toHaveURL(/\/interviews$/);
  await expect(page.getByPlaceholder(/输入你的回答/)).toHaveCount(0);
});

test('进入第十二题时只有十一个已提交，提交最后追问后自动交卷', async ({ page }, testInfo) => {
  const submissions = await setupInterview(page);
  await page.goto('/interview/session/final-12');
  const progress = page.getByRole('progressbar', { name: '面试作答进度' });
  await expect(progress).toHaveAttribute('aria-valuenow', '10');
  await page.getByRole('textbox').fill('第十一题正式回答');
  await page.getByRole('button', { name: '提交', exact: true }).click();
  await expect(progress).toHaveAttribute('aria-valuenow', '11');
  await expect(page.getByText('已完成 92%', { exact: true })).toBeVisible();
  await expect(page.getByText('当前第 12 / 12 题', { exact: false })).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath('last-question-progress.png'), fullPage: true });
  await page.getByRole('textbox').fill('第十二题正式回答');
  await page.getByRole('button', { name: '提交并交卷', exact: true }).click();
  await expect(page).toHaveURL(/\/interviews$/);
  expect(submissions()).toBe(2);
  await expect(page.getByRole('textbox', { name: /输入你的回答/ })).toHaveCount(0);
});

for (const state of [
  { status: 'EVALUATED', index: 12 },
  { status: 'COMPLETED', index: 4 },
  { status: 'IN_PROGRESS', index: 12 },
]) {
  test(`恢复已结束或题目耗尽的会话不再显示最后一题：${state.status}-${state.index}`, async ({ page }) => {
    const submissions = await setupInterview(page, state);
    await page.goto('/interview/session/final-12');
    await expect(page).toHaveURL(/\/interviews$/);
    await expect(page.getByPlaceholder(/输入你的回答/)).toHaveCount(0);
    expect(submissions()).toBe(0);
  });
}

test('最后一题已保存但响应丢失时，查询真实进度并进入已交卷状态', async ({ page }) => {
  const submissions = await setupInterview(page, { index: 11, lostResponse: true });
  await page.goto('/interview/session/final-12');
  await page.getByRole('textbox').fill('最后一题正式回答');
  await page.getByRole('button', { name: '提交并交卷', exact: true }).click();
  await expect(page).toHaveURL(/\/interviews$/);
  expect(submissions()).toBe(1);
});

test('保存失败时保留输入、显示原因并保持原进度', async ({ page }) => {
  await setupInterview(page, { index: 11, failSubmission: true });
  await page.goto('/interview/session/final-12');
  await page.getByRole('textbox').fill('不能丢失的正式回答');
  await page.getByRole('button', { name: '提交并交卷', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('回答保存失败');
  await expect(page.getByRole('textbox')).toHaveValue('不能丢失的正式回答');
  await expect(page.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '11');
});

test('语音历史显示后端评分，空分数不拉低平均分，真实零分仍显示', async ({ page }, testInfo) => {
  await mockAuthenticatedUser(page);
  let withZero = false;
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/') || path.startsWith('/api/auth/')) return route.fallback();
    const text = [{ sessionId: 'text-1', skillId: 'java-backend', totalQuestions: 12,
      status: 'EVALUATED', evaluateStatus: 'COMPLETED', overallScore: 59, createdAt: '2026-12-09T16:00:00' }];
    const voice = [
      { sessionId: 3, roleType: 'java-backend', status: 'COMPLETED', evaluateStatus: 'COMPLETED', overallScore: 66, answeredCount: 1, createdAt: '2026-12-09T17:00:00' },
      { sessionId: 4, roleType: 'java-backend', status: 'COMPLETED', evaluateStatus: 'COMPLETED', overallScore: 0, answeredCount: 0, actualDuration: 174648, createdAt: '2026-12-09T18:00:00' },
    ];
    if (withZero) voice.push({ ...voice[0], sessionId: 5, overallScore: 0 });
    const data = path === '/api/interview/sessions' ? text
      : path === '/api/voice-interview/sessions' ? voice : [];
    return route.fulfill({ json: { code: 200, message: 'success', data } });
  });
  await page.goto('/interviews');
  await expect(page.getByRole('row').filter({ hasText: '#voice-3' }).getByText('66', { exact: true })).toBeVisible();
  await expect(page.getByText('平均分（仅已评分）', { exact: true }).locator('..')).toHaveText(/平均分（仅已评分）63分/);
  await expect(page.getByRole('row').filter({ hasText: '#voice-4' })).toContainText('已结束 · 未作答');
  await expect(page.getByRole('row').filter({ hasText: '#voice-4' })).toContainText('暂无评分');
  await page.screenshot({ path: testInfo.outputPath('voice-history-scores.png'), fullPage: true });
  withZero = true;
  await page.reload();
  await expect(page.getByRole('row').filter({ hasText: '#voice-5' }).getByText('0', { exact: true })).toBeVisible();
  await expect(page.getByText('平均分（仅已评分）', { exact: true }).locator('..')).toHaveText(/平均分（仅已评分）42分/);
});
