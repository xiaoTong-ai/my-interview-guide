import RouteTitle from './components/RouteTitle';
import { BrowserRouter, Navigate, Route, Routes, useLocation, useNavigate, useOutletContext, useParams, useSearchParams } from 'react-router-dom';
import Layout from './components/Layout';
import { RequireAuth, RequireAdmin } from './contexts/AuthContext';
import { useEffect, useState, Suspense, lazy } from 'react';
import { historyApi, type InterviewDetail } from './api/history';
import type { Difficulty } from './components/UnifiedInterviewModal';
import type { CategoryDTO } from './api/skill';
import { Download, Loader2 } from 'lucide-react';
import { ROUTE_PATTERNS, ROUTES } from './constants/routes';
import { createUuid } from './utils/uuid';

// Lazy load components
const DynamicInterviewPage = lazy(() => import('./pages/DynamicInterviewPage'));
const DynamicInterviewCreatePage = lazy(() => import('./pages/DynamicInterviewCreatePage'));
const DynamicInterviewHistory = lazy(() => import('./components/DynamicInterviewHistory'));
const UploadPage = lazy(() => import('./pages/UploadPage'));
const LoginPage = lazy(() => import('./pages/LoginPage'));
const ProfilePage = lazy(() => import('./pages/ProfilePage'));
const HistoryList = lazy(() => import('./pages/HistoryPage'));
const ResumeWorkbenchPage = lazy(() => import('./pages/ResumeWorkbenchPage'));
const ResumeDetailPage = lazy(() => import('./pages/ResumeDetailPage'));
const Interview = lazy(() => import('./pages/InterviewPage'));
const InterviewHistoryPage = lazy(() => import('./pages/InterviewHistoryPage'));
const KnowledgeBaseQueryPage = lazy(() => import('./pages/KnowledgeBaseQueryPage'));
const KnowledgeBaseUploadPage = lazy(() => import('./pages/KnowledgeBaseUploadPage'));
const KnowledgeBaseManagePage = lazy(() => import('./pages/KnowledgeBaseManagePage'));
const KnowledgeWorkspacePage = lazy(() => import('./pages/KnowledgeWorkspacePage'));
const KnowledgeBaseInterviewPage = lazy(() => import('./pages/KnowledgeBaseInterviewLandingPage'));
const KnowledgeBaseInterviewQuestionsPage = lazy(() => import('./pages/KnowledgeBaseInterviewQuestionsPage'));
const KnowledgeBaseInterviewSessionPage = lazy(() => import('./pages/KnowledgeBaseInterviewSessionPage'));
const VoiceInterviewPage = lazy(() => import('./pages/VoiceInterviewPage'));
const VoiceInterviewEvaluationPage = lazy(() => import('./pages/VoiceInterviewEvaluationPage'));
const VoiceRecordingPage = lazy(() => import('./pages/VoiceRecordingPage'));
const TextInterviewTimeline = lazy(() => import('./components/TextInterviewTimeline'));
const InterviewReviewPage = lazy(() => import('./pages/InterviewReviewPage'));
const QuestionBookPage = lazy(() => import('./pages/QuestionBookPage'));
const AlgorithmsPage = lazy(() => import('./pages/AlgorithmsPage'));
const QuestionPracticePage = lazy(() => import('./pages/QuestionPracticePage'));
const InterviewSchedulePage = lazy(() => import('./pages/InterviewSchedulePage'));
const InterviewHubPage = lazy(() => import('./pages/InterviewHubPage'));
const HomePage = lazy(() => import('./pages/HomePage'));
const SettingsPage = lazy(() => import('./pages/SettingsPage'));
const InterviewDetailPanel = lazy(() => import('./components/InterviewDetailPanel'));

// Loading component
const Loading = () => (
  <div className="flex items-center justify-center min-h-[50vh]">
    <div className="w-10 h-10 border-3 border-slate-200 border-t-primary-500 rounded-full animate-spin" />
  </div>
);

// 上传页面包装器
function UploadPageWrapper() {
  const navigate = useNavigate();

  return <UploadPage onBack={() => navigate(ROUTES.resumeHistory)} />;
}

// 历史记录列表包装器
function HistoryListWrapper() {
  const navigate = useNavigate();

  const handleSelectResume = (id: number) => {
    navigate(`/history/${id}`);
  };

  return <HistoryList onSelectResume={handleSelectResume} />;
}

