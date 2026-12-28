-- Drops the removed Support and Jobs tables, cleans permissions, and updates RLS/analytics.
DROP TRIGGER IF EXISTS audit_gifts ON public.support_gift_cards;
DROP TRIGGER IF EXISTS audit_content ON public.jobs;

DROP TABLE IF EXISTS public.support_gift_cards CASCADE;
DROP TABLE IF EXISTS public.support_feedback CASCADE;
DROP TABLE IF EXISTS public.saved_jobs CASCADE;
DROP TABLE IF EXISTS public.jobs CASCADE;

UPDATE public.users
SET permissions = array_remove(array_remove(permissions, 'jobs'), 'support')
WHERE permissions && ARRAY['jobs', 'support'];

ALTER TABLE public.users DROP CONSTRAINT IF EXISTS allowed_permissions,
  ADD CONSTRAINT allowed_permissions CHECK (
    (role = 'admin' OR cardinality(permissions) = 0)
    AND permissions <@ ARRAY['content','courses','lessons','problems','articles','resources',
                             'interviews','quizzes','users','analytics','billing']
    AND array_position(permissions, NULL) IS NULL
  );

DROP POLICY IF EXISTS support ON public.contact_messages;
DROP POLICY IF EXISTS users_contact ON public.contact_messages;
CREATE POLICY users_contact ON public.contact_messages TO backendstack_app
  USING ((SELECT bs.can('users'))) WITH CHECK ((SELECT bs.can('users')));

CREATE OR REPLACE FUNCTION bs.analytics() RETURNS TABLE("Metric" text, "Total" bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  IF NOT bs.can('analytics') THEN RAISE insufficient_privilege; END IF;
  RETURN QUERY SELECT 'Accounts',count(*) FROM public.users
    UNION ALL SELECT 'Completed lessons',count(*) FROM public.lesson_completions
    UNION ALL SELECT 'Practice runs',count(*) FROM public.practice_attempts WHERE mode='run'
    UNION ALL SELECT 'Practice submissions',count(*) FROM public.practice_attempts WHERE mode='submit'
    UNION ALL SELECT 'Personal solves',count(*) FROM public.practice_solves
    UNION ALL SELECT 'Pinned resources',count(*) FROM public.pinned_resources
    UNION ALL SELECT 'Active subscriptions',count(*) FROM public.user_subscriptions WHERE status='active' AND expires_at>now();
END $$;
