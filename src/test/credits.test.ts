import { describe, expect, it } from "vitest";
import {
  canGenerate,
  creditAfterFailure,
  creditAfterSuccess,
  generationReference,
  GENERATION_CREDIT_COST,
} from "@/lib/credits";

describe("credit rules", () => {
  it("charges exactly one credit for a successful generation", () => {
    expect(GENERATION_CREDIT_COST).toBe(1);
    expect(creditAfterSuccess(20)).toBe(19);
  });
  it("charges one credit again for a regeneration", () => {
    expect(creditAfterSuccess(creditAfterSuccess(20))).toBe(18);
  });
  it("charges nothing for a failed generation", () => {
    expect(creditAfterFailure(20)).toBe(20);
  });
  it("blocks generation at zero credits", () => {
    expect(canGenerate(0)).toBe(false);
    expect(() => creditAfterSuccess(0)).toThrow("NO_CREDITS");
  });
  it("creates an account-scoped generation reference", () => {
    expect(generationReference("user-1", () => "request-2")).toBe("user-1:request-2");
  });
});
