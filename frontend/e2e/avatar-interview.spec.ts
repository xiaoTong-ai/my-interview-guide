import { expect, test, type Page } from '@playwright/test';
import { mockAuthenticatedUser } from './helpers/auth';

function wav(seconds = 3) {
  const size = Math.floor(24000 * seconds), buffer = Buffer.alloc(44 + size * 2);
  buffer.write('RIFF'); buffer.writeUInt32LE(buffer.length - 8, 4); buffer.write('WAVEfmt ', 8);
  buffer.writeUInt32LE(16, 16); buffer.writeUInt16LE(1, 20); buffer.writeUInt16LE(1, 22);
  buffer.writeUInt32LE(24000, 24); buffer.writeUInt32LE(48000, 28); buffer.writeUInt16LE(2, 32);
  buffer.writeUInt16LE(16, 34); buffer.write('data', 36); buffer.writeUInt32LE(size * 2, 40);
  for (let i = 0; i < size; i++) buffer.writeInt16LE(Math.round(Math.sin(i * Math.PI * 880 / 24000) * 12000), 44 + i * 2);
  return buffer.toString('base64');
}
async function receive(page: Page, message: unknown) {
  await page.evaluate(value => (window as unknown as { __avatarReceive: (value: unknown) => void }).__avatarReceive(value), message);
}
async function setup(page: Page, video = false, renderer = false, failRenderer = false, failAudio = false, holdFrame = false) {
  if (renderer) await page.addInitScript(hold => {
    const target = window as unknown as { __rendererEvents: EventTarget; __rendererContext: AudioContext; __rendererGain: GainNode; __releaseRendererFrame?: () => void };
    class Events extends EventTarget {
      static CLOSED = 2; readyState = 1; onerror: (() => void) | null = null;
      constructor() { super(); target.__rendererEvents = this; }
      close() { this.readyState = 2; }
    }
    window.EventSource = Events as unknown as typeof EventSource;
    class Peer extends EventTarget {
      iceGatheringState = 'complete'; connectionState = 'new';
      localDescription: RTCSessionDescriptionInit | null = null;
      ontrack: ((event: { track: MediaStreamTrack }) => void) | null = null;
      onconnectionstatechange: (() => void) | null = null;
      tracks: MediaStreamTrack[] = [];
      addTransceiver() { return {}; }
      async createOffer() { return { type: 'offer', sdp: 'v=0' }; }
      async setLocalDescription(value: RTCSessionDescriptionInit) { this.localDescription = value; }
      async setRemoteDescription() {
        const canvas = document.createElement('canvas'); canvas.width = 360; canvas.height = 360;
        const ctx = canvas.getContext('2d')!; ctx.fillStyle = '#253845'; ctx.fillRect(0, 0, 360, 360);
        ctx.fillStyle = '#d8c0a8'; ctx.fillRect(120, 90, 80, 120);
        const video = canvas.captureStream(10).getVideoTracks()[0];
        const audio = new AudioContext(); target.__rendererContext = audio; const destination = audio.createMediaStreamDestination();
        const oscillator = audio.createOscillator(); oscillator.frequency.value = 220;
        const gain = audio.createGain(); target.__rendererGain = gain; gain.gain.value = .1; oscillator.connect(gain); gain.connect(destination); oscillator.start(); void audio.resume();
        this.tracks = [video, destination.stream.getAudioTracks()[0]];
        const deliver = () => this.tracks.forEach(track => this.ontrack?.({ track }));
        if (hold) target.__releaseRendererFrame = deliver; else deliver();
        this.connectionState = 'connected'; this.onconnectionstatechange?.(); this.dispatchEvent(new Event('connectionstatechange'));
      }
      getReceivers() { return this.tracks.map(track => ({ track })); }
      close() { this.connectionState = 'closed'; this.tracks.forEach(track => track.stop()); queueMicrotask(() => this.onconnectionstatechange?.()); }
    }
    window.RTCPeerConnection = Peer as unknown as typeof RTCPeerConnection;
  }, holdFrame);
  await page.addInitScript(() => {
    const target = window as unknown as { __avatarReceive: (value: unknown) => void; __avatarSent: unknown[]; __avatarConnections?: string[] };
    sessionStorage.setItem('avatar-test-start', 'true');
    if (location.pathname === '/voice-interview') history.replaceState({ usr: { voiceSessionId: 42 } }, '', location.href);
    class Socket {
      static OPEN = 1; static CLOSED = 3;
      readyState = 1; onopen?: () => void; onmessage?: (value: MessageEvent) => void; onclose?: (value: unknown) => void;
      constructor(url: string) { (target.__avatarConnections ??= []).push(url); target.__avatarReceive = value => this.onmessage?.(new MessageEvent('message', { data: JSON.stringify(value) })); setTimeout(() => { this.onopen?.(); target.__avatarReceive({ type: 'control', action: 'asr_ready' }); }, 20); }
      send(data: string) { (target.__avatarSent ??= []).push(JSON.parse(data)); }
      close() { this.readyState = 3; this.onclose?.({ code: 1000, wasClean: true }); }
    }
    window.WebSocket = Socket as unknown as typeof WebSocket;
    window.vad = { MicVAD: { new: async () => ({ start: async () => {}, pause: () => {}, destroy: () => {} }) } };
  });
  let state = video ? 'PAUSED' : 'ACTIVE', questionId = 'q1';
  let avatar = { enabled: true, character: 'nova', voice: 'default' };
  const mediaCalls: { path: string; body: Buffer | null }[] = [];
  const events: Record<string, unknown>[] = [], creations: Record<string, unknown>[] = [];
  const question = (id: string) => ({ id, question: id === 'q1' ? '解释缓存一致性' : '解释事务隔离', sequenceNum: 0, mainNumber: 1, followUpRound: 0, status: 'PENDING', answer: null });
  const dynamic = () => ({ id: 'dyn', voiceSessionId: 42, skillId: 'java-backend', state, revision: 0, style: 'STANDARD',
    mainNumber: 1, mainTotal: 3, maxFollowUps: 2, remainingSeconds: 900, currentQuestionId: questionId, questions: [question(questionId)], events: [] });
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname, method = route.request().method();
    if (!path.startsWith('/api/')) return route.fallback();
    const ok = (data: unknown) => route.fulfill({ json: { code: 200, message: 'success', data } });
    if (path.includes('/avatar/renderer')) {
      mediaCalls.push({ path, body: route.request().postDataBuffer() });
      if (path.endsWith('/renderer')) {
        if (method === 'GET') return ok({ enabled: renderer, model: 'quicktalk', message: renderer ? '可连接真人视频' : '真人视频未启用' });
        if (failRenderer) return route.fulfill({ json: { code: 503, message: '真人数字人连接失败，模型未就绪', data: null } });
        return ok('aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa');
      }
      if (path.endsWith('/audio') && failAudio) return route.fulfill({ json: { code: 503, message: '人物渲染失败', data: null } });
      if (path.endsWith('/ice')) return ok({ iceServers: [] });
      if (path.endsWith('/offer')) return ok({ type: 'answer', sdp: 'v=0' });
      return ok(null);
    }
    if (path === '/api/avatars') return ok({ enabled: true, characters: [{ id: 'nova', label: '星澜', voice: 'Cherry', voiceLabel: '自然亲和女声' }, { id: 'atlas', label: '远山', voice: 'Ethan', voiceLabel: '清晰自然男声' }], voices: [{ id: 'default', label: '平台默认音色' }, { id: 'Cherry', label: 'Cherry' }] });
    if (path === '/api/interview/skills') return ok([{ id: 'backend', name: '后端开发', categories: [] }, { id: 'java-backend', name: 'Java 后端', categories: [] }]);
    if (path === '/api/voice-interview/sessions' && method === 'POST') { const body = route.request().postDataJSON(); creations.push(body); avatar = body.avatar; }
    if (path === '/api/voice-interview/sessions/42' || path === '/api/voice-interview/sessions' && method === 'POST') return ok({ sessionId: 42, avatar, mediaMode: video ? 'VIDEO' : 'VOICE', skillId: 'java-backend', roleType: 'java-backend', currentPhase: 'TECH', status: 'IN_PROGRESS' });
    if (path.endsWith('/avatar/events')) {
      if (method === 'POST') { const event = route.request().postDataJSON(); if (!events.some(e => e.id === event.id)) events.push({ ...event, text: '解释缓存一致性', receivedAt: new Date().toISOString() }); return ok(null); }
      return ok(events);
    }
    if (path.endsWith('/avatar')) { if (method === 'PUT') avatar = route.request().postDataJSON(); return ok(avatar); }
    if (path.startsWith('/api/dynamic-interviews')) {
      if (path === '/api/dynamic-interviews' && method === 'POST') { const body = route.request().postDataJSON(); creations.push(body); avatar = body.avatar; }
      if (path.endsWith('/control')) {
        const action = route.request().postDataJSON().action;
        if (action === 'PAUSE') state = 'PAUSED';
        if (action === 'RESUME') state = 'ACTIVE';
        if (action === 'SKIP') questionId = 'q2';
      }
      return ok(dynamic());
    }
    if (path.endsWith('/recordings')) return ok({ legacy: false, turns: [] });
    if (path.endsWith('/video')) return ok({ video, segments: [], mediaDeleted: false });
    return ok([]);
  });
  await mockAuthenticatedUser(page);
  return { events, creations, mediaCalls, setQuestion: () => { questionId = 'q2'; } };
}
async function enter(page: Page) {
  await page.goto('/voice-interview');
  await expect(page.getByRole('region', { name: '动态面试控制' })).toBeVisible();
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
  await page.getByRole('heading', { name: '语音模拟面试', exact: true }).click();
}
async function play(page: Page, turnId = 1, seconds = 3) {
  await receive(page, { type: 'text', turnId, questionId: 'q1', content: '解释缓存一致性', final: true });
  await receive(page, { type: 'audio', turnId, questionId: 'q1', data: wav(seconds), text: '解释缓存一致性' });
}

