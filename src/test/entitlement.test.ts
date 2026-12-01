import { describe, it, expect } from "vitest";
import { isPro, remaining, FREE_LIMIT, PRO_LIMIT } from "@/lib/store";

const now = 1_000_000;
describe("demo subscription", () => {
  it("free users get 10 generations", () => {
    expect(remaining({ pro: null, freeUsed: 0 }, now)).toBe(FREE_LIMIT);
    expect(remaining({ pro: null, freeUsed: 10 }, now)).toBe(0);
  });
  it("pro gives 600 per month while active", () => {
    const pro = { activatedAt: now, expiresAt: now + 30 * 864e5, used: 5 };
    expect(isPro({ pro }, now)).toBe(true);
    expect(remaining({ pro, freeUsed: 10 }, now)).toBe(PRO_LIMIT - 5);
  });
  it("pro expires after one month", () => {
    const pro = { activatedAt: now, expiresAt: now + 30 * 864e5, used: 0 };
    expect(isPro({ pro }, now + 31 * 864e5)).toBe(false);
  });
});
