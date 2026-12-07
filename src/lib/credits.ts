export const GENERATION_CREDIT_COST = 1;

export function canGenerate(balance: number) {
  return Number.isInteger(balance) && balance >= GENERATION_CREDIT_COST;
}

export function creditAfterSuccess(balance: number) {
  if (!canGenerate(balance)) throw new Error("NO_CREDITS");
  return balance - GENERATION_CREDIT_COST;
}

export function creditAfterFailure(balance: number) {
  if (!Number.isInteger(balance) || balance < 0) throw new Error("Invalid balance");
  return balance;
}

export function generationReference(userId: string, random: () => string) {
  if (!userId) throw new Error("Sign in required");
  return `${userId}:${random()}`;
}