test('人物初始化期间切换播报轮次不会卡住连接状态', async ({ page }) => {
  await setup(page, false, true); await enter(page);
  let release!: () => void, waiting = false;
  const gate = new Promise<void>(resolve => { release = resolve; });
  await page.route('**/avatar/renderer/*/start', async route => {
    waiting = true; await gate; await route.fulfill({ json: { code: 200, message: 'success', data: null } });
  });
  try {
    await page.getByRole('button', { name: '连接真人数字人' }).click();
    await expect.poll(() => waiting).toBeTruthy();
    await play(page, 1, .1);
    await receive(page, { type: 'text', turnId: 2, questionId: 'q1', content: '解释事务隔离', final: true });
    release();
    await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
  } finally { release(); }
});

for (const phase of ['create', 'initialize']) {
  test(`取消人物${phase === 'create' ? '创建' : '初始化'}后清理迟到连接并允许重试`, async ({ page }) => {
    const result = await setup(page, false, true); await enter(page);
    let release!: () => void, waiting = false;
    const gate = new Promise<void>(resolve => { release = resolve; });
    const pattern = phase === 'create' ? '**/avatar/renderer' : '**/avatar/renderer/*/start';
    await page.route(pattern, async route => {
      if (route.request().method() !== 'POST' || waiting) return route.fallback();
      waiting = true; await gate;
      await route.fulfill({ json: { code: 200, message: 'success', data: phase === 'create' ? 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' : null } });
    });
    try {
      await page.getByRole('button', { name: '连接真人数字人' }).click();
      await expect.poll(() => waiting).toBeTruthy();
      await page.getByRole('button', { name: '取消连接', exact: true }).click();
      await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
      release();
      await expect.poll(() => result.mediaCalls.some(call => call.path.endsWith('/aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'))).toBeTruthy();
      await expect(page.getByText('本地轻量形象', { exact: true })).toBeVisible();
      await page.getByRole('button', { name: '连接真人数字人' }).click();
      await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
    } finally { release(); }
  });
}

test('选择形象自动匹配音色，并提交到会话配置', async ({ page }) => {
  const result = await setup(page); await page.goto('/interview-hub');
  await page.getByRole('button', { name: '语音面试', exact: false }).click();
  await page.getByLabel('启用数字人面试官').check();
  await page.getByRole('button', { name: /选择远山/ }).click(); await expect(page.getByText('配套音色：清晰自然男声')).toBeVisible();
  await page.getByRole('button', { name: '开始语音面试' }).click();
  await expect(page.getByRole('img', { name: '远山数字人' })).toBeVisible();
  expect(result.creations[0].avatar).toEqual({ enabled: true, character: 'atlas', voice: 'Ethan' });
});
test('等待 TTS 时不动嘴，真实音频播放驱动口型，打断后拒绝迟到音频', async ({ page }, info) => {
  const result = await setup(page); await enter(page);
  const panel = page.getByRole('region', { name: '数字人面试官' });
  await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
  await expect(panel).toHaveAttribute('data-state', 'THINKING');
  await expect(page.getByTestId('avatar-mouth')).toHaveAttribute('ry', '2');
  await play(page);
  await expect(panel).toHaveAttribute('data-state', 'ASKING');
  await expect.poll(() => page.getByTestId('avatar-mouth').getAttribute('ry').then(Number)).toBeGreaterThan(3);
  await page.screenshot({ path: info.outputPath('avatar-speaking.png'), fullPage: true });
  await page.evaluate(() => {
    let started = 0;
    const target = window as unknown as { __avatarStopLatency: number };
    document.addEventListener('click', event => { if ((event.target as Element).closest('button')?.textContent === '停止播报') started = performance.now(); }, true);
    const observer = new MutationObserver(() => {
      if (started && document.querySelector('[aria-label="数字人面试官"]')?.getAttribute('data-state') === 'IDLE'
          && document.querySelector('[data-testid="avatar-mouth"]')?.getAttribute('ry') === '2') {
        target.__avatarStopLatency = performance.now() - started; observer.disconnect();
      }
    });
    observer.observe(document.body, { attributes: true, childList: true, subtree: true });
  });
  const stoppedAt = Date.now(); await page.getByRole('button', { name: '停止播报' }).click();
  await expect(panel).toHaveAttribute('data-state', 'IDLE'); expect(Date.now() - stoppedAt).toBeLessThan(1000);
  await expect(page.getByTestId('avatar-mouth')).toHaveAttribute('ry', '2');
  await expect.poll(() => page.evaluate(() => (window as unknown as { __avatarStopLatency: number }).__avatarStopLatency)).toBeLessThan(200);
  await play(page, 1); await page.waitForTimeout(250); await expect(panel).toHaveAttribute('data-state', 'IDLE');
  await expect.poll(() => result.events.some(e => e.status === 'INTERRUPTED')).toBeTruthy();
});
test('暂停和换题停止播放，旧题迟到内容不续播', async ({ page }) => {
  await setup(page); await enter(page); await play(page);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await page.getByRole('button', { name: '暂停', exact: true }).click();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'PAUSED');
  await play(page, 1); await page.getByRole('button', { name: '恢复面试', exact: true }).click();
  await page.getByRole('button', { name: '下一主问题', exact: true }).click();
  await page.getByRole('button', { name: '确定', exact: true }).click();
  await play(page, 99); await page.waitForTimeout(250);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
});
test('形象资源加载失败自动降级且仍能作答保存', async ({ page }) => {
  await setup(page); await page.route('**/assets/AvatarFigure-*.js', route => route.abort());
  await page.route('**/src/components/AvatarFigure.tsx', route => route.abort());
  await enter(page); await expect(page.getByText('数字人暂不可用，已切换头像，可继续面试')).toBeVisible();
  await receive(page, { type: 'subtitle', text: '先更新数据库再删除缓存', isFinal: false });
  await expect(page.getByTestId('voice-submit-answer')).toBeEnabled(); await page.getByTestId('voice-submit-answer').click();
  await expect.poll(() => page.evaluate(() => JSON.stringify((window as unknown as { __avatarSent: unknown[] }).__avatarSent))).toContain('submit');
});
test('关闭立即恢复普通界面并持久化，刷新仍关闭', async ({ page }) => {
  await setup(page); await enter(page); await page.getByRole('button', { name: '关闭数字人' }).click();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveCount(0);
  await page.reload(); await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveCount(0);
});
test('实际播放完成才记录完成，历史页展示文本和片段状态', async ({ page }) => {
  const result = await setup(page); await enter(page); await play(page, 1, 0.5);
  await expect.poll(() => result.events.some(e => e.status === 'COMPLETED')).toBeTruthy();
  expect(result.events.some(e => e.status === 'STARTED')).toBeTruthy();
  await page.goto('/voice-interview/42/recordings'); await page.getByText('面试官播放过程记录', { exact: true }).click();
  await expect(page.getByText('播放结束', { exact: true })).toBeVisible();
  await expect(page.locator('details[open]').getByText('解释缓存一致性', { exact: true }).first()).toBeVisible();
});
test('视频自动连接真人，首帧就绪后确认设备才启动问答', async ({ page }, info) => {
  await page.context().grantPermissions(['camera', 'microphone']);
  await setup(page, true, true); await page.goto('/voice-interview');
  await page.getByRole('button', { name: '检测 / 应用设备' }).click();
  await page.getByRole('button', { name: '播放测试音' }).click();
  await page.getByRole('button', { name: '已检查设备，确认开始' }).click();
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toBeVisible();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeHidden();
  await expect(page.getByLabel('OpenTalking 真人数字人')).toBeVisible();
  await expect(page.getByTestId('avatar-figure')).toHaveCount(0);
  await page.screenshot({ path: info.outputPath('automatic-avatar-desktop.png'), fullPage: true });
  await expect(page.getByRole('button', { name: /切换画中画|切换并排视图/ })).toHaveCount(0);
  for (const width of [1280, 390]) {
    await page.setViewportSize({ width, height: 844 });
    await expect(page.getByLabel('OpenTalking 真人数字人')).toHaveCSS('object-fit', 'contain');
    const avatar = await page.locator('.avatar-viewport').boundingBox();
    const self = await page.locator('.video-self-viewport').boundingBox();
    expect(Math.abs(avatar!.width - avatar!.height)).toBeLessThan(1);
    expect(Math.abs(avatar!.y - self!.y)).toBeLessThan(1);
    expect(Math.abs(avatar!.height - self!.height)).toBeLessThan(1);
    expect(avatar!.x + avatar!.width).toBeLessThan(self!.x);
    const screen = await page.locator('.video-stage-screens').boundingBox();
    const toolbar = await page.locator('.video-stage-details').boundingBox();
    const dock = await page.locator('.video-room-controls').boundingBox();
    expect(screen!.y + screen!.height).toBeLessThanOrEqual(toolbar!.y + 1);
    expect(toolbar!.y + toolbar!.height).toBeLessThanOrEqual(dock!.y + 1);
  }
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await page.screenshot({ path: info.outputPath('automatic-avatar-mobile.png'), fullPage: true });
  await play(page, 1, 0.5);
  await expect(page.getByRole('status').filter({ hasText: '未录制' })).toBeVisible();
});

test('分块语音按顺序实际播放，保存各片段事件且结束后停止发声', async ({ page }) => {
  const result = await setup(page); await enter(page);
  await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
  await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(0.7), index: 0, isLast: false });
  await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(0.5), index: 1, isLast: true });
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await expect.poll(() => result.events.filter(e => e.status === 'STARTED').map(e => e.fragmentIndex)).toEqual([0, 1]);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
  await expect(page.getByTestId('avatar-mouth')).toHaveAttribute('ry', '2');
});

