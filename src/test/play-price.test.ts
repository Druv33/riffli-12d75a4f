import { describe, it, expect } from "vitest";
import { playPrice } from "../lib/play-price";

describe("Play quotes", () => {
  for (const value of [29, 99, 299, 499])
    it("shows exact INR list for " + value, () => {
      const offer = {
        productId: "sku",
        formattedPrice: "₹" + value + ".00",
        currencyCode: "INR",
        priceAmountMicros: value * 1e6,
      };
      const list = "₹" + value;
      expect(playPrice(offer, list, "$1")).toMatchObject({ list, mismatch: false });
      const changed = {
        ...offer,
        formattedPrice: "₹" + (value + 1) + ".00",
        priceAmountMicros: (value + 1) * 1e6,
      };
      expect(playPrice(changed, list, "$1")).toEqual({
        list,
        mismatch: true,
        checkout: changed.formattedPrice,
      });
    });
  it("preserves international Play prices", () => {
    expect(
      playPrice({ productId: "p", currencyCode: "USD", formattedPrice: "$4.99" }, "₹499", "₹499")
        .list,
    ).toBe("$4.99");
    expect(playPrice(undefined, "₹29", "₹29").list).toBe("₹29");
  });
});
