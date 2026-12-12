import { expect, test, type Page } from '@playwright/test';

async function mockApi(page: Page, response: (path: string) => unknown) {
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    const data = path === '/api/auth/me' ? { user: { id: 'ui-review', username: 'review', displayName: '评审测试', role: 'USER' }, csrfToken: 'review' } : response(path);
    return route.fulfill({ json: data instanceof Error ? { code: 503, message: data.message, data: null } : { code: 200, message: 'success', data } });
  });
}

test('面试记录分来源失败保留可用记录，支持视频筛选和重试', async ({ page }) => {
  let failed = true;
  await mockApi(page, path => {
    if (path === '/api/interview/sessions') return failed ? new Error('文字记录不可用') : [];
    if (path === '/api/voice-interview/sessions') return [{ sessionId: 42, roleType: '视频练习', mediaMode: 'VIDEO', status: 'COMPLETED', evaluateStatus: 'COMPLETED', overallScore: 80, createdAt: '2026-12-12T08:00:00Z' }];
    return [];
  });
  await page.goto('/interviews');
  await expect(page.getByRole('alert')).toContainText('文字面试记录加载失败');
  await expect(page.getByRole('link', { name: '视频练习' })).toBeVisible();
  await page.getByRole('button', { name: '语音面试', exact: true }).click();
  await expect(page.getByRole('link', { name: '视频练习' })).toHaveCount(0);
  await page.getByRole('button', { name: '视频面试', exact: true }).click();
  await expect(page.getByRole('link', { name: '视频练习' })).toHaveAttribute('href', '/voice-interview/42/recordings');
  failed = false;
  await page.getByRole('button', { name: '重试加载记录' }).click();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(page.getByRole('link', { name: '视频练习' })).toBeVisible();
});

test('算法编辑器允许 Tab 与 Shift+Tab 离开，录题默认使用成对用例', async ({ page }) => {
  const problem = { id: 'sample', title: '求和练习', version: 1, difficulty: 'EASY', tags: '数组', starter: 'public class Main {}', samples: [], description: '计算输入之和', source: '测试', license: '测试', progress: { draft: '', favorite: false, weak: false, mastery: 'TODO', revision: 1 } };
  await mockApi(page, path => {
    if (path === '/api/algorithms/capabilities') return { enabled: true, language: 'JAVA' };
    if (path === '/api/algorithms/sample') return problem;
    if (path === '/api/algorithms') return { items: [problem], total: 1 };
    return [];
  });
  await page.goto('/algorithms/sample');
  const editor = page.getByRole('textbox', { name: 'Java代码编辑器' });
  await editor.focus();
  await editor.press('Tab');
  await expect(page.getByRole('checkbox', { name: '使用自定义输入' })).toBeFocused();
  await editor.focus();
  await editor.press('Shift+Tab');
  await expect(page.getByRole('button', { name: '保存草稿' })).toBeFocused();
  await page.goto('/algorithms');
  await expect(page.getByRole('link', { name: /求和练习/ })).toContainText('简单');
  await expect(page.getByRole('button', { name: '上一页' })).toBeDisabled();
  await page.getByRole('button', { name: '录入题目' }).click();
  await page.getByRole('textbox', { name: '样例 1 输入', exact: true }).fill('1 2');
  await page.getByRole('textbox', { name: '样例 1 预期输出', exact: true }).fill('3');
  const samples = page.getByRole('group', { name: '样例', exact: true });
  await samples.getByRole('checkbox', { name: '高级模式：直接编辑 JSON' }).check();
  await expect(samples.getByRole('textbox')).toHaveValue(/"input": "1 2"/);
  await samples.getByRole('checkbox').uncheck();
  await expect(page.getByRole('textbox', { name: '样例 1 预期输出', exact: true })).toHaveValue('3');
});

