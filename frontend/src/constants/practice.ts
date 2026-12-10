import type { Mastery, QuestionType } from '../types/practice';

export const questionTypes: Record<QuestionType, string> = { BASIC: '基础知识', PROJECT: '项目经历', SYSTEM_DESIGN: '系统设计', BEHAVIOR: '行为问题', SCENARIO: '场景分析', ALGORITHM: '算法编程' };
export const masteryLabels: Record<Mastery, string> = { TODO: '待练习', IN_PROGRESS: '练习中', MASTERED: '已掌握' };
export const weaknessReasons = ['概念错误', '关键点遗漏', '缺少项目证据', '表达不完整', '逻辑不清', '答非所问'];
export const attemptStatuses: Record<string, string> = { DRAFT: '未提交', PENDING: '分析中', COMPLETED: '已完成', PARTIAL: '部分可用', FAILED: '分析失败' };
