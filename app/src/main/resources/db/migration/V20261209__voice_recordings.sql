-- 独立账本保留原始轮次；删除会话后媒体墓碑供异步清理，不使用级联删除。
CREATE TABLE voice_turns (
  id BIGSERIAL PRIMARY KEY,
  session_id BIGINT NOT NULL,
  parent_turn_id BIGINT,
  sequence_num INTEGER NOT NULL,
  speaker VARCHAR(255) NOT NULL,
  phase VARCHAR(255),
  original_text TEXT,
  submitted_text TEXT,
  status VARCHAR(255) NOT NULL,
  started_at TIMESTAMP NOT NULL,
  ended_at TIMESTAMP,
  media_deleted BOOLEAN NOT NULL DEFAULT FALSE,
  capture_error VARCHAR(500),
  config_snapshot TEXT,
  playback_status VARCHAR(255),
  playback_started_at TIMESTAMP,
  playback_ended_at TIMESTAMP,
  played_ms BIGINT,
  UNIQUE(session_id, sequence_num)
);
CREATE TABLE voice_clips (
  id VARCHAR(36) PRIMARY KEY,
  session_id BIGINT NOT NULL,
  turn_id BIGINT NOT NULL REFERENCES voice_turns(id),
  segment_index INTEGER NOT NULL,
  object_key VARCHAR(255) NOT NULL,
  status VARCHAR(255) NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  byte_size BIGINT NOT NULL,
  duration_ms BIGINT NOT NULL,
  created_at TIMESTAMP NOT NULL,
  updated_at TIMESTAMP NOT NULL,
  error VARCHAR(500),
  UNIQUE(turn_id, segment_index)
);
CREATE INDEX idx_voice_clips_queue ON voice_clips(status, updated_at);
CREATE INDEX idx_voice_clips_session ON voice_clips(session_id);
