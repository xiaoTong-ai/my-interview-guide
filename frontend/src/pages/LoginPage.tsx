import { useState, type FormEvent } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import { ArrowRight, Eye, EyeOff, Loader2, LockKeyhole, Mic, Moon, Sparkles, Sun, UserRound } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { authApi } from '../api/auth';
import { useTheme } from '../hooks/useTheme';
import { ROUTES } from '../constants/routes';
import '../styles/login.css';

type FieldName = 'username' | 'password' | 'confirm';

export default function LoginPage() {
  const { user, loading, startupError, login, refresh } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const [register, setRegister] = useState(false);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [stage, setStage] = useState<'idle' | 'creating' | 'logging-in'>('idle');
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<FieldName, string>>>({});
  const submitting = stage !== 'idle';
  const navigate = useNavigate();
  const location = useLocation();
  const from = (location.state as { from?: string } | null)?.from;
  const destination = from?.startsWith('/') && !from.startsWith('//') && from !== ROUTES.login ? from : ROUTES.home;
  if (!loading && user) return <Navigate to={destination} replace />;
  const validateField = (field: FieldName) => {
    if (field === 'username') {
      if (!username.trim()) return '请输入账号';
      if (!/^[A-Za-z0-9_]{3,40}$/.test(username.trim())) return '账号需为 3–40 位字母、数字或下划线';
    } else if (field === 'password') {
      if (!password.trim()) return '请输入密码';
      if (password.length < 10 || password.length > 128) return '密码长度需为 10–128 位字符';
    } else if (register) {
      if (!confirm) return '请再次输入密码';
      if (password !== confirm) return '两次输入的密码不一致';
    }
    return undefined;
  };
  const clearFieldError = (field: FieldName) => {
    setFieldErrors(previous => ({ ...previous, [field]: undefined, ...(field === 'password' ? { confirm: undefined } : {}) }));
    setError('');
  };
  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (submitting || loading) return;
    setError('');
    const credentials = { username: username.trim(), password };
    const names: FieldName[] = register ? ['username', 'password', 'confirm'] : ['username', 'password'];
    const errors = Object.fromEntries(names.map(name => [name, validateField(name)]));
    setFieldErrors(errors);
    const firstInvalid = names.find(name => errors[name]);
    if (firstInvalid) {
      const input = event.currentTarget.elements.namedItem(firstInvalid);
      if (input instanceof HTMLElement) input.focus();
      return;
    }
    if (register) {
      setStage('creating');
      try {
        await authApi.register(credentials);
      } catch (reason) {
        const message = reason instanceof Error ? reason.message : '创建账号失败，请重试';
        if (message === '该账号不可用，请更换账号') {
          setFieldErrors({ username: '该账号已被注册，请更换账号' });
        } else {
          setError(message);
        }
        setStage('idle');
        return;
      }
      setRegister(false);
      setConfirm('');
      setShowPassword(false);
      setShowConfirm(false);
    }
    setStage('logging-in');
    try {
      await login(credentials);
      navigate(destination, { replace: true });
    } catch (reason) {
      setError(register ? '账号已创建，自动登录失败，请重试登录' : reason instanceof Error ? reason.message : '登录失败，请重试');
    } finally { setStage('idle'); }
  };
  const disabled = submitting || loading;
  const fields = [
    { name: 'username' as const, label: '账号', value: username, setValue: setUsername, placeholder: '请输入账号', rule: '3–40 位字母、数字或下划线', min: 3, max: 40, visible: true, toggle: undefined },
    { name: 'password' as const, label: '密码', value: password, setValue: setPassword, placeholder: '请输入密码', rule: '10–128 位字符，不可全为空格', min: 10, max: 128, visible: showPassword, toggle: () => setShowPassword(value => !value) },
    ...(register ? [{ name: 'confirm' as const, label: '确认密码', value: confirm, setValue: setConfirm, placeholder: '再次输入密码', rule: undefined, min: 10, max: 128, visible: showConfirm, toggle: () => setShowConfirm(value => !value) }] : []),
  ];
  return (
    <div className="cobalt-login">
      <header className="cobalt-header">
        <div className="cobalt-brand"><span className="cobalt-brand-mark"><Sparkles size={18} aria-hidden="true" /></span><span>InterviewGuide<small>智能面试</small></span></div>
        <div className="cobalt-header-end"><span>给每一段真实经历，一个被听见的机会。</span><button type="button" className="cobalt-theme" onClick={toggleTheme} aria-label={theme === 'dark' ? '切换浅色模式' : '切换深色模式'}>{theme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}</button></div>
      </header>
      <main className="cobalt-scene">
        <div className="cobalt-orbit" aria-hidden="true" />
        <section className="cobalt-copy" aria-labelledby="login-story-title">
          <div className="cobalt-flower" aria-hidden="true" />
          <h1 id="login-story-title">先打个招呼，<br />再聊聊你的<br />闪光点。</h1>
          <p>不必把自己准备成标准答案。<br />从真实经历开始，慢慢找到<br />属于你的表达方式。</p>
          <div className="cobalt-footnote">这里，允许你多练一次。</div>
        </section>
        <section className="cobalt-ticket" aria-labelledby="login-form-title">
          <h2 id="login-form-title">{register ? '创建你的练习空间' : '欢迎回来'}</h2>
          <div className="cobalt-modes" role="group" aria-label="登录与注册">
            {[false, true].map(mode => <button key={String(mode)} type="button" aria-pressed={register === mode} disabled={disabled} onClick={() => { if (register === mode) return; setRegister(mode); setError(''); setFieldErrors({}); setConfirm(''); setShowPassword(false); setShowConfirm(false); }}>{mode ? '创建账号' : '登录'}</button>)}
          </div>
          {startupError && <div role="alert" className="cobalt-warning">{startupError}<button type="button" disabled={disabled} onClick={() => void refresh()}>重新连接</button></div>}
          <form noValidate onSubmit={submit} aria-busy={disabled}>
            {fields.map(field => (
              <div className="cobalt-field" key={field.name}>
                <label htmlFor={`login-${field.name}`}>{field.label}</label>
                <div className="cobalt-input-wrap">
                  {field.name === 'username' ? <UserRound size={16} aria-hidden="true" /> : <LockKeyhole size={16} aria-hidden="true" />}
                  <input id={`login-${field.name}`} name={field.name} type={field.visible ? 'text' : 'password'} autoComplete={field.name === 'username' ? 'username' : field.name === 'confirm' || register ? 'new-password' : 'current-password'} required minLength={field.min} maxLength={field.max} pattern={field.name === 'username' ? '[A-Za-z0-9_]{3,40}' : undefined} spellCheck={false} autoCapitalize="none" aria-invalid={!!fieldErrors[field.name]} aria-describedby={[register && field.rule ? `login-${field.name}-rule` : '', fieldErrors[field.name] ? `login-${field.name}-error` : ''].filter(Boolean).join(' ') || undefined} value={field.value} onChange={event => { field.setValue(event.target.value); clearFieldError(field.name); }} onBlur={() => { if (!disabled) setFieldErrors(previous => ({ ...previous, [field.name]: validateField(field.name), ...(field.name === 'password' && register && confirm ? { confirm: validateField('confirm') } : {}) })); }} disabled={disabled} placeholder={field.placeholder} />
                  {field.toggle && <button type="button" className="cobalt-password-toggle" disabled={disabled} onClick={field.toggle} aria-label={`${field.visible ? '隐藏' : '显示'}${field.label}`} aria-pressed={field.visible}>{field.visible ? <EyeOff size={17} /> : <Eye size={17} />}</button>}
                </div>
                {register && field.rule && <p className="cobalt-field-rule" id={`login-${field.name}-rule`}>{field.rule}</p>}
                {fieldErrors[field.name] && <p className="cobalt-field-error" id={`login-${field.name}-error`} role="alert">{fieldErrors[field.name]}</p>}
              </div>
            ))}
            {error && <p id="auth-form-error" role="alert" className="cobalt-error">{error}</p>}
            <button type="submit" disabled={disabled} className="cobalt-submit">{disabled && <Loader2 size={17} className="cobalt-spinner" aria-hidden="true" />}<span aria-live="polite">{stage === 'creating' ? '正在创建账号…' : stage === 'logging-in' ? '正在登录…' : loading ? '正在恢复登录状态…' : register ? '注册并进入练习空间' : '登录并进入'}</span>{!disabled && <ArrowRight size={17} aria-hidden="true" />}</button>
          </form>
          {!register && <details className="cobalt-recovery"><summary>忘记密码？</summary><p>暂不支持自助重置密码。请联系此平台的部署管理员，协助核实可用的账号恢复方式。</p></details>}
          <p className="cobalt-note">简历、知识库与面试记录按账号独立保存。</p>
        </section>
        <aside className="cobalt-side">
          <blockquote className="cobalt-quote"><span aria-hidden="true">“</span><p>那些曾经说不清楚的经历，<br />会在一次次练习里，<br />慢慢有了自己的形状。</p><footer>致认真准备的你</footer></blockquote>
          <div className="cobalt-stamp" aria-hidden="true"><Mic size={27} /><span>尽管开口</span><small>认真倾听每次表达</small></div>
        </aside>
      </main>
      <footer className="cobalt-bottom"><span>InterviewGuide · 让练习，也有温度。</span><span>从真实经历出发，让表达更从容。</span></footer>
    </div>
  );
}