test('音频解码失败显示文字并记录失败，不伪造播放开始或完成', async ({ page }) => {
  const result = await setup(page); await enter(page);
  await receive(page, { type: 'audio', turnId: 1, questionId: 'q1', data: 'aW52YWxpZA==', text: '解释缓存一致性' });
  await expect.poll(() => result.events.some(e => e.status === 'FAILED')).toBeTruthy();
  expect(result.events.some(e => e.status === 'STARTED' || e.status === 'COMPLETED')).toBeFalsy();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
});

test('形象资源超过五秒未加载时降级，不阻断面试连接', async ({ page }) => {
  await setup(page);
  await page.route('**/assets/AvatarFigure-*.js', async route => {
    await new Promise(resolve => setTimeout(resolve, 5500)); await route.abort().catch(() => {});
  });
  await page.route('**/src/components/AvatarFigure.tsx', async route => {
    await new Promise(resolve => setTimeout(resolve, 5500)); await route.abort().catch(() => {});
  });
  await enter(page);
  await expect(page.getByText('数字人暂不可用，已切换头像，可继续面试')).toBeVisible({ timeout: 7000 });
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
});

test('新题播报先于进度刷新到达，迟到旧题不会误停新题', async ({ page }) => {
  const result = await setup(page); await enter(page);
  await play(page, 1, 0.2);
  await expect.poll(() => result.events.some(e => e.status === 'COMPLETED')).toBeTruthy();
  result.setQuestion();
  await receive(page, { type: 'text', turnId: 2, questionId: 'q2', content: '解释事务隔离', final: true });
  await receive(page, { type: 'audio', turnId: 2, questionId: 'q2', data: wav(5), text: '解释事务隔离' });
  await play(page, 1, 0.2);
  await page.waitForTimeout(2300);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await expect(page.getByTestId('voice-current-ai-text')).toHaveText('解释事务隔离');
});


