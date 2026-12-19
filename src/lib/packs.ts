// Price fallbacks are informational. Checkout uses Google Play's actual selected offer.
export const CREDIT_PACKS = [
  {
    id: "mini",
    playProductId: "riffli_mini_60",
    name: "Mini Pack",
    credits: 60,
    price: 29,
    usd: 0.49,
    badge: "",
    note: "Try a few chats",
  },
  {
    id: "starter",
    playProductId: "riffli_starter_150",
    name: "Starter Pack",
    credits: 150,
    price: 99,
    usd: 1.49,
    badge: "",
    note: "Daily conversations",
  },
  {
    id: "pro",
    playProductId: "riffli_pro_500",
    name: "Pro Pack",
    credits: 500,
    price: 299,
    usd: 3.99,
    badge: "Most Popular",
    note: "Busy inboxes",
  },
  {
    id: "power",
    playProductId: "riffli_power_1000",
    name: "Power Pack",
    credits: 1000,
    price: 499,
    usd: 6.99,
    badge: "Best Value",
    note: "Lowest cost per credit",
  },
] as const;
export type CreditPack = (typeof CREDIT_PACKS)[number]["id"];
export type PlayProductId = (typeof CREDIT_PACKS)[number]["playProductId"];
