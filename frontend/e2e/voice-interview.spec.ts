import { mockAuthenticatedUser } from './helpers/auth';
import { expect, test, type Page } from '@playwright/test';

test.beforeEach(async ({ page }) => { await mockAuthenticatedUser(page); });

const SESSION_ID = 42;
const USER_SUBTITLE = '我负责订单系统的幂等设计。';
const AI_FOLLOW_UP = '请具体说明你如何处理重复提交。';
const NEXT_USER_SUBTITLE = '当前这一轮我会使用唯一索引保证幂等。';

test.describe('语音面试', () => {
  test.beforeEach(async ({ page }) => {
    await page.route('https://cdn.jsdelivr.net/**', route => route.abort());
    await page.route('**/api/dynamic-interviews/voice/*', route => route.fulfill({ json: { code: 200, message: 'success', data: null } }));

    await page.addInitScript(() => {
      type SocketMessage = {
        type: string;
        action?: string;
        data?: Record<string, unknown>;
      };

      class FakeWebSocket extends EventTarget {
        static readonly CONNECTING = 0;
        static readonly OPEN = 1;
        static readonly CLOSING = 2;
        static readonly CLOSED = 3;
        readonly CONNECTING = FakeWebSocket.CONNECTING;
        readonly OPEN = FakeWebSocket.OPEN;
        readonly CLOSING = FakeWebSocket.CLOSING;
        readonly CLOSED = FakeWebSocket.CLOSED;
        readyState = FakeWebSocket.CONNECTING;
        onopen: ((event: Event) => void) | null = null;
        onmessage: ((event: MessageEvent<string>) => void) | null = null;
        onclose: ((event: CloseEvent) => void) | null = null;
        onerror: ((event: Event) => void) | null = null;

        constructor(_url: string) {
          super();
          (window as Window & { __voiceTestReceive?: (payload: unknown) => void })
            .__voiceTestReceive = payload => this.receive(payload);
          window.setTimeout(() => {
            this.readyState = FakeWebSocket.OPEN;
            this.onopen?.(new Event('open'));
            this.receive({ type: 'control', action: 'asr_ready' });
          }, 0);
        }

        send(payload: string) {
          const message = JSON.parse(payload) as SocketMessage;
          const sent = ((window as Window & { __voiceTestSentMessages?: SocketMessage[] })
            .__voiceTestSentMessages ??= []);
          sent.push(message);

          if (message.type === 'audio') {
            this.receive({ type: 'subtitle', text: '我负责订单系统的幂等设计。', isFinal: false });
          }
          if (message.type === 'control' && message.action === 'submit') {
            this.receive({ type: 'audio', data: '', text: '请具体说明你如何处理重复提交。' });
          }
        }

        close() {
          this.readyState = FakeWebSocket.CLOSED;
          this.onclose?.({ code: 1000, wasClean: true } as CloseEvent);
        }

        private receive(payload: unknown) {
          this.onmessage?.(new MessageEvent('message', { data: JSON.stringify(payload) }));
        }
      }

      Object.assign(FakeWebSocket, {
        CONNECTING: FakeWebSocket.CONNECTING,
        OPEN: FakeWebSocket.OPEN,
        CLOSING: FakeWebSocket.CLOSING,
        CLOSED: FakeWebSocket.CLOSED,
      });
      window.WebSocket = FakeWebSocket as unknown as typeof WebSocket;
      window.vad = {
        MicVAD: {
          new: async () => ({
            start: async () => undefined,
            pause: () => undefined,
            destroy: () => undefined,
          }),
        },
      };
    });

    await page.route('**/api/interview/skills', async route => {
      await route.fulfill({
        contentType: 'application/json',
        body: JSON.stringify({
          code: 200,
          message: 'success',
          data: [{ id: 'java-backend', name: 'Java 后端', description: '', categories: [], isPreset: true, sourceJd: null }],
        }),
      });
    });
    await page.route('**/api/voice-interview/sessions', async route => {
      if (route.request().method() !== 'POST') return route.fallback();
      await route.fulfill({
        contentType: 'application/json',
        body: JSON.stringify({
          code: 200,
          message: 'success',
          data: {
            sessionId: 42,
            roleType: 'JAVA_BACKEND',
            currentPhase: 'TECH',
            status: 'IN_PROGRESS',
            startTime: '2026-08-03T00:00:00Z',
            plannedDuration: 15,
            webSocketUrl: 'ws://voice-test.local/42',
          },
        }),
      });
    });
    await page.route(`**/api/voice-interview/sessions/${SESSION_ID}/end`, async route => {
      await route.fulfill({ contentType: 'application/json', body: JSON.stringify({ code: 200, message: 'success', data: {} }) });
    });
  });

  test('暂停对话框关闭和继续不保存，明确选择离开才保存', async ({ page }) => {
    let pauses = 0;
    await page.route(`**/api/voice-interview/sessions/${SESSION_ID}/pause`, route => {
      pauses++;
      return route.fulfill({ json: { code: 200, message: 'success', data: {} } });
    });
    await page.goto('/voice-interview?skillId=java-backend&duration=15');
    const pause = page.getByRole('button', { name: '暂停', exact: true });
    await expect(pause).toBeEnabled();
    await pause.click();
    const dialog = page.getByRole('dialog', { name: '暂停面试' });
    await expect(dialog).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(dialog).not.toBeVisible();
    expect(pauses).toBe(0);
    await pause.click();
    await dialog.getByRole('button', { name: '继续面试' }).click();
    await expect(dialog).not.toBeVisible();
    expect(pauses).toBe(0);
    await pause.click();
    await dialog.getByRole('button', { name: '短暂停（5分钟）' }).click();
    await expect(page.getByRole('status')).toContainText('已短暂停');
    await page.getByRole('button', { name: '恢复面试', exact: true }).click();
    await expect(page.getByText(/已短暂停/)).toHaveCount(0);
    expect(pauses).toBe(0);
    await pause.click();
    await dialog.getByRole('button', { name: '离开并保存' }).click();
    await expect(page).toHaveURL(/\/interviews$/);
    expect(pauses).toBe(1);
  });

  test('将虚拟麦克风音频发送到服务端，并展示字幕和 AI 追问', async ({ page }) => {
    await page.goto('/voice-interview?skillId=java-backend&duration=15');

    const recordButton = page.getByTestId('voice-recorder-toggle');
    await expect(recordButton).toBeEnabled();
    await recordButton.click();

    await expect(page.getByTestId('voice-current-user-text')).toHaveText(USER_SUBTITLE);
    await page.getByTestId('voice-submit-answer').click();
    await expect(page.getByTestId('voice-current-ai-text')).toHaveText(AI_FOLLOW_UP);

    await expect.poll(async () => page.evaluate(() =>
      (window as Window & { __voiceTestSentMessages?: { type: string }[] }).__voiceTestSentMessages
        ?.some(message => message.type === 'audio') ?? false,
    )).toBe(true);
  });

  test('提交后迟到的上一轮字幕不会污染下一轮回答', async ({ page }) => {
    await page.goto('/voice-interview?skillId=java-backend&duration=15');

    const recordButton = page.getByTestId('voice-recorder-toggle');
    await expect(recordButton).toBeEnabled();
    await recordButton.click();
    await expect(page.getByTestId('voice-current-user-text')).toHaveText(USER_SUBTITLE);

    await page.getByTestId('voice-submit-answer').click();
    await expect(page.getByTestId('voice-current-ai-text')).toHaveText(AI_FOLLOW_UP);
    await page.evaluate((lateText) => {
      (window as Window & { __voiceTestReceive?: (payload: unknown) => void })
        .__voiceTestReceive?.({ type: 'subtitle', text: lateText, isFinal: false });
    }, USER_SUBTITLE);

    await expect(page.getByTestId('voice-current-ai-text')).not.toBeVisible({ timeout: 5_000 });
    await expect(page.getByTestId('voice-current-user-text')).not.toBeVisible();

    await page.evaluate((nextText) => {
      (window as Window & { __voiceTestReceive?: (payload: unknown) => void })
        .__voiceTestReceive?.({ type: 'subtitle', text: nextText, isFinal: false });
    }, NEXT_USER_SUBTITLE);
    await expect(page.getByTestId('voice-current-user-text')).toHaveText(NEXT_USER_SUBTITLE);
    await expect(page.getByTestId('voice-submit-answer')).toBeEnabled();
    await page.getByTestId('voice-submit-answer').click();

    await expect.poll(async () => page.evaluate((nextText) =>
      (window as Window & {
        __voiceTestSentMessages?: { type: string; action?: string; data?: { text?: string } }[];
      }).__voiceTestSentMessages?.some(message =>
        message.type === 'control' && message.action === 'submit' && message.data?.text === nextText
      ) ?? false,
    NEXT_USER_SUBTITLE)).toBe(true);
  });

  test('结束面试后返回面试记录页', async ({ page }) => {
    await page.goto('/voice-interview?skillId=java-backend&duration=15');

    await page.getByTestId('voice-end-interview').click();
    await expect(page).toHaveURL(/\/interviews$/);
  });

  test('动态语音提交绑定问题和进度版本，重复问题不提交回答', async ({ page }) => {
    const progress = {
      id: 'dyn-voice-browser', voiceSessionId: 42, state: 'ACTIVE', style: 'STANDARD',
      skillId: 'java-backend', difficulty: 'mid', revision: 7, mainNumber: 1, mainTotal: 3,
      maxFollowUps: 2, remainingSeconds: 300, graceSeconds: 0, error: null, currentQuestionId: 'voice-q1',
      questions: [{ id: 'voice-q1', question: '介绍你的项目', followUpRound: 0, answer: null }], events: [],
    };
    await page.route('**/api/dynamic-interviews/**', route => route.fulfill({ json: { code: 200, message: 'success', data: progress } }));
    await page.goto('/voice-interview?skillId=java-backend&duration=15');
    await expect(page.getByRole('region', { name: '动态面试控制' })).toBeVisible();
    await page.getByRole('button', { name: '重复问题', exact: true }).click();
    const recordButton = page.getByTestId('voice-recorder-toggle');
    await expect(recordButton).toBeEnabled();
    await recordButton.click();
    await expect(page.getByTestId('voice-current-user-text')).toHaveText(USER_SUBTITLE);
    await page.getByTestId('voice-submit-answer').click();
    const sent = await page.evaluate(() => (window as Window & {
      __voiceTestSentMessages?: { type: string; action?: string; data?: Record<string, unknown> }[];
    }).__voiceTestSentMessages);
    const submitted = sent?.filter(message => message.action === 'submit') ?? [];
    expect(submitted).toHaveLength(1);
    expect(submitted[0].data).toMatchObject({ questionId: 'voice-q1', revision: 7, text: USER_SUBTITLE });
    expect(sent?.some(message => message.action === 'dynamic_repeat' && message.data?.revision === 7)).toBe(true);
  });

  async function mockAgentInterview(page: Page, dynamic: boolean, paused = false) {
    const creations: Record<string, unknown>[] = [];
    const session = { sessionId: 42, skillId: 'ai-agent-dev', roleType: 'JAVA_BACKEND',
      currentPhase: 'TECH', status: paused ? 'PAUSED' : 'IN_PROGRESS', plannedDuration: 30,
      webSocketUrl: '/ws/voice-interview/42' };
    const progress = { id: 'dyn-agent-title', voiceSessionId: 42, skillId: 'ai-agent-dev',
      state: 'ACTIVE', style: 'STANDARD', difficulty: 'mid', revision: 0, mainNumber: 1, mainTotal: 6,
      maxFollowUps: 2, remainingSeconds: 1800, graceSeconds: 0, error: null, currentQuestionId: 'agent-q1',
      questions: [{ id: 'agent-q1', question: '如何设计 Agent 的工具调用？', followUpRound: 0, answer: null }], events: [] };
    await page.route('**/api/**', route => {
      const path = new URL(route.request().url()).pathname;
      if (!path.startsWith('/api/') || path === '/api/auth/me') return route.fallback();
      let data: unknown = [];
      if (path === '/api/interview/skills') data = [
        { id: 'java-backend', name: 'Java 后端开发', description: 'Java', categories: [] },
        { id: 'ai-agent-dev', name: 'AI Agent 开发', description: 'Agent', categories: [] },
      ];
      if (path === '/api/voice-interview/sessions' && route.request().method() === 'POST') {
        creations.push(route.request().postDataJSON()); data = session;
      }
      if (path === '/api/voice-interview/sessions/42') data = session;
      if (path.endsWith('/42/resume')) data = { ...session, status: 'IN_PROGRESS' };
      if (path.startsWith('/api/dynamic-interviews')) {
        data = dynamic ? progress : null;
        if (path === '/api/dynamic-interviews' && route.request().method() === 'POST') creations.push(route.request().postDataJSON());
      }
      return route.fulfill({ json: { code: 200, message: 'success', data } });
    });
    return creations;
  }

  for (const dynamic of [false, true]) {
    test(`${dynamic ? '动态' : '普通'}语音面试从岗位选择进入后显示 AI Agent，刷新后仍保持一致`, async ({ page }) => {
      const creations = await mockAgentInterview(page, dynamic);
      await page.goto('/interview-hub');
      await page.getByRole('button', { name: 'AI Agent 开发', exact: true }).click();
      await page.getByRole('button', { name: /语音面试 实时语音对话/ }).click();
      if (dynamic) await page.getByLabel('动态追问模式').check();
      await page.getByRole('button', { name: '开始语音面试', exact: true }).click();
      const title = page.getByRole('heading', { name: 'AI Agent 开发', exact: true });
      await expect(title).toBeVisible();
      await expect(page.getByRole('heading', { name: 'Java 后端开发', exact: true })).toHaveCount(0);
      expect(creations).toHaveLength(1);
      expect(creations[0].skillId).toBe('ai-agent-dev');
      if (dynamic) expect(creations[0].kind).toBe('VOICE');
      await page.reload();
      await expect(title).toBeVisible();
    });
  }

  for (const paused of [false, true]) {
    test(`恢复${paused ? '已暂停' : '进行中'}的语音面试使用会话岗位，忽略过期的 URL 岗位`, async ({ page }) => {
      const creations = await mockAgentInterview(page, false, paused);
      await page.addInitScript(() => {
        window.history.replaceState({ usr: { voiceSessionId: 42 }, key: 'agent-resume', idx: 0 }, '');
      });
      await page.goto('/voice-interview?skillId=java-backend');
      await expect(page.getByRole('heading', { name: 'AI Agent 开发', exact: true })).toBeVisible();
      await expect(page.getByRole('heading', { name: 'Java 后端开发', exact: true })).toHaveCount(0);
      expect(creations).toHaveLength(0);
    });
  }
});
