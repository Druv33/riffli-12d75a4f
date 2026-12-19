import type { PlayProductInfo } from "./native";

export function playPrice(product: PlayProductInfo | undefined, india: string, fallback: string) {
  const checkout = product?.formattedPrice || fallback;
  const known =
    product?.currencyCode === "INR" &&
    !!product.formattedPrice &&
    Number.isSafeInteger(product.priceAmountMicros);
  const mismatch = known && product?.priceAmountMicros !== Number(india.slice(1)) * 1e6;
  return { list: known ? india : checkout, checkout, mismatch };
}
