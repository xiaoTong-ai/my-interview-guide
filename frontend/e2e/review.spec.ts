import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

const question = '请说明数据库索引及时间复杂度';
const answer = '嗯，我使用 B+ 树索引。';
const sourceText = 'B+ 树的叶子节点存储有序数据，支持范围扫描。';
const baseQuestion = { key: '0', index: 0, parentKey: null, question, answer, rawTranscript: answer,
  category: '数据库', voiceTurnId: 2, referencePoints: '时间复杂度', provider: 'test', difficulty: 'mid' };
function version(number = 1, corrected = false) {
  return { id: `version-${number}`, questionKey: '0', version: number, status: 'COMPLETED', evaluatedAnswer: corrected ? '我使用 B+ 树，并说明时间复杂度。' : answer,
    corrected, provider: 'test', model: 'test-model', ruleVersion: 'S4-evidence-v1', createdAt: '2026-12-09T12:00:00Z', error: null,
    analysis: { contentStatus: 'COMPLETE', content: { score: 65, summary: '说明了索引结构，还需补充复杂度。',
      strengths: [{ category: '优势', quote: 'B+ 树索引', missingPoint: '', suggestion: '保留原理说明' }],
      weaknesses: [{ category: '关键点遗漏', quote: '', missingPoint: '时间复杂度', suggestion: '补充查找和范围扫描的复杂度。' }] },
      speech: { status: 'PARTIAL', note: '整段语速包含静音；缺少词级时间戳，停顿和口头禅总数不可评估。', answerDurationMs: 30000, audioDurationMs: 20000,
        charactersPerMinute: 36, activeSpeechMs: null, pauseCount: null, fillerCount: null,
        observedFillers: [{ text: '嗯', start: 0, end: 1, occurrences: 1 }], repeatedExpressions: [] },
      materialsStatus: 'COMPLETE', sources: [{ knowledgeBaseId: 1, documentName: '数据库笔记', chunkId: 'chunk-1', sourceId: 'source-1', chunkIndex: 0,
        documentVersion: 'hash:v1', excerpt: sourceText, reason: '与本题及待补充知识点相关', available: true }], materialsNote: '引用来自本次检索的原文' } };
}

async function setup(page: Page, options: { kind?: 'TEXT' | 'VOICE'; empty?: boolean; denied?: boolean; loseFirst?: boolean; staleSource?: boolean; failed?: boolean } = {}) {
  const kind = options.kind ?? 'TEXT';
  const versions: ReturnType<typeof version>[] = options.empty ? [] : [version()];
  if (options.failed) {
    versions[0].status = 'PARTIAL'; versions[0].error = '内容分析失败或证据不足，本次无评分，可重新评估' as unknown as null;
    versions[0].analysis.contentStatus = 'FAILED'; versions[0].analysis.content = null as unknown as ReturnType<typeof version>['analysis']['content'];
  }
  const submissions: Record<string, unknown>[] = [];
  let sourceOpened = 0;
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path === '/api/knowledgebase/list') return ok([{ id: 1, name: '数据库笔记', vectorStatus: 'COMPLETED' }]);
    if (path.startsWith('/api/reviews/evaluations/')) {
      sourceOpened++;
      return ok({ ...version().analysis.sources[0], available: !options.staleSource,
        excerpt: options.staleSource ? '' : sourceText, reason: options.staleSource ? '资料已删除或已重新分块，请重新检索' : '与本题相关' });
    }
    if (path.endsWith('/evaluations') && route.request().method() === 'POST') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      submissions.push(body);
      if (options.loseFirst && submissions.length === 1) return route.fulfill({ json: { code: 500, message: '响应丢失，请重试' } });
      const next = version(versions.length + 1, typeof body.correctedTranscript === 'string');
      versions.unshift(next);
      return ok({ ...next, status: 'PENDING', analysis: null });
    }
    if (path.startsWith('/api/reviews/')) {
      if (options.denied) return route.fulfill({ json: { code: 404, message: '资源不存在或不可访问' } });
      return ok({ kind, sessionId: '42', questions: [baseQuestion, { ...baseQuestion, key: '1', index: 1, question: '没有作答的问题', answer: null }], versions });
    }
    return ok([]);
  });
  await mockAuthenticatedUser(page);
  await page.goto(`/interviews/review/${kind}/42`);
  return { submissions, sourceOpened: () => sourceOpened };
}

