CREATE TABLE public.profiles (
  id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  display_name text,
  avatar_url text,
  onboarded boolean NOT NULL DEFAULT false,
  preferences jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.profiles TO authenticated;
GRANT ALL ON public.profiles TO service_role;
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users read own profile" ON public.profiles FOR SELECT TO authenticated USING (id = auth.uid());
CREATE POLICY "Users insert own profile" ON public.profiles FOR INSERT TO authenticated WITH CHECK (id = auth.uid());
CREATE POLICY "Users update own profile" ON public.profiles FOR UPDATE TO authenticated USING (id = auth.uid()) WITH CHECK (id = auth.uid());
CREATE POLICY "Users delete own profile" ON public.profiles FOR DELETE TO authenticated USING (id = auth.uid());

CREATE TABLE public.consents (
  user_id uuid PRIMARY KEY,
  terms_version text NOT NULL,
  accepted_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT, INSERT ON public.consents TO authenticated;
GRANT ALL ON public.consents TO service_role;
ALTER TABLE public.consents ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users read own consent" ON public.consents FOR SELECT TO authenticated USING (user_id = auth.uid());
CREATE POLICY "Users record own consent" ON public.consents FOR INSERT TO authenticated WITH CHECK (user_id = auth.uid());

CREATE TABLE public.contacts (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  name text NOT NULL,
  role text NOT NULL DEFAULT 'Other',
  goal text,
  notes text,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.contacts TO authenticated;
GRANT ALL ON public.contacts TO service_role;
ALTER TABLE public.contacts ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users manage own contacts" ON public.contacts FOR ALL TO authenticated
USING (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()))
WITH CHECK (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()));

CREATE TABLE public.saved_replies (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  text text NOT NULL,
  label text NOT NULL DEFAULT 'Saved',
  contact_id uuid REFERENCES public.contacts(id) ON DELETE SET NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT, INSERT, DELETE ON public.saved_replies TO authenticated;
GRANT ALL ON public.saved_replies TO service_role;
ALTER TABLE public.saved_replies ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users manage own saved replies" ON public.saved_replies FOR ALL TO authenticated
USING (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()))
WITH CHECK (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()));

CREATE TABLE public.app_controls (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  app_name text NOT NULL,
  package_name text,
  enabled boolean NOT NULL DEFAULT true,
  mode text NOT NULL DEFAULT 'reply',
  preferences jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(user_id, app_name)
);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.app_controls TO authenticated;
GRANT ALL ON public.app_controls TO service_role;
ALTER TABLE public.app_controls ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users manage own app controls" ON public.app_controls FOR ALL TO authenticated
USING (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()))
WITH CHECK (user_id = auth.uid() AND EXISTS (SELECT 1 FROM public.consents c WHERE c.user_id = auth.uid()));

