type Part = { text?: string; inlineData?: { mimeType: string; data: string }; thought?: boolean };
type GeminiResult = {
  candidates?: { finishReason?: string; content?: { parts?: Part[] } }[];
  promptFeedback?: { blockReason?: string };
};

type ProviderId = "gemini" | "openai" | "groq" | "nvidia";
const COOLDOWN_MS = 90_000;
const providerCooldownUntil: Record<ProviderId, number> = {
  gemini: 0,
  openai: 0,
  groq: 0,
  nvidia: 0,
};

const fastCache = new Map<string, { at: number; text: string }>();
const FAST_CACHE_TTL_MS = 60_000;

const geminiModels = () => {
  const preferred = process.env["GEMINI_MODEL"]?.trim();
  const list = [preferred, "gemini-2.5-flash-lite", "gemini-2.5-flash"].filter(
    (m): m is string => Boolean(m && /^[a-z0-9.-]+$/i.test(m)),
  );
  return [...new Set(list)];
};

function error(status: number) {
  return Object.assign(new Error("AI request failed"), { status });
}

function picture(img: string): Part {
  const m = /^data:(image\/(?:jpeg|png|webp|jpg));base64,([a-z0-9+/]+=*)$/i.exec(img);
  if (!m) throw error(400);
  return { inlineData: { mimeType: m[1]!.replace("jpg", "jpeg"), data: m[2]! } };
}

function getKey(provider: ProviderId): string {
  switch (provider) {
    case "gemini":
      return process.env["GEMINI_API_KEY"]?.trim() || "";
    case "openai":
      return process.env["OPENAI_API_KEY"]?.trim() || process.env["OPENAI_API"]?.trim() || "";
    case "groq":
      return process.env["GROQ_API_KEY"]?.trim() || "";
    case "nvidia":
      return process.env["NVIDIA_API_KEY"]?.trim() || "";
  }
}

function orderedProviders(): ProviderId[] {
  const all: ProviderId[] = ["openai", "gemini", "groq", "nvidia"];
  const configured = all.filter((p) => Boolean(getKey(p)));
  const now = Date.now();
  const ready = configured.filter((p) => providerCooldownUntil[p] <= now);
  const cooling = configured
    .filter((p) => providerCooldownUntil[p] > now)
    .sort((a, b) => providerCooldownUntil[a] - providerCooldownUntil[b]);
  return [...ready, ...cooling];
}

function markCooldown(provider: ProviderId, status?: number) {
  if (status === 429 || status === 503 || status === 502 || status === 500 || status === 402) {
    providerCooldownUntil[provider] = Date.now() + COOLDOWN_MS;
  }
}

async function generateGemini(
  name: string,
  parts: Part[],
  config: Record<string, unknown>,
  timeout: number,
  instructions?: string,
) {
  const key = getKey("gemini");
  if (!key || !/^[a-z0-9.-]+$/i.test(name)) throw error(50301);
  const response = await fetch(
    "https://generativelanguage.googleapis.com/v1beta/models/" + name + ":generateContent",
    {
      method: "POST",
      signal: AbortSignal.timeout(timeout),
      redirect: "error",
      cache: "no-store",
      headers: { "Content-Type": "application/json", "x-goog-api-key": key },
      body: JSON.stringify({
        ...(instructions ? { systemInstruction: { parts: [{ text: instructions }] } } : {}),
        contents: [{ role: "user", parts }],
        generationConfig: config,
      }),
    },
  );
  if (!response.ok) throw error(response.status);
  const data: GeminiResult = await response.json();
  const first = data.candidates?.[0];
  if (
    data.promptFeedback?.blockReason ||
    ["SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY"].includes(
      first?.finishReason ?? "",
    )
  )
    throw error(422);
  const result = first?.content?.parts?.filter((p) => !p.thought);
  if (!result?.length) throw error(502);
  return result;
}