test('本地面试官使用独立半身形象与思考姿态', async ({ page }, info) => {
  await setup(page); await enter(page);
  await expect(page.getByText('本地轻量形象', { exact: true })).toBeVisible();
  await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
  await expect(page.getByTestId('avatar-figure')).toHaveAttribute('data-expression', 'THINKING'.toLowerCase());
  await page.screenshot({ path: info.outputPath('avatar-studio-v2.png'), fullPage: true });
});

test('真人视频协议接入复用原始 WAV，不同时播放本地语音', async ({ page }) => {
  const result = await setup(page, false, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
  expect(result.mediaCalls.findIndex(call => call.path.endsWith('/start')))
    .toBeLessThan(result.mediaCalls.findIndex(call => call.path.endsWith('/offer')));
  await expect.poll(() => page.getByLabel('OpenTalking 真人数字人').evaluate((node: HTMLVideoElement) => node.videoWidth)).toBeGreaterThan(0);
  await play(page, 1, 1);
  await expect.poll(() => result.mediaCalls.filter(call => call.path.endsWith('/audio')).length).toBe(1);
  expect(result.mediaCalls.find(call => call.path.endsWith('/audio'))!.body!.includes(Buffer.from('RIFF'))).toBeTruthy();
  await expect(page.locator('audio[src^="data:audio"]')).toHaveCount(0);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await page.evaluate(() => (window as unknown as { __rendererEvents: EventTarget }).__rendererEvents.dispatchEvent(new MessageEvent('speech.ended', { data: '{}' })));
  // An early server event must not cut off audio still arriving over WebRTC.
  await page.waitForTimeout(1200);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await expect(page.getByTestId('voice-recorder-toggle')).toBeDisabled();
  await page.evaluate(() => { (window as unknown as { __rendererGain: GainNode }).__rendererGain.gain.value = 0; });
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
});

test('迟到结束事件不能结束新问题，提前静音仍等待完整音频时长', async ({ page }) => {
  await setup(page, false, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
  await play(page, 2, 3);
  const avatar = page.getByRole('region', { name: '数字人面试官' });
  await expect(avatar).toHaveAttribute('data-state', 'ASKING');
  await page.evaluate(() => {
    const target = window as unknown as { __rendererGain: GainNode; __rendererEvents: EventTarget };
    target.__rendererGain.gain.value = 0;
    target.__rendererEvents.dispatchEvent(new MessageEvent('speech.ended', { data: '{"turnId":1}' }));
  });
  await page.waitForTimeout(3200);
  await expect(avatar).toHaveAttribute('data-state', 'ASKING');
  await page.evaluate(() => (window as unknown as { __rendererEvents: EventTarget }).__rendererEvents
    .dispatchEvent(new MessageEvent('speech.ended', { data: '{"turnId":2}' })));
  await expect(avatar).toHaveAttribute('data-state', 'IDLE');
});

test('真人服务不可用时保留本地形象和作答入口', async ({ page }) => {
  await setup(page, false, true, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText(/已回到本地形象与原语音/)).toBeVisible();
  await expect(page.getByRole('img', { name: '星澜数字人' })).toBeVisible();
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
});

test('真人视频播报打断后立即静音并发送服务端打断', async ({ page }) => {
  const result = await setup(page, false, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible(); await play(page, 1, 1);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await page.getByRole('button', { name: '停止播报' }).click();
  await expect.poll(() => page.getByLabel('OpenTalking 真人数字人').evaluate((node: HTMLVideoElement) => node.muted && node.paused)).toBeTruthy();
  await expect.poll(() => result.mediaCalls.some(call => call.path.endsWith('/interrupt'))).toBeTruthy();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
});

test('分句音频合并后只发起一次人物渲染，防止后句覆盖前句', async ({ page }) => {
  const result = await setup(page, false, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
  await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
  await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(0.7), index: 0, isLast: false });
  expect(result.mediaCalls.filter(call => call.path.endsWith('/audio'))).toHaveLength(0);
  await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(0.5), index: 1, isLast: true });
  await expect.poll(() => result.mediaCalls.filter(call => call.path.endsWith('/audio')).length).toBe(1);
  const body = result.mediaCalls.find(call => call.path.endsWith('/audio'))!.body!;
  const start = body.indexOf(Buffer.from('RIFF'));
  expect(body.readUInt32LE(start + 40)).toBe(24000 * 2 * 1.2);
});


