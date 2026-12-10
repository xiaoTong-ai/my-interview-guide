export interface VideoSegment {
  id: string;
  questionId: string;
  question: string;
  segmentIndex: number;
  cameraEnabled: boolean;
  durationMs: number;
  byteSize: number;
  status: string;
  error: string | null;
  createdAt: string;
}
export interface VideoTimeline {
  video: boolean;
  mediaDeleted: boolean;
  retentionDays: number;
  segments: VideoSegment[];
}
export interface VideoUpload {
  id: string;
  questionId: string;
  segmentIndex: number;
  cameraEnabled: boolean;
  durationMs: number;
  byteSize: number;
  sha256: string;
}
export interface PendingVideo {
  queuedAt: number;
  id: string;
  sessionId: number;
  metadata: VideoUpload;
  blob: Blob;
}
