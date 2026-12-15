import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

const starter = 'public class Main { public static void main(String[] args) {} }';
async function setup(page: Page, options: { enabled?: boolean; failOnce?: boolean; denied?: boolean; emptyKb?: boolean; systemError?: boolean } = {}) {
  let progress = { draft: '', revision: 0, favorite: false, weak: false, mastery: 'TODO' };
  let submission: Record<string, unknown> | undefined;
  let failed = false;
  const posts: Record<string, unknown>[] = [];
  const problem = () => ({ id: 'p1', version: 1, title: '序列求和', difficulty: 'EASY', tags: '数组',
    description: '输入一组整数，输出总和。', starter, samples: [{ input: '1 2', output: '3' }],
    source: '项目原创', license: 'Apache-2.0', published: true, mine: false, progress });
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    const method = route.request().method();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path === '/api/knowledgebase/list') return ok(options.emptyKb ? [] : [{ id: 7, name: '算法笔记' }]);
    if (path === '/api/knowledgebase/stats') return ok({ totalCount: 0, totalQuestionCount: 0, totalAccessCount: 0, completedCount: 0, processingCount: 0 });
    if (path === '/api/knowledgebase/categories') return ok([]);
    if (!path.startsWith('/api/algorithms')) return route.fallback();
    if (path.endsWith('/capabilities')) return ok({ enabled: options.enabled !== false, ready: options.enabled !== false, status: options.enabled === false ? 'DISABLED' : 'READY', message: options.enabled === false ? '判题尚未启用，可以浏览题目和保存草稿。' : '判题服务已就绪', language: 'JAVA25' });
    if (path.endsWith('/catalog-progress')) return ok({ total: 100, solved: 12, categories: ['哈希', '链表'] });
    if (path === '/api/algorithms') return ok({ items: [problem()], total: 1 });
    if (options.denied) return route.fulfill({ json: { code: 404, message: '题目不存在或不可访问', data: null } });
    if (path.endsWith('/progress')) { progress = { ...route.request().postDataJSON(), revision: progress.revision + 1 }; return ok(progress); }
    if (path.endsWith('/submissions') && method === 'DELETE') { submission = undefined; progress = { draft: '', revision: progress.revision + 1, favorite: false, weak: false, mastery: 'TODO' }; return ok(null); }
    if (path.endsWith('/submissions') && method === 'GET') return ok(submission ? [submission] : []);
    if (path.endsWith('/submissions') && method === 'POST') {
      const body = route.request().postDataJSON(); posts.push(body);
      if (options.failOnce && !failed) { failed = true; return route.fulfill({ json: { code: 503, message: '提交失败，请重试', data: null } }); }
      submission = { ...body, id: 's1', problemId: 'p1', problemVersion: 1, status: 'QUEUED', passed: 0, total: 3, output: null, diagnostic: null, createdAt: new Date().toISOString() };
      return ok(submission);
    }
    if (path.endsWith('/cancel')) { submission = { ...submission, status: 'CANCELLED' }; return ok(null); }
    if (path === '/api/algorithms/submissions/s1') { submission = { ...submission, status: submission?.status === 'CANCELLED' ? 'CANCELLED' : options.systemError ? 'SYSTEM_ERROR' : submission?.mode === 'RUN' ? 'RUN_COMPLETED' : 'ACCEPTED', passed: 3 }; return ok(submission); }
    if (path.endsWith('/solution')) return submission?.mode === 'SUBMIT' && submission.status === 'ACCEPTED' ? ok({ code: 'reference solution', explanation: '线性遍历' }) : route.fulfill({ json: { code: 400, message: '请先完成正式提交', data: null } });
    if (path.endsWith('/collect')) return ok('book1');
    if (path.endsWith('/advice')) return ok({ text: '先确定循环不变量', note: 'AI 建议不代替真实判题' });
    if (path.endsWith('/materials/open')) return route.fulfill({ json: { code: 404, message: '资料已失效，请重新检索', data: null } });
    if (path.endsWith('/materials')) return ok([{ knowledgeBaseId: 7, documentName: '算法笔记', chunkId: 'c1', sourceId: 'src1', documentVersion: 'v1', excerpt: '遍历时维护累加和', available: true }]);
    return ok(problem());
  });
  await mockAuthenticatedUser(page);
  return { posts };
}