CREATE TABLE public.credit_wallets (
  user_id uuid PRIMARY KEY,
  balance integer NOT NULL DEFAULT 20 CHECK (balance >= 0),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT ON public.credit_wallets TO authenticated;
GRANT ALL ON public.credit_wallets TO service_role;
ALTER TABLE public.credit_wallets ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users read own credit balance" ON public.credit_wallets FOR SELECT TO authenticated USING (user_id = auth.uid());

CREATE TABLE public.credit_transactions (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id uuid NOT NULL,
  amount integer NOT NULL,
  kind text NOT NULL,
  description text NOT NULL,
  reference text UNIQUE,
  created_at timestamptz NOT NULL DEFAULT now()
);
GRANT SELECT ON public.credit_transactions TO authenticated;
GRANT ALL ON public.credit_transactions TO service_role;
ALTER TABLE public.credit_transactions ENABLE ROW LEVEL SECURITY;
CREATE POLICY "Users read own credit history" ON public.credit_transactions FOR SELECT TO authenticated USING (user_id = auth.uid());

CREATE OR REPLACE FUNCTION public.handle_new_riffli_user()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
  INSERT INTO public.profiles (id, display_name, avatar_url)
  VALUES (new.id, new.raw_user_meta_data->>'full_name', new.raw_user_meta_data->>'avatar_url')
  ON CONFLICT (id) DO NOTHING;
  INSERT INTO public.credit_wallets (user_id, balance) VALUES (new.id, 20) ON CONFLICT (user_id) DO NOTHING;
  INSERT INTO public.credit_transactions (user_id, amount, kind, description, reference)
  VALUES (new.id, 20, 'starter', 'Welcome credits', 'starter:' || new.id::text)
  ON CONFLICT (reference) DO NOTHING;
  RETURN new;
END;
$$;

CREATE TRIGGER on_auth_user_created_riffli
AFTER INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.handle_new_riffli_user();

CREATE OR REPLACE FUNCTION public.spend_riffli_credit(p_reference text)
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
  IF p_reference IS NULL OR length(p_reference) < 8 OR length(p_reference) > 100 THEN RAISE EXCEPTION 'Invalid generation reference'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.consents WHERE user_id = v_uid) THEN RAISE EXCEPTION 'Terms acceptance required'; END IF;
  INSERT INTO public.credit_wallets (user_id, balance) VALUES (v_uid, 0) ON CONFLICT (user_id) DO NOTHING;
  UPDATE public.credit_wallets SET balance = balance - 1, updated_at = now()
  WHERE user_id = v_uid AND balance >= 1 RETURNING balance INTO v_balance;
  IF NOT FOUND THEN
    IF EXISTS (SELECT 1 FROM public.credit_transactions WHERE user_id = v_uid AND reference = p_reference) THEN
      SELECT balance INTO v_balance FROM public.credit_wallets WHERE user_id = v_uid;
      RETURN v_balance;
    END IF;
    RAISE EXCEPTION 'NO_CREDITS';
  END IF;
  INSERT INTO public.credit_transactions (user_id, amount, kind, description, reference)
  VALUES (v_uid, -1, 'generation', 'AI generation', p_reference);
  RETURN v_balance;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.spend_riffli_credit(text) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.spend_riffli_credit(text) TO authenticated, service_role;

CREATE OR REPLACE FUNCTION public.demo_topup_riffli_credits(p_pack text)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
  v_uid uuid := auth.uid();
  v_amount integer;
  v_balance integer;
BEGIN
  IF v_uid IS NULL THEN RAISE EXCEPTION 'Sign in required'; END IF;
  IF NOT EXISTS (SELECT 1 FROM public.consents WHERE user_id = v_uid) THEN RAISE EXCEPTION 'Terms acceptance required'; END IF;
  v_amount := CASE p_pack WHEN 'starter' THEN 100 WHEN 'boost' THEN 400 WHEN 'power' THEN 1000 ELSE 0 END;
  IF v_amount = 0 THEN RAISE EXCEPTION 'Unknown credit pack'; END IF;
  INSERT INTO public.credit_wallets (user_id, balance) VALUES (v_uid, 0) ON CONFLICT (user_id) DO NOTHING;
  UPDATE public.credit_wallets SET balance = balance + v_amount, updated_at = now()
  WHERE user_id = v_uid RETURNING balance INTO v_balance;
  INSERT INTO public.credit_transactions (user_id, amount, kind, description)
  VALUES (v_uid, v_amount, 'demo_topup', 'Demo top-up: ' || p_pack || ' (no payment collected)');
  RETURN v_balance;
END;
$$;
REVOKE EXECUTE ON FUNCTION public.demo_topup_riffli_credits(text) FROM public, anon;
GRANT EXECUTE ON FUNCTION public.demo_topup_riffli_credits(text) TO authenticated, service_role;

INSERT INTO public.profiles (id, display_name, avatar_url)
SELECT id, raw_user_meta_data->>'full_name', raw_user_meta_data->>'avatar_url' FROM auth.users ON CONFLICT (id) DO NOTHING;
INSERT INTO public.credit_wallets (user_id, balance) SELECT id, 20 FROM auth.users ON CONFLICT (user_id) DO NOTHING;
INSERT INTO public.credit_transactions (user_id, amount, kind, description, reference)
SELECT id, 20, 'starter', 'Welcome credits', 'starter:' || id::text FROM auth.users ON CONFLICT (reference) DO NOTHING;