test('人物渲染失败回退原语音，迟到完成控制不提前释放麦克风', async ({ page }) => {
  await setup(page, false, true, false, true); await enter(page);
  await page.getByRole('button', { name: '连接真人数字人' }).click();
  await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
  await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
  await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(1.5), index: 0, isLast: true });
  await expect(page.getByText(/已回到本地形象与原语音/)).toBeVisible();
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
  await receive(page, { type: 'control', action: 'audio_complete' });
  await page.waitForTimeout(250);
  await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
});

for (const buffering of [false, true]) {
  test(`${buffering ? '分句收集中' : '人物播放中'}切回本地会释放麦克风并拒绝旧轮次`, async ({ page }) => {
    const result = await setup(page, false, true); await enter(page);
    await page.getByRole('button', { name: '连接真人数字人' }).click();
    await expect(page.getByText('OpenTalking · 人物视频')).toBeVisible();
    if (buffering) {
      await receive(page, { type: 'text', turnId: 1, questionId: 'q1', content: '解释缓存一致性', final: true });
      await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(1), index: 0, isLast: false });
    } else {
      await play(page, 1, 5);
      await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'ASKING');
    }
    await page.getByRole('button', { name: '切换本地形象', exact: true }).click();
    await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
    await expect(page.getByText('本地轻量形象', { exact: true })).toBeVisible();
    await receive(page, { type: 'audio_chunk', turnId: 1, questionId: 'q1', data: wav(1), index: 1, isLast: true });
    await expect(page.getByRole('region', { name: '数字人面试官' })).toHaveAttribute('data-state', 'IDLE');
    await expect.poll(() => result.events.some(event => event.status === 'INTERRUPTED') || buffering).toBeTruthy();
  });
}


