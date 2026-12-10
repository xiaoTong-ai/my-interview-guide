ALTER TABLE voice_interview_sessions ADD COLUMN media_mode VARCHAR(16) NOT NULL DEFAULT 'VOICE';
ALTER TABLE voice_interview_sessions ADD COLUMN video_media_deleted BOOLEAN NOT NULL DEFAULT FALSE;
-- 不使用会话级联删除，媒体任务必须在删除会话之后继续完成对象清理。
CREATE TABLE video_segments (
  id VARCHAR(36) PRIMARY KEY,
  session_id BIGINT NOT NULL,
  owner_id VARCHAR(36) NOT NULL,
  question_id VARCHAR(255) NOT NULL,
  question_text TEXT NOT NULL,
  segment_index INTEGER NOT NULL,
  camera_enabled BOOLEAN NOT NULL,
  duration_ms BIGINT NOT NULL,
  byte_size BIGINT NOT NULL,
  sha256 VARCHAR(64) NOT NULL,
  status VARCHAR(255) NOT NULL,
  error VARCHAR(500),
  task_token VARCHAR(36),
  lease_until TIMESTAMP WITH TIME ZONE,
  created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_video_session ON video_segments(session_id, created_at);
CREATE INDEX idx_video_jobs ON video_segments(status, lease_until);
