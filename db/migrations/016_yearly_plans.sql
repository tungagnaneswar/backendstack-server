-- Apply as the catalog owner. Fixed prices make retries safe.
BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = pg_catalog, public;
DO $$
DECLARE
  rate record;
  monthly public.subscription_plans%ROWTYPE;
  annual public.subscription_plans%ROWTYPE;
BEGIN
  FOR rate IN SELECT * FROM (VALUES
    ('basic',  499.00, 249.50),
    ('pro',    999.00, 499.50),
    ('elite', 1999.00, 999.50)
  ) AS rates(tier,previous_price,new_price)
  LOOP
    SELECT * INTO STRICT monthly FROM public.subscription_plans
      WHERE name=rate.tier AND duration_days=30 AND is_active FOR UPDATE;
    IF monthly.price_inr NOT IN (rate.previous_price,rate.new_price) THEN
      RAISE EXCEPTION 'Unexpected monthly price for %. Check the catalog.',rate.tier;
    END IF;

    UPDATE public.subscription_plans SET price_inr=rate.new_price,updated_at=now()
      WHERE id=monthly.id AND price_inr=rate.previous_price;

    INSERT INTO public.subscription_plans(name,display_name,description,price_inr,duration_days,features,is_active)
    VALUES (monthly.name || '_yearly',regexp_replace(monthly.display_name,' Plan$','','i') || ' Yearly Plan',
            monthly.description,rate.new_price*10,365,monthly.features,true)
    ON CONFLICT (name) DO NOTHING;

    SELECT * INTO STRICT annual FROM public.subscription_plans
      WHERE name=rate.tier || '_yearly' FOR UPDATE;
    IF annual.duration_days<>365 OR annual.price_inr<>rate.new_price*10 OR NOT annual.is_active THEN
      RAISE EXCEPTION 'Conflicting annual plan for %. Check the catalog.',rate.tier;
    END IF;
  END LOOP;
END $$;
SELECT name,price_inr,duration_days FROM public.subscription_plans
WHERE name IN ('basic','pro','elite','basic_yearly','pro_yearly','elite_yearly')
ORDER BY duration_days,price_inr;
COMMIT;
