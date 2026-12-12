import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

const question = '请说明如何保证订单创建的幂等性。';
const answer = '我使用业务唯一键和数据库唯一索引处理重复请求。';

function wave() {
  const data = Buffer.alloc(32044);
  data.write('RIFF', 0); data.writeUInt32LE(data.length - 8, 4); data.write('WAVEfmt ', 8);
  data.writeUInt32LE(16, 16); data.writeUInt16LE(1, 20); data.writeUInt16LE(1, 22);
  data.writeUInt32LE(16000, 24); data.writeUInt32LE(32000, 28);
  data.writeUInt16LE(2, 32); data.writeUInt16LE(16, 34);
  data.write('data', 36); data.writeUInt32LE(32000, 40);
  return data;
}

async function setup(page: Page, options: { legacy?: boolean; failed?: boolean; forbidden?: boolean } = {}) {
  await mockAuthenticatedUser(page);
  let deleted = false;
  let retried = false;
  const requests: string[] = [];
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/') || path.startsWith('/api/auth/')) return route.fallback();
    const method = route.request().method();
    requests.push(`${method} ${path}`);
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (options.forbidden && path.includes('/recordings')) {
      return route.fulfill({ json: { code: 404, message: '资源不存在或不可访问', data: null } });
    }
    if (method === 'DELETE') {
      expect(route.request().headers()['x-csrf-token']).toBe('test-csrf');
      deleted = true;
      return ok(null);
    }
    if (path.endsWith('/retry')) { retried = true; return ok(null); }
    if (path.endsWith('/audio')) return route.fulfill({ contentType: 'audio/wav', body: wave() });
    if (path.endsWith('/recordings')) {
      const status = deleted ? 'DELETED' : options.failed && !retried ? 'FAILED' : 'SAVED';
      return ok({ legacy: Boolean(options.legacy), turns: options.legacy ? [] : [
        { id: 1, sequenceNum: 0, speaker: 'AI', submittedText: question, originalText: question,
          status: 'GENERATED', startedAt: '2026-12-09T16:00:00', archiveStatus: deleted ? 'DELETED' : 'NONE', clips: [],
          configSnapshot: '方向：Java 后端；难度：社招；模型：测试模型', playbackStatus: 'COMPLETED' },
        { id: 2, parentTurnId: 1, sequenceNum: 1, speaker: 'USER', originalText: '我使用唯一索引',
          submittedText: answer, status: 'SUBMITTED', startedAt: '2026-12-09T16:00:10', archiveStatus: status,
          clips: [{ id: 'clip-1', segmentIndex: 0, status, durationMs: 1000, retryable: status === 'FAILED',
            error: status === 'FAILED' ? '录音归档失败，请重试' : null }] },
        { id: 3, parentTurnId: 1, sequenceNum: 2, speaker: 'USER', originalText: '还有并发控制…',
          status: 'INTERRUPTED', startedAt: '2026-12-09T16:01:00', archiveStatus: deleted ? 'DELETED' : 'PARTIAL',
          error: '部分录音未保存', clips: [] },
      ] });
    }
    if (path.endsWith('/messages')) return ok([{ id: 1, aiGeneratedText: question, userRecognizedText: answer }]);
    if (path === '/api/voice-interview/sessions/42') return ok({ sessionId: 42, status: 'COMPLETED' });
    if (path.endsWith('/evaluation')) return ok({ evaluateStatus: 'FAILED', evaluateError: '模拟评估失败' });
    return ok([]);
  });
  return requests;
}

test('语音问答独立于评估，展示原始转写、断线片段并通过认证接口播放', async ({ page }, testInfo) => {
  const requests = await setup(page);
  await page.goto('/voice-interview/42/recordings');
  await expect(page.getByRole('heading', { name: '面试问答与录音' })).toBeVisible();
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await expect(page.getByText('已中断', { exact: true })).toBeVisible();
  await page.getByText('原始语音识别文本').click();
  await expect(page.getByText('我使用唯一索引', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '播放录音' }).click();
  const audio = page.getByLabel('面试录音播放器');
  await expect(audio).toHaveAttribute('src', /^blob:/);
  await expect.poll(() => audio.evaluate((node: HTMLAudioElement) => node.readyState)).toBeGreaterThan(0);
  expect(requests).toContain('GET /api/voice-interview/sessions/42/recordings/clip-1/audio');
  await page.screenshot({ path: testInfo.outputPath('s2-recordings.png'), fullPage: true });
  await page.reload();
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await page.getByRole('link', { name: '评估报告', exact: true }).click();
  await expect(page.getByText('评估报告生成失败')).toBeVisible();
  await page.getByRole('link', { name: '查看问答与录音' }).click();
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
});