test('人物初始化未完成不能开始问答，连接失败可重试或切换语音', async ({ page }) => {
  await page.context().grantPermissions(['camera', 'microphone']);
  const result = await setup(page, true, true, true);
  await page.goto('/voice-interview');
  await page.getByRole('button', { name: '检测 / 应用设备' }).click();
  await page.getByRole('button', { name: '播放测试音' }).click();
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeDisabled();
  await expect(page.getByText(/真人面试官连接失败：/)).toBeVisible();
  expect(result.mediaCalls.some(call => call.path.endsWith('/offer'))).toBe(false);
  const opens = result.mediaCalls.length;
  await page.getByRole('dialog', { name: '视频设备检测' }).getByRole('button', { name: '重试连接', exact: true }).click();
  await expect.poll(() => result.mediaCalls.length).toBeGreaterThan(opens);
  await expect(page.getByText(/真人面试官连接失败：/)).toBeVisible();
  await page.getByRole('button', { name: '切换语音面试', exact: true }).click();
  await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
  await expect(page.getByRole('dialog', { name: '视频设备检测' })).toHaveCount(0);
});

test('首帧准备期间保持等待且不建立问答连接', async ({ page }) => {
  await page.context().grantPermissions(['camera', 'microphone']);
  const result = await setup(page, true, true);
  let release!: () => void;
  const gate = new Promise<void>(resolve => { release = resolve; });
  await page.route('**/avatar/renderer/*/start', async route => {
    await gate; await route.fulfill({ json: { code: 200, data: null } });
  });
  try {
    await page.goto('/voice-interview');
    await page.getByRole('button', { name: '检测 / 应用设备' }).click();
    await page.getByRole('button', { name: '播放测试音' }).click();
    await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeDisabled();
    expect(result.mediaCalls.some(call => call.path.endsWith('/offer'))).toBe(false);
    expect(await page.evaluate(() => ((window as unknown as { __avatarConnections?: string[] }).__avatarConnections || []).filter(url => url.includes('/ws/voice-interview/')))).toEqual([]);
    release();
    await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeEnabled();
    await page.getByRole('button', { name: '已检查设备，确认开始' }).click();
    await expect(page.getByTestId('voice-recorder-toggle')).toBeEnabled();
  } finally { release(); }
});


