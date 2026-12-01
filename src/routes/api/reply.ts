import { createFileRoute } from "@tanstack/react-router";
import { z } from "zod";
import { generateReplies } from "@/lib/reply.server";

// Used by the Android floating bubble. Public by design (no accounts); input is capped and rate-limited per IP.
const hits = new Map<string, number[]>();
const body = z.object({
  text: z.string().min(1).max(4000),
  tone: z.string().max(40).default("Natural"),
  language: z.string().max(40).default("Auto"),
  platform: z.string().max(40).default("Chat app"),
  goal: z.string().max(80).default("Reply to a message"),
});

export const Route = createFileRoute("/api/reply")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        const ip = request.headers.get("cf-connecting-ip") ?? "x";
        const now = Date.now();
        const recent = (hits.get(ip) ?? []).filter((t) => now - t < 60_000);
        if (recent.length >= 12) return Response.json({ error: "Slow down a little" }, { status: 429 });
        hits.set(ip, [...recent, now]);
        const parsed = body.safeParse(await request.json().catch(() => null));
        if (!parsed.success) return Response.json({ error: "Invalid request" }, { status: 400 });
        const d = parsed.data;
        const r = await generateReplies({ ...d, length: "Short", emoji: "Match conversation", formality: 2, playfulness: 3, directness: 3 });
        return Response.json(r, { status: r.error ? 502 : 200 });
      },
    },
  },
});