test('删除录音有确认，保留文字且刷新后不再出现播放入口', async ({ page }) => {
  await setup(page);
  await page.goto('/voice-interview/42/recordings');
  await page.getByRole('button', { name: '删除录音', exact: true }).click();
  await expect(page.getByText('删除后无法恢复。问答文字和评估报告将保留。')).toBeVisible();
  await page.getByRole('button', { name: '取消', exact: true }).click();
  await expect(page.getByRole('button', { name: '播放录音' })).toBeVisible();
  await page.getByRole('button', { name: '删除录音', exact: true }).click();
  await page.getByRole('button', { name: '确定删除', exact: true }).click();
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '播放录音' })).toHaveCount(0);
  await page.reload();
  await expect(page.getByRole('button', { name: '播放录音' })).toHaveCount(0);
  await expect(page.getByText('录音已删除', { exact: true })).toHaveCount(3);
});

test('归档失败可重试，失败不影响查看文字', async ({ page }) => {
  await setup(page, { failed: true });
  await page.goto('/voice-interview/42/recordings');
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await expect(page.getByText('录音保存失败', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: '重新归档', exact: true }).click();
  await expect(page.getByRole('button', { name: '播放录音' })).toBeVisible();
});

test('旧记录无录音仍显示已有问答', async ({ page }) => {
  await setup(page, { legacy: true });
  await page.goto('/voice-interview/42/recordings');
  await expect(page.getByText('该记录未保存录音。以下为已有文字记录。')).toBeVisible();
  await expect(page.getByText(answer, { exact: false })).toBeVisible();
  await expect(page.getByRole('button', { name: '播放录音' })).toHaveCount(0);
});

test('无权访问时不展示原账号的问答和播放器', async ({ page }) => {
  await setup(page, { forbidden: true });
  await page.goto('/voice-interview/42/recordings');
  await expect(page.getByRole('alert')).toHaveText('资源不存在或不可访问');
  await expect(page.getByText(answer, { exact: true })).toHaveCount(0);
  await expect(page.getByLabel('面试录音播放器')).toHaveCount(0);
});

test('文字原始记录独立展示提交、跳过和未作答状态及追问关联', async ({ page }) => {
  await setup(page);
  await page.route('**/api/interview/sessions/text-1/details', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { id: 1, sessionId: 'text-1', totalQuestions: 3,
      status: 'COMPLETED', evaluateStatus: 'FAILED', overallScore: null, overallFeedback: null,
      questions: [], answers: [], strengths: [], improvements: [], referenceAnswers: [] },
  } }));
  await page.route('**/api/interview/sessions/text-1/timeline', route => route.fulfill({ json: {
    code: 200, message: 'success', data: { sessionId: 'text-1', configSnapshot: '方向：Java 后端', questions: [
      { questionIndex: 0, question, answer, status: 'SUBMITTED', submittedAt: '2026-12-09T16:00:00' },
      { questionIndex: 1, parentQuestionIndex: 0, followUp: true, question: '并发时如何处理？', status: 'SKIPPED' },
      { questionIndex: 2, question: '最后一道题', status: 'UNANSWERED' },
    ] },
  } }));
  await page.goto('/interviews/text-1');
  await page.getByText('查看完整对话证据与时间线', { exact: true }).click();
  await page.getByText('原始问答记录', { exact: true }).click();
  await expect(page.getByText(answer, { exact: true })).toBeVisible();
  await expect(page.getByText(/第 2 题 · 追问 · 已跳过/)).toBeVisible();
  await expect(page.getByText(/第 3 题 · 未作答/)).toBeVisible();
  await page.getByRole('link', { name: '查看主问题', exact: true }).click();
  await expect(page).toHaveURL(/#text-question-0$/);
});