test('RTC已连接但没有人物首帧时不能提前开始', async ({ page }) => {
  await page.context().grantPermissions(['camera', 'microphone']);
  await setup(page, true, true, false, false, true);
  await page.goto('/voice-interview');
  await page.getByRole('button', { name: '检测 / 应用设备' }).click();
  await page.getByRole('button', { name: '播放测试音' }).click();
  await expect.poll(() => page.evaluate(() => typeof (window as unknown as { __releaseRendererFrame?: unknown }).__releaseRendererFrame)).toBe('function');
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeDisabled();
  expect(await page.evaluate(() => ((window as unknown as { __avatarConnections?: string[] }).__avatarConnections || []).filter(url => url.includes('/ws/voice-interview/')))).toEqual([]);
  await page.evaluate(() => (window as unknown as { __releaseRendererFrame: () => void }).__releaseRendererFrame());
  await expect(page.getByRole('button', { name: '已检查设备，确认开始' })).toBeEnabled();
});


test('音色试听调用选中人物，失败后可重新试听', async ({ page }) => {
  await setup(page); let attempts = 0;
  await page.route('**/api/avatars/atlas/preview', route => {
    attempts++;
    return route.fulfill({ json: attempts === 1 ? { code: 503, message: '试听失败' } : { code: 200, message: 'success', data: wav(.1) } });
  });
  await page.goto('/interview-hub');
  await page.getByRole('button', { name: '语音面试', exact: false }).click();
  await page.getByLabel('启用数字人面试官').check();
  await page.getByRole('button', { name: /选择远山/ }).click();
  await page.getByRole('button', { name: '试听音色', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('音色试听暂不可用');
  await page.getByRole('button', { name: '重新试听', exact: true }).click();
  await expect.poll(() => attempts).toBe(2);
  await expect(page.getByRole('button', { name: '试听音色', exact: true })).toBeEnabled();
  await expect(page.getByRole('alert')).toHaveCount(0);
});
