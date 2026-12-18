import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import type { Database } from "./types";

export function publicConfig() {
  const url = import.meta.env["VITE_SUPABASE_URL"]?.replace(/\/+$/, "");
  const key = import.meta.env["VITE_SUPABASE_PUBLISHABLE_KEY"];
  if (!url || !key || !key.startsWith("sb_publishable_"))
    throw new Error("Missing Supabase public configuration");
  return { url, key };
}

let client: SupabaseClient<Database> | undefined;
export const supabase = new Proxy({} as SupabaseClient<Database>, {
  get(_, prop) {
    if (!client) {
      const { url, key } = publicConfig();
      client = createClient<Database>(url, key, {
        auth: {
          flowType: "pkce",
          detectSessionInUrl: false,
          persistSession: true,
          autoRefreshToken: true,
        },
      });
    }
    const value = Reflect.get(client, prop);
    return typeof value === "function" ? value.bind(client) : value;
  },
});
