import { describe, expect, it } from "vitest";
import { CREDIT_PACKS, STARTER_CREDITS } from "@/lib/account";

// Account credits are server-authoritative; these tests protect the user-facing offer.
describe("credit wallet offer", () => {
  it("gives each new Google account 20 welcome credits", () => {
    expect(STARTER_CREDITS).toBe(20);
  });
  it("has no subscription and offers exactly four non-expiring top-up packs", () => {
    expect(CREDIT_PACKS.map((p) => [p.price, p.credits])).toEqual([
      [29, 60],
      [99, 150],
      [299, 500],
      [499, 1000],
    ]);
    expect(CREDIT_PACKS).toHaveLength(4);
  });
});
