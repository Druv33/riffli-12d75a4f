/**
 * Intelligent Assistant Image Generation Engine (1, 2, or 3 credits based on complexity).
 * - Uses user's custom Gemini API key or server GEMINI_API_KEY (Gemini 2.0 Flash Image / Imagen) first.
 * - Seamlessly falls back to high-quality Pollinations Flux so image generation works reliably with zero extra setup.
 */

export type ImageComplexity = {
  isImageRequest: boolean;
  credits: 1 | 2 | 3;
  tierLabel: string;
  width: number;
  height: number;
  cleanPrompt: string;
};

const IMAGE_INTENT_RE =
  /\b(generate|create|make|draw|design|render|paint|sketch|banao|bana\s+do|banake\s+do|bana|chitra)\b.*\b(image|photo|pic|picture|poster|thumbnail|logo|wallpaper|illustration|artwork|art|avatar|icon|sticker|banner|flyer|portrait|drawing|sketch|meme|card|cover)\b|\b(image|photo|pic|picture|poster|thumbnail|logo|wallpaper|illustration|artwork|avatar|icon|sticker|banner|flyer)\b.*\b(generate|create|make|draw|design|banao|bana\s+do|banake\s+do|bana)\b/i;

const SIMPLE_IMG_RE = /\b(simple|minimal|icon|sticker|sketch|doodle|line\s*art|basic|flat|emoji|quick)\b/i;
const COMPLEX_IMG_RE =
  /\b(4k|8k|ultra|cinematic|photorealistic|hyperrealistic|poster|thumbnail|youtube\s+thumbnail|logo|brand|ad\s+creative|product\s+shot|luxury|detailed|complex|professional|studio|3d\s+render|magazine|billboard)\b/i;

export function analyzeImageRequest(command: string, goal?: string): ImageComplexity {
  const raw = `${command || ""} ${goal || ""}`.trim();
  const isImageRequest = IMAGE_INTENT_RE.test(raw) || /generate\s+an?\s+image/i.test(goal || "");
  if (!isImageRequest) {
    return { isImageRequest: false, credits: 1, tierLabel: "Standard", width: 1024, height: 1024, cleanPrompt: "" };
  }

  let credits: 1 | 2 | 3 = 2;
  let tierLabel = "HD Image";
  let width = 1024;
  let height = 1024;

  if (COMPLEX_IMG_RE.test(raw)) {
    credits = 3;
    tierLabel = "Pro Studio Image";
    if (/thumbnail|banner|landscape|16:9|youtube/i.test(raw)) {
      width = 1280;
      height = 720;
    } else if (/poster|reel|story|9:16|vertical|wallpaper|portrait/i.test(raw)) {
      width = 768;
      height = 1280;
    } else {
      width = 1024;
      height = 1024;
    }
  } else if (SIMPLE_IMG_RE.test(raw)) {
    credits = 1;
    tierLabel = "Quick Image";
    width = 768;
    height = 768;
  } else {
    if (/thumbnail|banner|landscape|16:9/i.test(raw)) {
      width = 1280;
      height = 720;
    } else if (/poster|reel|story|9:16|vertical|wallpaper/i.test(raw)) {
      width = 768;
      height = 1280;
    }
  }

  const cleanPrompt = (command || goal || "")
    .replace(/^(?:please\s+|plz\s+)?(?:generate|create|make|draw|design|render)\s+(?:me\s+)?(?:an?\s+)?(?:image|photo|picture|pic)\s+(?:of\s+|for\s+|about\s+)?/i, "")
    .replace(/\b(banao|bana\s+do|banake\s+do|ek\s+image|ek\s+photo)\b/gi, "")
    .replace(/\s+/g, " ")
    .trim();

  return {
    isImageRequest: true,
    credits,
    tierLabel,
    width,
    height,
    cleanPrompt: cleanPrompt.length >= 3 ? cleanPrompt : raw,
  };
}

async function tryGeminiImage(prompt: string, apiKey: string): Promise<string | null> {
  if (!apiKey || apiKey.trim().length < 20) return null;
  const models = ["gemini-2.0-flash-exp-image-generation", "gemini-2.0-flash-preview-image-generation"];
  for (const model of models) {
    try {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 22000);
      const res = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${encodeURIComponent(apiKey.trim())}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          signal: controller.signal,
          body: JSON.stringify({
            contents: [{ role: "user", parts: [{ text: `Generate a clean, high-quality, visually stunning image: ${prompt}` }] }],
            generationConfig: { responseModalities: ["TEXT", "IMAGE"] },
          }),
        },
      );
      clearTimeout(timer);
      if (!res.ok) continue;
      const json = (await res.json().catch(() => null)) as {
        candidates?: { content?: { parts?: { inlineData?: { mimeType?: string; data?: string } }[] } }[];
      } | null;
      const parts = json?.candidates?.[0]?.content?.parts ?? [];
      for (const part of parts) {
        const mime = part.inlineData?.mimeType;
        const b64 = part.inlineData?.data;
        if (mime && b64 && b64.length > 200) {
          return `data:${mime};base64,${b64}`;
        }
      }
    } catch {
      // Try next model or fallback
    }
  }
  return null;
}

async function tryPollinationsImage(prompt: string, width: number, height: number): Promise<string | null> {
  try {
    const seed = Math.floor(Math.random() * 900000) + 100000;
    const encoded = encodeURIComponent(prompt.slice(0, 400));
    const url = `https://image.pollinations.ai/prompt/${encoded}?width=${width}&height=${height}&seed=${seed}&nologo=true&enhance=true`;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 20000);
    const res = await fetch(url, {
      method: "GET",
      signal: controller.signal,
      headers: { Accept: "image/*" },
    });
    clearTimeout(timer);
    if (!res.ok) return null;
    const ct = res.headers.get("content-type") || "image/jpeg";
    if (!ct.startsWith("image/")) return null;
    const buf = await res.arrayBuffer();
    if (buf.byteLength < 1000) return null;
    // Keep data URL lightweight if <= 420KB, else return direct URL so Android ImageView loads fast
    if (buf.byteLength <= 420_000) {
      const b64 = Buffer.from(buf).toString("base64");
      return `data:${ct.split(";")[0]};base64,${b64}`;
    }
    return url;
  } catch {
    return null;
  }
}

export async function generateAssistantImage(opts: {
  prompt: string;
  screenContext?: string | undefined;
  customApiKey?: string | undefined;
  width: number;
  height: number;
}): Promise<{ imageUrl: string; finalPrompt: string } | null> {
  const ctxHint =
    opts.screenContext && opts.screenContext.trim().length > 10 && /\b(this|screen|same|above|ye|yeh|is)\b/i.test(opts.prompt)
      ? ` (Inspired by screen context: ${opts.screenContext.trim().slice(0, 220)})`
      : "";
  const finalPrompt = `${opts.prompt.trim()}${ctxHint}`.slice(0, 480);

  const key = opts.customApiKey?.trim() || process.env["GEMINI_API_KEY"]?.trim() || "";
  const fromGemini = await tryGeminiImage(finalPrompt, key);
  if (fromGemini) {
    return { imageUrl: fromGemini, finalPrompt };
  }

  const fromFlux = await tryPollinationsImage(finalPrompt, opts.width, opts.height);
  if (fromFlux) {
    return { imageUrl: fromFlux, finalPrompt };
  }
  return null;
}
