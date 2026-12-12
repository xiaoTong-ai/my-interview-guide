import { expect, test } from '@playwright/test';

test('注册成功但自动登录失败时保留输入，重试只发送登录请求', async ({ page }) => {
  let releaseRegistration!: () => void;
  let releaseLogin!: () => void;
  const registrationGate = new Promise<void>(resolve => { releaseRegistration = resolve; });
  const loginGate = new Promise<void>(resolve => { releaseLogin = resolve; });
  const requests: string[] = [];
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    if (path === '/api/auth/me') return route.fulfill({ json: { code: 401, message: '请先登录', data: null } });
    if (path === '/api/auth/register') {
      requests.push('register');
      await registrationGate;
      return route.fulfill({ json: { code: 200, message: 'success', data: { id: 'created' } } });
    }
    if (path === '/api/auth/login') {
      requests.push('login');
      await loginGate;
      return route.fulfill({ json: { code: 503, message: '登录服务暂不可用', data: null } });
    }
    return route.fulfill({ json: { code: 200, message: 'success', data: [] } });
  });
  try {
    await page.goto('/login');
    await page.getByRole('button', { name: '创建账号', exact: true }).click();
    await page.getByLabel('账号', { exact: true }).fill('created_user');
    await page.getByLabel('密码', { exact: true }).fill('valid-password-123');
    await page.getByLabel('确认密码', { exact: true }).fill('valid-password-123');
    await page.getByRole('button', { name: '注册并进入练习空间' }).click();
    await expect(page.getByRole('button', { name: '正在创建账号…' })).toBeDisabled();
    await expect(page.getByLabel('账号', { exact: true })).toBeDisabled();
    await expect(page.getByRole('button', { name: '登录', exact: true })).toBeDisabled();
    releaseRegistration();
    await expect(page.getByRole('button', { name: '正在登录…' })).toBeDisabled();
    releaseLogin();
    await expect(page.getByRole('alert')).toHaveText('账号已创建，自动登录失败，请重试登录');
    await expect(page.getByRole('button', { name: '登录', exact: true })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByLabel('账号', { exact: true })).toHaveValue('created_user');
    await expect(page.getByLabel('密码', { exact: true })).toHaveValue('valid-password-123');
    await page.getByRole('button', { name: '登录并进入' }).click();
    await expect(page.getByRole('alert')).toHaveText('登录服务暂不可用');
    expect(requests).toEqual(['register', 'login', 'login']);
  } finally {
    releaseRegistration();
    releaseLogin();
  }
});

test('字段错误随编辑清理并在失焦重新校验，注册规则持续可见', async ({ page }) => {
  let mutations = 0;
  await page.route('**/api/**', route => {
    if (!new URL(route.request().url()).pathname.startsWith('/api/')) return route.continue();
    if (route.request().method() === 'POST') mutations++;
    return route.fulfill({ json: { code: 401, message: '请先登录', data: null } });
  });
  await page.goto('/login');
  await expect(page.locator('#login-username-rule')).toHaveCount(0);
  await page.getByText('忘记密码？', { exact: true }).click();
  await expect(page.getByText(/暂不支持自助重置密码/)).toBeVisible();
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  const username = page.getByLabel('账号', { exact: true });
  const password = page.getByLabel('密码', { exact: true });
  const confirm = page.getByLabel('确认密码', { exact: true });
  await username.fill('ab');
  await username.blur();
  await expect(username).toHaveAttribute('aria-invalid', 'true');
  await expect(page.locator('#login-username-error')).toHaveText('账号需为 3–40 位字母、数字或下划线');
  await username.fill('a');
  await expect(page.locator('#login-username-error')).toHaveCount(0);
  await expect(username).toHaveAttribute('aria-invalid', 'false');
  await username.blur();
  await expect(page.locator('#login-username-error')).toBeVisible();
  await username.fill('valid_user');
  await password.fill('valid-password-123');
  await confirm.fill('other-password-123');
  await confirm.blur();
  await expect(page.locator('#login-confirm-error')).toHaveText('两次输入的密码不一致');
  await password.fill('other-password-123');
  await expect(page.locator('#login-confirm-error')).toHaveCount(0);
  await password.blur();
  await expect(confirm).toHaveAttribute('aria-invalid', 'false');
  await expect(page.locator('#login-username-rule')).toBeVisible();
  await expect(page.locator('#login-password-rule')).toBeVisible();
  await expect(username).toHaveAttribute('aria-describedby', 'login-username-rule');
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveCount(0);
  await expect(page.locator('#login-password-rule')).toHaveCount(0);
  expect(mutations).toBe(0);
});

