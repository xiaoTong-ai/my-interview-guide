import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

async function setup(page: Page, options: { denyDevices?: boolean; failUpload?: boolean; denied?: boolean } = {}) {
  await page.route('https://cdn.jsdelivr.net/**', route => route.abort());
  await page.addInitScript(({ denyDevices }) => {
    history.replaceState({ usr: { voiceSessionId: 42, videoMode: true }, key: 'video-test', idx: 0 }, '');
    if (denyDevices) navigator.mediaDevices.getUserMedia = async () => { throw new DOMException('摄像头权限被拒绝', 'NotAllowedError'); };
    window.vad = { MicVAD: { new: async () => ({ start: async () => undefined, pause: () => undefined, destroy: () => undefined }) } };
    class Socket extends EventTarget {
      static CONNECTING = 0; static OPEN = 1; static CLOSING = 2; static CLOSED = 3;
      readyState = 0;
      onopen: ((event: Event) => void) | null = null;
      onmessage: ((event: MessageEvent) => void) | null = null;
      onclose: ((event: CloseEvent) => void) | null = null;
      constructor(_url: string) {
        super(); setTimeout(() => { this.readyState = 1; this.onopen?.(new Event('open')); this.receive({ type: 'control', action: 'asr_ready' }); }, 20);
      }
      receive(value: unknown) { this.onmessage?.(new MessageEvent('message', { data: JSON.stringify(value) })); }
      send(raw: string) {
        const value = JSON.parse(raw);
        if (value.type === 'audio') this.receive({ type: 'subtitle', text: '先更新数据库，再删除缓存。', isFinal: false });
      }
      close() { this.readyState = 3; this.onclose?.({ code: 1000, wasClean: true } as CloseEvent); }
    }
    window.WebSocket = Socket as unknown as typeof WebSocket;
  }, { denyDevices: options.denyDevices ?? false });
  let state = 'PAUSED', uploads = 0, failUpload = options.failUpload ?? false, deleted = false;
  const segments: Record<string, unknown>[] = [];
  const creations: Record<string, unknown>[] = [];
  let video: Buffer | undefined;
  const question = { id: 'q1', rootQuestionId: null, triggerQuestionId: null, sequenceNum: 0, mainNumber: 1, followUpRound: 0,
    question: '解释缓存一致性', category: '技术', answer: '先更新数据库，再删除缓存。', status: 'PENDING', style: 'STANDARD',
    decisionType: null, evidence: null, reason: null, provider: 'test', ruleVersion: 'v1', createdAt: '2026-12-10T01:00:00Z', submittedAt: null };
  const dynamic = () => ({ id: 'dyn', voiceSessionId: 42, state, style: 'STANDARD', skillId: 'java-backend', difficulty: 'mid', revision: 0,
    mainNumber: 1, mainTotal: 3, maxFollowUps: 2, remainingSeconds: 900, graceSeconds: 0, error: null, currentQuestionId: 'q1', questions: [question], events: [] });
  await page.route('**/api/**', async route => {
    const req = route.request(), path = new URL(req.url()).pathname;
    if (!path.startsWith('/api/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path === '/api/voice-interview/sessions/42') return ok({ sessionId: 42, mediaMode: 'VIDEO', roleType: 'java-backend', skillId: 'java-backend', currentPhase: 'TECH', status: state === 'COMPLETED' ? 'COMPLETED' : 'PAUSED', plannedDuration: 15 });
    if (path === '/api/interview/skills') return ok([{ id: 'backend', name: '后端开发', categories: [] }, { id: 'java-backend', name: 'Java 后端', categories: [] }]);
    if (path.endsWith('/recordings')) return ok({ legacy: false, turns: [] });
    if (path.startsWith('/api/dynamic-interviews')) {
      if (path === '/api/dynamic-interviews' && req.method() === 'POST') creations.push(req.postDataJSON());
      if (path.endsWith('/control')) { state = req.postDataJSON().action === 'RESUME' ? 'ACTIVE' : 'PAUSED'; }
      return ok(dynamic());
    }
    if (path.includes('/video')) {
      if (options.denied) return route.fulfill({ json: { code: 404, message: '资源不存在或不可访问', data: null } });
      if (path.endsWith('/video')) {
        if (req.method() === 'POST') { const body = req.postDataJSON(); if (!segments.some(s => s.id === body.id)) segments.push({ ...body, question: question.question, status: 'AWAITING_UPLOAD', createdAt: new Date().toISOString() }); return ok(body.id); }
        if (req.method() === 'DELETE') { deleted = true; segments.forEach(s => { s.status = 'DELETE_PENDING'; }); return ok(null); }
        return ok({ video: true, mediaDeleted: deleted, retentionDays: 30, segments });
      }
      if (path.endsWith('/upload')) {
        uploads++;
        if (failUpload) return route.fulfill({ json: { code: 503, message: '模拟断网，片段待补传', data: null } });
        const body = req.postDataBuffer()!;
        video = body.subarray(body.indexOf('\r\n\r\n') + 4, body.lastIndexOf('\r\n--'));
        const id = path.split('/').at(-2); segments.find(s => s.id === id)!.status = 'SAVED'; return ok(null);
      }
      if (path.endsWith('/media')) return route.fulfill({ contentType: 'video/webm', body: video ?? Buffer.alloc(0) });
      return ok(null);
    }
    return ok([]);
  });
  await mockAuthenticatedUser(page);
  return { segments, creations, video: () => video, uploads: () => uploads, restore: () => { failUpload = false; }, end: () => { state = 'COMPLETED'; } };
}

async function enter(page: Page) {
  await page.goto('/voice-interview');
  await page.getByRole('button', { name: '检测 / 应用设备' }).click();
  await page.getByRole('button', { name: '播放测试音' }).click();
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeEnabled();
  await page.getByRole('button', { name: '已检查设备，确认开始' }).click();
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
}

test('视频配置入口创建 VIDEO 会话并进入设备确认', async ({ page }) => {
  const result = await setup(page); await page.goto('/interview-hub');
  await page.getByRole('button', { name: '视频面试', exact: false }).click();
  await expect(page.getByLabel('初始面试官风格')).toBeVisible();
  await page.getByRole('button', { name: '开始视频面试' }).click();
  await expect(page.locator('h1').filter({ hasText: '视频模拟面试' })).toBeVisible();
  expect(result.creations[0].kind).toBe('VIDEO');
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeDisabled();
});

test('视频面试需确认设备，权限拒绝时提供切换入口', async ({ page }) => {
  await setup(page, { denyDevices: true }); await page.goto('/voice-interview');
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeDisabled();
  await page.getByRole('button', { name: '检测 / 应用设备' }).click();
  await expect(page.getByRole('alert')).toContainText('摄像头权限被拒绝');
  await expect(page.getByRole('link', { name: '返回配置，切换语音或文字' })).toBeVisible();
});

test('真实摄像头与音轨录制，按题上传，可播放并定位文字', async ({ page }, testInfo) => {
  const result = await setup(page); await enter(page);
  await page.getByTestId('voice-recorder-toggle').click();
  await expect(page.getByRole('status')).toContainText('正在录制回答');
  await page.screenshot({ path: testInfo.outputPath('video-interview.png'), fullPage: true });
  await page.waitForTimeout(1400);
  await page.getByTestId('voice-recorder-toggle').click();
  await expect.poll(() => result.segments.filter(s => s.status === 'SAVED').length).toBeGreaterThan(0);
  expect(result.video()!.includes(Buffer.from('webm'))).toBeTruthy();
  expect(result.video()!.includes(Buffer.from('OpusHead'))).toBeTruthy();
  expect(result.segments[0].questionId).toBe('q1');
  await page.getByRole('link', { name: '查看已确认视频' }).click();
  await page.getByRole('button', { name: '播放本题视频片段' }).first().click();
  await expect.poll(() => page.getByLabel('回答视频').first().evaluate((node: HTMLVideoElement) => node.videoWidth)).toBeGreaterThan(0);
  await page.getByRole('link', { name: '定位本题文字' }).click(); await expect(page.locator('#video-caption-q1')).toContainText('先更新数据库');
  await page.screenshot({ path: testInfo.outputPath('video-replay.png'), fullPage: true });
});

test('上传失败保留本地片段，刷新后补传使用原编号', async ({ page }) => {
  const result = await setup(page, { failUpload: true }); await enter(page);
  await page.getByTestId('voice-recorder-toggle').click(); await page.waitForTimeout(1000); await page.getByTestId('voice-recorder-toggle').click();
  await expect.poll(() => result.uploads()).toBeGreaterThan(0);
  const id = result.segments[0].id; await page.reload();
  await expect(page.getByRole('button', { name: /补传上次保留的/ })).toBeVisible();
  result.restore(); await page.getByRole('button', { name: /补传上次保留的/ }).click();
  await expect.poll(() => result.segments[0].status).toBe('SAVED');
  expect(result.segments).toHaveLength(1); expect(result.segments[0].id).toBe(id);
});

test('关闭摄像头会标记片段，暂停后停止录制', async ({ page }) => {
  const result = await setup(page); await enter(page);
  await page.getByRole('button', { name: '关闭摄像头', exact: true }).click();
  await page.getByTestId('voice-recorder-toggle').click(); await page.waitForTimeout(1000);
  await page.getByRole('button', { name: '暂停', exact: true }).click();
  await expect.poll(() => result.segments.length).toBeGreaterThan(0);
  expect(result.segments[0].cameraEnabled).toBe(false);
  await expect(page.getByRole('status')).toContainText('未录制');
});

test('其他账号访问视频接口时不展示片段', async ({ page }) => {
  await setup(page, { denied: true }); await page.goto('/voice-interview/42/recordings');
  await expect(page.getByRole('alert')).toContainText('资源不存在或不可访问');
  await expect(page.getByRole('button', { name: '播放本题视频片段' })).toHaveCount(0);
});

test('断网停止录制，删除视频需要确认且保留题目文字', async ({ page }) => {
  const result = await setup(page); await enter(page);
  await page.getByTestId('voice-recorder-toggle').click(); await page.waitForTimeout(1000);
  await page.evaluate(() => window.dispatchEvent(new Event('offline')));
  await expect(page.getByRole('status')).toContainText('未录制');
  await expect.poll(() => result.segments.filter(s => s.status === 'SAVED').length).toBeGreaterThan(0);
  result.end(); await page.getByRole('link', { name: '查看已确认视频' }).click();
  await page.getByRole('button', { name: '删除本场视频' }).click();
  await page.getByRole('button', { name: '确定删除', exact: true }).click();
  await expect(page.getByText('视频访问已撤销，后台清理中；问答文字与复盘仍保留。')).toBeVisible();
  await expect(page.getByRole('button', { name: '播放本题视频片段' })).toHaveCount(0);
});


test('同屏布局切换保留采集流，设备确认后收起检测，手机记录可展开', async ({ page }, info) => {
  await setup(page);
  await enter(page);
  const preview = page.getByLabel('摄像头预览', { exact: true });
  const streamId = await preview.evaluate((video: HTMLVideoElement) => (video.srcObject as MediaStream).id);
  await expect(page.getByRole('button', { name: '检测 / 应用设备', exact: true })).toHaveCount(0);
  await expect(page.locator('.video-stage-screens')).toHaveClass(/is-pip/);
  await page.getByRole('button', { name: '切换并排视图', exact: true }).click();
  await expect(page.locator('.video-stage-screens')).not.toHaveClass(/is-pip/);
  expect(await preview.evaluate((video: HTMLVideoElement) => (video.srcObject as MediaStream).id)).toBe(streamId);
  await page.getByRole('button', { name: '切换画中画', exact: true }).click();
  await expect(page.locator('.video-stage-screens')).toHaveClass(/is-pip/);
  await page.getByRole('button', { name: '设备设置', exact: true }).click();
  await expect(page.getByRole('button', { name: '检测 / 应用设备', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '已检查设备，确认开始', exact: true }).click();
  await page.screenshot({ path: info.outputPath('video-workspace-desktop.png'), fullPage: true });
  await page.setViewportSize({ width: 390, height: 844 });
  await expect(page.locator('.video-room-record')).toBeHidden();
  await page.getByRole('button', { name: '对话记录', exact: true }).click();
  await expect(page.locator('.video-room-record')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: info.outputPath('video-workspace-mobile.png'), fullPage: true });
});
