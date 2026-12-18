import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Onboarding } from "@/components/Onboarding";
import { savePersonalisation } from "@/lib/account";
import { setState } from "@/lib/store";
import { LANGUAGES } from "@/lib/catalog";
import { previewLines, scenes, tourPreferences } from "@/lib/tour";
vi.mock("@/components/Shell", () => ({ haptic: vi.fn() }));
vi.mock("@/lib/account", () => ({ savePersonalisation: vi.fn() }));
afterEach(cleanup);
beforeEach(() => {
  vi.clearAllMocks();
  setState({
    onboarded: false,
    focus: "Everything",
    custom: "",
    style: "Auto",
    language: "Auto",
    length: "Short",
    emoji: "Minimal",
  });
});
const button = (name: RegExp | string) => screen.getByRole("button", { name });
const click = (name: RegExp | string) => fireEvent.click(button(name));
const saved = () => JSON.parse(localStorage.getItem("riffli-state-v1")!);
function begin() {
  click("Make Riff mine");
  click(/Clients & business/);
  click(/Content creation/);
  click("Continue");
  click(/Offer a smaller scope/);
  click("Try it in a chat");
}
describe("Personalised practice", () => {
  it("unfolds both modes by dragging the sun", () => {
    render(<Onboarding onComplete={vi.fn()} />);
    fireEvent.change(screen.getByRole("slider"), { target: { value: "95" } });
    expect(screen.getByText("Reply")).toBeVisible();
    expect(screen.getByText("Assistant")).toBeVisible();
    click("See how it works");
    expect(button("Make Riff mine")).toBeVisible();
  });
  it("previews three use cases and supports the returning-user shortcut", () => {
    const done = vi.fn();
    render(<Onboarding onComplete={done} />);
    click("Skip intro");
    click("The client follow-up");
    expect(screen.getByText(/Stand by/)).toBeVisible();
    click("Reels & ideas");
    expect(screen.getByText(/into a hook/)).toBeVisible();
    click(/Already use Riffli/);
    expect(done).toHaveBeenCalledOnce();
    expect(saved().onboarded).toBe(true);
    expect(savePersonalisation).not.toHaveBeenCalled();
  });
  it("requires a choice and reorders multi-select when the first is removed", () => {
    render(<Onboarding onComplete={vi.fn()} />);
    click("Skip intro");
    click("Make Riff mine");
    expect(button("Continue")).toBeDisabled();
    click(/Dating & connection/);
    click(/Jobs & career/);
    click(/Dating & connection/);
    click("Continue");
    expect(screen.getByText("Are you open to a design role?")).toBeVisible();
    click("Back");
    expect(button(/Jobs & career/)).toHaveAttribute("aria-pressed", "true");
  });
  it("compares three drafts and inserts an editable sample, without using the network", () => {
    render(<Onboarding onComplete={vi.fn()} />);
    click("Skip intro");
    begin();
    click("Open Reply bubble");
    click("Next reply");
    expect(button("Insert Direct draft")).toBeVisible();
    click("Next reply");
    expect(button("Insert Confident draft")).toBeVisible();
    click("Previous reply");
    click("Previous reply");
    click("Insert Professional draft");
    const input = screen.getByLabelText("Practice draft");
    expect(input).toHaveValue(scenes[1].examples[1][1]);
    fireEvent.change(input, { target: { value: "A smaller site is possible." } });
    expect(input).toHaveValue("A smaller site is possible.");
    expect(screen.getByText(/Nothing sent/)).toBeVisible();
    expect(savePersonalisation).not.toHaveBeenCalled();
    expect(saved().onboarded).toBe(false);
  });
  it("connects Reply and Assistant, saving only style cues and preferences", () => {
    const done = vi.fn();
    render(<Onboarding onComplete={done} />);
    click("Skip intro");
    begin();
    click("Open Reply bubble");
    click("Insert Professional draft");
    click("Try Assistant");
    expect(screen.getByText("The scenic route")).toBeVisible();
    click("Open Assistant bubble");
    click("Ask the sample question");
    expect(screen.getByText(scenes[2].result)).toBeVisible();
    expect(screen.getByText(/Both modes tried/)).toBeVisible();
    click("Choose my language");
    click("Gujarati");
    expect(screen.getByText(previewLines["Gujarati"]!)).toBeVisible();
    click("Choose my style");
    click("Detailed");
    click("None");
    click("Preview the voice command");
    expect(screen.getByText("Opening Gemini…")).toBeVisible();
    click("Review my choices");
    click("Finish setup");
    expect(done).toHaveBeenCalledOnce();
    expect(saved()).toMatchObject({
      focus: "Clients & business",
      platform: "WhatsApp",
      language: "Gujarati",
      length: "Detailed",
      emoji: "None",
      onboarded: true,
    });
    expect(saved().custom).toContain("Content creation");
    expect(saved().custom).not.toMatch(/400|600|Alex|Sam/);
  });
  it("does not clear a signed-in profile on close, and does not send it to the server", () => {
    const exit = vi.fn();
    setState({ onboarded: true, focus: "Jobs & career", language: "Hindi" });
    render(<Onboarding signedIn onExit={exit} onComplete={vi.fn()} />);
    click("Skip intro");
    click("Make Riff mine");
    click(/Content creation/);
    click("Close tour");
    expect(exit).toHaveBeenCalledOnce();
    expect(saved().language).toBe("Hindi");
    expect(saved().onboarded).toBe(true);
    expect(savePersonalisation).not.toHaveBeenCalled();
  });
  it("retains previous settings if a cloud save fails, allowing a retry", async () => {
    setState({ onboarded: true, language: "Hindi" });
    vi.mocked(savePersonalisation)
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce(undefined);
    const done = vi.fn();
    render(<Onboarding signedIn onExit={vi.fn()} onComplete={done} />);
    click("Skip intro");
    begin();
    click("Skip practice");
    click("Skip this demo");
    click("Gujarati");
    click("Choose my style");
    click("Review my choices");
    click("Save preferences");
    await waitFor(() => expect(button("Save preferences")).toBeEnabled());
    expect(saved().language).toBe("Hindi");
    expect(done).not.toHaveBeenCalled();
    click("Save preferences");
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(saved().language).toBe("Gujarati");
  });
  it("has a translation preview for every choice and keeps fictional details local", () => {
    for (const lang of LANGUAGES.slice(1)) expect(previewLines[lang]).toBeTruthy();
    for (const scene of scenes)
      for (const n of [0, 1, 2]) {
        const prefs = tourPreferences([scene.key], scene, n, n, "Auto", "Auto", "Minimal", "Short");
        expect(prefs.custom).not.toContain(scene.examples[n]![1]);
        expect(prefs.custom).not.toContain(scene.line);
      }
  });
});
