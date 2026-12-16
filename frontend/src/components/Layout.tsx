import {Link, Outlet, useLocation, useNavigate} from 'react-router-dom';
import {BookOpen, Calendar, ChevronRight, Database, FileStack, Home, ChevronDown, MessageSquare, Moon, Settings, Sparkles, Sun, Upload, Users} from 'lucide-react';
import {useTheme} from '../hooks/useTheme';
import {useEffect, useState} from 'react';
import { dynamicConfig } from '../utils/dynamicInterview';
import UnifiedInterviewModal, {UnifiedInterviewConfig} from './UnifiedInterviewModal';
import {ROUTES} from '../constants/routes';
import { createUuid } from '../utils/uuid';
import { useAuth } from '../contexts/AuthContext';

interface NavItem {
  id: string;
  path: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  description?: string;
}

interface NavGroup {
  id: string;
  title: string;
  items: NavItem[];
}

export default function Layout() {
  const { user } = useAuth();
  const location = useLocation();
  const currentPath = location.pathname;
  const {theme, toggleTheme} = useTheme();
  const navigate = useNavigate();
  const [moreOpen, setMoreOpen] = useState(false);
  useEffect(() => { setMoreOpen(false); }, [currentPath]);
  const [interviewModalPreset, setInterviewModalPreset] = useState<{
    defaultMode: 'text' | 'voice';
    defaultResumeId?: number;
    title: string;
    subtitle: string;
    startButtonText: string;
  } | null>(null);

  const openInterviewModalWithResume = (resumeId: number) => {
    setInterviewModalPreset({
      defaultMode: 'text',
      defaultResumeId: resumeId,
      title: '开始模拟面试',
      subtitle: '配置面试参数，开始练习',
      startButtonText: '开始面试',
    });
  };

  const handleInterviewStart = (config: UnifiedInterviewConfig) => {
    setInterviewModalPreset(null);
    if (config.dynamicEnabled) {
      navigate(ROUTES.dynamicCreate(createUuid()), { state: { dynamicConfig: dynamicConfig(config) } });
      return;
    }
    if (config.mode === 'text') {
      navigate(ROUTES.interviewCreate(createUuid()), {
        state: {
          returnTo: interviewModalPreset?.defaultResumeId ? `/history/${interviewModalPreset.defaultResumeId}` : ROUTES.interviewHub,
          resumeId: config.resumeId,
          interviewConfig: {
            skillId: config.skillId,
            difficulty: config.difficulty,
            questionCount: config.questionCount,
            llmProvider: config.llmProvider,
          },
        },
      });
      return;
    }

    const params = new URLSearchParams({
      skillId: config.skillId,
      difficulty: config.difficulty,
    });
    navigate(`/voice-interview?${params.toString()}`, {
      state: {
        voiceConfig: {
          skillId: config.skillId,
          difficulty: config.difficulty,
          techEnabled: true,
          projectEnabled: true,
          hrEnabled: true,
          plannedDuration: config.plannedDuration,
          resumeId: config.resumeId,
          llmProvider: config.llmProvider,
        },
      },
    });
  };

  // 按业务模块组织的导航项
  const navGroups: NavGroup[] = [
    {
      id: 'interview',
      title: '面试准备',
      items: [
        { id: 'resumes', path: '/history', label: '简历管理', icon: FileStack, description: '管理简历，AI 分析' },
        { id: 'interview-hub', path: '/interview-hub', label: '模拟面试', icon: Sparkles, description: '文字/语音面试练习' },
        { id: 'interviews', path: '/interviews', label: '面试记录', icon: Users, description: '查看面试历史' },
        { id: 'algorithms', path: ROUTES.algorithms, label: '算法练习', icon: BookOpen, description: 'Java 编码、判题与错题重练' },
        { id: 'question-book', path: ROUTES.questionBook, label: '薄弱题本', icon: BookOpen, description: '收藏、学习与单题重练' },
        { id: 'interview-schedule', path: '/interview-schedule', label: '面试日程', icon: Calendar, description: '管理面试安排' },
      ],
    },
    {
      id: 'knowledge',
      title: '知识库',
      items: [
        { id: 'kb-manage', path: '/knowledgebase', label: '个人知识库', icon: Database, description: '资料、问答与面试练习' },
        { id: 'kb-interview', path: '/knowledgebase-interview', label: '知识库面试', icon: BookOpen, description: '题库维护与面试' },
        { id: 'chat', path: '/knowledgebase/chat', label: '问答助手', icon: MessageSquare, description: '基于知识库问答' },
      ],
    },
    {
      id: 'system',
      title: '系统',
      items: [
        { id: 'settings', path: '/settings', label: '设置', icon: Settings, description: '管理模型和语音服务' },
      ],
    },
  ];

  // 判断当前页面是否匹配导航项
  const isActive = (path: string) => {
    if (path.startsWith('#')) return false;
    if (path === '/history') {
      return currentPath === '/history'
        || currentPath.startsWith('/history/')
        || currentPath === '/upload';
    }
    if (path === '/interview-hub') {
      return currentPath === '/interview-hub'
        || currentPath === ROUTES.interview
        || currentPath.startsWith('/interview/')
        || currentPath.startsWith('/voice-interview');
    }
    if (path === '/knowledgebase') {
      return currentPath === '/knowledgebase' || currentPath === '/knowledgebase/upload';
    }
    return currentPath.startsWith(path);
  };

  const viewingReport = currentPath.startsWith(ROUTES.interviewHistory)
    || /^\/voice-interview\/[^/]+\/(evaluation|recordings)/.test(currentPath);
  const primaryNav = [
    { path: ROUTES.home, label: '首页', icon: Home, active: currentPath === ROUTES.home },
    { path: ROUTES.interviewHub, label: '模拟面试', icon: Sparkles, active: isActive(ROUTES.interviewHub) && !viewingReport },
    { path: ROUTES.interviewHistory, label: '面试报告', icon: Users, active: viewingReport },
  ];
  const secondaryNav = navGroups.map(group => ({
    ...group,
    items: group.items.filter(item => !['interview-hub', 'interviews'].includes(item.id)
      && (item.id !== 'settings' || user?.role === 'ADMIN')),
  })).filter(group => group.items.length > 0);
  const activeSecondary = secondaryNav.flatMap(group => group.items).find(item => isActive(item.path));

  return (
    <div className="app-shell">
      <a href={`${location.pathname}${location.search}#main-content`} onClick={event => { event.preventDefault(); document.getElementById('main-content')?.focus(); document.getElementById('main-content')?.scrollIntoView(); }} className="app-skip-link">跳转到主要内容</a>
      <header className="app-header">
        <div className="app-header-inner">
          <Link to={ROUTES.home} className="app-brand" aria-label="InterviewGuide 首页">
            <span className="app-brand-mark"><Sparkles className="h-5 w-5" /></span>
            <span>InterviewGuide</span><span className="app-brand-caption">智能面试</span>
          </Link>
          <nav className="app-main-nav" aria-label="主导航">
            {primaryNav.map(item => <Link key={item.path} to={item.path} aria-current={item.active ? 'page' : undefined} className={'app-nav-link ' + (item.active ? 'is-active' : '')}>
              <item.icon className="h-4 w-4" /><span>{item.label}</span>
            </Link>)}
            <button type="button" onClick={() => setMoreOpen(!moreOpen)} aria-expanded={moreOpen} aria-controls="app-feature-navigation" className={'app-nav-link ' + (activeSecondary || moreOpen ? 'is-active' : '')}>
              更多功能<ChevronDown className={'h-3.5 w-3.5 transition-transform ' + (moreOpen ? 'rotate-180' : '')} />
            </button>
          </nav>
          <div className="app-account">
            <button type="button" onClick={toggleTheme} className="app-icon-button" aria-label={theme === 'dark' ? '切换浅色模式' : '切换深色模式'} title={theme === 'dark' ? '切换浅色模式' : '切换深色模式'}>
              {theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
            <Link to={ROUTES.profile} className="app-profile" aria-label="个人资料与账号安全">
              <span className="app-avatar">{(user?.displayName || '我').slice(0, 1)}</span><span className="app-profile-name">{user?.displayName || '我的账号'}</span>
            </Link>
          </div>
        </div>
        <nav id="app-feature-navigation" className="app-feature-nav" aria-label="全部功能" hidden={!moreOpen} onKeyDown={event => { if (event.key === 'Escape') setMoreOpen(false); }}>
          <div className="app-feature-inner">{secondaryNav.map(group => <div key={group.id}>
            <p className="mb-3 text-xs text-slate-500">{group.title}</p>
            <div className="flex flex-wrap gap-2">{group.items.map(item => <Link key={item.id} to={item.path} aria-current={isActive(item.path) ? 'page' : undefined} className={'app-nav-link ' + (isActive(item.path) ? 'is-active' : '')}>
              <item.icon className="h-4 w-4" />{item.label}
            </Link>)}</div>
          </div>)}</div>
        </nav>
      </header>
      <main id="main-content" className="app-main" tabIndex={-1}>
        {activeSecondary && <div className="mb-6 flex items-center gap-2 text-xs text-slate-500"><Link to={ROUTES.home} className="hover:text-primary-600">首页</Link><ChevronRight className="h-3 w-3" /><span>{activeSecondary.label}</span></div>}
        <Outlet context={{ openInterviewModalWithResume }} />
      </main>
      <footer className="app-footer"><span>InterviewGuide · 记录思考，练好表达</span><Link to={ROUTES.resumeUpload} className="inline-flex items-center gap-2 hover:text-primary-600"><Upload className="h-3.5 w-3.5" />管理我的求职简历</Link></footer>

      {/* 统一面试弹窗 */}
      <UnifiedInterviewModal
        isOpen={interviewModalPreset !== null}
        onClose={() => setInterviewModalPreset(null)}
        onStart={handleInterviewStart}
        defaultMode={interviewModalPreset?.defaultMode || 'text'}
        defaultResumeId={interviewModalPreset?.defaultResumeId}
        hideModeSwitch={interviewModalPreset?.defaultResumeId == null}
        title={interviewModalPreset?.title || '开始模拟面试'}
        subtitle={interviewModalPreset?.subtitle || '选择面试模式和主题，快速开始'}
        startButtonText={interviewModalPreset?.startButtonText || '开始面试'}
      />
    </div>
  );
}
