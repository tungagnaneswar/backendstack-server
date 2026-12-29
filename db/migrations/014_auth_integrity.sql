-- Apply as the schema owner after 013. Do not automatically merge identities or discard tokens.
BEGIN;
SET LOCAL lock_timeout = '10s';

-- Match bs.lookup and prevent concurrent registrations differing only in case.
CREATE UNIQUE INDEX IF NOT EXISTS users_email_lower_uniq ON public.users (lower(email));
CREATE INDEX IF NOT EXISTS user_tokens_user_expiry_idx ON public.user_tokens (user_id, expires_at);

-- Issuance replaces any unused link, including expired links, before inserting the next.
CREATE UNIQUE INDEX IF NOT EXISTS email_verification_pending_uniq
    ON public.email_verification_tokens (user_id) WHERE used_at IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS password_reset_pending_uniq
    ON public.password_reset_tokens (user_id) WHERE used_at IS NULL;

DO $migration$
BEGIN
    IF NOT EXISTS (SELECT FROM public._migrations WHERE filename = 'backendstack-014-auth-integrity') THEN
        ALTER TABLE public.users ADD CONSTRAINT users_verification_consistent
            CHECK (email_verified = (email_verified_at IS NOT NULL));
        ALTER TABLE public.email_verification_tokens ADD CONSTRAINT email_verification_token_valid
            CHECK (token_hash ~ '^[0-9a-f]{64}$' AND expires_at > created_at
                AND (used_at IS NULL OR (used_at >= created_at AND used_at < expires_at)));
        ALTER TABLE public.password_reset_tokens ADD CONSTRAINT password_reset_token_valid
            CHECK (token_hash ~ '^[0-9a-f]{64}$' AND expires_at > created_at
                AND (used_at IS NULL OR (used_at >= created_at AND used_at < expires_at)));

        INSERT INTO public._migrations(filename) VALUES ('backendstack-014-auth-integrity');
    END IF;
END
$migration$;

COMMIT;
