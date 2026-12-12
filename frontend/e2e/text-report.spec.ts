import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';
async function setup(page: Page, options: { failOnce?: boolean; denied?: boolean; kb?: boolean } = {}) {
  await mockAuthenticatedUser(page);
  let exports = 0, reads = 0;
  const report = { id: 1, sessionId: 'text-report-1', skillId: 'java-backend', status: 'EVALUATED',
    sourceType: options.kb ? 'KNOWLEDGE_BASE' : 'SKILL', knowledgeBaseId: options.kb ? 7 : undefined, evaluateStatus: 'COMPLETED', overallScore: 85, overallFeedback: '思路清晰，建议补充故障恢复策略',
    totalQuestions: 1, createdAt: '2026-12-12T12:00:00', completedAt: '2026-12-12T12:30:00',
    strengths: ['能解释设计取舍'], improvements: ['补充重试边界'], answers: [{
      questionIndex: 0, question: '如何保障缓存一致性？', category: '技术', userAnswer: '先写数据库，再删除缓存',
      score: 85, feedback: '明确失败补偿方案', referenceAnswer: '使用可靠消息补偿失效操作', keyPoints: ['一致性边界'], answeredAt: '2026-12-12T12:10:00',
    }] };
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (path.startsWith('/api/auth/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path.endsWith('/export')) { exports++; return route.fulfill({ contentType: 'application/pdf', body: '%PDF-1.4 test' }); }
    if (path.endsWith('/details')) {
      reads++;
      if (options.denied) return route.fulfill({ json: { code: 404, message: '面试不存在或不可访问', data: null } });
      if (options.failOnce && reads === 1) return route.fulfill({ json: { code: 500, message: '报告暂时不可用', data: null } });
      return ok(report);
    }
    if (path === '/api/interview/sessions') return ok([report]);
    if (path.endsWith('/timeline')) return ok({ configSnapshot: '', questions: [] });
    return ok([]);
  });
  return { exports: () => exports };
}

test('文字面试列表在线打开报告，刷新仍可读，仅主动点击才下载 PDF', async ({ page }, info) => {
  const state = await setup(page); await page.goto('/interviews');
  await page.getByRole('button', { name: '在线查看报告', exact: true }).click();
  await expect(page).toHaveURL(/\/interviews\/text-report-1$/);
  await expect(page.getByRole('heading', { name: /文字面试报告/ })).toBeVisible();
  await expect(page.getByText('思路清晰，建议补充故障恢复策略', { exact: true })).toBeVisible();
  expect(state.exports()).toBe(0);
  await page.getByRole('button', { name: /得分: 85/ }).click();
  await expect(page.getByText(/先写数据库，再删除缓存/)).toBeVisible();
  await page.reload(); await expect(page.getByRole('heading', { name: /文字面试报告/ })).toBeVisible();
  expect(state.exports()).toBe(0);
  await expect(page.getByText('85', { exact: true })).toHaveCSS('opacity', '1');
  await page.screenshot({ path: info.outputPath('text-report.png'), fullPage: true });
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: '下载 PDF 报告', exact: true }).click();
  expect((await download).suggestedFilename()).toBe('面试报告_report-1.pdf');
  expect(state.exports()).toBe(1);
});

test('报告加载失败可以重试，不能触发下载', async ({ page }) => {
  const state = await setup(page, { failOnce: true }); await page.goto('/interviews/text-report-1');
  await expect(page.getByRole('alert')).toHaveText('报告暂时不可用');
  await page.getByRole('button', { name: '重新加载报告' }).click();
  await expect(page.getByRole('heading', { name: /文字面试报告/ })).toBeVisible();
  expect(state.exports()).toBe(0);
});

test('不可访问的文字面试不展示报告内容', async ({ page }) => {
  await setup(page, { denied: true }); await page.goto('/interviews/text-report-1');
  await expect(page.getByRole('alert')).toHaveText('面试不存在或不可访问');
  await expect(page.getByRole('button', { name: '下载 PDF 报告', exact: true })).toHaveCount(0);
});

test('知识库文字面试在线报告保留返回所属记录列表的路径', async ({ page }) => {
  const state = await setup(page, { kb: true }); await page.goto('/knowledgebase-interview/7/interviews');
  await page.getByRole('button', { name: '在线查看报告', exact: true }).click();
  await expect(page).toHaveURL(/\/knowledgebase-interview\/7\/interviews\/text-report-1$/);
  await page.getByRole('button', { name: '返回面试记录', exact: true }).click();
  await expect(page).toHaveURL(/\/knowledgebase-interview\/7\/interviews$/);
  expect(state.exports()).toBe(0);
});
