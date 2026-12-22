// @vitest-environment node
import { it } from "vitest";
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { issueLiveToken } from "@/lib/live-token.server";

// Run manually on a protected preview. No user data, wallet calls or token logging.
it.runIf(process.env["RIFFLI_CHECK_LIVE"] === "1")(
  "a constrained one-use grant accepts a synthetic turn",
  async () => {
    const key = process.env["GEMINI_API_KEY"]?.trim();
    if (!key) throw new Error("Missing Live configuration");
    const sample = readFileSync("public/tour/coffee.jpg").toString("base64");
    const grant = await issueLiveToken(key, new AbortController().signal);
    console.log("Live smoke minted");
    const WS = createRequire(import.meta.url)("ws");
    const url =
      "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage." +
      grant.version +
      ".GenerativeService.BidiGenerateContentConstrained";
    await new Promise<void>((resolve, reject) => {
      const sock = new WS(url, {
        headers: { Authorization: "Token " + grant.token },
        handshakeTimeout: 7000,
        followRedirects: false,
      });
      let ready = false,
        done = false;
      const cleanup = (success: boolean) => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        sock.terminate();
        if (success) resolve();
        else reject(new Error("Live handshake or synthetic turn failed"));
      };
      const timer = setTimeout(() => cleanup(false), 18000);
      sock.on("open", () => sock.send(JSON.stringify({ setup: { model: grant.model } })));
      sock.on("error", () => cleanup(false));
      sock.on("close", (code: number) => {
        if (!done) console.log("Live smoke closed", code);
        cleanup(false);
      });
      sock.on("message", (message: Buffer) => {
        let d;
        try {
          d = JSON.parse(message.toString());
        } catch {
          cleanup(false);
          return;
        }
        if (d.setupComplete && !ready) {
          console.log("Live smoke connected");
          ready = true;
          sock.send(
            JSON.stringify({ realtimeInput: { video: { mimeType: "image/jpeg", data: sample } } }),
          );
          sock.send(
            JSON.stringify({
              realtimeInput: {
                audio: {
                  mimeType: "audio/pcm;rate=16000",
                  data: Buffer.alloc(1280).toString("base64"),
                },
              },
            }),
          );
          sock.send(
            JSON.stringify({
              realtimeInput: { text: "Ask me which title I prefer using the ask_user tool." },
            }),
          );
        }
        const call = d.toolCall?.functionCalls?.[0];
        if (ready && call?.name === "ask_user") {
          if (
            typeof call.id !== "string" || !call.id || call.id.length > 180 ||
            typeof call.args?.question !== "string" || !call.args.question.trim()
          ) {
            console.log("Live smoke unexpected tool signature");
            cleanup(false);
            return;
          }
          console.log("Live smoke tool acknowledged");
          sock.send(
            JSON.stringify({
              toolResponse: {
                functionResponses: [
                  { id: call.id, name: call.name, response: { result: "Asked. Await speech." } },
                ],
              },
            }),
          );
          return;
        } else if (
          ready &&
          (d.serverContent?.turnComplete || d.serverContent?.modelTurn?.parts?.some(
            (p: { inlineData?: { data?: string } }) => p.inlineData?.data,
          ))
        ) {
          console.log("Live smoke synthetic turn completed");
          cleanup(true);
        }
      });
    });
  },
  30000,
);
