import type { Page } from '@playwright/test';

export async function mockAuthenticatedUser(page: Page) {
  await page.route('**/api/auth/me', route => route.fulfill({
    json: {
      code: 200, message: 'success',
      data: {
        user: { id: 'test-user', username: 'candidate', displayName: '测试用户', role: 'USER' },
        csrfToken: 'test-csrf',
      },
    },
  }));
}
