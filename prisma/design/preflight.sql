-- Read-only. Compare columns with the baseline and the legacy support migration.
-- Results contain schema metadata and aggregate counts only.
BEGIN READ ONLY;
SET LOCAL search_path = public, pg_catalog;
SELECT table_name, column_name, data_type, character_maximum_length, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'public'
  AND table_name IN ('users', 'user_tokens', 'user_profile', 'courses', 'payments',
    'subscription_plans', 'user_subscriptions', '_migrations', 'support_gift_cards', 'support_feedback')
ORDER BY table_name, ordinal_position;

-- Resolve any nonzero billing counts before considering 02-billing-guards.sql.
SELECT 'payments with multiple grants' AS issue, count(*) AS total
FROM (SELECT payment_id FROM user_subscriptions WHERE payment_id IS NOT NULL
      GROUP BY payment_id HAVING count(*) > 1) duplicates
UNION ALL
SELECT 'users with multiple active plans', count(*)
FROM (SELECT user_id FROM user_subscriptions WHERE status = 'active'
      GROUP BY user_id HAVING count(*) > 1) duplicates
UNION ALL
SELECT 'missing or mismatched payments', count(*)
FROM user_subscriptions s LEFT JOIN payments p
  ON (p.id, p.user_id, p.plan_id) = (s.payment_id, s.user_id, s.plan_id)
WHERE s.payment_id IS NOT NULL AND p.id IS NULL
UNION ALL
SELECT 'invalid subscription dates', count(*) FROM user_subscriptions WHERE expires_at <= started_at;
COMMIT;
