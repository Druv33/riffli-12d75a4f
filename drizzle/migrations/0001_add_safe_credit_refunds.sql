CREATE OR REPLACE FUNCTION public.refund_riffli_credit(p_reference text)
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
  IF NOT EXISTS (
    SELECT 1 FROM public.credit_transactions
    WHERE user_id = v_uid AND reference = p_reference AND kind = 'generation' AND amount = -1
  ) THEN RAISE EXCEPTION 'Generation credit not found'; END IF;
  IF EXISTS (
    SELECT 1 FROM public.credit_transactions
    WHERE user_id = v_uid AND reference = p_reference || ':refund' AND kind = 'refund'
  ) THEN
    SELECT balance INTO v_balance FROM public.credit_wallets WHERE user_id = v_uid;
    RETURN v_balance;
  END IF;
  INSERT INTO public.credit_transactions (user_id, amount, kind, description, reference)
  VALUES (v_uid, 1, 'refund', 'Failed AI generation refunded', p_reference || ':refund');
  UPDATE public.credit_wallets SET balance = balance + 1, updated_at = now()
  WHERE user_id = v_uid RETURNING balance INTO v_balance;
  RETURN v_balance;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.refund_riffli_credit(text) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.refund_riffli_credit(text) TO authenticated, service_role;