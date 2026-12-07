REVOKE EXECUTE ON FUNCTION public.handle_new_riffli_user() FROM public, anon, authenticated;
CREATE INDEX IF NOT EXISTS saved_replies_contact_id_idx ON public.saved_replies(contact_id);
CREATE INDEX IF NOT EXISTS credit_transactions_user_created_idx ON public.credit_transactions(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS contacts_user_updated_idx ON public.contacts(user_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS app_controls_user_idx ON public.app_controls(user_id);