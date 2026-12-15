ALTER TABLE interview_schedule ADD COLUMN duration_minutes INTEGER NOT NULL DEFAULT 30;
ALTER TABLE interview_schedule ADD CONSTRAINT schedule_duration_range CHECK (duration_minutes BETWEEN 1 AND 1440);
