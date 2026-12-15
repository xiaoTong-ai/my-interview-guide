ALTER TABLE interview_sessions ADD COLUMN IF NOT EXISTS auto_review_prepared BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE voice_interview_sessions ADD COLUMN IF NOT EXISTS auto_review_prepared BOOLEAN NOT NULL DEFAULT FALSE;
