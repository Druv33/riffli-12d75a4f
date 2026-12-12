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
    fireEvent.click(screen.getByRole("button", { name: "Get started" }));
    fireEvent.click(screen.getByRole("button", { name: /Clients & business/ }));
    fireEvent.click(screen.getByRole("button", { name: /Clients & business/ }));
    act(() => vi.advanceTimersByTime(400));
    expect(screen.getByText("What's your biggest challenge?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "I overthink every message" }));
    act(() => vi.advanceTimersByTime(400));
    expect(screen.getByText("Which language feels like you?")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Auto Riff picks the best tone/ })).toBeInTheDocument();
  });
  it("completes 2 quick reply picks before enabling Continue and finishing on Works in every app", () => {
    vi.useFakeTimers();
    render(<Onboarding onComplete={() => {}} />);
    fireEvent.click(screen.getByRole("button", { name: "Get started" }));
    for (let i = 0; i < 3; i++) fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(screen.getByRole("button", { name: /Pick 2 more to continue/ })).toBeDisabled();
    fireEvent.click(screen.getByRole("button", { name: /WARM & NATURAL/ }));
    act(() => vi.advanceTimersByTime(350));
    expect(screen.getByText("Friend: Long time no see! What's been new with you?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /CLEAR & CONFIDENT/ }));
    fireEvent.click(screen.getByRole("button", { name: "Continue" }));
    expect(screen.getByText("Works in every app")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Meet my Riff" })).toBeEnabled();
  });
});
