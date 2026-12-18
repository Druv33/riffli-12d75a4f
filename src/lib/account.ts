import { useEffect } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { useAuth } from "@/lib/auth";
import { setState, useStore, type AppProfile, type Saved, type State } from "@/lib/store";

export const TERMS_VERSION = "2026-12-07";
export const STARTER_CREDITS = 20;
export const CREDIT_PACKS = [
  {
    id: "starter",
    playProductId: "riffli_starter_150",
    name: "Starter Pack",
    price: 99,
    usd: 1.49,
    credits: 150,
    note: "Great for daily replies & assistant",
  },
  {
    id: "pro",
    playProductId: "riffli_pro_500",
    name: "Pro Pack",
    price: 299,
    usd: 3.99,
    credits: 500,
    note: "Best value · lowest per credit",
  },
] as const;
export type CreditPack = (typeof CREDIT_PACKS)[number]["id"];

export type Contact = {
  id: string;
  name: string;
  role: string;
  goal: string | null;
  notes: string | null;
};

export type AccountData = {
  consent: boolean;
  onboarded: boolean;
  displayName: string;
  avatarUrl: string | null;
  balance: number;
  saved: Saved[];
  contacts: Contact[];
  apps: {
    app_name: string;
    package_name: string | null;
    enabled: boolean;
    mode: string;
    preferences: AppProfile;
  }[];
  transactions: { id: string; amount: number; description: string; created_at: string }[];
};

export function preferencesFromState(s: State) {
  return {
    focus: s.focus,
    language: s.language,
    style: s.style,
    emoji: s.emoji,
    length: s.length,
    formality: s.formality,
    playfulness: s.playfulness,
    directness: s.directness,
    custom: s.custom,
    platform: s.platform,
    profiles: s.profiles,
  };
}

const ACCOUNT_CACHE_PREFIX = "riffli-account-cache-v1:";

function readCachedAccount(userId?: string): AccountData | undefined {
  if (!userId || typeof window === "undefined") return undefined;
  try {
    const raw = localStorage.getItem(ACCOUNT_CACHE_PREFIX + userId);
    if (!raw) return undefined;
    const parsed = JSON.parse(raw) as AccountData;
    if (typeof parsed?.balance === "number" && typeof parsed?.consent === "boolean") {
      return parsed;
    }
  } catch {
    /* Local storage is optional. Cloud data remains authoritative. */
  }
  return undefined;
}

function writeCachedAccount(userId: string, data: AccountData) {
  if (typeof window === "undefined") return;
  try {
    localStorage.setItem(ACCOUNT_CACHE_PREFIX + userId, JSON.stringify(data));
  } catch {
    /* Local storage is optional. Cloud data remains authoritative. */
  }
}

export function clearCachedAccount(userId?: string) {
  if (typeof window === "undefined") return;
  try {
    if (userId) {
      localStorage.removeItem(ACCOUNT_CACHE_PREFIX + userId);
    } else {
      for (const k of Object.keys(localStorage)) {
        if (k.startsWith(ACCOUNT_CACHE_PREFIX)) localStorage.removeItem(k);
      }
    }
  } catch {
    /* Local storage is optional. Cloud data remains authoritative. */
  }
}

export function useAccount() {
  const { session } = useAuth();
  const userId = session?.user.id;
  const query = useQuery({
    queryKey: ["riffli-account", userId],
    enabled: !!userId,
    staleTime: 30_000,
    initialData: () => readCachedAccount(userId),
    initialDataUpdatedAt: 0,
    queryFn: async (): Promise<AccountData> => {
      const [profile, consent, wallet, saved, contacts, apps, transactions] = await Promise.all([
        supabase
          .from("profiles")
          .select("onboarded, display_name, avatar_url, preferences")
          .eq("id", userId!)
          .maybeSingle(),
        supabase.from("consents").select("terms_version").eq("user_id", userId!).maybeSingle(),
        supabase.from("credit_wallets").select("balance").eq("user_id", userId!).maybeSingle(),
        supabase
          .from("saved_replies")
          .select("id, text, label, created_at")
          .order("created_at", { ascending: false })
          .limit(100),
        supabase
          .from("contacts")
          .select("id, name, role, goal, notes")
          .order("updated_at", { ascending: false })
          .limit(100),
        supabase
          .from("app_controls")
          .select("app_name, package_name, enabled, mode, preferences")
          .order("app_name"),
        supabase
          .from("credit_transactions")
          .select("id, amount, description, created_at")
          .order("created_at", { ascending: false })
          .limit(30),
      ]);
      const error =
        profile.error ||
        consent.error ||
        wallet.error ||
        saved.error ||
        contacts.error ||
        apps.error ||
        transactions.error;
      if (error) throw error;
      let ensuredBalance: number | undefined;
      if (!wallet.data || !profile.data) {
        const ensured = await supabase.rpc("ensure_riffli_account");
        if (ensured.error) throw ensured.error;
        ensuredBalance = ensured.data;
      }
      // Save the pre-login draft before account hydration can replace it with defaults.
      const draft = JSON.parse(localStorage.getItem("riffli-state-v1") || "{}") as Partial<State>;
      if (!profile.data?.onboarded && draft.onboarded) {
        await savePersonalisation(true);
        const synced = await supabase
          .from("profiles")
          .select("onboarded, display_name, avatar_url, preferences")
          .eq("id", userId!)
          .single();
        if (synced.error) throw synced.error;
        profile.data = synced.data;
      }
      const raw = (profile.data?.preferences ?? {}) as Partial<
        ReturnType<typeof preferencesFromState>
      >;
      if (profile.data || ensuredBalance !== undefined) {
        setState({
          onboarded: profile.data?.onboarded ?? false,
          focus: raw.focus ?? "Everything",
          language: raw.language ?? "Auto",
          style: raw.style ?? "Auto",
          emoji: raw.emoji ?? "Minimal",
          length: raw.length ?? "Short",
          formality: raw.formality ?? 2,
          playfulness: raw.playfulness ?? 3,
          directness: raw.directness ?? 3,
          custom: raw.custom ?? "",
          platform: raw.platform ?? "WhatsApp",
          profiles: raw.profiles ?? {},
          saved: (saved.data ?? []).map((r) => ({
            id: r.id,
            text: r.text,
            label: r.label,
            at: Date.parse(r.created_at),
          })),
        });
      }
      const result: AccountData = {
        consent: consent.data?.terms_version === TERMS_VERSION,
        onboarded: profile.data?.onboarded ?? false,
        displayName:
          profile.data?.display_name ||
          session?.user.user_metadata?.["full_name"] ||
          "Riffli friend",
        avatarUrl: profile.data?.avatar_url || session?.user.user_metadata?.["avatar_url"] || null,
        balance: wallet.data?.balance ?? ensuredBalance ?? 0,
        saved: (saved.data ?? []).map((r) => ({
          id: r.id,
          text: r.text,
          label: r.label,
          at: Date.parse(r.created_at),
        })),
        contacts: (contacts.data ?? []).map((c) => ({
          id: c.id,
          name: c.name,
          role: c.role,
          goal: c.goal,
          notes: c.notes,
        })),
        apps: (apps.data ?? []).map((a) => ({
          ...a,
          preferences: (a.preferences ?? {}) as AppProfile,
        })),
        transactions: transactions.data ?? [],
      };
      writeCachedAccount(userId!, result);
      return result;
    },
  });
  return { ...query, session };
}

