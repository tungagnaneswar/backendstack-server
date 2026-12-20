-- Apply in a single transaction as the migration owner. The runtime login
-- inherits only the privileges of this group. No existing login is altered.
CREATE ROLE backendstack_app NOLOGIN;
CREATE ROLE backendstack_auth NOLOGIN;
GRANT USAGE ON SCHEMA public TO backendstack_app;
CREATE SCHEMA bs;
REVOKE ALL ON SCHEMA bs FROM PUBLIC;
GRANT USAGE ON SCHEMA bs TO backendstack_app,backendstack_auth;

UPDATE public.users SET role = 'user' WHERE role IS NULL OR role = 'student';
ALTER TABLE public.users
  ALTER COLUMN role SET DEFAULT 'user', ALTER COLUMN role SET NOT NULL,
  ADD COLUMN permissions text[] NOT NULL DEFAULT '{}',
  ADD COLUMN suspended boolean NOT NULL DEFAULT false,
  ADD COLUMN access_version integer NOT NULL DEFAULT 0,
  ADD CONSTRAINT allowed_role CHECK (role IN ('user','admin','superadmin')),
  ADD CONSTRAINT allowed_permissions CHECK (
    (role = 'admin' OR cardinality(permissions) = 0)
    AND permissions <@ ARRAY['content','users','analytics','support','billing']
    AND array_position(permissions, NULL) IS NULL
  );
UPDATE public.users SET permissions = ARRAY['content','users','analytics','support','billing']
WHERE role = 'admin';

-- Resolve the opaque session ID inside the current transaction. Missing,
-- expired and revoked sessions have no account and no private rows.
CREATE FUNCTION bs.actor() RETURNS integer LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT u.id FROM public.user_tokens t JOIN public.users u ON u.id=t.user_id
  WHERE t.id = nullif(current_setting('bs.session', true), '')::uuid
    AND t.expires_at > now() AND NOT u.suspended
$$;
CREATE FUNCTION bs.can(capability text) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT EXISTS (SELECT FROM public.users u WHERE u.id = bs.actor()
    AND (role = 'superadmin' OR (role = 'admin' AND capability = ANY(permissions))))
$$;

-- Only the server's authentication service calls these functions. No direct
-- table grants for session secrets, password hashes or role assignments.
CREATE FUNCTION bs.lookup(login_email text)
RETURNS TABLE(id int, password varchar, access_version int)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
  SELECT id,password,access_version FROM public.users WHERE email=login_email AND NOT suspended
$$;
CREATE FUNCTION bs.register(display_name text, login_email text, hash text)
RETURNS TABLE(id int, access_version int)
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
  INSERT INTO public.users(name,email,password) VALUES(display_name,login_email,hash)
  RETURNING id,access_version
