import { createMiddleware } from "@tanstack/react-start";
import { getRequest } from "@tanstack/react-start/server";
import { requireRequestUser } from "@/lib/auth-api";
export const requireSupabaseAuth = createMiddleware({ type: "function" }).server(
  async ({ next }) => {
    const context = await requireRequestUser(getRequest());
    return next({ context });
  },
);
