export interface AnalysisAdvice { category: string; priority: string; issue: string; recommendation: string; }
export interface ResumeContent {
  layout?: ResumeLayout | null;
  documentText?: string | null;
  name: string; role: string; contact: string; summary: string;
  skills: string; experience: string; education: string; other: string;
}
export interface RewriteSuggestion {
  id: string; field: keyof ResumeContent; issue: string; before: string;
  after: string; missingInformation: string; suggestionIndex?: number | null;
}
export interface ResumeRevision {
  resumeId: number; id: number; revision: number; contentHash: string;
  content: ResumeContent; template: 'blue' | 'classic'; accepted: string[];
  createdAt: string; status: 'IDLE' | 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED';
  error: string | null;
  analysis: { overallScore: number; summary: string; strengths: string[]; suggestions?: AnalysisAdvice[] } | null;
  suggestions: RewriteSuggestion[];
  rewriteTask?: { status: 'IDLE' | 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED'; suggestionIndex: number | null; error: string | null; startedAt: string | null; expiresAt?: string | null };
}
export interface ResumeDraftRequest {
  baseRevision: number; content: ResumeContent; template: 'blue' | 'classic'; accepted: string[];
}
export const RESUME_FIELDS: { key: keyof ResumeContent; label: string; max: number }[] = [
  { key: 'name', label: '姓名', max: 100 }, { key: 'role', label: '求职意向', max: 200 },
  { key: 'contact', label: '联系方式', max: 1000 }, { key: 'summary', label: '个人简介', max: 10000 },
  { key: 'skills', label: '专业技能', max: 15000 }, { key: 'experience', label: '工作与项目经历', max: 30000 },
  { key: 'education', label: '教育经历', max: 10000 }, { key: 'other', label: '其他信息', max: 20000 },
];
export interface ResumeBasics { name: string; role: string; phone: string; email: string; gender: string; age: string; location: string; website: string; notes: string; }
export interface ResumeEntry { id: string; title: string; subtitle: string; startDate: string; endDate: string; details: string; }
export interface ResumeSection { id: string; kind: string; title: string; entries: ResumeEntry[]; }
export interface ResumeLayout { basics: ResumeBasics; sections: ResumeSection[]; }
