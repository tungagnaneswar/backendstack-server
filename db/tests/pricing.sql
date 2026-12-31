-- Disposable empty database only.
\set ON_ERROR_STOP on
\ir ../migrations/002_create_subscription_plans_table.sql
CREATE TEMP TABLE original_plans AS TABLE public.subscription_plans;
\ir ../migrations/016_yearly_plans.sql
CREATE TEMP TABLE first_run AS TABLE public.subscription_plans;
\ir ../migrations/016_yearly_plans.sql
DO $$
BEGIN
  ASSERT (SELECT count(*) FROM public.subscription_plans)=6;
  ASSERT NOT EXISTS (TABLE first_run EXCEPT TABLE public.subscription_plans);
  ASSERT (SELECT count(*) FROM public.subscription_plans m JOIN original_plans o USING(id)
          WHERE m.duration_days=30 AND m.price_inr*2=o.price_inr AND m.features=o.features)=3;
  ASSERT (SELECT count(*) FROM public.subscription_plans y JOIN public.subscription_plans m ON y.name=m.name || '_yearly'
          WHERE y.id<>m.id AND y.duration_days=365 AND y.features=m.features AND y.is_active
          AND y.price_inr=10*m.price_inr)=3;
END $$;
