-- Keep cleanup records after a parent interview is deleted.
CREATE TABLE avatar_render_sessions (
  id VARCHAR(36) PRIMARY KEY,
  session_id BIGINT NOT NULL,
  owner_id VARCHAR(36) NOT NULL,
  remote_id VARCHAR(36),
  status VARCHAR(16) NOT NULL,
  lease_until TIMESTAMP WITH TIME ZONE NOT NULL,
  turn_id BIGINT,
  command_id VARCHAR(36)
);
CREATE INDEX idx_avatar_render_cleanup ON avatar_render_sessions(status, lease_until);
CREATE INDEX idx_avatar_render_owner ON avatar_render_sessions(owner_id, status);
