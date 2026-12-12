export interface AlgorithmCase { input: string; output: string }
export interface AlgorithmProgress { draft: string; revision: number; favorite: boolean; weak: boolean; mastery: string }
export interface AlgorithmProblem {
  id: string; version: number; title: string; difficulty: string; tags: string; description: string;
  starter: string; samples: AlgorithmCase[]; source: string; license: string; published: boolean; mine: boolean;
  progress: AlgorithmProgress;
}
export interface AlgorithmPage { items: AlgorithmProblem[]; total: number }
export interface AlgorithmSubmission {
  id: string; problemId: string; problemVersion: number; code: string; mode: string; status: string;
  passed: number; total: number; output: string | null; diagnostic: string | null; createdAt: string;
}
export interface AlgorithmProblemRequest {
  title: string; difficulty: string; tags: string; description: string; starter: string;
  samples: AlgorithmCase[]; tests: AlgorithmCase[]; referenceCode: string; explanation: string;
  source: string; license: string; published: boolean;
}
