import { useState, type FormEvent } from 'react';
import { Loader2, LogOut, ShieldCheck, UserRound } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';

export default function ProfilePage() {
  const { user, updateProfile, changePassword, logout } = useAuth();
  const [name, setName] = useState(user?.displayName ?? '');
  const [current, setCurrent] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [pending, setPending] = useState('');
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');
  const [passwordErrors, setPasswordErrors] = useState<Record<string, string>>({});
  const run = async (action: string, task: () => Promise<void>) => {
    setPending(action); setError(''); setSuccess('');
    try { await task(); setSuccess(action === 'profile' ? '个人资料已更新' : ''); }
    catch (reason) { setError(reason instanceof Error ? reason.message : '操作失败'); }
    finally { setPending(''); }
  };
  const passwordSubmit = (event: FormEvent) => {
    event.preventDefault();
    const errors: Record<string, string> = {};
    if (!current.trim()) errors.current = '请输入当前密码';
    if (!password.trim() || password.length < 10 || password.length > 128) errors.password = '新密码需为 10–128 位字符，且不可全为空格';
    if (password !== confirm || !confirm) errors.confirm = '两次输入的新密码不一致';
    setPasswordErrors(errors);
    if (Object.keys(errors).length) return;
    void run('password', () => changePassword(current, password));
  };
  const input = 'mt-2 block w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-transparent px-4 py-3 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-primary-500';
  return <div className="max-w-2xl mx-auto space-y-6">
    <div><p className="text-primary-600 text-sm mb-2">个人空间</p><h1 className="app-page-title font-semibold text-slate-900 dark:text-white">账号与个人资料</h1></div>
    {error && <p role="alert" className="rounded-xl bg-red-50 text-red-700 p-4">{error}</p>}
    {success && <p role="status" className="rounded-xl bg-emerald-50 text-emerald-700 p-4">{success}</p>}
    <section className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 p-7">
      <h2 className="flex gap-2 items-center text-lg font-medium text-slate-900 dark:text-white mb-5"><UserRound className="w-5 h-5" />个人资料</h2>
      <p className="text-sm text-slate-500 mb-5">账号：{user?.username} · {user?.role === 'ADMIN' ? '平台管理员' : '个人用户'}</p>
      <form onSubmit={e => { e.preventDefault(); void run('profile', () => updateProfile(name)); }} className="space-y-5">
        <label className="block text-sm text-slate-700 dark:text-slate-300">昵称<input required maxLength={60} value={name} onChange={e => setName(e.target.value)} className={input} disabled={!!pending} /></label>
        <button disabled={!!pending || !name.trim()} className="px-5 py-2.5 rounded-full bg-primary-600 text-white disabled:opacity-50 flex gap-2 items-center">{pending === 'profile' && <Loader2 className="w-4 h-4 animate-spin" />}保存资料</button>
      </form>
    </section>
    <section className="rounded-xl bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 p-7">
      <h2 className="flex gap-2 items-center text-lg font-medium text-slate-900 dark:text-white mb-2"><ShieldCheck className="w-5 h-5" />修改密码</h2>
      <p className="text-sm text-slate-500 mb-5">修改成功后，所有设备需要重新登录。</p>
      <form noValidate onSubmit={passwordSubmit} className="space-y-5">
        <label className="block text-sm text-slate-700 dark:text-slate-300">当前密码<input type="password" aria-invalid={!!passwordErrors.current} aria-describedby={passwordErrors.current ? 'current-password-error' : undefined} autoComplete="current-password" required maxLength={128} value={current} onChange={e => { setCurrent(e.target.value); setPasswordErrors(previous => ({ ...previous, current: '' })); }} className={input} disabled={!!pending} /></label>
        {passwordErrors.current && <p id="current-password-error" role="alert" className="text-xs text-red-600">{passwordErrors.current}</p>}
        <label className="block text-sm text-slate-700 dark:text-slate-300">新密码<input type="password" aria-invalid={!!passwordErrors.password} aria-describedby="new-password-rule new-password-error" autoComplete="new-password" required minLength={10} maxLength={128} value={password} onChange={e => { setPassword(e.target.value); setPasswordErrors(previous => ({ ...previous, password: '', confirm: '' })); }} className={input} disabled={!!pending} /></label>
        <p id="new-password-rule" className="text-xs text-slate-500">10–128 位字符，不可全为空格。</p>
        <p id="new-password-error" role={passwordErrors.password ? 'alert' : undefined} className="text-xs text-red-600">{passwordErrors.password}</p>
        <label className="block text-sm text-slate-700 dark:text-slate-300">确认新密码<input type="password" aria-invalid={!!passwordErrors.confirm} aria-describedby={passwordErrors.confirm ? 'confirm-password-error' : undefined} autoComplete="new-password" required minLength={10} maxLength={128} value={confirm} onChange={e => { setConfirm(e.target.value); setPasswordErrors(previous => ({ ...previous, confirm: '' })); }} className={input} disabled={!!pending} /></label>
        {passwordErrors.confirm && <p id="confirm-password-error" role="alert" className="text-xs text-red-600">{passwordErrors.confirm}</p>}
        <button disabled={!!pending} className="px-5 py-2.5 rounded-xl bg-slate-800 dark:bg-slate-700 text-white disabled:opacity-50 flex gap-2 items-center">{pending === 'password' && <Loader2 className="w-4 h-4 animate-spin" />}更新密码</button>
      </form>
    </section>
    <button disabled={!!pending} onClick={() => void run('logout', logout)} className="flex items-center gap-2 px-5 py-3 text-red-600 hover:bg-red-50 rounded-xl disabled:opacity-50"><LogOut className="w-4 h-4" />退出登录</button>
  </div>;
}

