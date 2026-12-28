-- Adds email verification status on public.users and normalized token tables
-- for single-use signup email verification and password reset links.
-- Token tables are inaccessible directly to runtime/auth roles and accessed solely
-- via SECURITY DEFINER functions in bs.* granted to backendstack_auth.
BEGIN;
SET LOCAL lock_timeout = '10s';

ALTER TABLE public.users
  ADD COLUMN IF NOT EXISTS email_verified boolean NOT NULL DEFAULT false,
  ADD COLUMN IF NOT EXISTS email_verified_at timestamptz(6);

-- Existing accounts prior to migration 013 stay verified so live users/admins keep access;
-- all newly registered accounts start with email_verified = false.
UPDATE public.users
SET email_verified = true,
    email_verified_at = coalesce(email_verified_at, created_at, now())
WHERE email_verified = false
  AND NOT EXISTS (
    SELECT 1 FROM public._migrations WHERE filename = 'backendstack-013-email-verification'
  );

CREATE TABLE IF NOT EXISTS public.email_verification_tokens (
  id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  token_hash text NOT NULL UNIQUE,
  email      text NOT NULL,
  expires_at timestamptz(6) NOT NULL,
  used_at    timestamptz(6),
  created_at timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS email_verification_tokens_user_idx
  ON public.email_verification_tokens(user_id, created_at DESC);

ALTER TABLE public.email_verification_tokens ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.email_verification_tokens FROM PUBLIC, backendstack_app, backendstack_auth;

CREATE TABLE IF NOT EXISTS public.password_reset_tokens (
  id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id      uuid NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
  token_hash   text NOT NULL UNIQUE,
  expires_at   timestamptz(6) NOT NULL,
  used_at      timestamptz(6),
  requested_ip text,
  created_at   timestamptz(6) NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS password_reset_tokens_user_idx
  ON public.password_reset_tokens(user_id, created_at DESC);

ALTER TABLE public.password_reset_tokens ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.password_reset_tokens FROM PUBLIC, backendstack_app, backendstack_auth;

-- Expose email_verified flag to authenticated actor lookup without granting direct updates
GRANT SELECT(id,email,name,role,created_at,permissions,suspended,access_version,email_verified,email_verified_at), UPDATE(name)
  ON public.users TO backendstack_app;

-- Recreate bs.lookup with email_verified projection
DROP FUNCTION IF EXISTS bs.lookup(text);
CREATE FUNCTION bs.lookup(login_email text)
RETURNS TABLE(id uuid, password varchar, access_version integer, email_verified boolean)
LANGUAGE sql STABLE SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
  SELECT id, password, access_version, email_verified
  FROM public.users
  WHERE lower(email) = lower(login_email) AND NOT suspended
$$;

CREATE OR REPLACE FUNCTION bs.create_email_verification(uid uuid, digest text, ttl_minutes integer)
RETURNS TABLE(target_name text, target_email text)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  v_name text;
  v_email text;
BEGIN
  SELECT u.name, u.email INTO v_name, v_email
  FROM public.users u
  WHERE u.id = uid AND NOT u.suspended AND NOT u.email_verified
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN;
  END IF;

  DELETE FROM public.email_verification_tokens evt
  WHERE evt.user_id = uid AND evt.used_at IS NULL;

  INSERT INTO public.email_verification_tokens(user_id, token_hash, email, expires_at)
  VALUES (uid, digest, v_email, now() + make_interval(mins => greatest(1, ttl_minutes)));

  RETURN QUERY SELECT v_name, v_email;
END $$;

CREATE OR REPLACE FUNCTION bs.create_email_verification_by_email(
  login_email text,
  digest text,
  ttl_minutes integer
)
RETURNS TABLE(target_user_id uuid, target_name text, target_email text)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  v_uid uuid;
  v_name text;
  v_email text;
BEGIN
  SELECT u.id, u.name, u.email INTO v_uid, v_name, v_email
  FROM public.users u
  WHERE lower(u.email) = lower(login_email) AND NOT u.suspended AND NOT u.email_verified
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN;
  END IF;

  DELETE FROM public.email_verification_tokens evt
  WHERE evt.user_id = v_uid AND evt.used_at IS NULL;

  INSERT INTO public.email_verification_tokens(user_id, token_hash, email, expires_at)
  VALUES (v_uid, digest, v_email, now() + make_interval(mins => greatest(1, ttl_minutes)));

  RETURN QUERY SELECT v_uid, v_name, v_email;
END $$;

CREATE OR REPLACE FUNCTION bs.verify_email_token(digest text)
RETURNS TABLE(verified_user_id uuid, verified_email text)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  v_uid uuid;
  v_email text;
BEGIN
  UPDATE public.email_verification_tokens evt
  SET used_at = now()
  FROM public.users u
  WHERE evt.token_hash = digest
    AND evt.used_at IS NULL
    AND evt.expires_at > now()
    AND u.id = evt.user_id
    AND lower(u.email) = lower(evt.email)
    AND NOT u.suspended
  RETURNING evt.user_id, u.email INTO v_uid, v_email;

  IF NOT FOUND THEN
    RETURN;
  END IF;

  UPDATE public.users u
  SET email_verified = true,
      email_verified_at = coalesce(u.email_verified_at, now())
  WHERE u.id = v_uid;

  DELETE FROM public.email_verification_tokens evt
  WHERE evt.user_id = v_uid AND evt.used_at IS NULL;

  RETURN QUERY SELECT v_uid, v_email;
END $$;

CREATE OR REPLACE FUNCTION bs.create_password_reset(
  login_email text,
  digest text,
  ttl_minutes integer,
  req_ip text
)
RETURNS TABLE(reset_user_id uuid, reset_user_name text, reset_user_email text)
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  v_uid uuid;
  v_name text;
  v_email text;
BEGIN
  SELECT u.id, u.name, u.email INTO v_uid, v_name, v_email
  FROM public.users u
  WHERE lower(u.email) = lower(login_email) AND NOT u.suspended
  FOR UPDATE;

  IF NOT FOUND THEN
    RETURN;
  END IF;

  DELETE FROM public.password_reset_tokens prt
  WHERE prt.user_id = v_uid AND prt.used_at IS NULL;

  INSERT INTO public.password_reset_tokens(user_id, token_hash, expires_at, requested_ip)
  VALUES (v_uid, digest, now() + make_interval(mins => greatest(1, ttl_minutes)), left(req_ip, 64));

  RETURN QUERY SELECT v_uid, v_name, v_email;
END $$;

CREATE OR REPLACE FUNCTION bs.reset_password_with_token(digest text, next_hash text)
RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp AS $$
DECLARE
  v_uid uuid;
BEGIN
  UPDATE public.password_reset_tokens prt
  SET used_at = now()
  FROM public.users u
  WHERE prt.token_hash = digest
    AND prt.used_at IS NULL
    AND prt.expires_at > now()
    AND u.id = prt.user_id
    AND NOT u.suspended
  RETURNING u.id INTO v_uid;

  IF NOT FOUND THEN
    RETURN false;
  END IF;

  DELETE FROM public.password_reset_tokens prt
  WHERE prt.user_id = v_uid AND prt.used_at IS NULL;

  UPDATE public.users u
  SET password = next_hash,
      access_version = u.access_version + 1,
      email_verified = true,
      email_verified_at = coalesce(u.email_verified_at, now())
  WHERE u.id = v_uid;

  DELETE FROM public.user_tokens ut WHERE ut.user_id = v_uid;
  RETURN true;
END $$;

REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA bs FROM PUBLIC;
GRANT EXECUTE ON FUNCTION bs.lookup(text), bs.register(text,text,text),
  bs.issue(uuid,int,uuid,text,text), bs.logout(text),
  bs.create_email_verification(uuid,text,integer),
  bs.create_email_verification_by_email(text,text,integer),
  bs.verify_email_token(text),
  bs.create_password_reset(text,text,integer,text),
  bs.reset_password_with_token(text,text) TO backendstack_auth;
GRANT EXECUTE ON FUNCTION bs.actor(), bs.can(text), bs.analytics(), bs.password_hash(),
  bs.change_password(text,text), bs.set_access(uuid,int,text,text[],boolean) TO backendstack_app;
GRANT EXECUTE ON FUNCTION bs.submit_quiz(uuid,integer[]) TO backendstack_app;
GRANT EXECUTE ON FUNCTION bs.learning_report(), bs.lesson_report() TO backendstack_app;

INSERT INTO public._migrations(filename)
VALUES ('backendstack-013-email-verification')
ON CONFLICT DO NOTHING;

COMMIT;
