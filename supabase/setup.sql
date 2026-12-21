-- Riffli 3.0.3. Re-runnable on a new project or 3.0.2. Existing user rows are preserved. No API credentials here.
begin;
create schema if not exists riffli_private;
revoke all on schema riffli_private from public, anon, authenticated;
grant usage on schema riffli_private to authenticated;
create table if not exists public.profiles (
 id uuid primary key references auth.users(id) on delete cascade,
 display_name text check(length(display_name)<=150), avatar_url text check(length(avatar_url)<=2048),
 preferences jsonb not null default '{}' check (jsonb_typeof(preferences)='object' and octet_length(preferences::text)<65536),
 onboarded boolean not null default false, created_at timestamptz not null default now(), updated_at timestamptz not null default now()
);
create table if not exists public.consents (
 user_id uuid primary key references auth.users(id) on delete cascade,
 terms_version text not null check(length(terms_version)<=100), accepted_at timestamptz not null default now()
);
create table if not exists public.app_controls (
 id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade,
 app_name text not null check(length(app_name) between 1 and 160), package_name text check(length(package_name)<=260),
 enabled boolean not null default true, mode text not null default 'Auto' check(length(mode)<=55),
 preferences jsonb not null default '{}' check(octet_length(preferences::text)<65536),
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(), unique(user_id,app_name)
);
alter table public.app_controls add column if not exists updated_at timestamptz not null default now();
create table if not exists public.contacts (
 id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade,
 name text not null check(length(name) between 1 and 180), role text not null default 'Other' check(length(role)<=150),
 goal text check(length(goal)<=1500), notes text check(length(notes)<=10000),
 created_at timestamptz not null default now(), updated_at timestamptz not null default now(), unique(id,user_id)
);
create index if not exists contacts_owner_recent on public.contacts(user_id,updated_at desc);
create table if not exists public.saved_replies (
 id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade,
 contact_id uuid, label text not null default 'Saved' check(length(label)<=150),
 text text not null check(length(text) between 1 and 16000), created_at timestamptz not null default now(),
 foreign key(contact_id,user_id) references public.contacts(id,user_id) on delete set null (contact_id)
);
create index if not exists replies_owner_recent on public.saved_replies(user_id,created_at desc);
create index if not exists replies_contact on public.saved_replies(contact_id,user_id);
create table if not exists public.credit_wallets (
 user_id uuid primary key references auth.users(id) on delete cascade,
 balance integer not null default 5 check(balance>=0),created_at timestamptz not null default now(),
 updated_at timestamptz not null default now()
);
create table if not exists public.credit_transactions (
 id uuid primary key default gen_random_uuid(), user_id uuid not null references auth.users(id) on delete cascade,
 kind text not null,
 amount integer not null check(amount<>0), description text not null, reference text not null unique,
 created_at timestamptz not null default now()
);
alter table public.credit_transactions drop constraint if exists credit_transactions_kind_check,
  add constraint credit_transactions_kind_check check (kind in ('welcome','spend','refund','purchase','grant')
  and (kind <> 'grant' or amount>0));
create index if not exists ledger_owner_recent on public.credit_transactions(user_id,created_at desc);
do $$
declare t text; owner_col text;
begin
 foreach t in array array['profiles','consents','contacts','app_controls','saved_replies','credit_wallets','credit_transactions'] loop
  owner_col:=case when t='profiles' then 'id' else 'user_id' end;
  execute format('alter table public.%I enable row level security',t);
  execute format('revoke all on public.%I from public,anon,authenticated',t);
  execute format('grant select on public.%I to authenticated',t);
  execute format('drop policy if exists own_read on public.%I',t);
  execute format('drop policy if exists own_insert on public.%I',t);
  execute format('drop policy if exists own_update on public.%I',t);
  execute format('drop policy if exists own_delete on public.%I',t);
  execute format('create policy own_read on public.%I for select to authenticated using ((select auth.uid())=%I)',t,owner_col);
  if t not in ('credit_wallets','credit_transactions') then
   execute format('grant insert,update on public.%I to authenticated',t);
   execute format('create policy own_insert on public.%I for insert to authenticated with check ((select auth.uid())=%I)',t,owner_col);
   execute format('create policy own_update on public.%I for update to authenticated using ((select auth.uid())=%I) with check ((select auth.uid())=%I)',t,owner_col,owner_col);
   if t not in ('profiles','consents') then
    execute format('grant delete on public.%I to authenticated',t);
    execute format('create policy own_delete on public.%I for delete to authenticated using ((select auth.uid())=%I)',t,owner_col);
   end if;
  end if;
 end loop;
