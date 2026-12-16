import { createFileRoute } from "@tanstack/react-router";
import { handleBubble, bubbleProtocol } from "@/lib/bubble.server";

export const Route = createFileRoute("/api/reply")({
  server: {
    handlers: { GET: () => bubbleProtocol(), POST: ({ request }) => handleBubble(request) },
  },
});
