-- Optional. Apply only after reconciling preflight findings and updating both
-- payment handlers to serialize grants and return the original grant on retries.
BEGIN;
SET LOCAL search_path = public, pg_catalog;
SET LOCAL lock_timeout = '5s';

CREATE UNIQUE INDEX one_grant_per_payment
  ON user_subscriptions(payment_id) WHERE payment_id IS NOT NULL;
CREATE UNIQUE INDEX one_active_subscription
  ON user_subscriptions(user_id) WHERE status = 'active';

-- A valid payment ID alone does not prove who paid or what they bought.
ALTER TABLE payments ADD CONSTRAINT payment_owner_plan UNIQUE (id, user_id, plan_id);
ALTER TABLE user_subscriptions ADD CONSTRAINT grant_matches_payment
  FOREIGN KEY (payment_id, user_id, plan_id) REFERENCES payments(id, user_id, plan_id);
ALTER TABLE user_subscriptions ADD CHECK (expires_at > started_at);
COMMIT;