test('创建账号服务失败保留注册模式及输入，不尝试登录', async ({ page }) => {
  let logins = 0;
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    if (path === '/api/auth/login') logins++;
    return route.fulfill({ json: { code: path === '/api/auth/me' ? 401 : 503, message: path === '/api/auth/me' ? '请先登录' : '注册服务暂不可用', data: null } });
  });
  await page.goto('/login');
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  await page.getByLabel('账号', { exact: true }).fill('new_user');
  await page.getByLabel('密码', { exact: true }).fill('valid-password-123');
  await page.getByLabel('确认密码', { exact: true }).fill('valid-password-123');
  await page.getByRole('button', { name: '注册并进入练习空间' }).click();
  await expect(page.locator('#auth-form-error')).toHaveText('注册服务暂不可用');
  await expect(page.getByLabel('确认密码', { exact: true })).toHaveValue('valid-password-123');
  await expect(page.getByRole('button', { name: '创建账号', exact: true })).toHaveAttribute('aria-pressed', 'true');
  expect(logins).toBe(0);
});

for (const register of [false, true]) {
  test(`${register ? '注册' : '登录'}表单显示具体中文校验提示且不发送无效请求`, async ({ page }) => {
    let mutations = 0;
    await page.route('**/api/**', route => {
      const path = new URL(route.request().url()).pathname;
      if (!path.startsWith('/api/')) return route.continue();
      if (route.request().method() === 'POST') mutations++;
      return route.fulfill({ json: { code: 401, message: '请先登录', data: null } });
    });
    await page.goto('/login');
    if (register) await page.getByRole('button', { name: '创建账号', exact: true }).click();
    const submit = page.getByRole('button', { name: register ? '注册并进入练习空间' : '登录并进入', exact: true }).last();
    const username = page.getByLabel('账号', { exact: true });
    const password = page.getByLabel('密码', { exact: true });
    await submit.click();
    await expect(page.locator('#login-username-error')).toHaveText('请输入账号');
    await expect(username).toBeFocused();
    for (const invalid of ['ab', '中文账号', 'user@example.com']) {
      await username.fill(invalid);
      await submit.click();
      await expect(page.locator('#login-username-error')).toHaveText('账号需为 3–40 位字母、数字或下划线');
    }
    await username.fill('valid_user');
    await submit.click();
    await expect(page.locator('#login-password-error')).toHaveText('请输入密码');
    await expect(password).toBeFocused();
    await password.fill('short');
    await password.press('Enter');
    await expect(page.locator('#login-password-error')).toHaveText('密码长度需为 10–128 位字符');
    await password.fill('          ');
    await submit.click();
    await expect(page.locator('#login-password-error')).toHaveText('请输入密码');
    if (register) {
      await password.fill('valid-password-123');
      await submit.click();
      await expect(page.locator('#login-confirm-error')).toHaveText('请再次输入密码');
      await expect(page.getByLabel('确认密码', { exact: true })).toBeFocused();
    }
    expect(mutations).toBe(0);
  });
}

test('重复注册显示账号已被注册并支持更换账号重试', async ({ page }, testInfo) => {
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    if (path === '/api/auth/me') {
      return route.fulfill({ json: { code: 401, message: '请先登录', data: null } });
    }
    if (path === '/api/auth/register' && route.request().postDataJSON().username === 'existing_user') {
      return route.fulfill({ json: { code: 400, message: '该账号不可用，请更换账号', data: null } });
    }
    const data = path === '/api/auth/login'
      ? { user: { id: 'new', username: 'new_user', displayName: 'new_user', role: 'USER' }, csrfToken: 'csrf-new' }
      : [];
    return route.fulfill({ json: { code: 200, message: 'success', data } });
  });
  await page.goto('/login');
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  await page.getByLabel('账号', { exact: true }).fill('existing_user');
  await page.getByLabel('密码', { exact: true }).fill('valid-password-123');
  await page.getByLabel('确认密码', { exact: true }).fill('valid-password-123');
  await page.getByRole('button', { name: '注册并进入练习空间' }).click();
  await expect(page.getByRole('alert')).toHaveText('该账号已被注册，请更换账号');
  await expect(page.getByLabel('确认密码', { exact: true })).toHaveValue('valid-password-123');
  await page.screenshot({ path: testInfo.outputPath('register-duplicate-account.png'), fullPage: true });
  await page.getByLabel('账号', { exact: true }).fill('new_user');
  await page.getByRole('button', { name: '注册并进入练习空间' }).click();
  await expect(page).toHaveURL(/\/$/);
});

