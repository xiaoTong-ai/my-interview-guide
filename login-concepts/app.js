'use strict';
const $ = selector => document.querySelector(selector);
let mode = 'login', busy = false;
const arrow = '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 12h16m-6-6 6 6-6 6"/></svg>';
function toast(text) { $('#toast').textContent = text; $('#toast').hidden = false; clearTimeout(window.toastTimer); window.toastTimer = setTimeout(() => $('#toast').hidden = true, 3200); }
function clearErrors() { $('#form-error').hidden = true; document.querySelectorAll('input').forEach(input => input.removeAttribute('aria-invalid')); }
function switchMode(next) {
  if (busy) return;
  mode = next;
  document.querySelectorAll('[data-mode]').forEach(button => button.setAttribute('aria-pressed', String(button.dataset.mode === mode)));
  $('#confirm-field').hidden = mode !== 'register';
  $('#confirm').disabled = mode !== 'register';
  $('#form-heading').textContent = mode === 'register' ? '创建你的练习空间' : '欢迎回来';
  $('#form-sub').textContent = mode === 'register' ? '为认真准备的你，留一个专属的位置。' : '继续你的练习，把想说的话说清楚。';
  $('#submit').innerHTML = '<span id="submit-label">' + (mode === 'register' ? '创建账号并体验' : '进入练习空间') + '</span>' + arrow;
  clearErrors();
}
function fail(id, text) { const input = $('#' + id); $('#form-error').textContent = text; $('#form-error').hidden = false; input.setAttribute('aria-invalid', 'true'); input.focus(); }
document.querySelectorAll('[data-mode]').forEach(button => button.onclick = () => switchMode(button.dataset.mode));
document.querySelectorAll('[data-password]').forEach(button => button.onclick = () => { const input = $('#' + button.dataset.password); input.type = input.type === 'password' ? 'text' : 'password'; button.setAttribute('aria-label', (input.type === 'password' ? '显示' : '隐藏') + (input.id === 'confirm' ? '确认密码' : '密码')); });
$('#help').onclick = () => toast('这是独立设计原型。点击“填入演示账号”即可体验表单，无需真实账号。');
$('#demo-fill').onclick = () => { $('#username').value = 'demo_user'; $('#password').value = 'DemoPractice2026'; $('#confirm').value = 'DemoPractice2026'; clearErrors(); toast('已填入本页演示数据，点击主按钮体验反馈。'); };
document.querySelectorAll('input').forEach(input => input.addEventListener('input', clearErrors));
$('#auth-form').addEventListener('submit', async event => {
  event.preventDefault();
  if (busy) return;
  clearErrors();
  const username = $('#username').value.trim(), password = $('#password').value;
  if (!username) return fail('username', '先输入账号，或填入演示账号。');
  if (!/^[A-Za-z0-9_]{3,40}$/.test(username)) return fail('username', '账号需为 3–40 位字母、数字或下划线。');
  if (password.length < 10 || password.length > 128) return fail('password', '密码长度需为 10–128 位字符。');
  if (!password.trim()) return fail('password', '密码不能全部为空格。');
  if (mode === 'register' && $('#confirm').value !== password) return fail('confirm', '两次输入的密码不一致，请检查。');
  busy = true;
  document.querySelectorAll('button,input').forEach(element => element.disabled = true);
  $('#submit').innerHTML = '<span class="spinner" aria-hidden="true"></span>正在演示…';
  await new Promise(resolve => setTimeout(resolve, 650));
  $('#password').value = ''; $('#confirm').value = '';
  $('#form-content').hidden = true;
  $('#success-title').textContent = mode === 'register' ? '注册流程演示完成' : '登录流程演示完成';
  $('#success').hidden = false;
  $('#form-heading').textContent = '准备好，开启下一场练习。';
  $('#form-sub').textContent = '设计预览完成，期待下一次更从容的表达。';
  busy = false;
  document.querySelectorAll('button,input').forEach(element => element.disabled = false);
  $('#restart').focus();
});
$('#restart').onclick = () => { $('#auth-form').reset(); $('#success').hidden = true; $('#form-content').hidden = false; document.querySelectorAll('[data-password]').forEach(button => { const input = $('#' + button.dataset.password); input.type = 'password'; button.setAttribute('aria-label', input.id === 'confirm' ? '显示确认密码' : '显示密码'); }); switchMode('login'); $('#username').focus(); };
const query = new URLSearchParams(location.search);
if (query.get('embed') === '1') document.querySelector('.review-bar').hidden = true;
switchMode(query.get('mode') === 'register' ? 'register' : 'login');
