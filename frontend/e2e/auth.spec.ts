import { expect, test } from '@playwright/test';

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
    if (register) await page.getByRole('button', { name: '注册', exact: true }).click();
    const submit = page.getByRole('button', { name: register ? '注册并登录' : '登录', exact: true }).last();
    const username = page.getByLabel('账号', { exact: true });
    const password = page.getByLabel('密码', { exact: true });
    await submit.click();
    await expect(page.getByRole('alert')).toHaveText('请输入账号');
    await expect(username).toBeFocused();
    for (const invalid of ['ab', '中文账号', 'user@example.com']) {
      await username.fill(invalid);
      await submit.click();
      await expect(page.getByRole('alert')).toHaveText('账号需为 3–40 位字母、数字或下划线');
    }
    await username.fill('valid_user');
    await submit.click();
    await expect(page.getByRole('alert')).toHaveText('请输入密码');
    await expect(password).toBeFocused();
    await password.fill('short');
    await password.press('Enter');
    await expect(page.getByRole('alert')).toHaveText('密码长度需为 10–128 位字符');
    await password.fill('          ');
    await submit.click();
    await expect(page.getByRole('alert')).toHaveText('请输入密码');
    if (register) {
      await password.fill('valid-password-123');
      await submit.click();
      await expect(page.getByRole('alert')).toHaveText('请再次输入密码');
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
  await page.getByRole('button', { name: '注册', exact: true }).click();
  await page.getByLabel('账号', { exact: true }).fill('existing_user');
  await page.getByLabel('密码', { exact: true }).fill('valid-password-123');
  await page.getByLabel('确认密码', { exact: true }).fill('valid-password-123');
  await page.getByRole('button', { name: '注册并登录' }).click();
  await expect(page.getByRole('alert')).toHaveText('该账号已被注册，请更换账号');
  await expect(page.getByLabel('确认密码', { exact: true })).toHaveValue('valid-password-123');
  await page.screenshot({ path: testInfo.outputPath('register-duplicate-account.png'), fullPage: true });
  await page.getByLabel('账号', { exact: true }).fill('new_user');
  await page.getByRole('button', { name: '注册并登录' }).click();
  await expect(page).toHaveURL(/\/history$/);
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
  await page.getByRole('button', { name: '登录', exact: true }).last().click();
  await expect(page.getByRole('alert')).toContainText('账号或密码不正确');
  await page.getByLabel('密码', { exact: true }).fill('correct-password');
  await page.getByRole('button', { name: '登录', exact: true }).last().click();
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
  await page.getByRole('button', { name: '注册', exact: true }).click();
  await page.getByLabel('账号', { exact: true }).fill('newuser');
  await page.getByLabel('密码', { exact: true }).fill('new-password-123');
  await page.getByLabel('确认密码', { exact: true }).fill('other-password-123');
  await page.getByRole('button', { name: '注册并登录' }).click();
  await expect(page.getByRole('alert')).toContainText('两次输入的密码不一致');
  expect(registered).toBe(0);
  await page.getByLabel('确认密码', { exact: true }).fill('new-password-123');
  await page.getByRole('button', { name: '注册并登录' }).click();
  await expect(page).toHaveURL(/\/history$/);
  expect(registered).toBe(1);
});
