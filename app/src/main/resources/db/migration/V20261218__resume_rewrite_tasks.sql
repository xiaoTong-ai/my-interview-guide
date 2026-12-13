ALTER TABLE resume_revisions ADD COLUMN IF NOT EXISTS rewrite_status VARCHAR(20) NOT NULL DEFAULT 'IDLE';
ALTER TABLE resume_revisions ADD COLUMN IF NOT EXISTS rewrite_index INTEGER;
ALTER TABLE resume_revisions ADD COLUMN IF NOT EXISTS rewrite_started_at TIMESTAMP;
ALTER TABLE resume_revisions ADD COLUMN IF NOT EXISTS rewrite_token VARCHAR(36);
ALTER TABLE resume_revisions ADD COLUMN IF NOT EXISTS rewrite_error VARCHAR(500);
