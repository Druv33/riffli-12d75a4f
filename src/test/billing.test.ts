import { describe, it, expect } from "vitest";
import { CREDIT_PACKS } from "../lib/packs";
import { validPurchase, PLAY_PACKS, PLAY_PACKAGE_NAME } from "../lib/play-billing.server";
describe("Four Google Play purchases", () => {
  it("preserves the package and store catalog", () => {
    expect(PLAY_PACKAGE_NAME).toBe("com.savageselfe.app");
    expect(CREDIT_PACKS.map((p) => [p.playProductId, p.credits, p.price, p.usd, p.badge])).toEqual([
      ["riffli_mini_60", 60, 29, 0.49, ""],
      ["riffli_starter_150", 150, 99, 1.49, ""],
      ["riffli_pro_500", 500, 299, 3.99, "Most Popular"],
      ["riffli_power_1000", 1000, 499, 6.99, "Best Value"],
    ]);
  });
  for (const p of CREDIT_PACKS)
    it("verifies ownership, quantity and state for " + p.id, () => {
      expect(PLAY_PACKS[p.playProductId]).toMatchObject({
        packId: p.id,
        name: p.name,
        credits: p.credits,
        priceInr: p.price,
        priceUsd: p.usd,
      });
      const ok = {
        productId: p.playProductId,
        purchaseState: 0,
        obfuscatedExternalAccountId: "owner",
        consumptionState: 0,
      };
      expect(validPurchase(ok, p.playProductId, "owner")).toBe(true);
      for (const q of [
        { productId: "other" },
        { purchaseState: 1 },
        { purchaseState: 2 },
        { quantity: 2 },
        { obfuscatedExternalAccountId: "another" },
        { consumptionState: 1 },
      ])
        expect(validPurchase({ ...ok, ...q }, p.playProductId, "owner")).toBe(false);
    });
});
