ALTER TABLE voice_interview_sessions ADD COLUMN avatar_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE voice_interview_sessions ADD COLUMN avatar_character VARCHAR(32) NOT NULL DEFAULT 'nova';
ALTER TABLE voice_interview_sessions ADD COLUMN avatar_voice VARCHAR(64) NOT NULL DEFAULT 'default';
CREATE TABLE avatar_playback_events (
  id VARCHAR(36) PRIMARY KEY,
  session_id BIGINT NOT NULL REFERENCES voice_interview_sessions(id) ON DELETE CASCADE,
  attempt_id VARCHAR(36) NOT NULL,
  turn_id BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL,
  fragment_index INTEGER NOT NULL,
  played_ms BIGINT NOT NULL,
  received_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_avatar_events_session ON avatar_playback_events(session_id, received_at);
