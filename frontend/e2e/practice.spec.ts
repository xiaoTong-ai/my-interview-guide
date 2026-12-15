import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';
import type { PracticeAttempt, QuestionBookDetail, QuestionBookEntry } from '../src/types/practice';
import type { ReviewAnalysis, ReviewSource } from '../src/types/review';

const originalAnswer = '我使用 Redis 缓存。';
const newAnswer = '先更新数据库，再删除缓存，失败时通过重试补偿。';
const rawTranscript = '先更新数据苦，再删除缓存。';
const excerpt = '缓存一致性需要处理失效顺序和失败重试。';
const source: ReviewSource = { knowledgeBaseId: 1, documentName: 'Redis学习笔记', chunkId: 'chunk', sourceId: 'source', chunkIndex: 0,
  documentVersion: 'v1', excerpt, reason: '与本题和薄弱点相关', available: true };

function analysis(score = 55): ReviewAnalysis {
  return { contentStatus: 'COMPLETE', content: { score, summary: '补充失败补偿与一致性处理。', strengths: [], weaknesses: [
    { category: '关键点遗漏', quote: '', missingPoint: '失败补偿', suggestion: '补充失败时的处理方式。' }] },
    speech: { status: 'UNAVAILABLE', note: '没有可靠时间戳，不推断停顿或口头禅总数。', answerDurationMs: null, audioDurationMs: null,
      charactersPerMinute: null, activeSpeechMs: null, pauseCount: null, fillerCount: null, observedFillers: [], repeatedExpressions: [] },
    materialsStatus: 'COMPLETE', sources: [source], materialsNote: '来自所选个人知识库' };
}