// 简历详情包装器
function ResumeDetailWrapper() {
  const { resumeId } = useParams<{ resumeId: string }>();
  const navigate = useNavigate();
  const { openInterviewModalWithResume } = useOutletContext<{ openInterviewModalWithResume: (resumeId: number) => void }>();

  if (!resumeId) {
    return <Navigate to="/history" replace />;
  }

  const handleBack = () => {
    navigate('/history');
  };

  const handleStartInterview = (id: number) => {
    openInterviewModalWithResume(id);
  };

  return (
    <ResumeDetailPage
      resumeId={parseInt(resumeId, 10)}
      onBack={handleBack}
      onStartInterview={handleStartInterview}
    />
  );
}

interface InterviewEntryState {
  returnTo?: string;
  resumeId?: number;
  resumeText?: string;
  sessionIdToResume?: string;
  interviewConfig?: {
    skillId?: string;
    difficulty?: Difficulty;
    questionCount?: number;
    llmProvider?: string;
    customCategories?: CategoryDTO[];
    jdText?: string;
  };
}

// 模拟面试包装器
function InterviewWrapper() {
  const { resumeId, requestId, activeSessionId } = useParams<{
    resumeId: string;
    requestId: string;
    activeSessionId: string;
  }>();
  const navigate = useNavigate();
  const location = useLocation();
  const entryState = (location.state as InterviewEntryState | undefined) ?? {};
  const [resumeText, setResumeText] = useState<string>('');
  const [resumeError, setResumeError] = useState('');
  const [resumeRetry, setResumeRetry] = useState(0);
  const [loading, setLoading] = useState(true);
  const effectiveResumeId = resumeId ? parseInt(resumeId, 10) : entryState.resumeId;

  useEffect(() => {
    let active = true;
    setLoading(true); setResumeError(''); setResumeText('');
    // 优先从location state获取resumeText
    const stateText = entryState.resumeText;
    if (stateText) {
      setResumeText(stateText);
      setLoading(false);
    } else if (effectiveResumeId) {
      // 如果没有，从API获取简历详情
      historyApi.getResumeDetail(effectiveResumeId)
        .then(resume => {
          if (!active) return;
          if (!resume.resumeText?.trim()) { setResumeError('简历暂时没有可用文本，请确认解析状态后重试'); setLoading(false); return; }
          setResumeText(resume.resumeText);
          setLoading(false);
        })
        .catch(err => {
          if (!active) return;
          setResumeError(err instanceof Error ? err.message : '简历加载失败，请重试');
          setLoading(false);
        });
    } else {
      setLoading(false);
    }
    return () => { active = false; };
  }, [effectiveResumeId, entryState.resumeText, resumeRetry]);

  const handleBack = () => {
    if (entryState.returnTo === ROUTES.interviewHub || entryState.returnTo === ROUTES.resumeHistory || (entryState.returnTo && /^\/history\/\d+$/.test(entryState.returnTo))) { navigate(entryState.returnTo); return; }
    if (effectiveResumeId) {
      navigate(`/history/${effectiveResumeId}`, { replace: false });
      return;
    }
    navigate(ROUTES.interviewHub, { replace: false });
  };

  const handleInterviewComplete = () => {
    // 面试完成后跳转到面试记录页
    navigate('/interviews');
  };

  const handleSessionCreated = (sessionId: string) => {
    navigate(ROUTES.interviewSession(sessionId), { replace: true, state: entryState });
  };

  const dynamicId = activeSessionId ?? entryState.sessionIdToResume;
  if (dynamicId?.startsWith('dyn-')) return <Navigate to={ROUTES.dynamicSession(dynamicId)} replace />;
  if (!requestId && !activeSessionId && !entryState.sessionIdToResume) {
    return (
      <Navigate
        to={ROUTES.interviewCreate(createUuid())}
        replace
        state={{ ...entryState, resumeId: effectiveResumeId }}
      />
    );
  }

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-screen">
        <div className="text-center">
          <div className="w-10 h-10 border-3 border-slate-200 border-t-primary-500 rounded-full mx-auto mb-4 animate-spin" />
          <p className="text-slate-500">加载中...</p>
        </div>
      </div>
    );
  }

  if (resumeError) return <section className="workbench-panel mx-auto max-w-xl" role="alert"><h1 className="text-lg font-semibold">暂时无法使用这份简历</h1><p className="my-4 text-sm text-slate-500">{resumeError}</p><div className="flex gap-3"><button className="btn-primary" onClick={() => setResumeRetry(value => value + 1)}>重试加载简历</button><button className="btn-secondary" onClick={handleBack}>返回</button></div></section>;

  return (
    <Interview
      resumeText={resumeText}
      resumeId={effectiveResumeId}
      sessionIdToResume={activeSessionId ?? entryState.sessionIdToResume}
      requestId={requestId}
      initialConfig={entryState.interviewConfig}
      onBack={handleBack}
      onSessionCreated={handleSessionCreated}
      onInterviewComplete={handleInterviewComplete}
    />
  );
}

