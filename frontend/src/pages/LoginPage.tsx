import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ArrowRight, BookOpen, Check, Loader2, LockKeyhole, Sparkles, UserRound } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { authApi } from '../api/auth';
import { ROUTES } from '../constants/routes';

export default function LoginPage() {
  const { user, loading, startupError, login, refresh } = useAuth();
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
  const destination = from?.startsWith('/') && !from.startsWith('//') && from !== ROUTES.login ? from : '/history';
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
    <main className="min-h-screen bg-slate-50 dark:bg-slate-950 grid lg:grid-cols-2">
      <section className="hidden lg:flex flex-col justify-between p-14 xl:p-20 bg-slate-900 text-white relative overflow-hidden">
        <div className="flex items-center gap-3 text-xl font-semibold"><Sparkles className="text-teal-300" />InterviewGuide</div>
        <div className="max-w-lg relative">
          <p className="text-teal-300 text-sm tracking-widest mb-5">每一次练习，都更进一步</p>
          <h1 className="text-5xl leading-tight font-semibold mb-7">把准备，变成<br />面试时的底气。</h1>
          <p className="text-slate-300 text-lg leading-relaxed">从简历分析到模拟面试，让学习、练习和复盘在你的个人空间里持续积累。</p>
          <div className="mt-10 flex flex-wrap gap-4 text-sm text-slate-200">
            {['个人简历分析', '文字与语音面试', '知识库专项训练'].map(item => <span className="flex items-center gap-2" key={item}><Check className="w-4 h-4 text-teal-300" />{item}</span>)}
          </div>
        </div>
        <p className="text-slate-400 text-sm flex gap-2 items-center"><BookOpen className="w-4 h-4" />记录每一次思考，练好每一次表达</p>
      </section>
      <section className="flex flex-col justify-center px-6 py-12 sm:px-12">
        <div className="w-full max-w-md mx-auto">
          <div className="lg:hidden flex items-center gap-2 mb-12 font-semibold text-slate-800 dark:text-white"><Sparkles className="text-primary-500" />InterviewGuide</div>
          <p className="text-primary-600 dark:text-primary-400 text-sm font-medium mb-3">你的面试训练空间</p>
          <h2 className="text-3xl font-semibold text-slate-900 dark:text-white">{register ? '创建账号' : '欢迎回来'}</h2>
          <p className="mt-3 text-slate-500 dark:text-slate-400">{register ? '开始积累属于你的学习与练习记录。' : '登录后继续你的面试准备。'}</p>
          <div className="flex gap-2 mt-8 mb-7 p-1 rounded-xl bg-slate-100 dark:bg-slate-800">
            {[false, true].map(mode => <button key={String(mode)} type="button" aria-pressed={register === mode} disabled={submitting} onClick={() => { setRegister(mode); setError(''); setInvalidField(null); }} className={'flex-1 py-2.5 rounded-lg text-sm font-medium transition ' + (register === mode ? 'bg-white dark:bg-slate-700 text-slate-900 dark:text-white shadow-sm' : 'text-slate-500')}>{mode ? '注册' : '登录'}</button>)}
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
            <button disabled={submitting || loading} className="w-full flex items-center justify-center gap-2 py-3.5 rounded-xl bg-primary-600 hover:bg-primary-700 text-white font-medium disabled:opacity-50 transition">{submitting || loading ? <Loader2 className="w-4 h-4 animate-spin" /> : <ArrowRight className="w-4 h-4" />}{submitting ? '正在处理…' : register ? '注册并登录' : '登录'}</button>
          </form>
          <p className="text-xs text-slate-400 mt-7 leading-relaxed">简历、知识库和面试记录按账号独立保存。</p>
        </div>
      </section>
    </main>
  );
}