$$;
CREATE FUNCTION bs.issue(uid int, version int, sid uuid, digest text, old_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  PERFORM FROM public.users WHERE id=uid AND access_version=version AND NOT suspended FOR UPDATE;
  IF NOT FOUND THEN RETURN false; END IF;
  IF old_digest IS NOT NULL THEN
    DELETE FROM public.user_tokens WHERE user_id=uid AND refresh_token=old_digest AND expires_at > now();
    IF NOT FOUND THEN RETURN false; END IF;
  END IF;
  INSERT INTO public.user_tokens(id,user_id,refresh_token,expires_at)
    VALUES(sid,uid,digest,now()+interval '7 days');
  DELETE FROM public.user_tokens WHERE user_id=uid AND expires_at <= now();
  RETURN true;
END $$;
CREATE FUNCTION bs.logout(digest text) RETURNS void
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
  DELETE FROM public.user_tokens WHERE refresh_token=digest
$$;
CREATE FUNCTION bs.password_hash() RETURNS text
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
  SELECT password FROM public.users WHERE id=bs.actor()
$$;
CREATE FUNCTION bs.change_password(previous text, replacement text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE uid int := bs.actor();
BEGIN
  UPDATE public.users SET password=replacement, access_version=access_version+1
    WHERE id=uid AND password=previous;
  IF NOT FOUND THEN RETURN false; END IF;
  DELETE FROM public.user_tokens WHERE user_id=uid;
  RETURN true;
END $$;

-- Lock and check the old version to prevent concurrent edits overwriting one
-- another. Superadmins may only manage learners and admins.
CREATE FUNCTION bs.set_access(target int, version int, new_role text, grants text[], disabled boolean)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
DECLARE uid int := bs.actor();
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
    VALUES(uid, format('access.%s.%s [%s]',new_role,CASE WHEN disabled THEN 'suspended' ELSE 'active' END,
      array_to_string(grants,',')), 'user',target::text);
  RETURN true;
END $$;

ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;
CREATE POLICY account_read ON public.users FOR SELECT TO backendstack_app
  USING (id=(SELECT bs.actor()) OR (SELECT bs.can('users')) OR (SELECT bs.can('billing')));
CREATE POLICY account_name ON public.users FOR UPDATE TO backendstack_app
  USING (id=(SELECT bs.actor())) WITH CHECK (id=(SELECT bs.actor()));
GRANT SELECT(id,email,name,role,created_at,permissions,suspended,access_version),UPDATE(name)
  ON public.users TO backendstack_app;

DO $$
DECLARE tbl text;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['user_profile','lesson_completions','user_badges','practice_drafts',
    'practice_solves','practice_attempts','interview_sessions','quiz_attempts','saved_jobs',
    'pinned_resources','payments','user_subscriptions'] LOOP
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY',tbl);
    EXECUTE format('CREATE POLICY own ON public.%I TO backendstack_app
      USING (user_id=(SELECT bs.actor())) WITH CHECK (user_id=(SELECT bs.actor()))',tbl);
  END LOOP;
  FOREACH tbl IN ARRAY ARRAY['payments','user_subscriptions'] LOOP
    EXECUTE format('CREATE POLICY billing ON public.%I FOR SELECT TO backendstack_app
      USING ((SELECT bs.can(''billing'')))',tbl);
    EXECUTE format('CREATE POLICY verified_webhook ON public.%I TO backendstack_app
      USING (current_setting(''bs.webhook'',true) = ''verified'')
      WITH CHECK (current_setting(''bs.webhook'',true) = ''verified'')',tbl);
  END LOOP;
END $$;

-- Multiple related inserts use a single CTE. Check parent ownership after
-- the statement so the new parent is visible to the trigger.
CREATE FUNCTION bs.check_parent() RETURNS trigger LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  IF NOT row_security_active(TG_RELID) THEN RETURN NULL; END IF;
  IF TG_TABLE_NAME='practice_case_results' THEN
    PERFORM FROM public.practice_attempts WHERE id=NEW.attempt_id AND user_id=bs.actor();
  ELSE
    PERFORM FROM public.interview_sessions WHERE id=NEW.session_id AND user_id=bs.actor();
  END IF;
  IF NOT FOUND THEN RAISE insufficient_privilege; END IF;
  RETURN NULL;
END $$;
ALTER TABLE public.practice_case_results ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_result ON public.practice_case_results FOR SELECT TO backendstack_app
  USING (attempt_id IN (SELECT id FROM public.practice_attempts));
CREATE POLICY add_result ON public.practice_case_results FOR INSERT TO backendstack_app
  WITH CHECK (bs.actor() IS NOT NULL);
CREATE TRIGGER check_result AFTER INSERT ON public.practice_case_results
  FOR EACH ROW EXECUTE FUNCTION bs.check_parent();
ALTER TABLE public.interview_turns ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_turn ON public.interview_turns FOR SELECT TO backendstack_app
  USING (session_id IN (SELECT id FROM public.interview_sessions));
CREATE POLICY add_turn ON public.interview_turns FOR INSERT TO backendstack_app
  WITH CHECK (bs.actor() IS NOT NULL);
CREATE TRIGGER check_turn AFTER INSERT ON public.interview_turns
  FOR EACH ROW EXECUTE FUNCTION bs.check_parent();
ALTER TABLE public.quiz_answers ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_answer ON public.quiz_answers TO backendstack_app
  USING (attempt_id IN (SELECT id FROM public.quiz_attempts));
ALTER TABLE public.uploaded_files ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_upload ON public.uploaded_files TO backendstack_app USING (owner_id=(SELECT bs.actor()));

-- Reports read totals without granting visibility into learner records.
CREATE FUNCTION bs.analytics() RETURNS TABLE("Metric" text, "Total" bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  IF NOT bs.can('analytics') THEN RAISE insufficient_privilege; END IF;
  RETURN QUERY SELECT 'Accounts',count(*) FROM public.users
    UNION ALL SELECT 'Completed lessons',count(*) FROM public.lesson_completions
    UNION ALL SELECT 'Practice runs',count(*) FROM public.practice_attempts WHERE mode='run'
    UNION ALL SELECT 'Practice submissions',count(*) FROM public.practice_attempts WHERE mode='submit'
    UNION ALL SELECT 'Personal solves',count(*) FROM public.practice_solves
    UNION ALL SELECT 'Saved jobs',count(*) FROM public.saved_jobs
    UNION ALL SELECT 'Pinned resources',count(*) FROM public.pinned_resources
    UNION ALL SELECT 'Active subscriptions',count(*) FROM public.user_subscriptions WHERE status='active' AND expires_at>now();
END $$;

GRANT SELECT ON public.courses,public.course_catalog,public.lessons,public.lesson_sections,
  public.badges,public.practice_tracks,public.practice_problems,public.problem_versions,
  public.practice_cases,public.interview_questions,public.articles,public.jobs,public.resources,
  public.quizzes,public.quiz_questions,public.quiz_attempts,public.subscription_plans,public.user_badges TO backendstack_app;
GRANT SELECT,INSERT ON public.lesson_completions,public.practice_attempts,public.practice_case_results,
  public.interview_sessions,public.interview_turns TO backendstack_app;
GRANT SELECT,INSERT,UPDATE ON public.user_profile,public.practice_drafts,public.payments,
  public.user_subscriptions TO backendstack_app;
GRANT SELECT,INSERT,DELETE ON public.practice_solves,public.saved_jobs,public.pinned_resources TO backendstack_app;
GRANT INSERT,UPDATE,DELETE ON public.courses TO backendstack_app;
GRANT SELECT,INSERT ON public.support_feedback,public.support_gift_cards,public.contact_messages TO backendstack_app;
GRANT UPDATE(status,redeemed_at,updated_at) ON public.support_gift_cards TO backendstack_app;
ALTER TABLE public.courses ENABLE ROW LEVEL SECURITY;
CREATE POLICY published ON public.courses FOR SELECT TO backendstack_app USING (is_published);
CREATE POLICY teach ON public.courses TO backendstack_app
  USING ((SELECT bs.can('content'))) WITH CHECK ((SELECT bs.can('content')));
DO $$
DECLARE tbl text;
BEGIN
  FOREACH tbl IN ARRAY ARRAY['contact_messages','support_feedback','support_gift_cards'] LOOP
    EXECUTE format('ALTER TABLE public.%I ENABLE ROW LEVEL SECURITY',tbl);
    EXECUTE format('CREATE POLICY submit ON public.%I FOR INSERT TO backendstack_app WITH CHECK (true)',tbl);
    EXECUTE format('CREATE POLICY support ON public.%I TO backendstack_app
      USING ((SELECT bs.can(''support''))) WITH CHECK ((SELECT bs.can(''support'')))',tbl);
  END LOOP;
END $$;
GRANT SELECT ON public.admin_audit_log TO backendstack_app;
ALTER TABLE public.admin_audit_log ENABLE ROW LEVEL SECURITY;
CREATE POLICY audit_read ON public.admin_audit_log FOR SELECT TO backendstack_app USING ((SELECT bs.can('access')));

-- Log changes without copying any learner records, passwords or gift codes.
CREATE FUNCTION bs.audit_write() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
BEGIN
  INSERT INTO public.admin_audit_log(actor_id,action,target_type,target_id)
    VALUES(bs.actor(),lower(TG_OP),TG_TABLE_NAME,coalesce(NEW.id,OLD.id)::text);
  RETURN NULL;
END $$;
CREATE TRIGGER audit_courses AFTER INSERT OR UPDATE OR DELETE ON public.courses
  FOR EACH ROW EXECUTE FUNCTION bs.audit_write();
CREATE TRIGGER audit_gifts AFTER UPDATE ON public.support_gift_cards
  FOR EACH ROW EXECUTE FUNCTION bs.audit_write();
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA bs FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.lookup(text),bs.register(text,text,text),
  bs.issue(int,int,uuid,text,text),bs.logout(text) TO backendstack_auth;
GRANT EXECUTE ON FUNCTION bs.actor(),bs.can(text),bs.analytics(),bs.password_hash(),
  bs.change_password(text,text),bs.set_access(int,int,text,text[],boolean) TO backendstack_app;
