-- Migrates public.users.id and all referencing foreign keys / bs.* security functions
-- from sequential integers to UUIDs (idempotent, preserves existing records).
-- Run as PostgreSQL schema owner against backendstackdb.
BEGIN;
SET LOCAL lock_timeout = '10s';

DO $migrate_users_to_uuid$
DECLARE
  uid_type text;
BEGIN
  SELECT data_type INTO uid_type
  FROM information_schema.columns
  WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'id';

  IF uid_type = 'integer' THEN
    CREATE TEMP TABLE _user_uuid_map (
      old_id integer PRIMARY KEY,
      new_id uuid NOT NULL UNIQUE
    ) ON COMMIT DROP;

    INSERT INTO _user_uuid_map(old_id, new_id)
    SELECT id, gen_random_uuid() FROM public.users;

    EXECUTE $fn$
      CREATE OR REPLACE FUNCTION pg_temp.map_user_uuid(v integer)
      RETURNS uuid LANGUAGE sql STABLE AS $$
        SELECT CASE WHEN v IS NULL THEN NULL
          ELSE (SELECT new_id FROM _user_uuid_map WHERE old_id = v)
        END;
      $$;
    $fn$;

    -- 1. Drop RLS policies referencing bs.actor() or integer user IDs
    DROP POLICY IF EXISTS account_read ON public.users;
    DROP POLICY IF EXISTS account_name ON public.users;
    DROP POLICY IF EXISTS own ON public.user_profile;
    DROP POLICY IF EXISTS own_onboarding ON public.user_onboarding;
    DROP POLICY IF EXISTS own ON public.lesson_completions;
    DROP POLICY IF EXISTS own_visits ON public.lesson_visits;
    DROP POLICY IF EXISTS own ON public.user_badges;
    DROP POLICY IF EXISTS own ON public.practice_drafts;
    DROP POLICY IF EXISTS own ON public.practice_solves;
    DROP POLICY IF EXISTS own ON public.practice_attempts;
    DROP POLICY IF EXISTS own ON public.interview_sessions;
    DROP POLICY IF EXISTS own ON public.quiz_attempts;
    DROP POLICY IF EXISTS own ON public.pinned_resources;
    DROP POLICY IF EXISTS own ON public.payments;
    DROP POLICY IF EXISTS own ON public.user_subscriptions;
    DROP POLICY IF EXISTS own_upload ON public.uploaded_files;
    DROP POLICY IF EXISTS add_result ON public.practice_case_results;
    DROP POLICY IF EXISTS add_turn ON public.interview_turns;

    -- 2. Temporarily decouple bs.can(text) before dropping bs.actor()
    EXECUTE $fn$
      CREATE OR REPLACE FUNCTION bs.can(capability text)
      RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER
      SET search_path = pg_catalog, pg_temp AS $$
      BEGIN
        RETURN false;
      END $$;
    $fn$;

    DROP FUNCTION IF EXISTS bs.password_hash();
    DROP FUNCTION IF EXISTS bs.actor();
    DROP FUNCTION IF EXISTS bs.lookup(text);
    DROP FUNCTION IF EXISTS bs.register(text, text, text);
    DROP FUNCTION IF EXISTS bs.issue(integer, integer, uuid, text, text);
    DROP FUNCTION IF EXISTS bs.set_access(integer, integer, text, text[], boolean);

    -- 3. Drop foreign keys referencing public.users(id)
    ALTER TABLE public.payments DROP CONSTRAINT IF EXISTS payments_user_id_fkey;
    ALTER TABLE public.user_subscriptions DROP CONSTRAINT IF EXISTS user_subscriptions_user_id_fkey;
    ALTER TABLE public.user_tokens DROP CONSTRAINT IF EXISTS user_tokens_user_id_fkey;
    ALTER TABLE public.user_profile DROP CONSTRAINT IF EXISTS user_profile_user_id_fkey;
    ALTER TABLE public.lesson_completions DROP CONSTRAINT IF EXISTS lesson_completions_user_id_fkey;
    ALTER TABLE public.user_badges DROP CONSTRAINT IF EXISTS user_badges_user_id_fkey;
    ALTER TABLE public.practice_drafts DROP CONSTRAINT IF EXISTS practice_drafts_user_id_fkey;
    ALTER TABLE public.practice_solves DROP CONSTRAINT IF EXISTS practice_solves_user_id_fkey;
    ALTER TABLE public.practice_attempts DROP CONSTRAINT IF EXISTS practice_attempts_user_id_fkey;
    ALTER TABLE public.interview_sessions DROP CONSTRAINT IF EXISTS interview_sessions_user_id_fkey;
    ALTER TABLE public.quiz_attempts DROP CONSTRAINT IF EXISTS quiz_attempts_user_id_fkey;
    ALTER TABLE public.pinned_resources DROP CONSTRAINT IF EXISTS pinned_resources_user_id_fkey;
    ALTER TABLE public.uploaded_files DROP CONSTRAINT IF EXISTS uploaded_files_owner_id_fkey;
    ALTER TABLE public.admin_audit_log DROP CONSTRAINT IF EXISTS admin_audit_log_actor_id_fkey;
    ALTER TABLE public.lesson_visits DROP CONSTRAINT IF EXISTS lesson_visits_user_id_fkey;
    IF to_regclass('public.user_onboarding') IS NOT NULL THEN
      ALTER TABLE public.user_onboarding DROP CONSTRAINT IF EXISTS user_onboarding_user_id_fkey;
    END IF;

    -- 4. Convert users.id and all FK columns to uuid preserving row relationships
    ALTER TABLE public.users ALTER COLUMN id DROP DEFAULT;
    ALTER SEQUENCE IF EXISTS public.users_id_seq OWNED BY NONE;
    ALTER TABLE public.users
      ALTER COLUMN id TYPE uuid USING pg_temp.map_user_uuid(id),
      ALTER COLUMN id SET DEFAULT gen_random_uuid();
    DROP SEQUENCE IF EXISTS public.users_id_seq;

    ALTER TABLE public.payments ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.user_subscriptions ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.user_tokens ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.user_profile ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.lesson_completions ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.user_badges ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.practice_drafts ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.practice_solves ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.practice_attempts ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.interview_sessions ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.quiz_attempts ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.pinned_resources ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    ALTER TABLE public.uploaded_files ALTER COLUMN owner_id TYPE uuid USING pg_temp.map_user_uuid(owner_id);
    ALTER TABLE public.admin_audit_log ALTER COLUMN actor_id TYPE uuid USING pg_temp.map_user_uuid(actor_id);
    ALTER TABLE public.lesson_visits ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    IF to_regclass('public.user_onboarding') IS NOT NULL THEN
      ALTER TABLE public.user_onboarding ALTER COLUMN user_id TYPE uuid USING pg_temp.map_user_uuid(user_id);
    END IF;

    -- 5. Recreate foreign keys
    ALTER TABLE public.payments ADD CONSTRAINT payments_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;
    ALTER TABLE public.user_subscriptions ADD CONSTRAINT user_subscriptions_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;
    ALTER TABLE public.user_tokens ADD CONSTRAINT user_tokens_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.user_profile ADD CONSTRAINT user_profile_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.lesson_completions ADD CONSTRAINT lesson_completions_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.user_badges ADD CONSTRAINT user_badges_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.practice_drafts ADD CONSTRAINT practice_drafts_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.practice_solves ADD CONSTRAINT practice_solves_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.practice_attempts ADD CONSTRAINT practice_attempts_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.interview_sessions ADD CONSTRAINT interview_sessions_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.quiz_attempts ADD CONSTRAINT quiz_attempts_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.pinned_resources ADD CONSTRAINT pinned_resources_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE CASCADE;
    ALTER TABLE public.uploaded_files ADD CONSTRAINT uploaded_files_owner_id_fkey
      FOREIGN KEY (owner_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE SET NULL;
    ALTER TABLE public.admin_audit_log ADD CONSTRAINT admin_audit_log_actor_id_fkey
      FOREIGN KEY (actor_id) REFERENCES public.users(id) ON UPDATE CASCADE ON DELETE SET NULL;
    ALTER TABLE public.lesson_visits ADD CONSTRAINT lesson_visits_user_id_fkey
      FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;
  END IF;
END
$migrate_users_to_uuid$;

-- 6. Ensure user_onboarding has its own uuid PK `id` and unique uuid `user_id`
DO $upgrade_onboarding$
BEGIN
  IF to_regclass('public.user_onboarding') IS NOT NULL THEN
    IF NOT EXISTS (
      SELECT 1 FROM information_schema.columns
      WHERE table_schema = 'public' AND table_name = 'user_onboarding' AND column_name = 'id'
    ) THEN
      ALTER TABLE public.user_onboarding DROP CONSTRAINT IF EXISTS user_onboarding_pkey;
      ALTER TABLE public.user_onboarding ADD COLUMN id uuid NOT NULL DEFAULT gen_random_uuid();
      ALTER TABLE public.user_onboarding ADD PRIMARY KEY (id);
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_constraint
      WHERE conrelid = 'public.user_onboarding'::regclass AND contype = 'u'
    ) THEN
      ALTER TABLE public.user_onboarding ADD CONSTRAINT user_onboarding_user_id_key UNIQUE (user_id);
    END IF;
    IF NOT EXISTS (
      SELECT 1 FROM pg_constraint
      WHERE conrelid = 'public.user_onboarding'::regclass AND conname = 'user_onboarding_user_id_fkey'
    ) THEN
      ALTER TABLE public.user_onboarding ADD CONSTRAINT user_onboarding_user_id_fkey
        FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;
    END IF;
  END IF;
