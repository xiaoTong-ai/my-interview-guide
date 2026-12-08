CREATE TABLE app_users (
  id VARCHAR(36) PRIMARY KEY,
  username VARCHAR(40) NOT NULL UNIQUE,
  password_hash VARCHAR(256) NOT NULL,
  display_name VARCHAR(60) NOT NULL,
  role VARCHAR(16) NOT NULL DEFAULT 'USER',
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  auth_version INTEGER NOT NULL DEFAULT 0,
  row_version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 历史记录保持 NULL，必须显式指定迁移账号后离线回填，不能自动公开或认领。
ALTER TABLE resumes ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);
ALTER TABLE knowledge_bases ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);
ALTER TABLE interview_sessions ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);
ALTER TABLE voice_interview_sessions ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);
ALTER TABLE rag_chat_sessions ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);
ALTER TABLE interview_schedule ADD COLUMN owner_id VARCHAR(36) REFERENCES app_users(id);

-- 同时兼容 Flyway 初始化和 Hibernate 历史建表时生成的单列唯一约束名称。
DO $$
DECLARE
  item RECORD;
BEGIN
  FOR item IN
    SELECT c.conname, t.relname
    FROM pg_constraint c
    JOIN pg_class t ON t.oid = c.conrelid
    JOIN pg_namespace n ON n.oid = t.relnamespace
    JOIN pg_attribute a ON a.attrelid = t.oid AND a.attname = 'file_hash'
    WHERE n.nspname = current_schema()
      AND t.relname IN ('resumes', 'knowledge_bases')
      AND c.contype = 'u' AND c.conkey = ARRAY[a.attnum]::smallint[]
  LOOP
    EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I', item.relname, item.conname);
  END LOOP;
END $$;
DROP INDEX IF EXISTS idx_resume_hash;
DROP INDEX IF EXISTS idx_kb_hash;
CREATE UNIQUE INDEX idx_resume_owner_hash ON resumes(owner_id, file_hash);
CREATE UNIQUE INDEX idx_kb_owner_hash ON knowledge_bases(owner_id, file_hash);
CREATE INDEX idx_interview_owner_created ON interview_sessions(owner_id, created_at);
CREATE INDEX idx_voice_owner_updated ON voice_interview_sessions(owner_id, updated_at);
CREATE INDEX idx_rag_owner_updated ON rag_chat_sessions(owner_id, updated_at);
CREATE INDEX idx_schedule_owner_time ON interview_schedule(owner_id, interview_time);
