import { createFileRoute } from "@tanstack/react-router";
import { handleLiveToken } from "@/lib/live-token.server";

export const Route = createFileRoute("/api/live-token")({
  server: { handlers: { POST: ({ request }) => handleLiveToken(request) } },
});