end $$;
alter table public.credit_wallets alter column balance set default 5;
-- Only a Google identity, verified by Supabase Auth, can open a wallet.
-- A transaction row contains only the digest of a per-call, server-generated random
-- receipt. A refund requires the original, never returned or logged in the app.
create or replace function riffli_private.wallet(op text, receipt text default null)
returns integer language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid(); b integer; ref text;
begin
 if u is null or not exists(select 1 from auth.identities i where i.user_id=u and i.provider='google') then
   raise exception 'Google sign-in required' using errcode='42501';
 end if;
 if op='open' then
   insert into public.profiles(id) values(u) on conflict(id) do nothing;
   insert into public.credit_wallets(user_id,balance) values (u,5) on conflict(user_id) do nothing;
   if found then
    insert into public.credit_transactions(user_id,kind,amount,description,reference)
    values(u,'welcome',5,'Welcome to Riffli','welcome:'||u);
   end if;
 end if;
 select balance into strict b from public.credit_wallets where user_id=u for update;
 if op='open' then return b; end if;
 if receipt is null or length(receipt) not between 30 and 130 or split_part(receipt,':',1)<>u::text then
   raise exception 'Invalid receipt';
 end if;
 ref:=encode(sha256(convert_to(receipt,'UTF8')),'hex');
 if op='spend' then
   if b<1 then raise exception 'NO_CREDITS'; end if;
   insert into public.credit_transactions(user_id,kind,amount,description,reference)
   values(u,'spend',-1,'Riffli request','spend:'||ref);
   b:=b-1;
 elsif op='refund' then
   if not exists(select 1 from public.credit_transactions where user_id=u and kind='spend' and reference='spend:'||ref) then
    raise exception 'Unknown receipt';
   end if;
   insert into public.credit_transactions(user_id,kind,amount,description,reference)
   values(u,'refund',1,'Request refunded','refund:'||ref) on conflict(reference) do nothing;
   if not found then return b; end if;
   b:=b+1;
 else raise exception 'Unknown operation'; end if;
 update public.credit_wallets set balance=b,updated_at=now() where user_id=u;
 return b;
end $$;
create or replace function public.ensure_riffli_account() returns integer language sql security invoker set search_path=''
 as $$select riffli_private.wallet('open')$$;
create or replace function public.spend_riffli_credit(p_reference text) returns integer language sql security invoker set search_path=''
 as $$select riffli_private.wallet('spend',p_reference)$$;
create or replace function public.refund_riffli_credit(p_reference text) returns integer language sql security invoker set search_path=''
 as $$select riffli_private.wallet('refund',p_reference)$$;
-- Deletion is scoped to the current authenticated account. Foreign keys clear its rows.
create or replace function riffli_private.erase_self() returns void language plpgsql security definer set search_path='' as $$
declare u uuid:=auth.uid();
begin
 if u is null or not exists(select 1 from auth.sessions s where s.user_id=u and s.id=(auth.jwt()->>'session_id')::uuid)
 then raise exception 'Sign in again' using errcode='42501'; end if;
 delete from auth.users where id=u;
end $$;
create or replace function public.delete_riffli_account() returns void language sql security invoker set search_path=''
 as $$select riffli_private.erase_self()$$;
revoke all on all functions in schema riffli_private from public, anon, authenticated;
grant execute on function riffli_private.wallet(text,text),riffli_private.erase_self() to authenticated;
revoke execute on function public.ensure_riffli_account(),public.spend_riffli_credit(text),public.refund_riffli_credit(text),public.delete_riffli_account() from public, anon;
grant execute on function public.ensure_riffli_account(),public.spend_riffli_credit(text),public.refund_riffli_credit(text),public.delete_riffli_account() to authenticated;
-- Play verification is optional. Only the server role can post a verified purchase.
create or replace function public.credit_verified_purchase(p_user uuid,p_receipt text,p_amount integer)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare b integer; duplicate boolean;
begin
 if p_user is null or p_amount is null or p_receipt is null or p_amount not in (60,150,500,1000) or p_receipt !~ '^gplay:[0-9a-f]{32}$' then raise exception 'Invalid pack'; end if;
 select balance into strict b from public.credit_wallets where user_id=p_user for update;
 insert into public.credit_transactions(user_id,kind,amount,description,reference)
 values(p_user,'purchase',p_amount,'Google Play credits',p_receipt) on conflict(reference) do nothing;
 duplicate:=not found;
 if duplicate and not exists(select from public.credit_transactions where reference=p_receipt and user_id=p_user and kind='purchase' and amount=p_amount)
 then raise exception 'Receipt already used'; end if;
 if not duplicate then
  update public.credit_wallets set balance=balance+p_amount,updated_at=now() where user_id=p_user returning balance into b;
 end if;
 return jsonb_build_object('duplicate',duplicate,'balance',b);
end $$;
revoke all on function public.credit_verified_purchase(uuid,text,integer) from public,anon,authenticated;
grant execute on function public.credit_verified_purchase(uuid,text,integer) to service_role;
grant select,insert on public.credit_transactions to service_role;
grant select,update on public.credit_wallets to service_role;
create or replace function riffli_private.touch_updated_at()
returns trigger language plpgsql set search_path='' as $$
begin new.updated_at=now(); return new; end $$;
revoke execute on function riffli_private.touch_updated_at() from public, anon, authenticated;
do $$
declare t text;
begin
 foreach t in array array['profiles','app_controls','contacts','credit_wallets'] loop
   execute format('drop trigger if exists riffli_update_time on public.%I',t);
   execute format('create trigger riffli_update_time before update on public.%I for each row execute function riffli_private.touch_updated_at()',t);
 end loop;
end $$;
notify pgrst,'reload schema';
commit;
