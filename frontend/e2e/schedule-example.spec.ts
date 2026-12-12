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