function App() {
  return (
    <BrowserRouter><RouteTitle />
      <Suspense fallback={<Loading />}>
        <Routes>
          <Route path={ROUTES.login} element={<LoginPage />} />
          <Route path="/" element={<RequireAuth><Layout /></RequireAuth>}>
            <Route path={ROUTES.profile.slice(1)} element={<ProfilePage />} />
            {/* 默认进入练习首页 */}
            <Route index element={<HomePage />} />

            {/* 上传页面 */}
            <Route path="upload" element={<UploadPageWrapper />} />

            {/* 历史记录列表（简历库） */}
            <Route path="history" element={<HistoryListWrapper />} />

            {/* 简历详情 */}
            <Route path="history/:resumeId" element={<ResumeDetailWrapper />} />
            <Route path={ROUTE_PATTERNS.resumeWorkbench} element={<ResumeWorkbenchPage />} />

            {/* 面试中心 */}
            <Route path="interview-hub" element={<InterviewHubPage />} />

            {/* 面试记录列表 */}
            <Route path="interviews" element={<InterviewHistoryWrapper />} />

            {/* 面试详情报告 */}
            <Route path="interviews/:sessionId" element={<InterviewDetailPageWrapper />} />

            {/* 模拟面试（通用入口） */}
            <Route path={ROUTES.interview.slice(1)} element={<InterviewWrapper />} />

            {/* 创建中的文本面试，请求 ID 用于刷新幂等 */}
            <Route path="interview/dynamic/create/:requestId" element={<DynamicInterviewCreatePage />} />
            <Route path="interview/dynamic/:id" element={<DynamicInterviewPage />} />
            <Route path={ROUTE_PATTERNS.interviewCreate} element={<InterviewWrapper />} />

            {/* 进行中的文本面试，刷新时按会话 ID 恢复 */}
            <Route path={ROUTE_PATTERNS.interviewSession} element={<InterviewWrapper />} />

            {/* 模拟面试 */}
            <Route path="interview/:resumeId" element={<InterviewWrapper />} />

            {/* 语音面试 */}
            <Route path="voice-interview" element={<VoiceInterviewPageWrapper />} />

            {/* 语音面试评估报告 */}
            <Route path="voice-interview/:sessionId/evaluation" element={<VoiceInterviewEvaluationPage />} />
            <Route path={ROUTE_PATTERNS.voiceRecordings} element={<VoiceRecordingPage />} />
            <Route path={ROUTE_PATTERNS.interviewReview} element={<InterviewReviewPage />} />
            <Route path={ROUTE_PATTERNS.questionBook} element={<QuestionBookPage />} />
            <Route path={ROUTE_PATTERNS.algorithms} element={<AlgorithmsPage />} />
            <Route path={ROUTE_PATTERNS.algorithm} element={<AlgorithmsPage />} />
            <Route path={ROUTE_PATTERNS.questionBookEntry} element={<QuestionPracticePage />} />

            {/* 知识库管理 */}
            <Route path="knowledgebase" element={<KnowledgeWorkspacePage />} />
            <Route path="knowledgebase/files" element={<KnowledgeBaseManagePageWrapper />} />
            <Route path="knowledgebase/legacy-chat" element={<KnowledgeBaseQueryPageWrapper />} />

            {/* 知识库面试 */}
            <Route path="knowledgebase-interview" element={<KnowledgeWorkspacePage />} />
            <Route path="knowledgebase-interview/files" element={<KnowledgeBaseInterviewPage />} />
            <Route path="knowledgebase-interview/:knowledgeBaseId/questions" element={<KnowledgeBaseInterviewQuestionsPage />} />
            <Route path="knowledgebase-interview/:knowledgeBaseId/interviews" element={<KnowledgeBaseInterviewHistoryWrapper />} />
            <Route path="knowledgebase-interview/:knowledgeBaseId/interviews/:sessionId" element={<InterviewDetailPageWrapper />} />
            <Route path="knowledgebase-interview/:sessionId" element={<KnowledgeBaseInterviewSessionPage />} />

            {/* 知识库上传 */}
            <Route path="knowledgebase/upload" element={<KnowledgeBaseUploadPageWrapper />} />

            {/* 面试日程管理 */}
            <Route path="interview-schedule" element={<InterviewSchedulePage />} />

            {/* 设置 */}
            <Route path="settings" element={<RequireAdmin><SettingsPage /></RequireAdmin>} />

            {/* 问答助手（知识库聊天） */}
            <Route path="knowledgebase/chat" element={<KnowledgeWorkspacePage />} />
          </Route>

        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}

// 面试记录页面包装器
function InterviewHistoryWrapper() {
  const navigate = useNavigate();
  const { openInterviewModalWithResume } = useOutletContext<{ openInterviewModalWithResume: (resumeId: number) => void }>();

  const handleBack = () => {
    navigate('/history');
  };

  const handleViewInterview = async (sessionId: string, _resumeId?: number) => {
    navigate(ROUTES.interviewDetail(sessionId));
  };

  const handleRestartInterview = (resumeId: number) => {
    openInterviewModalWithResume(resumeId);
  };

  const handleContinueInterview = (sessionId: string) => {
    navigate(ROUTES.interviewSession(sessionId));
  };

  return <InterviewHistoryPage onBack={handleBack} onViewInterview={handleViewInterview} onRestartInterview={handleRestartInterview} onContinueInterview={handleContinueInterview} />;
}

// 知识库面试记录页面包装器
function KnowledgeBaseInterviewHistoryWrapper() {
  const navigate = useNavigate();
  const { knowledgeBaseId } = useParams<{ knowledgeBaseId: string }>();
  const id = knowledgeBaseId ? Number(knowledgeBaseId) : NaN;

  if (Number.isNaN(id)) {
    return <Navigate to="/knowledgebase-interview" replace />;
  }

  const handleBack = () => {
    navigate(`/knowledgebase-interview/${id}/questions`);
  };

  const handleViewInterview = (sessionId: string) => {
    navigate(`/knowledgebase-interview/${id}/interviews/${sessionId}`);
  };

  const handleContinueInterview = (sessionId: string) => {
    navigate(`/knowledgebase-interview/${sessionId}`, { state: { knowledgeBaseId: id } });
  };

  return (
    <InterviewHistoryPage
      knowledgeBaseId={id}
      onBack={handleBack}
      onViewInterview={handleViewInterview}
      onContinueInterview={handleContinueInterview}
    />
  );
}

// 面试详情报告页面包装器
function InterviewDetailPageWrapper() {
  const { sessionId } = useParams<{ sessionId: string }>();
  const { knowledgeBaseId } = useParams<{ knowledgeBaseId?: string }>();
  const navigate = useNavigate();
  const [reviewParams] = useSearchParams();
  const spaceId = Number(reviewParams.get('space')) || undefined;
  const [interview, setInterview] = useState<InterviewDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reload, setReload] = useState(0);
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState('');
  const backTarget = spaceId ? ROUTES.knowledgeSpace(spaceId, 'practice') : knowledgeBaseId
    ? `/knowledgebase-interview/${knowledgeBaseId}/interviews`
    : '/interviews';

  useEffect(() => {
    if (!sessionId) {
      navigate(backTarget);
      return;
    }
    let active = true;
    setLoading(true); setError(''); setInterview(null); setExportError('');
    historyApi.getInterviewDetail(sessionId)
      .then(detail => {
        if (!active) return;
        setInterview(detail);
        setLoading(false);
      })
      .catch((error: unknown) => {
        if (!active) return;
        setError(error instanceof Error ? error.message : '加载面试报告失败');
        setLoading(false);
      });
    return () => { active = false; };
  }, [sessionId, navigate, backTarget, reload]);

  const exportPdf = async () => {
    if (!sessionId || exporting) return;
    setExporting(true); setExportError('');
    try {
      const blob = await historyApi.exportInterviewPdf(sessionId);
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      try {
        link.href = url; link.download = `面试报告_${sessionId.slice(-8)}.pdf`;
        document.body.appendChild(link); link.click();
      } finally { link.remove(); URL.revokeObjectURL(url); }
    } catch (error) {
      setExportError(error instanceof Error ? error.message : '报告下载失败，请重试');
    } finally { setExporting(false); }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center min-h-[50vh]">
        <Loader2 className="w-8 h-8 text-primary-500 animate-spin" />
      </div>
    );
  }

  if (error || !interview) {
    return (
      <div className="flex items-center justify-center min-h-[50vh]">
        <div className="text-center">
          <p role="alert" className="text-red-500 mb-4">{error || '面试记录不存在'}</p>
          <button
            aria-label="返回面试记录" onClick={() => navigate(backTarget)}
            className="px-5 py-2 bg-primary-500 text-white rounded-lg hover:bg-primary-600"
          >
            返回面试记录
          </button>
          <button className="btn-secondary ml-3" onClick={() => setReload(value => value + 1)}>重新加载报告</button>
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-4xl mx-auto">
      <div className="flex items-center gap-3 mb-6">
        <button
          aria-label="返回面试记录" onClick={() => navigate(backTarget)}
          className="p-2 text-slate-400 hover:text-slate-600 hover:bg-slate-100 rounded-lg transition-colors"
        >
          <svg className="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M15 19l-7-7 7-7" />
          </svg>
        </button>
        <h1 className="text-xl font-bold text-slate-900 dark:text-white">
          文字面试报告 #{sessionId!.slice(-8)}
        </h1>
      </div>
      <button onClick={() => navigate(ROUTES.interviewReview('TEXT', sessionId!))} className="btn-primary mb-5">逐题复盘与学习资料</button>
      <div className="mb-5 flex flex-wrap items-center gap-3">
        <button onClick={() => void exportPdf()} disabled={exporting} className="btn-secondary disabled:opacity-50">
          {exporting ? <Loader2 className="h-4 w-4 animate-spin" /> : <Download className="h-4 w-4" />}
          {exporting ? '准备下载…' : '下载 PDF 报告'}
        </button>
        {exportError && <p role="alert" className="text-sm text-red-600">{exportError}</p>}
      </div>
      <InterviewDetailPanel interview={interview} />
      <details className="mt-6 rounded-xl border border-slate-200 p-5 dark:border-slate-700"><summary className="cursor-pointer font-medium">查看完整对话证据与时间线</summary><div className="mt-5">
        {sessionId?.startsWith('dyn-') && <DynamicInterviewHistory id={sessionId} />}
        <TextInterviewTimeline sessionId={sessionId!} />
      </div></details>
    </div>
  );
}
function KnowledgeBaseManagePageWrapper() {
  const navigate = useNavigate();

  const handleUpload = () => {
    navigate(ROUTES.knowledgebaseUpload);
  };

  const handleChat = () => {
    navigate('/knowledgebase/chat');
  };

  return <KnowledgeBaseManagePage onUpload={handleUpload} onChat={handleChat} />;
}

// 知识库问答页面包装器
function KnowledgeBaseQueryPageWrapper() {
  const navigate = useNavigate();
  const location = useLocation();
  const isChatMode = location.pathname === '/knowledgebase/chat';

  const handleBack = () => {
    if (isChatMode) {
      navigate('/knowledgebase');
    } else {
      navigate('/history');
    }
  };

  const handleUpload = () => {
    navigate(ROUTES.knowledgebaseUpload);
  };

  return <KnowledgeBaseQueryPage onBack={handleBack} onUpload={handleUpload} />;
}

// 知识库上传页面包装器
function KnowledgeBaseUploadPageWrapper() {
  const navigate = useNavigate();

  const handleBack = () => {
    navigate('/knowledgebase');
  };

  return <KnowledgeBaseUploadPage onBack={handleBack} />;
}

// 语音面试页面包装器
function VoiceInterviewPageWrapper() {
  return <VoiceInterviewPage />;
}

export default App;
