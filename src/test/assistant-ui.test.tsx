import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, cleanup, fireEvent, waitFor } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import { ReplyScreen } from "@/components/ReplyScreen";

const server = vi.hoisted(() => vi.fn());
vi.mock("@tanstack/react-router", () => ({
  Link: ({ children }: { children: ReactNode }) => <span>{children}</span>,
}));
vi.mock("@tanstack/react-start", () => ({ useServerFn: () => server }));
vi.mock("@/lib/reply.functions", () => ({ getReplies: server }));
vi.mock("@/components/PlatformPicker", () => ({ PlatformPicker: () => null }));
vi.mock("@/components/SheetPicker", () => ({ SheetPicker: () => null }));
vi.mock("@/components/Riff", () => ({ Riff: () => null }));
vi.mock("@/components/FloatingCard", () => ({ FloatingCard: () => null }));
vi.mock("@/lib/account", () => ({
  useRefreshAccount: () => vi.fn(),
  useNativeCreditAlert: () => undefined,
  useAccount: () => ({
    session: { user: { id: "test-user" } },
    data: { contacts: [], balance: 5 },
  }),
}));
const mount = () => {
  const client = new QueryClient({ defaultOptions: { mutations: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <ReplyScreen />
    </QueryClientProvider>,
  );
  fireEvent.change(screen.getByLabelText("Message, article or question"), {
    target: { value: "Can we meet at 3?" },
  });
};
afterEach(() => {
  cleanup();
  server.mockReset();
});
it("switching to Email removes all three drafts and uses the assistant goal", async () => {
  mount();
  server.mockResolvedValueOnce({
    suggestions: ["A", "B", "C"].map((x) => ({ label: x, text: "draft-" + x })),
  });
  fireEvent.click(screen.getByRole("button", { name: /Ask Riff/ }));
  await screen.findByText("draft-A");
  expect(screen.getAllByRole("button", { name: "Save" })).toHaveLength(3);
  fireEvent.click(screen.getByRole("button", { name: "Email" }));
  expect(screen.queryAllByText(/draft-/)).toHaveLength(0);
  server.mockResolvedValueOnce({
    suggestions: [{ label: "Email", text: "Please confirm the time." }],
  });
  fireEvent.click(screen.getByRole("button", { name: /Ask Riff/ }));
  await screen.findByText("Please confirm the time.");
  expect(server.mock.calls[1]?.[0].data.goal).toBe("Write an email");
  expect(screen.getAllByRole("button", { name: "Save" })).toHaveLength(1);
});
it("rejects image prompts without an upload and keeps late results out of a new goal", async () => {
  mount();
  fireEvent.click(screen.getByRole("button", { name: "Image prompt" }));
  fireEvent.click(screen.getByRole("button", { name: /Ask Riff/ }));
  expect(server).not.toHaveBeenCalled();
  let resolve!: (o: unknown) => void;
  server.mockImplementationOnce(
    () =>
      new Promise((done) => {
        resolve = done;
      }),
  );
  fireEvent.click(screen.getByRole("button", { name: "Post" }));
  fireEvent.click(screen.getByRole("button", { name: /Ask Riff/ }));
  await waitFor(() => expect(server).toHaveBeenCalledOnce());
  fireEvent.click(screen.getByRole("button", { name: "Research" }));
  resolve({ suggestions: [{ label: "Old", text: "stale post" }] });
  await screen.findByRole("button", { name: /Ask Riff/ });
  expect(screen.queryByText("stale post")).toBeNull();
});