async function setup(page: Page, options: { denied?: boolean; sourceDeleted?: boolean; failSubmitOnce?: boolean; asrFailed?: boolean; sourceGone?: boolean } = {}) {
  const entry: QuestionBookEntry = { id: 'book-1', sourceKind: 'TEXT', textSessionId: options.sourceGone ? null : 'session-1', voiceSessionId: null,
    questionKey: '0', question: '解释缓存一致性与失败补偿', questionType: 'BASIC', reasons: ['关键点遗漏'], topics: ['Redis'],
    favorite: true, automatic: false, mastery: 'TODO', practiceCount: 0, latestScore: null, createdAt: '2026-12-10T01:00:00Z', lastPracticedAt: null };
  const detail: QuestionBookDetail = { entry, original: { key: '0', index: 0, parentKey: null, question: entry.question, answer: originalAnswer,
    rawTranscript: null, category: '缓存', voiceTurnId: null, referencePoints: '失败补偿', provider: 'test', difficulty: 'mid' }, context: [],
    baseline: { id: 'review-1', questionKey: '0', version: 1, status: 'COMPLETED', evaluatedAnswer: originalAnswer, corrected: false,
      provider: 'test', model: 'model-v1', ruleVersion: 'S4-evidence-v1', createdAt: '2026-12-10T01:00:00Z', error: null, analysis: analysis() }, attempts: [] };
  detail.context = [detail.original, { ...detail.original, key: '1', parentKey: '0', question: '失败后如何重试', answer: '使用队列' }];
  const posts: { path: string; body: Record<string, unknown> }[] = [];
  const listQueries: URLSearchParams[] = [];
  let uploadedBytes = 0, removed = false, submits = 0;
  let preference = { autoCollect: false, scoreThreshold: 60, enabledAt: null };
  await page.route('https://cdn.jsdelivr.net/**', route => route.abort());
  await page.addInitScript(() => { Object.assign(window, { vad: { MicVAD: { new: async () => ({ start: async () => undefined, pause: () => undefined, destroy: () => undefined }) } } }); });
  await page.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname, method = request.method();
    if (!path.startsWith('/api/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    const fail = (message: string, code = 400) => route.fulfill({ json: { code, message, data: null } });
    if (path === '/api/knowledgebase/list') return ok([{ id: 1, name: 'Redis学习笔记', vectorStatus: 'COMPLETED' }]);
    if (path.startsWith('/api/reviews/')) return ok({ kind: 'TEXT', sessionId: 'session-1', questions: [detail.original], versions: [detail.baseline] });
    if (path === '/api/question-book/preferences') {
      if (method === 'PUT') { const body = request.postDataJSON(); posts.push({ path, body }); preference = { ...preference, ...body }; }
      return ok(preference);
    }
    if (path === '/api/question-book/capabilities') return ok({ maxAudioSeconds: 300 });
    if (path === '/api/question-book') {
      if (method === 'POST') { posts.push({ path, body: request.postDataJSON() }); return ok(entry); }
      listQueries.push(url.searchParams);
      return ok({ items: removed ? [] : [entry], total: removed ? 0 : 1, page: 0, size: 20 });
    }
    if (options.denied && path.startsWith('/api/question-book/')) return fail('资源不存在或不可访问', 404);
    if (path === '/api/question-book/book-1') {
      if (removed) return fail('资源不存在或不可访问', 404);
      if (method === 'DELETE') { removed = true; return ok(null); }
      if (method === 'PUT') { const body = request.postDataJSON(); posts.push({ path, body }); Object.assign(entry, body); return ok(null); }
      return ok(detail);
    }
    if (path === '/api/question-book/book-1/materials') {
      posts.push({ path, body: request.postDataJSON() }); return ok({ id: 'search-1', sources: [source], message: '来自本次检索' });
    }
    if (path.includes('/materials/search-1/')) return ok({ ...source, available: !options.sourceDeleted,
      excerpt: options.sourceDeleted ? '' : excerpt, reason: options.sourceDeleted ? '资料已删除或已重新分块，请重新检索' : source.reason });
    if (path === '/api/question-book/book-1/attempts') {
      const body = request.postDataJSON(); posts.push({ path, body });
      const attempt: PracticeAttempt = { id: `attempt-${detail.attempts.length + 1}`, entryId: entry.id, mode: body.mode, status: 'DRAFT', answer: null,
        originalTranscript: null, createdAt: new Date().toISOString(), submittedAt: null, provider: null, model: null, ruleVersion: null,
        audioStatus: options.asrFailed && body.mode === 'VOICE' ? 'SAVED' : 'NONE', audioDurationMs: options.asrFailed ? 1000 : 0,
        audioError: null, asrStatus: options.asrFailed && body.mode === 'VOICE' ? 'FAILED' : 'NONE', asrError: options.asrFailed ? '识别不可用，录音仍保留，可手动填写' : null,
        error: null, analysis: null, comparisonStatus: 'NOT_AVAILABLE', comparison: null };
      detail.attempts.push(attempt); entry.mastery = 'IN_PROGRESS'; return ok(attempt);
    }
    if (path.startsWith('/api/question-book/attempts/')) {
      const id = path.split('/')[4], attempt = detail.attempts.find(a => a.id === id);
      if (!attempt) return fail('资源不存在或不可访问', 404);
      if (path.endsWith('/submit')) {
        const body = request.postDataJSON(); posts.push({ path, body }); submits++;
        if (options.failSubmitOnce && submits === 1) return fail('网络中断，请重新提交', 500);
        attempt.answer = body.answer; attempt.status = 'COMPLETED'; attempt.submittedAt = new Date().toISOString();
        attempt.provider = 'test'; attempt.model = 'model-v1'; attempt.ruleVersion = 'S5-evidence-v1'; attempt.analysis = analysis(95);
        attempt.analysis.content!.weaknesses = []; attempt.comparisonStatus = 'COMPLETED';
        attempt.comparison = { resolved: [{ point: '失败补偿', previousQuote: '', currentQuote: '通过重试补偿' }], remaining: [], note: '本次提供了实际补偿方式。' };
        entry.practiceCount++; entry.latestScore = 95;
        return ok({ ...attempt, status: 'PENDING' });
      }
      if (path.endsWith('/audio')) {
        if (method === 'POST') {
          uploadedBytes = request.postDataBuffer()?.byteLength ?? 0; attempt.audioStatus = 'SAVED'; attempt.audioDurationMs = 1500;
          attempt.asrStatus = 'COMPLETED'; attempt.originalTranscript = rawTranscript; return ok(attempt);
        }
        return route.fulfill({ contentType: 'audio/wav', body: wav() });
      }
      if (path.endsWith('/retry')) { attempt.asrStatus = 'COMPLETED'; attempt.originalTranscript = rawTranscript; attempt.asrError = null; return ok(null); }
      if (path.includes('/sources/')) return ok(source);
      if (method === 'DELETE') { detail.attempts = detail.attempts.filter(a => a.id !== id); return ok(null); }
      return ok(attempt);
    }
    return ok([]);
  });
  await mockAuthenticatedUser(page);
  return { entry, detail, posts, listQueries, uploadedBytes: () => uploadedBytes };
}

