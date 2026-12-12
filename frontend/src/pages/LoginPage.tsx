import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ArrowRight, BookOpen, Check, Loader2, LockKeyhole, Moon, Sparkles, Sun, UserRound } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { authApi } from '../api/auth';
import { useTheme } from '../hooks/useTheme';
import { ROUTES } from '../constants/routes';

export default function LoginPage() {
  const { user, loading, startupError, login, refresh } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const [register, setRegister] = useState(false);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [invalidField, setInvalidField] = useState<'username' | 'password' | 'confirm' | null>(null);
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;
  const destination = from?.startsWith('/') && !from.startsWith('//') && from !== ROUTES.login ? from : ROUTES.home;
  if (!loading && user) return <Navigate to={destination} replace />;
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (submitting || loading) return;
    setError('');
    setInvalidField(null);
    const credentials = { username: username.trim(), password };
    const showFieldError = (field: 'username' | 'password' | 'confirm', message: string) => {
      setError(message);
      setInvalidField(field);
      const input = event.currentTarget.elements.namedItem(field);
      if (input instanceof HTMLElement) input.focus();
    };
    if (!credentials.username) { showFieldError('username', '请输入账号'); return; }
    if (!/^[A-Za-z0-9_]{3,40}$/.test(credentials.username)) {
      showFieldError('username', '账号需为 3–40 位字母、数字或下划线'); return;
    }
    if (!password.trim()) { showFieldError('password', '请输入密码'); return; }
    if (password.length < 10 || password.length > 128) {
      showFieldError('password', '密码长度需为 10–128 位字符'); return;
    }
    if (register && !confirm) { showFieldError('confirm', '请再次输入密码'); return; }
    if (register && password !== confirm) {
      showFieldError('confirm', '两次输入的密码不一致'); return;
    }
    setSubmitting(true);
    try {
      if (register) { await authApi.register(credentials); setRegister(false); }
      await login(credentials);
      navigate(destination, { replace: true });
    } catch (reason) {
      const message = reason instanceof Error ? reason.message : '操作失败，请重试';
      const accountTaken = register && message === '该账号不可用，请更换账号';
      setError(accountTaken ? '该账号已被注册，请更换账号' : message);
      if (accountTaken) setInvalidField('username');
    } finally { setSubmitting(false); }
  };
  return (
    <main className="app-login">
      <section className="app-login-visual">
        <div className="app-brand"><span className="app-brand-mark"><Sparkles className="h-5 w-5" /></span>InterviewGuide<span className="app-brand-caption">智能面试</span></div>
        <div className="app-login-story">
          <span className="inline-flex rounded-full border border-primary-100 bg-white/70 px-3 py-1 text-xs text-primary-700">让练习，更接近真实面试</span>
          <h1 className="mt-5 mb-5">把每一次准备，<br />变成下一次的从容。</h1>
          <p className="max-w-sm text-sm leading-8 text-slate-500 dark:text-slate-300">从简历里的真实经历出发，和 AI 深入对话。<br />看见问题，也看见自己的进步。</p>
          <div className="app-login-preview" aria-label="模拟面试对话示意">
            <div className="flex items-center justify-between gap-3 border-b border-slate-100 px-5 py-4"><div className="flex items-center gap-2"><Sparkles className="h-4 w-4 text-primary-600" /><span className="text-xs">你的专属 AI 面试官</span></div><span className="text-[11px] text-slate-500">对话示意</span></div>
            <div className="p-5 text-xs leading-7"><p>你提到用消息队列处理耗时任务，<br />能具体说说，当时为什么选择这个方案吗？</p><div className="ml-6 mt-4 rounded-lg bg-slate-50 px-4 py-3 text-slate-500">我们先对齐了业务规模和可靠性要求，<br />再比较部署成本与团队维护能力……</div></div>
            <div className="flex items-center gap-2 border-t border-slate-100 px-5 py-3 text-[11px] text-primary-700"><Check className="h-3.5 w-3.5" />有针对性的追问，让每次练习更进一步</div>
          </div>
        </div>
        <p className="flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400"><BookOpen className="h-4 w-4" />记录每一次思考，练好每一次表达</p>
      </section>
      <section className="app-login-main">
        <button type="button" className="app-icon-button app-login-theme" onClick={toggleTheme} aria-label={theme === 'dark' ? '切换浅色模式' : '切换深色模式'}>{theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}</button>
        <div className="app-login-form">
          <h2 className="text-[28px] font-semibold tracking-tight text-slate-900 dark:text-white">{register ? '创建账号' : '欢迎回来'}</h2>
          <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">{register ? '开始积累属于你的练习与成长记录。' : '登录你的练习空间，继续向目标前进。'}</p>
          <div className="flex gap-2 mt-7 mb-6 p-1 rounded-full bg-slate-100 dark:bg-slate-800">
            {[false, true].map(mode => <button key={String(mode)} type="button" aria-pressed={register === mode} disabled={submitting} onClick={() => { setRegister(mode); setError(''); setInvalidField(null); }} className={'flex-1 py-2 rounded-full text-sm font-medium transition ' + (register === mode ? 'bg-white dark:bg-slate-700 text-slate-900 dark:text-white shadow-sm' : 'text-slate-500')}>{mode ? '注册' : '登录'}</button>)}
          </div>
          {startupError && <div role="alert" className="mb-5 rounded-lg bg-amber-50 p-3 text-amber-800 text-sm">{startupError}<button type="button" className="ml-3 underline" onClick={() => void refresh()}>重新连接</button></div>}
          <form noValidate onSubmit={submit} className="space-y-5">
            <label className="block text-sm text-slate-700 dark:text-slate-200">账号
              <div className="relative mt-2"><UserRound aria-hidden="true" className="absolute left-3 top-3.5 w-4 h-4 text-slate-400" /><input name="username" autoComplete="username" required pattern="[A-Za-z0-9_]{3,40}" minLength={3} maxLength={40} aria-invalid={invalidField === 'username'} aria-describedby={invalidField === 'username' ? 'auth-form-error' : undefined} value={username} onChange={e => setUsername(e.target.value)} disabled={submitting || loading} className="w-full pl-10 pr-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-primary-500" placeholder="3–40 位字母、数字或下划线" /></div>
            </label>
            <label className="block text-sm text-slate-700 dark:text-slate-200">密码
              <div className="relative mt-2"><LockKeyhole aria-hidden="true" className="absolute left-3 top-3.5 w-4 h-4 text-slate-400" /><input name="password" type="password" autoComplete={register ? 'new-password' : 'current-password'} required minLength={10} maxLength={128} aria-invalid={invalidField === 'password'} aria-describedby={invalidField === 'password' ? 'auth-form-error' : undefined} value={password} onChange={e => setPassword(e.target.value)} disabled={submitting || loading} className="w-full pl-10 pr-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-primary-500" placeholder="10–128 位字符" /></div>
            </label>
            {register && <label className="block text-sm text-slate-700 dark:text-slate-200">确认密码
              <div className="relative mt-2"><LockKeyhole aria-hidden="true" className="absolute left-3 top-3.5 w-4 h-4 text-slate-400" /><input name="confirm" type="password" autoComplete="new-password" required minLength={10} maxLength={128} aria-invalid={invalidField === 'confirm'} aria-describedby={invalidField === 'confirm' ? 'auth-form-error' : undefined} value={confirm} onChange={e => setConfirm(e.target.value)} disabled={submitting || loading} className="w-full pl-10 pr-4 py-3 rounded-xl border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-primary-500" placeholder="再次输入密码" /></div>
            </label>}
            {error && <p id="auth-form-error" role="alert" className="text-sm text-red-600 dark:text-red-400">{error}</p>}
            <button disabled={submitting || loading} className="w-full flex items-center justify-center gap-2 py-3 rounded-full bg-primary-600 hover:bg-primary-700 text-white font-medium disabled:opacity-50 transition">{submitting || loading ? <Loader2 className="w-4 h-4 animate-spin" /> : <ArrowRight className="w-4 h-4" />}{submitting ? '正在处理…' : register ? '注册并登录' : '登录'}</button>
          </form>
          <p className="mt-6 text-xs leading-6 text-slate-500">简历、知识库与面试记录按账号独立保存。</p>
        </div>
      </section>
    </main>
  );
}
