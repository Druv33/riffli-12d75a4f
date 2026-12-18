import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Setup } from "@/routes/setup";
const api = vi.hoisted(() => ({
  status: vi.fn(),
  openOverlaySettings: vi.fn(),
  openReaderSettings: vi.fn(),
  requestBackground: vi.fn(),
  start: vi.fn(),
  addListener: vi.fn(),
  nav: vi.fn(),
}));
vi.mock("@/lib/account", () => ({
  useAccount: () => ({
    session: { user: { id: "sample" }, access_token: "test", refresh_token: "fixture" },
    data: { apps: [] },
  }),
}));
vi.mock("@/lib/native", () => ({
  isAndroidApp: () => true,
  Riff: api,
  getSupabasePublicConfig: () => ({}),
}));
vi.mock("@/components/Shell", () => ({ haptic: vi.fn() }));
vi.mock("@/components/AppGate", () => ({ AppGate: () => null }));
vi.mock("@tanstack/react-router", () => ({
  createFileRoute: () => () => ({}),
  useNavigate: () => api.nav,
}));
const state = { overlay: false, reader: false, running: false, background: false };
beforeEach(() => {
  vi.clearAllMocks();
  localStorage.clear();
  api.addListener.mockResolvedValue({ remove: vi.fn() });
  api.status.mockResolvedValue(state);
  if (!HTMLDialogElement.prototype.showModal)
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true;
    };
  if (!HTMLDialogElement.prototype.close)
    HTMLDialogElement.prototype.close = function () {
      this.open = false;
    };
});
afterEach(cleanup);
const btn = (name: string) => screen.getByRole("button", { name });
const click = (name: string) => fireEvent.click(btn(name));
describe("Guided Android setup", () => {
  it("keeps preview taps separate from OS grants and requires disclosure consent", async () => {
    render(<Setup />);
    await waitFor(() => expect(btn("Open display settings")).toBeEnabled());
    click("3 Accessibility");
    click("Pause guide");
    fireEvent.click(screen.getByText(/Switch on Use Riffli/));
    expect(api.openReaderSettings).not.toHaveBeenCalled();
    expect(api.start).not.toHaveBeenCalled();
    click("Review Accessibility access");
    click("Deny");
    expect(api.openReaderSettings).not.toHaveBeenCalled();
    click("Review Accessibility access");
    click("Accept");
    await waitFor(() => expect(api.openReaderSettings).toHaveBeenCalledOnce());
    expect(api.start).not.toHaveBeenCalled();
    expect(screen.queryByText("Start Floating Riff")).toBeNull();
  });
  it("rechecks Android on return, allows skipping battery and verifies permissions before starting", async () => {
    render(<Setup />);
    await waitFor(() => expect(btn("Open display settings")).toBeEnabled());
    click("Open display settings");
    await waitFor(() => expect(api.openOverlaySettings).toHaveBeenCalledOnce());
    api.status.mockResolvedValue({ ...state, overlay: true });
    fireEvent.focus(window);
    await screen.findByText("Skip battery access");
    click("Skip battery access");
    expect(api.requestBackground).not.toHaveBeenCalled();
    click("Review Accessibility access");
    click("Accept");
    api.status.mockResolvedValue({ ...state, overlay: true, reader: true });
    fireEvent.focus(window);
    await screen.findByText("Start Floating Riff");
    click("Start Floating Riff");
    await waitFor(() => expect(api.start).toHaveBeenCalledOnce());
    expect(api.nav).toHaveBeenCalledWith({ to: "/" });
    expect(localStorage.getItem("riffli-setup:sample")).toBe("1");
  });
  it("never starts if a permission went away while the guide was open", async () => {
    api.status.mockResolvedValueOnce({ ...state, overlay: true, reader: true });
    render(<Setup />);
    await screen.findByText("Start Floating Riff");
    click("Start Floating Riff");
    await screen.findByText("Open display settings");
    expect(api.start).not.toHaveBeenCalled();
    click("Set up later");
    expect(localStorage.getItem("riffli-setup:sample")).toBe("1");
  });
});
