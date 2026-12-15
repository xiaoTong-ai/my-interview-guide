import { expect, test } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';
test('日程示例按点击时的当前日期生成未来一周，跨月也不会落在历史日期', async ({ page }) => {
  await page.clock.setFixedTime(new Date('2027-01-30T12:00:00Z'));
  await mockAuthenticatedUser(page);
  await page.route('**/api/interview-schedule**', route => route.fulfill({ json: { code: 200, message: 'success', data: [] } }));
  await page.goto('/interview-schedule');
  await expect(page).toHaveTitle('面试日程 - InterviewGuide');
  await page.getByRole('button', { name: '添加面试', exact: true }).click();
  await page.getByRole('button', { name: '使用示例', exact: true }).click();
  await expect(page.getByPlaceholder(/支持飞书/)).toHaveValue(/2027-02-06 19:30/);
});


test('近期列表区分待确认，并传递准备上下文', async ({ page }) => {
  await page.clock.setFixedTime(new Date('2027-01-30T04:00:00Z'));
  await mockAuthenticatedUser(page);
  await page.route('**/api/interview-schedule**', route => route.fulfill({ json: { code: 200, data: [
    { id: 1, companyName: '未来科技', position: 'Java开发', interviewTime: '2027-02-01T14:00:00', durationMinutes: 60, roundNumber: 2, status: 'PENDING', interviewType: 'VIDEO' },
    { id: 2, companyName: '历史科技', position: '后端开发', interviewTime: '2027-01-01T14:00:00', durationMinutes: 30, roundNumber: 1, status: 'PENDING', interviewType: 'VIDEO' },
  ] } }));
  await page.goto('/interview-schedule');
  await expect(page.getByRole('heading', { name: /时间已过，待确认/ })).toBeVisible();
  await expect(page.getByText('预计 60 分钟', { exact: false })).toBeVisible();
  await page.getByRole('link', { name: '开始准备' }).first().click();
  await expect(page.getByRole('heading', { name: '准备 未来科技 · Java开发 · 第 2 轮' })).toBeVisible();
});