test('从独立题库进入 Java 编辑器，草稿保存刷新后恢复', async ({ page }, info) => {
  await setup(page); await page.goto('/algorithms');
  await page.getByRole('link', { name: /序列求和/ }).click();
  const editor = page.getByRole('textbox', { name: 'Java代码编辑器' });
  await expect(editor).toHaveValue(starter); await editor.fill('draft code');
  await page.getByRole('button', { name: '保存草稿', exact: true }).click();
  await expect(page.getByRole('status')).toHaveText('草稿与掌握状态已保存');
  await page.reload(); await expect(editor).toHaveValue('draft code');
  await expect(page.locator('main')).toBeVisible();
  await expect(page.getByRole('button', { name: '正式提交', exact: true })).toHaveCSS('background-color', 'rgb(59, 112, 239)');
  await page.screenshot({ path: info.outputPath('algorithm-workbench.png'), fullPage: true });
});

test('正式提交失败保留代码并复用请求编号，完成后显示客观结果与参考解', async ({ page }) => {
  const { posts } = await setup(page, { failOnce: true }); await page.goto('/algorithms/p1');
  await page.getByRole('textbox', { name: 'Java代码编辑器' }).fill('answer');
  await page.getByRole('button', { name: '正式提交', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('提交失败，请重试');
  await page.getByRole('button', { name: '正式提交', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('通过');
  expect(posts[0].requestId).toBe(posts[1].requestId);
  await page.getByRole('button', { name: '查看参考解（正式提交后）' }).click();
  await expect(page.getByText('reference solution', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '基于此版本修改' }).click();
  await expect(page.getByRole('textbox', { name: 'Java代码编辑器' })).toHaveValue('answer');
});

test('自定义运行与正式提交分开，运行不能解锁参考解', async ({ page }) => {
  const { posts } = await setup(page); await page.goto('/algorithms/p1');
  await page.getByLabel('使用自定义输入').check(); await page.getByLabel('自定义输入', { exact: true }).fill('1 2');
  await page.getByRole('button', { name: '运行样例 / 自定义输入' }).click();
  await expect(page.getByRole('status')).toContainText('运行完成');
  expect(posts[0]).toMatchObject({ mode: 'RUN', input: '1 2' });
  await page.getByRole('button', { name: '查看参考解（正式提交后）' }).click();
  await expect(page.getByRole('alert')).toHaveText('请先完成正式提交');
});

test('判题未启用仍可编辑保存，不能假装执行用户代码', async ({ page }) => {
  await setup(page, { enabled: false }); await page.goto('/algorithms/p1');
  await expect(page.getByRole('button', { name: '正式提交', exact: true })).toBeDisabled();
  await expect(page.getByRole('button', { name: '保存草稿', exact: true })).toBeEnabled();
});

test('私有题越权不展示代码编辑器或题目正文', async ({ page }) => {
  await setup(page, { denied: true }); await page.goto('/algorithms/p1');
  await expect(page.getByRole('alert')).toHaveText('题目不存在或不可访问');
  await expect(page.getByRole('textbox', { name: 'Java代码编辑器' })).toHaveCount(0);
});

test('算法题可收录题本，资料打开时重新校验并拒绝已删除引用', async ({ page }) => {
  await setup(page); await page.goto('/algorithms/p1');
  await page.getByRole('button', { name: '收录薄弱题本' }).click();
  await expect(page.getByRole('status')).toContainText('已收录到薄弱题本');
  await page.getByLabel('算法笔记', { exact: true }).check();
  await page.getByRole('button', { name: '检索学习资料' }).click();
  await page.getByRole('button', { name: '打开原文片段' }).click();
  await expect(page.getByRole('alert')).toHaveText('资料已失效，请重新检索');
  await expect(page.getByRole('dialog')).toHaveCount(0);
});

test('取消排队任务后保留取消状态，并可重新提交', async ({ page }) => {
  await setup(page); await page.goto('/algorithms/p1');
  await page.getByRole('button', { name: '正式提交', exact: true }).click();
  await page.getByRole('button', { name: '取消判题', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('已取消');
  await expect(page.getByRole('button', { name: '正式提交', exact: true })).toBeEnabled();
});

test('清空记录重置草稿和历史，随后仍可提交新尝试', async ({ page }) => {
  const { posts } = await setup(page); await page.goto('/algorithms/p1');
  await page.getByRole('textbox', { name: 'Java代码编辑器' }).fill('old answer');
  await page.getByRole('button', { name: '正式提交', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('通过');
  page.once('dialog', dialog => dialog.accept());
  await page.getByRole('button', { name: '清除我的练习记录' }).click();
  await expect(page.getByRole('textbox', { name: 'Java代码编辑器' })).toHaveValue(starter);
  await expect(page.getByRole('button', { name: '基于此版本修改' })).toHaveCount(0);
  await page.getByRole('button', { name: '正式提交', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '通过' })).toBeVisible();
  expect(posts[0].requestId).not.toBe(posts[1].requestId);
});

test('无个人知识库时有上传入口，路由标题和跳转链接属于当前页面', async ({ page }) => {
  await setup(page, { emptyKb: true }); await page.goto('/algorithms/p1');
  await expect(page).toHaveTitle('算法练习 - InterviewGuide');
  await expect(page.getByRole('link', { name: '上传学习资料', exact: true })).toHaveAttribute('href', '/knowledgebase/upload');
  await expect(page.getByRole('link', { name: '跳转到主要内容' })).toHaveAttribute('href', '/algorithms/p1#main-content');
  await page.getByRole('link', { name: '跳转到主要内容' }).focus();
  await page.keyboard.press('Enter');
  await expect(page.locator('#main-content')).toBeFocused();
  await page.getByRole('link', { name: '前往知识库', exact: true }).click();
  await expect(page).toHaveTitle('知识库 - InterviewGuide');
  await expect(page.getByRole('link', { name: '跳转到主要内容' })).toHaveAttribute('href', '/knowledgebase#main-content');
  await page.getByRole('button', { name: '更多功能' }).click();
  await page.getByRole('link', { name: '算法练习', exact: true }).click();
  await expect(page).toHaveTitle('算法练习 - InterviewGuide');
  await expect(page.getByRole('link', { name: '跳转到主要内容' })).toHaveAttribute('href', '/algorithms#main-content');
});
test('判题系统失败提供排查编号与重试操作', async ({ page }) => {
  const { posts } = await setup(page, { systemError: true }); await page.goto('/algorithms/p1');
  await page.getByRole('button', { name: '运行样例 / 自定义输入' }).click();
  await expect(page.getByRole('button', { name: '重新判题', exact: true })).toBeVisible();
  await expect(page.getByText(/排查编号：s1/)).toBeVisible();
  await page.getByRole('button', { name: '重新判题', exact: true }).click();
  expect(posts).toHaveLength(2);
});

test('判题离线显示原因，重新检测恢复提交按钮', async ({ page }) => {
  await setup(page);
  let recovered = false;
  await page.route('**/api/algorithms/capabilities', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { enabled: true, ready: recovered,
      status: recovered ? 'READY' : 'OFFLINE', message: recovered ? '判题服务已就绪' : '无法连接判题服务，请稍后重新检测。', language: 'JAVA25' },
  } }));
  await page.goto('/algorithms/p1');
  await expect(page.getByText('无法连接判题服务，请稍后重新检测。')).toBeVisible();
  await expect(page.getByRole('button', { name: '正式提交', exact: true })).toBeDisabled();
  recovered = true;
  await page.getByRole('button', { name: '重新检测', exact: true }).click();
  await expect(page.getByRole('button', { name: '正式提交', exact: true })).toBeEnabled();
});

test('Hot100进度与分类筛选组合提交查询', async ({ page }, info) => {
  await setup(page);
  await page.goto('/algorithms');
  await expect(page.getByRole('progressbar', { name: 'Hot100 完成进度' })).toHaveAttribute('value', '12');
  const request = page.waitForRequest(r => r.url().includes('/api/algorithms?') && r.url().includes('scope=HOT100'));
  await page.getByRole('button', { name: 'Hot100 · 已通过 12 / 100' }).click();
  await request;
  const filtered = page.waitForRequest(r => new URL(r.url()).searchParams.get('category') === '链表');
  await page.getByLabel('算法分类').selectOption('链表');
  await filtered;
  await page.screenshot({ path: info.outputPath('hot100-catalog.png'), fullPage: true });
});


test('题本来源刷新后保留返回位置，直接进入返回题库', async ({ page }) => {
  await setup(page);
  await page.goto('/algorithms/p1?from=question-book&bookQuery=search%3Dsum%26page%3D2');
  await expect(page.getByRole('link', { name: '返回薄弱题本', exact: true })).toHaveAttribute('href', '/question-book?search=sum&page=2');
  await page.reload();
  await expect(page.getByRole('link', { name: '返回薄弱题本', exact: true })).toHaveAttribute('href', '/question-book?search=sum&page=2');
  await page.goto('/algorithms/p1');
  await expect(page.getByRole('link', { name: '返回题库', exact: true })).toHaveAttribute('href', '/algorithms');
});


test('从题本进入算法题可取消移除，失败可重试，成功返回原题本', async ({ page }) => {
  await setup(page);
  let deleted = false, removes = 0;
  const algorithmWrites: string[] = [];
  page.on('request', request => {
    if (request.url().includes('/api/algorithms') && request.method() !== 'GET') algorithmWrites.push(request.url());
  });
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/question-book')) return route.fallback();
    if (route.request().method() === 'DELETE') {
      expect(path).toBe('/api/question-book/book1');
      removes++;
      if (removes === 1) return route.fulfill({ json: { code: 500, message: '移除失败，请重试', data: null } });
      deleted = true;
      return route.fulfill({ json: { code: 200, message: 'success', data: null } });
    }
    return route.fulfill({ json: { code: 200, message: 'success', data: path.endsWith('/preferences')
      ? { autoCollect: false, scoreThreshold: 60, enabledAt: null }
      : { items: deleted ? [] : [{ id: 'book1', sourceKind: 'ALGORITHM', questionKey: 'p1', question: '序列求和', questionType: 'ALGORITHM', mastery: 'TODO', reasons: [], topics: [], practiceCount: 0 }], total: deleted ? 0 : 41, page: 2, size: 20 } } });
  });
  await page.goto('/question-book?search=sum&page=2');
  await page.getByRole('link', { name: /序列求和/ }).click();
  await page.reload();
  await page.getByRole('button', { name: '移出题本', exact: true }).click();
  await expect(page.getByText('确定将本题移出薄弱题本？算法题库中的题目、代码草稿和提交记录会保留。')).toBeVisible();
  await page.getByRole('button', { name: '取消', exact: true }).click();
  expect(removes).toBe(0);
  await page.getByRole('button', { name: '移出题本', exact: true }).click();
  await page.getByRole('button', { name: '确定移除', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('移除失败，请重试');
  await expect(page.getByRole('textbox', { name: 'Java代码编辑器' })).toHaveValue(starter);
  await page.getByRole('button', { name: '移出题本', exact: true }).click();
  await page.getByRole('button', { name: '确定移除', exact: true }).click();
  await expect(page).toHaveURL(/\/question-book\?search=sum&page=2$/);
  await expect(page.getByRole('link', { name: /序列求和/ })).toHaveCount(0);
  expect(algorithmWrites).toEqual([]);
  await page.goto('/algorithms/p1');
  await expect(page.getByRole('button', { name: '移出题本', exact: true })).toHaveCount(0);
  await expect(page.getByRole('textbox', { name: 'Java代码编辑器' })).toHaveValue(starter);
});
