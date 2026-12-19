import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { renderHook, waitFor, cleanup } from "@testing-library/react";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import { useAccount, useRefreshAccount } from "@/lib/account";
const m = vi.hoisted(() => ({ completed: false, upsert: vi.fn(), setState: vi.fn() }));
vi.mock("@/lib/auth", () => ({
  useAuth: () => ({ session: { user: { id: "user-1", user_metadata: {} } } }),
}));
vi.mock("@/lib/store", () => ({ setState: m.setState }));
vi.mock("@/integrations/supabase/client", () => ({
  supabase: {
    auth: { getUser: async () => ({ data: { user: { id: "user-1", user_metadata: {} } } }) },
    from: (table: string) => {
      const profile = {
        onboarded: m.completed,
        display_name: null,
        avatar_url: null,
        preferences: m.completed ? { language: "Gujarati", style: "Professional" } : {},
      };
      const result = {
        error: null,
        data:
          table === "profiles"
            ? profile
            : table === "credit_wallets"
              ? { balance: 20 }
              : table === "consents"
                ? null
                : [],
      };
      const builder: Record<string, unknown> = {};
      for (const key of ["select", "eq", "order", "limit"]) builder[key] = () => builder;
      builder["maybeSingle"] = async () => result;
      builder["single"] = async () => ({
        error: null,
        data: {
          ...profile,
          onboarded: true,
          preferences: JSON.parse(localStorage.getItem("riffli-state-v1") || "{}"),
        },
      });
      builder["upsert"] = async (value: unknown) => {
        m.upsert(value);
        return { error: null };
      };
      builder["then"] = (resolve: (v: unknown) => unknown) => Promise.resolve(result).then(resolve);
      return builder;
    },
  },
}));
beforeEach(() => {
  m.completed = false;
  m.upsert.mockClear();
  m.setState.mockClear();
  localStorage.setItem(
    "riffli-state-v1",
    JSON.stringify({
      onboarded: true,
      language: "Hindi",
      style: "Auto",
      focus: "Clients & business",
      profiles: {},
    }),
  );
});
afterEach(cleanup);
const wrapper = ({ children }: { children: ReactNode }) => (
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
    {children}
  </QueryClientProvider>
);
it("saves pre-login choices before replacing local state and does not repeat onboarding", async () => {
  const { result } = renderHook(() => useAccount(), { wrapper });
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(result.current.data?.onboarded).toBe(true);
  expect(m.upsert).toHaveBeenCalledWith(
    expect.objectContaining({
      onboarded: true,
      preferences: expect.objectContaining({
        language: "Hindi",
        style: "Auto",
        focus: "Clients & business",
      }),
    }),
  );
  expect(m.upsert.mock.invocationCallOrder[0]).toBeLessThan(
    m.setState.mock.invocationCallOrder[0]!,
  );
});
it("restores existing cloud choices without overwriting them with the phone draft", async () => {
  m.completed = true;
  const { result } = renderHook(() => useAccount(), { wrapper });
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(m.upsert).not.toHaveBeenCalled();
  expect(m.setState).toHaveBeenCalledWith(
    expect.objectContaining({ language: "Gujarati", style: "Professional", onboarded: true }),
  );
});

it("keeps the wallet refresh callback stable across product price renders", () => {
  const client = new QueryClient();
  const { result, rerender } = renderHook(() => useRefreshAccount(), {
    wrapper: ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    ),
  });
  const refresh = result.current;
  rerender();
  expect(result.current).toBe(refresh);
});
