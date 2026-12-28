-- Adds configurable AI Interviewer Personality persistence to public.interview_sessions.
-- Run as the PostgreSQL schema/table owner (backendstack_app intentionally lacks DDL privileges).
BEGIN;
SET LOCAL lock_timeout = '5s';

ALTER TABLE public.interview_sessions
  ADD COLUMN IF NOT EXISTS personality_id text NOT NULL DEFAULT 'friendly_conversational',
  ADD COLUMN IF NOT EXISTS personality_name text NOT NULL DEFAULT 'Friendly & Conversational',
  ADD COLUMN IF NOT EXISTS voice_id text,
  ADD COLUMN IF NOT EXISTS question_id uuid REFERENCES public.interview_questions(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS personality_snapshot jsonb;

CREATE INDEX IF NOT EXISTS interview_sessions_user_personality_idx
  ON public.interview_sessions(user_id, personality_id);

-- Allow runtime role to close an active session it owns (RLS policy "own" checks user_id = bs.actor()),
-- while keeping personality_id, personality_name, voice_id, and snapshot immutable after INSERT.
GRANT UPDATE (ended_at) ON public.interview_sessions TO backendstack_app;

INSERT INTO public._migrations(filename)
VALUES ('backendstack-010-interviewer-personality')
ON CONFLICT DO NOTHING;

COMMIT;