test('复盘按题展示真实证据，内容评分与表达指标独立且未作答题不可评分', async ({ page }, testInfo) => {
  await setup(page);
  await expect(page.getByRole('heading', { name: '面试复盘与学习资料' })).toBeVisible();
  await expect(page.getByText('65 分', { exact: true })).toBeVisible();
  await expect(page.getByText('原文：B+ 树索引')).toBeVisible();
  await expect(page.getByText('待补充的考察点：时间复杂度')).toBeVisible();
  await expect(page.getByText('36 字/分钟')).toBeVisible();
  await expect(page.getByText('不可评估', { exact: true })).toHaveCount(3);
  await expect(page.getByRole('button', { name: '生成本题复盘' })).toBeDisabled();
  await page.screenshot({ path: testInfo.outputPath('review-desktop.png'), fullPage: true });
});

test('提交重评失败保留选择并复用请求编号，成功后保留版本', async ({ page }) => {
  const state = await setup(page, { empty: true, loseFirst: true });
  await page.getByRole('checkbox', { name: '数据库笔记' }).check();
  await page.getByRole('button', { name: '生成本题复盘' }).first().click();
  await expect(page.getByRole('alert')).toHaveText('响应丢失，请重试');
  await page.getByRole('button', { name: '生成本题复盘' }).first().click();
  await expect(page.getByText('65 分', { exact: true })).toBeVisible();
  expect(state.submissions).toHaveLength(2);
  expect(state.submissions[0].requestId).toBe(state.submissions[1].requestId);
  expect(state.submissions[1].knowledgeBaseIds).toEqual([1]);
});

test('校正语音转写创建新版本，旧回答和历史报告仍可查看', async ({ page }) => {
  const state = await setup(page, { kind: 'VOICE' });
  await page.getByRole('button', { name: '校正转写后重评' }).first().click();
  await page.getByLabel('校正识别错误（原始回答和旧报告会保留）').fill('我使用 B+ 树，并说明时间复杂度。');
  await page.getByRole('button', { name: '保存校正并重评' }).click();
  await expect(page.getByLabel('第 1 题报告版本')).toHaveValue('version-2');
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await page.getByLabel('第 1 题报告版本').selectOption('version-1');
  await expect(page.getByLabel('第 1 题报告版本')).toHaveValue('version-1');
  expect(state.submissions[0].correctedTranscript).toBe('我使用 B+ 树，并说明时间复杂度。');
});

test('打开资料时再次校验，删除或重新分块后不展示旧原文', async ({ page }) => {
  const state = await setup(page, { staleSource: true });
  await page.getByRole('button', { name: '查看原文片段' }).click();
  await expect(page.getByRole('region', { name: '学习资料原文' })).toContainText('资料已删除或已重新分块');
  await expect(page.getByText(sourceText, { exact: true })).toHaveCount(0);
  expect(state.sourceOpened()).toBe(1);
});

test('内容服务失败不显示零分或虚假薄弱原因，表达信息仍可查看', async ({ page }) => {
  await setup(page, { failed: true });
  await expect(page.getByText('暂无可靠评分')).toBeVisible();
  await expect(page.getByText('36 字/分钟')).toBeVisible();
  await expect(page.getByText('待补充的考察点：时间复杂度')).toHaveCount(0);
  await expect(page.getByText('0 分', { exact: true })).toHaveCount(0);
});

test('无权访问复盘时不显示其他账号问答或资料', async ({ page }) => {
  await setup(page, { denied: true });
  await expect(page.getByRole('alert')).toHaveText('资源不存在或不可访问');
  await expect(page.getByText(answer, { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '查看原文片段' })).toHaveCount(0);
});