function wav() {
  const buffer = Buffer.alloc(44 + 3200); buffer.write('RIFF', 0); buffer.writeUInt32LE(36 + 3200, 4); buffer.write('WAVEfmt ', 8);
  buffer.writeUInt32LE(16, 16); buffer.writeUInt16LE(1, 20); buffer.writeUInt16LE(1, 22); buffer.writeUInt32LE(16000, 24);
  buffer.writeUInt32LE(32000, 28); buffer.writeUInt16LE(2, 32); buffer.writeUInt16LE(16, 34); buffer.write('data', 36); buffer.writeUInt32LE(3200, 40); return buffer;
}

test('复盘收藏后可进入独立题本，保留原题与问题组', async ({ page }) => {
  const state = await setup(page); await page.goto('/interviews/review/TEXT/session-1');
  await page.getByRole('button', { name: '收藏到题本' }).click();
  await page.getByRole('link', { name: '已收录，去单题练习' }).click();
  await expect(page.getByRole('heading', { name: state.entry.question, exact: true })).toBeVisible();
  await page.getByText('原面试问题组与回答上下文', { exact: true }).click();
  await expect(page.getByText('追问：失败后如何重试')).toBeVisible();
  expect(state.posts.find(p => p.path === '/api/question-book')?.body).toMatchObject({ kind: 'TEXT', sessionId: 'session-1', questionKey: '0', evaluationId: 'review-1' });
});

test('题本支持搜索筛选与个人自动收录设置', async ({ page }, testInfo) => {
  const state = await setup(page); await page.goto('/question-book');
  await expect(page.getByRole('heading', { name: '薄弱题本与重练' })).toBeVisible();
  await page.getByLabel('搜索题目').fill('缓存'); await page.getByText('更多筛选', { exact: true }).click(); await page.getByLabel('筛选薄弱原因').selectOption('关键点遗漏');
  await page.getByLabel('筛选问题类型').selectOption('BASIC');
  await expect.poll(() => state.listQueries.some(q => q.get('search') === '缓存' && q.get('reason') === '关键点遗漏' && q.get('type') === 'BASIC')).toBeTruthy();
  await page.getByText(/面试问答自动收录（/).click(); await page.getByLabel('开启面试问答自动收录').check(); await page.getByLabel('自动收录分数阈值').fill('50');
  await page.getByRole('button', { name: '保存收录设置' }).click();
  await expect.poll(() => state.posts.some(p => p.path.endsWith('/preferences') && p.body.autoCollect === true && p.body.scoreThreshold === 50)).toBeTruthy();
  await page.screenshot({ path: testInfo.outputPath('question-book.png'), fullPage: true });
});

test('文字重练保存新回答并展示比较，高分不自动变成已掌握', async ({ page }, testInfo) => {
  const state = await setup(page); await page.goto('/question-book/book-1');
  await page.getByRole('button', { name: '新建文字练习' }).click(); await page.getByLabel('本次练习回答').fill(newAnswer);
  await page.getByRole('button', { name: '提交本次练习' }).click();
  await expect(page.getByRole('heading', { name: '第 1 次练习 · 文字作答' })).toBeVisible();
  await expect(page.getByText('本次：“通过重试补偿”')).toBeVisible();
  await expect(page.getByLabel('掌握状态')).toHaveValue('IN_PROGRESS');
  expect(state.entry.practiceCount).toBe(1); expect(state.detail.original.answer).toBe(originalAnswer);
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.screenshot({ path: testInfo.outputPath('single-question-practice.png'), fullPage: true });
});

