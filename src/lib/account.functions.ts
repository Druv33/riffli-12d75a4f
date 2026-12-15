import { createServerFn } from "@tanstack/react-start";
import { createClient } from "@supabase/supabase-js";
import { requireSupabaseAuth } from "@/integrations/supabase/auth-middleware";

export const deleteAccount = createServerFn({ method: "POST" })
  .middleware([requireSupabaseAuth])
  .handler(async ({ context }) => {
    const userId = context.userId;
    const supabase = context.supabase;

    // Delete all user-owned data across Riffli tables (RLS-scoped to current user)
    await Promise.allSettled([
      supabase.from("saved_replies").delete().eq("user_id", userId),
      supabase.from("contacts").delete().eq("user_id", userId),
      supabase.from("app_controls").delete().eq("user_id", userId),
      supabase.from("credit_transactions").delete().eq("user_id", userId),
      supabase.from("credit_wallets").delete().eq("user_id", userId),
      supabase.from("consents").delete().eq("user_id", userId),
      supabase.from("profiles").delete().eq("id", userId),
    ]);

    // Permanently delete Supabase Auth user when service role key is configured on server
    const url = process.env["SUPABASE_URL"];
    const serviceRoleKey = process.env["SUPABASE_SERVICE_ROLE_KEY"];
    if (url && serviceRoleKey) {
      try {
        const admin = createClient(url, serviceRoleKey, {
          auth: { persistSession: false, autoRefreshToken: false },
        });
        await admin.auth.admin.deleteUser(userId);
      } catch (e) {
        console.error("Admin auth deleteUser failed (user data already wiped):", e instanceof Error ? e.message : "error");
      }
    }

    return { ok: true };
  });
