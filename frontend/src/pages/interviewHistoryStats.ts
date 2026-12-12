export interface InterviewStatsItem {
  status: string;
  answeredCount?: number | null;
  evaluateStatus?: string | null;
  overallScore: number | null;
}

export interface InterviewStats {
  totalCount: number;
  completedCount: number;
  averageScore: number | null;
}

export function isCompletedStatus(status: string): boolean {
  return status === 'COMPLETED' || status === 'EVALUATED';
}

export function isEvaluateCompleted(item: InterviewStatsItem): boolean {
  return item.answeredCount !== 0 && (item.evaluateStatus === 'COMPLETED' || item.status === 'EVALUATED');
}

export function getKnowledgeBaseInterviewCategoryLabel(
  category?: string | null,
): string {
  return category?.trim() || '全部方向';
}

export function calculateInterviewStats<T extends InterviewStatsItem>(
  allItems: readonly T[],
  filteredItems: readonly T[],
  isKnowledgeBaseView: boolean,
): InterviewStats {
  const source = isKnowledgeBaseView ? filteredItems : allItems;
  const evaluated = source.filter(isEvaluateCompleted);
  const scored = evaluated.filter(item => typeof item.overallScore === 'number' && Number.isFinite(item.overallScore));
  const totalScore = scored.reduce((sum, item) => sum + item.overallScore!, 0);

  return {
    totalCount: source.length,
    completedCount: scored.length,
    averageScore: scored.length > 0 ? Math.round(totalScore / scored.length) : null,
  };
}