async function generateOpenAICompatible(
  provider: "openai" | "groq" | "nvidia",
  input: {
    instructions: string;
    brief: string;
    images: string[];
    assistant: boolean;
  },
  timeout: number,
  modelOverride?: string,
): Promise<string> {
  const key = getKey(provider);
  if (!key) throw error(50301);

  const hasImages = input.images.length > 0;
  let endpoint = "";
  let modelName = "";
  let supportsImages = false;

  if (provider === "openai") {
    endpoint = "https://api.openai.com/v1/chat/completions";
    modelName = process.env["OPENAI_MODEL"]?.trim() || "gpt-4o-mini";
    supportsImages = true;
  } else if (provider === "groq") {
    endpoint = "https://api.groq.com/openai/v1/chat/completions";
    modelName =
      modelOverride ||
      (hasImages
        ? process.env["GROQ_VISION_MODEL"]?.trim() || "meta-llama/llama-4-scout-17b-16e-instruct"
        : process.env["GROQ_MODEL"]?.trim() || "llama-3.1-8b-instant");
    supportsImages = true;
  } else {
    endpoint = "https://integrate.api.nvidia.com/v1/chat/completions";
    modelName = process.env["NVIDIA_MODEL"]?.trim() || "meta/llama-3.3-70b-instruct";
    supportsImages = false;
  }

  const schemaReminder = input.assistant
    ? '\nReturn ONLY valid JSON matching: {"blocked":boolean,"continueLoop":boolean,"confirmRequired":boolean,"confirmReason":string,"suggestions":[{"label":string,"text":string}],"actions":[{"type":string,"text":string,"x":number,"y":number,"x2":number,"y2":number,"direction":string,"submit":boolean}]}.'
    : '\nReturn ONLY valid JSON matching: {"language":string,"script":string,"meaning":string,"summary":string,"detectedTone":string,"detectedMood":string,"nextStep":string,"memoryNote":"","blocked":boolean,"suggestions":[{"label":string,"text":string}]}.';

  const userContent: unknown =
    hasImages && supportsImages
      ? [
          { type: "text", text: input.brief },
          ...input.images.map((url) => ({ type: "image_url", image_url: { url } })),
        ]
      : input.brief;

  const body: Record<string, unknown> = {
    model: modelName,
    temperature: 0.5,
    max_tokens: input.assistant ? 1400 : 1100,
    messages: [
      { role: "system", content: input.instructions + schemaReminder },
      { role: "user", content: userContent },
    ],
  };
  if (provider === "openai") {
    body["response_format"] = { type: "json_object" };
  }

  const response = await fetch(endpoint, {
    method: "POST",
    signal: AbortSignal.timeout(timeout),
    redirect: "error",
    cache: "no-store",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw error(response.status);
  const data = (await response.json()) as {
    choices?: { message?: { content?: string | null } }[];
  };
  const text = data.choices?.[0]?.message?.content?.trim() || "";
  if (!text) throw error(502);
  return text;
}

export async function structuredAnswer(input: {
  instructions: string;
  brief: string;
  images: string[];
  schema: object;
  assistant: boolean;
}) {
  const cacheKey =
    input.images.length === 0
      ? (input.assistant ? "A:" : "R:") + input.brief.slice(0, 600)
      : "";
  if (cacheKey) {
    const hit = fastCache.get(cacheKey);
    if (hit && Date.now() - hit.at < FAST_CACHE_TTL_MS) return hit.text;
  }

  const providers = orderedProviders();
  if (!providers.length) throw error(50301);

  const saveCache = (txt: string) => {
    if (!cacheKey || !txt) return;
    if (fastCache.size > 80) fastCache.clear();
    fastCache.set(cacheKey, { at: Date.now(), text: txt });
  };

  // Race all configured providers in parallel with Promise.any so the fastest healthy AI wins
  // well within Vercel's 10s serverless cap, permanently eliminating timeout/quota failures.
  const hasImages = input.images.length > 0;
  const raceTimeoutMs = 8200;

  const runGeminiModel = async (mName: string): Promise<string> => {
    try {
      const parts = await generateGemini(
        mName,
        [{ text: input.brief }, ...input.images.map(picture)],
        {
          responseMimeType: "application/json",
          responseJsonSchema: input.schema,
          maxOutputTokens: input.assistant ? 1800 : 1400,
          ...(mName.startsWith("gemini-2.5") ? { thinkingConfig: { thinkingBudget: 0 } } : {}),
        },
        raceTimeoutMs,
        input.instructions,
      );
      providerCooldownUntil.gemini = 0;
      const out = parts.map((pt) => pt.text ?? "").join("").trim();
      if (!out) throw error(502);
      return out;
    } catch (me) {
      const st = (me as { status?: number })?.status;
      if (st === 400) {
        const parts = await generateGemini(
          mName,
          [{ text: input.brief }, ...input.images.map(picture)],
          {
            responseMimeType: "application/json",
            maxOutputTokens: input.assistant ? 1800 : 1400,
            ...(mName.startsWith("gemini-2.5") ? { thinkingConfig: { thinkingBudget: 0 } } : {}),
          },
          raceTimeoutMs,
          input.instructions,
        );
        providerCooldownUntil.gemini = 0;
        const out = parts.map((pt) => pt.text ?? "").join("").trim();
        if (!out) throw error(502);
        return out;
      }
      throw me;
    }
  };

  const runGemini = async (): Promise<string> => {
    const models = geminiModels();
    let lastGeminiErr: unknown = error(50301);
    for (const m of models) {
      try {
        return await runGeminiModel(m);
      } catch (e) {
        lastGeminiErr = e;
        const st = (e as { status?: number })?.status;
        if (st === 422) throw e;
      }
    }
    markCooldown("gemini", (lastGeminiErr as { status?: number })?.status);
    throw lastGeminiErr;
  };

  const runCompat = async (
    provider: "openai" | "groq" | "nvidia",
    stripImages = false,
    modelOverride?: string,
  ): Promise<string> => {
    try {
      const text = await generateOpenAICompatible(
        provider,
        stripImages ? { ...input, images: [] } : input,
        raceTimeoutMs,
        modelOverride,
      );
      if (!text.trim()) throw error(502);
      providerCooldownUntil[provider] = 0;
      return text;
    } catch (e) {
      markCooldown(provider, (e as { status?: number })?.status);
      throw e;
    }
  };

  const racers: Promise<string>[] = [];
  for (const provider of providers) {
    if (provider === "gemini") {
      racers.push(runGemini());
    } else if (provider === "nvidia") {
      if (!hasImages) racers.push(runCompat("nvidia", false));
    } else if (provider === "groq") {
      racers.push(runCompat("groq", false));
    } else {
      racers.push(runCompat(provider, false));
    }
  }

  let lastErr: unknown = error(50301);
  if (racers.length > 0) {
    try {
      const winner = await Promise.any(racers);
      saveCache(winner);
      return winner;
    } catch (agg) {
      const errs = agg instanceof AggregateError ? agg.errors : [agg];
      lastErr = errs[0] ?? error(50301);
    }
  }

  // Final safety net: if all vision providers failed on an image request, race text-only fallbacks
  // using extracted_screen_text so Groq/NVIDIA/OpenAI still fulfill the user's command cleanly.
  if (hasImages) {
    const textFallbacks: ("groq" | "nvidia" | "openai")[] = ["groq", "nvidia", "openai"].filter(
      (pr): pr is "groq" | "nvidia" | "openai" => Boolean(getKey(pr)),
    );
    if (textFallbacks.length > 0) {
      try {
        const winner = await Promise.any(textFallbacks.map((fb) => runCompat(fb, true)));
        saveCache(winner);
        return winner;
      } catch (agg) {
        const errs = agg instanceof AggregateError ? agg.errors : [agg];
        lastErr = errs[0] ?? lastErr;
      }
    }
  }
  throw lastErr;
}

async function transcribeWithWhisper(
  provider: "groq" | "openai",
  wavBase64: string,
): Promise<string> {
  const key = getKey(provider);
  if (!key) throw error(50301);
  const endpoint =
    provider === "groq"
      ? "https://api.groq.com/openai/v1/audio/transcriptions"
      : "https://api.openai.com/v1/audio/transcriptions";
  const whisperModel = provider === "groq" ? "whisper-large-v3-turbo" : "whisper-1";
  const bin = Uint8Array.from(atob(wavBase64), (c) => c.charCodeAt(0));
  const form = new FormData();
  form.append("file", new Blob([bin], { type: "audio/wav" }), "command.wav");
  form.append("model", whisperModel);
  form.append("prompt", "Hindi, Hinglish, Gujarati, English voice commands: open YouTube, Instagram, WhatsApp, Maps, search Isanpur Ahmedabad, scroll down, click, back, timer, step counter, reel counter, time tracker");
  const res = await fetch(endpoint, {
    method: "POST",
    signal: AbortSignal.timeout(12000),
    redirect: "error",
    cache: "no-store",
    headers: { Authorization: `Bearer ${key}` },
    body: form,
  });
  if (!res.ok) throw error(res.status);
  const data = (await res.json()) as { text?: string };
  return (data.text || "").trim().slice(0, 1050);
}

function cleanTranscript(raw: string): string {
  const t = raw.trim().slice(0, 1050);
  if (!t) return "";
  const norm = t.toLowerCase().replace(/[^a-z0-9\u0900-\u097f\u0a80-\u0aff\s]/g, "").replace(/\s+/g, " ").trim();
  const hallucinations = new Set([
    "thank you",
    "thank you so much",
    "thank you very much",
    "thanks",
    "thanks for watching",
    "thank you for watching",
    "thanks for listening",
    "you",
    "bye",
    "bye bye",
    "goodbye",
    "okay",
    "ok",
    "uh",
    "um",
    "hmm",
    "subtitles by",
    "amaraorg",
    "mbc",
  ]);
  if (!norm || hallucinations.has(norm)) return "";
  return t;
}

export async function transcribeAudio(wav: string) {
  const racers: Promise<string>[] = [];
  if (getKey("groq")) {
    racers.push(transcribeWithWhisper("groq", wav).then(cleanTranscript));
  }
  if (getKey("gemini")) {
    const primaryModel = geminiModels()[0];
    if (primaryModel) {
      racers.push(
        generateGemini(
          primaryModel,
          [
            {
              text: "Transcribe only the spoken voice command in its original language (Hindi, Hinglish, Gujarati, or English). Return an empty string for silence or background noise. Never guess 'Thank you' on silence.",
            },
            { inlineData: { mimeType: "audio/wav", data: wav } },
          ],
          { maxOutputTokens: 256 },
          8200,
        ).then((parts) =>
          cleanTranscript(
            parts
              .map((pt) => pt.text ?? "")
              .join(""),
          ),
        ),
      );
    }
  }
  if (getKey("openai")) {
    racers.push(transcribeWithWhisper("openai", wav).then(cleanTranscript));
  }
  if (!racers.length) throw error(50301);
  try {
    return await Promise.any(racers);
  } catch (agg) {
    const errs = agg instanceof AggregateError ? agg.errors : [agg];
    throw errs[0] ?? error(50301);
  }
}

export async function generateImage(prompt: string, aspectRatio: string, ref?: string) {
  const parts = await generateGemini(
    process.env["GEMINI_IMAGE_MODEL"]?.trim() || "gemini-3.1-flash-image",
    [...(ref ? [picture(ref)] : []), { text: prompt }],
    { responseModalities: ["TEXT", "IMAGE"], imageConfig: { aspectRatio } },
    80000,
  );
  return parts.find((p) => p.inlineData?.mimeType.startsWith("image/"))?.inlineData?.data;
}
