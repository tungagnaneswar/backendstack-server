-- Creates normalized learner onboarding table with UUID keys and PostgreSQL Row-Level Security (RLS).
-- Run against the application database (DB_NAME, e.g. backendstackdb) as PostgreSQL owner.
BEGIN;
SET LOCAL lock_timeout = '5s';

DO $guard$
DECLARE
  uid_type text;
BEGIN
  SELECT data_type INTO uid_type
  FROM information_schema.columns
  WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'id';

  IF uid_type IS DISTINCT FROM 'uuid' THEN
    RAISE EXCEPTION 'Database "%" has public.users.id of type "%" instead of uuid. Run 012_convert_user_ids_to_uuid.sql first.',
      current_database(), coalesce(uid_type, 'missing');
  END IF;
END
$guard$;

CREATE TABLE IF NOT EXISTS public.user_onboarding (
  id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id                  uuid NOT NULL UNIQUE REFERENCES public.users(id) ON DELETE CASCADE,
  experience_stage         text NOT NULL,
  primary_track            text NOT NULL,
  preferred_personality_id text NOT NULL DEFAULT 'friendly_conversational',
  daily_goal_minutes       integer NOT NULL CHECK (daily_goal_minutes IN (15, 30, 60)),
  completed_at             timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at               timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE public.user_onboarding ENABLE ROW LEVEL SECURITY;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_policies
    WHERE schemaname = 'public' AND tablename = 'user_onboarding' AND policyname = 'own_onboarding'
  ) THEN
    CREATE POLICY own_onboarding ON public.user_onboarding TO backendstack_app
      USING (user_id = (SELECT bs.actor()))
      WITH CHECK (user_id = (SELECT bs.actor()));
  END IF;
END $$;

GRANT SELECT, INSERT, UPDATE ON public.user_onboarding TO backendstack_app;

INSERT INTO public._migrations(filename)
VALUES ('backendstack-011-user-onboarding')
ON CONFLICT DO NOTHING;

COMMIT;
