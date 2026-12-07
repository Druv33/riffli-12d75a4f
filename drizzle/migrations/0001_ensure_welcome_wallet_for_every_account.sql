CREATE OR REPLACE FUNCTION public.ensure_riffli_account()
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_balance integer;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Sign in required'; END IF;
  INSERT INTO public.profiles (id) VALUES (v_uid) ON CONFLICT (id) DO NOTHING;
  INSERT INTO public.credit_wallets (user_id, balance) VALUES (v_uid, 20) ON CONFLICT (user_id) DO NOTHING;
  INSERT INTO public.credit_transactions (user_id, amount, kind, description, reference)
  VALUES (v_uid, 20, 'starter', 'Welcome credits', 'starter:' || v_uid::text)
  ON CONFLICT (reference) DO NOTHING;
  SELECT balance INTO v_balance FROM public.credit_wallets WHERE user_id = v_uid;
  RETURN v_balance;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.ensure_riffli_account() FROM public, anon;
GRANT EXECUTE ON FUNCTION public.ensure_riffli_account() TO authenticated, service_role;