END
$upgrade_onboarding$;

-- 7. Recreate UUID-native bs.* security functions
CREATE OR REPLACE FUNCTION bs.actor() RETURNS uuid
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT u.id FROM public.user_tokens t JOIN public.users u ON u.id=t.user_id
  WHERE t.id = nullif(current_setting('bs.session', true), '')::uuid
    AND t.expires_at > now() AND NOT u.suspended
$$;

CREATE OR REPLACE FUNCTION bs.can(capability text) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT EXISTS (SELECT FROM public.users u WHERE u.id = bs.actor()
    AND (role = 'superadmin' OR (role = 'admin' AND capability = ANY(permissions))))
$$;

CREATE OR REPLACE FUNCTION bs.lookup(login_email text)
RETURNS TABLE(id uuid, password varchar, access_version int)
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT id, password, access_version FROM public.users WHERE email=login_email AND NOT suspended
$$;

CREATE OR REPLACE FUNCTION bs.register(display_name text, login_email text, hash text)
RETURNS TABLE(id uuid, access_version int)
LANGUAGE sql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  INSERT INTO public.users(name, email, password) VALUES(display_name, login_email, hash)
  RETURNING id, access_version
$$;

CREATE OR REPLACE FUNCTION bs.issue(uid uuid, version int, sid uuid, digest text, old_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  PERFORM FROM public.users WHERE id=uid AND access_version=version AND NOT suspended FOR UPDATE;
  IF NOT FOUND THEN RETURN false; END IF;
  IF old_digest IS NOT NULL THEN
    DELETE FROM public.user_tokens WHERE user_id=uid AND refresh_token=old_digest AND expires_at > now();
    IF NOT FOUND THEN RETURN false; END IF;
  END IF;
  INSERT INTO public.user_tokens(id, user_id, refresh_token, expires_at)
    VALUES(sid, uid, digest, now() + interval '7 days');
  DELETE FROM public.user_tokens WHERE user_id=uid AND expires_at <= now();
  RETURN true;
END $$;

CREATE OR REPLACE FUNCTION bs.password_hash() RETURNS text
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT password FROM public.users WHERE id=bs.actor()
$$;

CREATE OR REPLACE FUNCTION bs.change_password(previous text, replacement text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE uid uuid := bs.actor();
BEGIN
  UPDATE public.users SET password=replacement, access_version=access_version+1
    WHERE id=uid AND password=previous;
  IF NOT FOUND THEN RETURN false; END IF;
  DELETE FROM public.user_tokens WHERE user_id=uid;
  RETURN true;
END $$;

CREATE OR REPLACE FUNCTION bs.set_access(target uuid, version int, new_role text, grants text[], disabled boolean)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE uid uuid := bs.actor();
BEGIN
  IF NOT bs.can('access') OR uid = target OR new_role NOT IN ('user','admin') THEN
    RAISE insufficient_privilege;
  END IF;
  UPDATE public.users SET role=new_role, permissions=grants, suspended=disabled,
    access_version=access_version+1
    WHERE id=target AND role <> 'superadmin' AND access_version=version;
  IF NOT FOUND THEN RETURN false; END IF;
  DELETE FROM public.user_tokens WHERE user_id=target;
  INSERT INTO public.admin_audit_log(actor_id, action, target_type, target_id)
    VALUES(uid, format('access.%s.%s [%s]', new_role, CASE WHEN disabled THEN 'suspended' ELSE 'active' END,
      array_to_string(grants, ',')), 'user', target::text);
  RETURN true;
END $$;

CREATE OR REPLACE FUNCTION bs.submit_quiz(target uuid, choices integer[])
RETURNS TABLE("position" integer, correct integer, explanation text)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  learner uuid := bs.actor();
  attempt uuid;
  question_count int;
BEGIN
  IF learner IS NULL THEN RAISE insufficient_privilege; END IF;
  SELECT count(*) INTO question_count FROM public.quiz_questions item
    JOIN public.quizzes q ON item.quiz_id=q.id
    LEFT JOIN public.courses c ON c.id=q.course_id
    WHERE q.id=target AND q.is_published AND (q.course_id IS NULL OR c.is_published);
  IF question_count=0 OR cardinality(choices) IS DISTINCT FROM question_count OR EXISTS (
    SELECT FROM public.quiz_questions item WHERE quiz_id=target
      AND (choices[item.position] IS NULL OR choices[item.position] < 0
        OR choices[item.position] >= cardinality(item.options))
  ) THEN RETURN; END IF;
  INSERT INTO public.quiz_attempts(user_id, quiz_id, submitted_at)
    VALUES (learner, target, now()) RETURNING id INTO attempt;
  INSERT INTO public.quiz_answers(attempt_id, quiz_id, position, selected_index)
    SELECT attempt, target, item.position, choices[item.position]
    FROM public.quiz_questions item WHERE item.quiz_id=target;
  RETURN QUERY SELECT item.position, item.correct_index, item.explanation
    FROM public.quiz_questions item WHERE item.quiz_id=target ORDER BY item.position;
END $$;

-- 8. Recreate RLS policies & grants referencing bs.actor() / converted columns
DROP POLICY IF EXISTS account_read ON public.users;
CREATE POLICY account_read ON public.users FOR SELECT TO backendstack_app
  USING (id=(SELECT bs.actor()) OR (SELECT bs.can('users')) OR (SELECT bs.can('billing')));
DROP POLICY IF EXISTS account_name ON public.users;
CREATE POLICY account_name ON public.users FOR UPDATE TO backendstack_app
  USING (id=(SELECT bs.actor())) WITH CHECK (id=(SELECT bs.actor()));

DO $recreate_policies$
DECLARE tbl text;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['user_profile','lesson_completions','user_badges','practice_drafts',
    'practice_solves','practice_attempts','interview_sessions','quiz_attempts',
    'pinned_resources','payments','user_subscriptions'] LOOP
    EXECUTE format('DROP POLICY IF EXISTS own ON public.%I', tbl);
    EXECUTE format('CREATE POLICY own ON public.%I TO backendstack_app
      USING (user_id=(SELECT bs.actor())) WITH CHECK (user_id=(SELECT bs.actor()))', tbl);
  END LOOP;
  IF to_regclass('public.user_onboarding') IS NOT NULL THEN
    DROP POLICY IF EXISTS own_onboarding ON public.user_onboarding;
    CREATE POLICY own_onboarding ON public.user_onboarding TO backendstack_app
      USING (user_id=(SELECT bs.actor())) WITH CHECK (user_id=(SELECT bs.actor()));
    GRANT SELECT, INSERT, UPDATE ON public.user_onboarding TO backendstack_app;
  END IF;
END
$recreate_policies$;

DROP POLICY IF EXISTS own_visits ON public.lesson_visits;
CREATE POLICY own_visits ON public.lesson_visits TO backendstack_app
  USING (user_id=(SELECT bs.actor())) WITH CHECK (user_id=(SELECT bs.actor()));
DROP POLICY IF EXISTS own_upload ON public.uploaded_files;
CREATE POLICY own_upload ON public.uploaded_files TO backendstack_app
  USING (owner_id=(SELECT bs.actor()));
DROP POLICY IF EXISTS add_result ON public.practice_case_results;
CREATE POLICY add_result ON public.practice_case_results FOR INSERT TO backendstack_app
  WITH CHECK (bs.actor() IS NOT NULL);
DROP POLICY IF EXISTS add_turn ON public.interview_turns;
CREATE POLICY add_turn ON public.interview_turns FOR INSERT TO backendstack_app
  WITH CHECK (bs.actor() IS NOT NULL);

GRANT SELECT(id,email,name,role,created_at,permissions,suspended,access_version), UPDATE(name)
  ON public.users TO backendstack_app;
GRANT INSERT(user_id,lesson_id) ON public.lesson_visits TO backendstack_app;

REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA bs FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.lookup(text), bs.register(text,text,text),
  bs.issue(uuid,int,uuid,text,text), bs.logout(text) TO backendstack_auth;
GRANT EXECUTE ON FUNCTION bs.actor(), bs.can(text), bs.analytics(), bs.password_hash(),
  bs.change_password(text,text), bs.set_access(uuid,int,text,text[],boolean) TO backendstack_app;
GRANT EXECUTE ON FUNCTION bs.submit_quiz(uuid,integer[]) TO backendstack_app;
GRANT EXECUTE ON FUNCTION bs.learning_report(), bs.lesson_report() TO backendstack_app;

INSERT INTO public._migrations(filename)
VALUES ('backendstack-012-uuid-user-ids')
ON CONFLICT DO NOTHING;

COMMIT;