test('登录保护、资料修改与密码变更撤销会话', async ({ page }) => {
  let loggedIn = false;
  let displayName = '候选人';
  const mutations: string[] = [];
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    const method = route.request().method();
    const session = () => ({
      user: { id: 'alice', username: 'alice', displayName, role: 'USER' },
      csrfToken: 'csrf-alice',
    });
    let code = 200;
    let message = 'success';
    let data: unknown = [];
    if (path === '/api/auth/me') {
      code = loggedIn ? 200 : 401;
      message = loggedIn ? 'success' : '请先登录或重新登录';
      data = loggedIn ? session() : null;
    } else if (path === '/api/auth/login') {
      const body = route.request().postDataJSON();
      if (body.password !== 'correct-password') {
        code = 401; message = '账号或密码不正确'; data = null;
      } else {
        loggedIn = true; data = session();
      }
    } else if (path === '/api/auth/profile' && method === 'PUT') {
      expect(route.request().headers()['x-csrf-token']).toBe('csrf-alice');
      displayName = route.request().postDataJSON().displayName;
      data = session().user;
      mutations.push('profile');
    } else if (path === '/api/auth/password' && method === 'PUT') {
      expect(route.request().headers()['x-csrf-token']).toBe('csrf-alice');
      expect(route.request().postDataJSON().newPassword).toBe('new-password-123');
      loggedIn = false; data = null;
      mutations.push('password');
    }
    await route.fulfill({ json: { code, message, data } });
  });
  await page.goto('/profile');
  await expect(page).toHaveURL(/\/login$/);
  await page.getByLabel('账号', { exact: true }).fill('alice');
  await page.getByLabel('密码', { exact: true }).fill('wrong-password');
  await page.getByRole('button', { name: '登录并进入', exact: true }).last().click();
  await expect(page.getByRole('alert')).toContainText('账号或密码不正确');
  await page.getByLabel('密码', { exact: true }).fill('correct-password');
  await page.getByRole('button', { name: '登录并进入', exact: true }).last().click();
  await expect(page).toHaveURL(/\/profile$/);
  await expect(page.getByRole('link', { name: /管理模型和语音服务/ })).toHaveCount(0);
  await page.getByLabel('昵称', { exact: true }).fill('新的昵称');
  await page.getByRole('button', { name: '保存资料' }).click();
  await expect(page.getByRole('status')).toContainText('个人资料已更新');
  await page.getByLabel('当前密码', { exact: true }).fill('correct-password');
  await page.getByLabel('新密码', { exact: true }).fill('new-password-123');
  await page.getByLabel('确认新密码', { exact: true }).fill('new-password-123');
  await page.getByRole('button', { name: '更新密码' }).click();
  await expect(page).toHaveURL(/\/login$/);
  expect(mutations).toEqual(['profile', 'password']);
});

test('注册确认密码校验与自动登录', async ({ page }) => {
  let registered = 0;
  await page.route('**/api/**', route => {
    const path = new URL(route.request().url()).pathname;
    if (!path.startsWith('/api/')) return route.continue();
    if (path === '/api/auth/me') return route.fulfill({ json: { code: 401, message: '请先登录', data: null } });
    if (path === '/api/auth/register') registered++;
    const data = path === '/api/auth/login'
      ? { user: { id: 'new', username: 'newuser', displayName: 'newuser', role: 'USER' }, csrfToken: 'csrf-new' }
      : [];
    return route.fulfill({ json: { code: 200, message: 'success', data } });
  });
  await page.goto('/login');
  await page.getByRole('button', { name: '创建账号', exact: true }).click();
  await page.getByLabel('账号', { exact: true }).fill('newuser');
  await page.getByLabel('密码', { exact: true }).fill('new-password-123');
  await page.getByLabel('确认密码', { exact: true }).fill('other-password-123');
  await page.getByRole('button', { name: '注册并进入练习空间' }).click();
  await expect(page.getByRole('alert')).toContainText('两次输入的密码不一致');
  expect(registered).toBe(0);
  await page.getByLabel('确认密码', { exact: true }).fill('new-password-123');
  await page.getByRole('button', { name: '注册并进入练习空间' }).click();
  await expect(page).toHaveURL(/\/$/);
  expect(registered).toBe(1);
});