test('提交失败保留回答，重试使用同一练习且不重复计数', async ({ page }) => {
  const state = await setup(page, { failSubmitOnce: true }); await page.goto('/question-book/book-1');
  await page.getByRole('button', { name: '新建文字练习' }).click(); await page.getByLabel('本次练习回答').fill(newAnswer);
  await page.getByRole('button', { name: '提交本次练习' }).click(); await expect(page.getByRole('alert')).toHaveText('网络中断，请重新提交');
  await expect(page.getByLabel('本次练习回答')).toHaveValue(newAnswer); await page.getByRole('button', { name: '提交本次练习' }).click();
  await expect(page.getByRole('heading', { name: '第 1 次练习 · 文字作答' })).toBeVisible();
  expect(state.posts.filter(p => p.path.endsWith('/submit')).map(p => p.path)).toEqual(['/api/question-book/attempts/attempt-1/submit', '/api/question-book/attempts/attempt-1/submit']);
  expect(state.entry.practiceCount).toBe(1);
});

test('语音重练真实采集PCM并上传，校正转写不覆盖原始识别', async ({ page }) => {
  const state = await setup(page); await page.goto('/question-book/book-1'); await page.getByRole('button', { name: '新建语音练习' }).click();
  await page.getByTestId('voice-recorder-toggle').click(); await expect(page.getByText(/已录制 [1-9]/)).toBeVisible();
  await page.getByTestId('voice-recorder-toggle').click(); await page.getByRole('button', { name: '上传录音并识别' }).click();
  await expect(page.getByLabel('核对并确认本次转写')).toHaveValue(rawTranscript);
  await page.getByLabel('核对并确认本次转写').fill(newAnswer); await page.getByRole('button', { name: '提交本次练习' }).click();
  await expect(page.getByRole('heading', { name: '第 1 次练习 · 语音作答' })).toBeVisible();
  expect(state.uploadedBytes()).toBeGreaterThan(3200); expect(state.detail.attempts[0].originalTranscript).toBe(rawTranscript);
  expect(state.detail.attempts[0].answer).toBe(newAnswer);
});

test('语音识别失败时保留录音，可手动填写后提交', async ({ page }) => {
  const state = await setup(page, { asrFailed: true }); await page.goto('/question-book/book-1'); await page.getByRole('button', { name: '新建语音练习' }).click();
  await expect(page.getByText('识别不可用，录音仍保留，可手动填写')).toBeVisible();
  await expect(page.getByRole('button', { name: '播放练习录音' })).toBeVisible();
  await page.getByLabel('核对并确认本次转写').fill(newAnswer); await page.getByRole('button', { name: '提交本次练习' }).click();
  await expect(page.getByRole('heading', { name: '第 1 次练习 · 语音作答' })).toBeVisible();
  expect(state.detail.attempts[0].originalTranscript).toBeNull();
});

test('资料打开时重新校验，删除后不展示旧原文', async ({ page }) => {
  await setup(page, { sourceDeleted: true }); await page.goto('/question-book/book-1');
  await page.getByLabel('Redis学习笔记', { exact: true }).check(); await page.getByRole('button', { name: '查找学习资料' }).click();
  await page.getByRole('button', { name: /Redis学习笔记.*查看原文/ }).click();
  await expect(page.getByRole('region', { name: '题本学习资料原文' })).toContainText('资料已删除或已重新分块');
  await expect(page.getByText(excerpt, { exact: true })).toHaveCount(0);
});

test('原面试删除后仍能独立重练，移出题本需要确认', async ({ page }) => {
  await setup(page, { sourceGone: true }); await page.goto('/question-book/book-1');
  await expect(page.getByText('原面试记录已删除，题目快照和独立练习仍可使用。')).toBeVisible();
  await expect(page.getByRole('link', { name: '查看原面试复盘' })).toHaveCount(0);
  await page.getByRole('button', { name: '新建文字练习' }).click(); await expect(page.getByLabel('本次练习回答')).toBeVisible();
  await page.getByRole('button', { name: '移出题本', exact: true }).click(); await page.getByRole('button', { name: '确定移除' }).click();
  await expect(page).toHaveURL(/\/question-book$/); await expect(page.getByText('暂无匹配题目。', { exact: false })).toBeVisible();
});

test('跨账号地址被拒绝，不展示原题或练习', async ({ page }) => {
  await setup(page, { denied: true }); await page.goto('/question-book/book-1');
  await expect(page.getByRole('alert')).toHaveText('资源不存在或不可访问');
  await expect(page.getByText(originalAnswer, { exact: true })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '新建文字练习' })).toHaveCount(0);
});