test('日程失败保留标题与操作栏，重试后显示中文周范围', async ({ page }) => {
  let failed = true;
  await mockApi(page, path => path === '/api/interview-schedule' && failed ? new Error('日程暂时不可用') : []);
  await page.goto('/interview-schedule');
  await expect(page.getByRole('button', { name: '添加面试' })).toBeVisible({ timeout: 20_000 });
  await expect(page.getByRole('alert')).toContainText('日程暂时不可用');
  failed = false;
  await page.getByRole('button', { name: '重新加载日程' }).click();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(page.getByRole('heading', { level: 2 })).toContainText('—');
  await expect(page.locator('.rbc-header').first()).toContainText('周一');
});

test('题本优先展示搜索与掌握状态，其余条件可展开并清空', async ({ page }) => {
  await mockApi(page, path => path === '/api/question-book/preferences' ? { autoCollect: false, scoreThreshold: 60 } : path === '/api/question-book' ? { items: [], total: 0, page: 0, size: 20 } : []);
  await page.goto('/question-book');
  await expect(page.getByRole('textbox', { name: '搜索题目' })).toBeVisible();
  await expect(page.getByLabel('筛选掌握状态')).toBeVisible();
  await expect(page.getByLabel('筛选问题类型')).not.toBeVisible();
  await expect(page.getByLabel('自动收录分数阈值')).not.toBeVisible();
  await page.getByText('更多筛选', { exact: true }).click();
  await page.getByLabel('筛选技术主题').fill('Redis');
  await page.getByRole('button', { name: '清空筛选' }).click();
  await expect(page.getByLabel('筛选技术主题')).toHaveValue('');
});

test('简历读取失败禁止静默开始面试，保留返回与重试', async ({ page }) => {
  await mockApi(page, path => path === '/api/resumes/7/detail' ? new Error('简历读取失败') : []);
  await page.goto('/interview/7');
  await expect(page.getByRole('alert')).toContainText('简历读取失败');
  await expect(page.getByRole('button', { name: '重试加载简历' })).toBeVisible();
  await expect(page.getByRole('button', { name: '返回', exact: true })).toBeVisible();
});

test('首页未结束文字练习指向会话，已结束练习指向报告', async ({ page }) => {
  await mockApi(page, path => {
    if (path === '/api/interview/sessions') return [
      { sessionId: 'live', skillId: '继续文字练习', status: 'PAUSED', createdAt: '2026-12-12T10:00:00Z', overallScore: null },
      { sessionId: 'finished', skillId: '查看文字结论', status: 'COMPLETED', createdAt: '2026-12-12T09:00:00Z', overallScore: null },
    ];
    if (path === '/api/question-book') return { items: [], total: 0 };
    return [];
  });
  await page.goto('/');
  await expect(page.getByRole('link', { name: /继续文字练习/ })).toHaveAttribute('href', '/interview/session/live');
  await expect(page.getByRole('link', { name: /查看文字结论/ })).toHaveAttribute('href', '/interviews/finished');
});

test('复盘参考资料默认折叠，支持搜索和仅就绪筛选', async ({ page }) => {
  await mockApi(page, path => {
    if (path === '/api/reviews/TEXT/demo') return { questions: [], versions: [] };
    if (path === '/api/knowledgebase/list') return [{ id: 1, name: 'Java笔记', vectorStatus: 'COMPLETED' }, { id: 2, name: '待处理笔记', vectorStatus: 'PENDING' }];
    return [];
  });
  await page.goto('/interviews/review/TEXT/demo');
  await expect(page.getByRole('textbox', { name: '搜索复盘知识库' })).not.toBeVisible();
  await page.getByText('复盘参考资料（已选 0 / 10）', { exact: true }).click();
  await page.getByRole('checkbox', { name: '仅显示已就绪' }).check();
  await expect(page.getByRole('checkbox', { name: /待处理笔记/ })).toHaveCount(0);
  await page.getByRole('textbox', { name: '搜索复盘知识库' }).fill('Java');
  await page.getByRole('checkbox', { name: 'Java笔记' }).check();
  await expect(page.getByText('复盘参考资料（已选 1 / 10）', { exact: true })).toBeVisible();
});