export function useRefreshAccount() {
  const client = useQueryClient();
  const { session } = useAuth();
  return async () => {
    await client.invalidateQueries({ queryKey: ["riffli-account", session?.user.id] });
  };
}

export async function acceptTerms() {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const { error } = await supabase
    .from("consents")
    .upsert({ user_id: data.user.id, terms_version: TERMS_VERSION });
  if (error) throw error;
}

export async function updateDisplayName(name: string) {
  const clean = name.trim().slice(0, 60);
  if (!clean) throw new Error("Name cannot be empty");
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const { error } = await supabase.from("profiles").upsert({
    id: data.user.id,
    display_name: clean,
    updated_at: new Date().toISOString(),
  });
  if (error) throw error;
}

export async function savePersonalisation(onboarded = true, changes: Partial<State> = {}) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const raw = localStorage.getItem("riffli-state-v1");
  if (!raw) throw new Error("Your preferences are still loading—try again");
  const s = { ...(JSON.parse(raw) as State), ...changes };
  const existing = await supabase
    .from("profiles")
    .select("display_name")
    .eq("id", data.user.id)
    .maybeSingle();
  const { error } = await supabase.from("profiles").upsert({
    id: data.user.id,
    display_name: existing.data?.display_name || data.user.user_metadata?.["full_name"] || null,
    avatar_url: data.user.user_metadata?.["avatar_url"] || null,
    onboarded,
    preferences: preferencesFromState(s),
    updated_at: new Date().toISOString(),
  });
  if (error) throw error;
}

export async function saveCloudReply(text: string, label: string) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to save");
  const { error } = await supabase
    .from("saved_replies")
    .insert({ user_id: data.user.id, text, label });
  if (error) throw error;
}

export async function deleteCloudReply(id: string) {
  const { error } = await supabase.from("saved_replies").delete().eq("id", id);
  if (error) throw error;
}

export async function deleteAppControl(appName: string) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const { error } = await supabase
    .from("app_controls")
    .delete()
    .eq("user_id", data.user.id)
    .eq("app_name", appName);
  if (error) throw error;
}

export async function saveAppControl(
  appName: string,
  enabled: boolean,
  mode: string,
  packageName?: string,
) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const { error } = await supabase.from("app_controls").upsert(
    {
      user_id: data.user.id,
      app_name: appName,
      enabled,
      mode,
      package_name: packageName || null,
    },
    { onConflict: "user_id,app_name" },
  );
  if (error) throw error;
}

export async function saveContact(contact: {
  id?: string;
  name: string;
  role: string;
  goal?: string;
  notes?: string;
}) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const row = {
    user_id: data.user.id,
    name: contact.name,
    role: contact.role,
    goal: contact.goal || null,
    notes: contact.notes || null,
    updated_at: new Date().toISOString(),
  };
  const query = contact.id
    ? supabase.from("contacts").update(row).eq("id", contact.id)
    : supabase.from("contacts").insert(row);
  const { error } = await query;
  if (error) throw error;
}

export async function deleteContact(id: string) {
  const { data } = await supabase.auth.getUser();
  if (!data.user) throw new Error("Sign in again to continue");
  const { error } = await supabase
    .from("contacts")
    .delete()
    .eq("id", id)
    .eq("user_id", data.user.id);
  if (error) throw error;
}

export function useNativeCreditAlert(balance: number) {
  useEffect(() => {
    if (typeof balance !== "number" || Number.isNaN(balance)) return;
    import("@/lib/native")
      .then(({ Riff, isAndroidApp }) => {
        if (!isAndroidApp()) return;
        Riff.syncCredits({ balance }).catch(() => {});
        if (balance === 0) {
          Riff.notify({
            title: "Riff needs a top-up",
            body: "Your credits are finished. Add credits to keep asking Riff.",
          }).catch(() => {});
        }
      })
      .catch(() => {});
  }, [balance]);
}
