import { createContext, useCallback, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { authApi } from '../api/auth';
import { AUTH_EXPIRED_EVENT, setCsrfToken } from '../api/authSession';
import type { CredentialsRequest, UserProfile } from '../types/auth';
import { ROUTES } from '../constants/routes';

interface AuthContextValue {
  user: UserProfile | null;
  loading: boolean;
  startupError: string;
  refresh: () => Promise<void>;
  login: (credentials: CredentialsRequest) => Promise<void>;
  logout: () => Promise<void>;
  updateProfile: (displayName: string) => Promise<void>;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [loading, setLoading] = useState(true);
  const [startupError, setStartupError] = useState('');
  const generation = useRef(0);
  const clear = useCallback(() => {
    generation.current++;
    setCsrfToken(null); setUser(null); setLoading(false);
  }, []);
  const refresh = useCallback(async () => {
    const active = ++generation.current;
    setLoading(true);
    setStartupError('');
    try {
      const session = await authApi.me();
      if (generation.current !== active) return;
      setCsrfToken(session.csrfToken);
      setUser(session.user);
    } catch (error) {
      if (generation.current !== active) return;
      clear();
      if (!(error instanceof Error && error.message.includes('登录'))) {
        setStartupError(error instanceof Error ? error.message : '无法连接服务');
      }
    } finally { if (generation.current === active) setLoading(false); }
  }, [clear]);
  useEffect(() => {
    void refresh();
    window.addEventListener(AUTH_EXPIRED_EVENT, clear);
    return () => {
      generation.current++;
      window.removeEventListener(AUTH_EXPIRED_EVENT, clear);
    };
  }, [clear, refresh]);
  const login = async (credentials: CredentialsRequest) => {
    const active = ++generation.current;
    const session = await authApi.login(credentials);
    if (generation.current !== active) return;
    setCsrfToken(session.csrfToken);
    setUser(session.user);
    setStartupError('');
  };
  const logout = async () => { await authApi.logout(); clear(); };
  const updateProfile = async (displayName: string) => {
    const active = generation.current;
    const updated = await authApi.updateProfile(displayName);
    if (generation.current === active) setUser(updated);
  };
  const changePassword = async (currentPassword: string, newPassword: string) => {
    await authApi.changePassword(currentPassword, newPassword);
    clear();
  };
  return <AuthContext.Provider value={{ user, loading, startupError, refresh, login, logout, updateProfile, changePassword }}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('AuthProvider 未初始化');
  return context;
}

export function RequireAuth({ children }: { children: ReactNode }) {
  const { user, loading, startupError, refresh } = useAuth();
  const location = useLocation();
  if (loading) return <div className="min-h-screen flex items-center justify-center" role="status"><Loader2 className="w-7 h-7 animate-spin text-primary-500" /><span className="sr-only">正在恢复登录状态</span></div>;
  if (startupError) return <div className="min-h-screen flex flex-col gap-4 items-center justify-center"><p role="alert">{startupError}</p><button className="px-5 py-2 rounded-lg bg-primary-500 text-white" onClick={() => void refresh()}>重新连接</button></div>;
  if (!user) return <Navigate to={ROUTES.login} replace state={{ from: location.pathname + location.search }} />;
  return <>{children}</>;
}

export function RequireAdmin({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  return user?.role === 'ADMIN' ? <>{children}</> : <Navigate to={ROUTES.profile} replace />;
}

