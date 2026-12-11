import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { Onboarding } from "@/components/Onboarding";
vi.mock("@/components/Riff", () => ({ Riff: () => null }));
vi.mock("@/components/Shell", () => ({ haptic: () => {} }));
vi.mock("@/lib/account", () => ({ savePersonalisation: vi.fn() }));
afterEach(() => { cleanup(); vi.useRealTimers(); });
describe("onboarding selections", () => {
  it("advances once after a choice, even on a double tap, and offers Auto style", () => {
    vi.useFakeTimers();
    render(<Onboarding onComplete={() => {}} />);
    fireEvent.click(screen.getByRole("button", { name: /Clients & business/ }));
    fireEvent.click(screen.getByRole("button", { name: /Clients & business/ }));
    act(() => vi.advanceTimersByTime(400));
    expect(screen.getByText("What's your biggest challenge?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "I overthink every message" }));
    act(() => vi.advanceTimersByTime(400));
    expect(screen.getByText("Which language feels like you?")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Auto Riff picks the best tone/ })).toBeInTheDocument();
  });
  it("selects a sample reply without changing the scenario and requires a selection to finish", () => {
    render(<Onboarding onComplete={() => {}} />);
    for (let i=0; i<4; i++) fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(screen.getByRole("button", { name: "Meet my Riff" })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: /WARM & NATURAL/ }));
    expect(screen.getByText("Client: Can you do it for ₹4,000?")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /WARM & NATURAL/ })).toHaveAttribute("aria-pressed", "true");
    expect(screen.getByRole("button", { name: "Meet my Riff" })).toBeEnabled();
  });
});
