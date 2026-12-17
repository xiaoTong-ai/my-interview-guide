import { expect, test, type Page, type Route } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

const success = (route: Route, data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
const space = { id: 1, name: 'Agent 工程', description: '学习与面试准备', documentIds: [11, 12], version: 0, updatedAt: '2026-12-16T10:00:00' };
const documents = [
  { id: 11, name: 'Agent 评测', originalFilename: 'evaluation.md', fileSize: 1024, vectorStatus: 'COMPLETED', questionGenStatus: 'NONE', questionCount: 1 },
  { id: 12, name: '工具调用', originalFilename: 'tools.md', fileSize: 1024, vectorStatus: 'PROCESSING', questionGenStatus: 'NONE', questionCount: 0 },
];
const question = { id: 31, knowledgeBaseId: 11, knowledgeBaseName: 'Agent 评测', difficulty: 'mid', category: '评测', question: '如何定位成功率下降？', referenceAnswer: '使用执行轨迹定位失败步骤。', keyPoints: ['基线对比', '失败归因'], sourceContext: '评测资料中的原文片段', status: 'ACTIVE' };

async function setup(page: Page, empty = false) {
  await mockAuthenticatedUser(page);
  await page.route('**/api/knowledgebase/list*', route => success(route, documents));
  await page.route('**/api/knowledge-spaces', route => success(route, empty && route.request().method() === 'GET' ? [] : route.request().method() === 'POST' ? space : [space]));
  await page.route('**/api/knowledge-spaces/1/entries', route => success(route, []));
  await page.route('**/api/knowledge-spaces/1/questions?*', route => success(route, [question]));
  await page.route('**/api/rag-chat/sessions', route => success(route, route.request().method() === 'POST' ? { id: 9 } : []));
}

test('创建主题知识库后直接进入已就绪资料的问答', async ({ page }) => {
  await setup(page, true);
  await page.goto('/knowledgebase');
  await page.getByRole('button', { name: '创建第一个知识库' }).click();
  const dialog = page.getByRole('dialog', { name: '编辑知识库' });
  await dialog.getByLabel('知识库名称').fill('Agent 工程');
  await dialog.getByRole('checkbox', { name: 'Agent 评测' }).check();
  await dialog.getByRole('button', { name: '保存知识库' }).click();
  await expect(page.getByRole('heading', { name: 'Agent 工程', exact: true })).toBeVisible();
  await expect(page.getByText('基于已选的 1 份资料回答')).toBeVisible();
});

test('真实流式协议的回答可查看依据并保存到服务端笔记', async ({ page }) => {
  await setup(page);
  let saved = false;
  await page.route('**/api/knowledge-spaces/1/entries', async route => {
    if (route.request().method() === 'POST') {
      const body = route.request().postDataJSON();
      saved = body.content.includes('原始检索片段') && body.kind === 'NOTE';
      return success(route, { id: 2, ...body, mastered: false, createdAt: '2026-12-16T10:00:00' });
    }
    return success(route, []);
  });
  await page.route('**/api/rag-chat/sessions/9/messages/stream', route => route.fulfill({
    contentType: 'text/event-stream',
    body: 'data: 指标用于衡量表现。\\n\\n---\\n\\n参考片段（本次检索提供）：\\n\\n- [S1] Agent 评测\\n\\n> 原始检索片段\n\n',
  }));
  await page.goto('/knowledgebase?space=1');
  await page.getByLabel('向知识库提问').fill('如何定义指标？');
  await page.getByRole('button', { name: '发送问题', exact: true }).click();
  await page.getByRole('button', { name: '查看检索依据' }).click();
  await expect(page.getByRole('dialog', { name: '资料依据' })).toContainText('原始检索片段');
  await page.getByRole('button', { name: '关闭侧栏' }).click();
  await page.getByRole('button', { name: '保存笔记', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('已保存笔记');
  expect(saved).toBeTruthy();
  await page.getByRole('tab', { name: '学习记录' }).click();
  await expect(page.locator('.kws-entry')).toContainText('如何定义指标？');
});

test('专项练习提交后展示参考并可标记待巩固', async ({ page }) => {
  await setup(page);
  let review: unknown;
  await page.route('**/api/knowledge-spaces/1/entries', route => {
    if (route.request().method() === 'POST') {
      review = route.request().postDataJSON();
      return success(route, { id: 8, ...(review as object), mastered: false, createdAt: '2026-12-16T10:00:00' });
    }
    return success(route, []);
  });
  await page.goto('/knowledgebase?space=1&tab=practice');
  await page.getByRole('button', { name: '开始专项练习' }).click();
  await page.getByLabel('你的回答').fill('先检查版本变化，再分析失败轨迹。');
  await page.getByRole('button', { name: '提交并对照参考' }).click();
  await expect(page.getByText('使用执行轨迹定位失败步骤。', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '标记待巩固', exact: true }).click();
  await expect(page.getByRole('status')).toContainText('已加入待巩固');
  expect(review).toMatchObject({ kind: 'REVIEW', questionId: 31 });
});

test('题目接口失败时保留错误与重试入口，不伪装成零题', async ({ page }) => {
  await setup(page);
  await page.route('**/api/knowledge-spaces/1/questions?*', route => route.fulfill({ json: { code: 500, message: '题目服务暂不可用', data: null } }));
  await page.goto('/knowledgebase?space=1&tab=practice');
  await expect(page.getByRole('alert')).toContainText('题目服务暂不可用');
  await expect(page.getByRole('button', { name: '重新加载题目' })).toBeVisible();
  await expect(page.getByText('当前范围还没有符合难度的启用题目。', { exact: false })).not.toBeVisible();
});

test('未就绪资料不可选，取消全部资料后禁止提问', async ({ page }) => {
  await setup(page);
  await page.goto('/knowledgebase?space=1');
  await page.getByRole('button', { name: '1 份资料', exact: true }).first().click();
  const dialog = page.getByRole('dialog', { name: '选择学习资料' });
  await expect(dialog.getByRole('checkbox', { name: '工具调用' })).toBeDisabled();
  await dialog.getByRole('checkbox', { name: 'Agent 评测' }).uncheck();
  await page.getByRole('button', { name: '关闭侧栏' }).click();
  await page.getByLabel('向知识库提问').fill('问题');
  await expect(page.getByRole('button', { name: '发送问题', exact: true })).toBeDisabled();
});
