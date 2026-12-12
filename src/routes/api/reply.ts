import { createFileRoute } from "@tanstack/react-router";
import { handleNativeRequest } from "@/lib/native-api.server";

export const Route = createFileRoute("/api/reply")({
  server: { handlers: { POST: ({ request }) => handleNativeRequest(request) } },
});
