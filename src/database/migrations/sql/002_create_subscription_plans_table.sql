-- 002: Create subscription_plans table
CREATE TABLE IF NOT EXISTS subscription_plans (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  name          TEXT NOT NULL UNIQUE,              -- e.g. 'basic', 'pro', 'elite'
  display_name  TEXT NOT NULL,                     -- e.g. 'Basic Plan'
  description   TEXT,
  price_inr     NUMERIC(10, 2) NOT NULL,           -- price in INR (₹)
  duration_days INTEGER NOT NULL,                  -- validity in days
  features      JSONB NOT NULL DEFAULT '[]',       -- array of feature strings
  is_active     BOOLEAN NOT NULL DEFAULT TRUE,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Seed default plans
INSERT INTO subscription_plans (name, display_name, description, price_inr, duration_days, features)
VALUES
  (
    'basic',
    'Basic Plan',
    'Access to all basic courses',
    499.00,
    30,
    '["Access to 50+ basic courses", "HD video quality", "Practical project reviews", "Email support"]'
  ),
  (
    'pro',
    'Pro Plan',
    'Full access with mentorship',
    999.00,
    30,
    '["Access to 200+ courses", "HD video quality", "Practical project reviews", "Priority email support", "1 mentorship session/month", "Downloadable resources"]'
  ),
  (
    'elite',
    'Elite Plan',
    'Unlimited access + live sessions',
    1999.00,
    30,
    '["Unlimited course access", "4K video quality", "Practical project reviews", "24/7 priority support", "4 mentorship sessions/month", "Live Q&A sessions", "Offline downloads", "Early access to new courses"]'
  )
ON CONFLICT (name) DO NOTHING;
