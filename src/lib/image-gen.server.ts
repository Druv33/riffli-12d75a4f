import { editImage, generateImage } from "@lovable.dev/ai-gateway";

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

const SIMPLE_IMG_RE =
  /\b(simple|minimal|icon|sticker|sketch|doodle|line\s*art|basic|flat|emoji|quick)\b/i;
const COMPLEX_IMG_RE =
  /\b(4k|8k|ultra|cinematic|photorealistic|hyperrealistic|poster|thumbnail|youtube\s+thumbnail|logo|brand|ad\s+creative|product\s+shot|luxury|detailed|complex|professional|studio|3d\s+render|magazine|billboard)\b/i;

export function analyzeImageRequest(command: string, goal?: string): ImageComplexity {
  const raw = `${command || ""} ${goal || ""}`.trim();
  const promptOnly =
    /\b(prompt|caption|explain|describe|summari[sz]e|alt text|how to|ideas? for|instructions)\b/i.test(
      raw,
    );
  const isImageRequest =
    /^\/(?:image|edit)\s+\S/i.test(raw) ||
    (!promptOnly &&
      (IMAGE_INTENT_RE.test(raw) ||
        /^(?:draw|sketch|paint) (?:me )?(?:a |an |the )?(?!conclusion|comparison|parallel|attention|from)[a-z]{3}/i.test(
          raw,
        ) ||
        /\b(?:edit|retouch|transform|restyle)\b.*\b(?:photo|image|picture|portrait)\b|(?:तस्वीर|चित्र|फोटो).{0,22}बना/i.test(
          raw,
        )));
  if (!isImageRequest) {
    return {
      isImageRequest: false,
      credits: 1,
      tierLabel: "Standard",
      width: 1024,
      height: 1024,
      cleanPrompt: "",
    };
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
    .replace(/^\/(?:image|edit)\s*/i, "")
    .replace(
      /^(?:please\s+|plz\s+)?(?:generate|create|make|draw|design|render)\s+(?:me\s+)?(?:an?\s+)?(?:image|photo|picture|pic)\s+(?:of\s+|for\s+|about\s+)?/i,
      "",
    )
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

export async function generateAssistantImage(spec: ImageComplexity, reference?: string) {
  const prompt = spec.cleanPrompt.trim().slice(0, 1200);
  const size =
    spec.width > spec.height ? "1536x1024" : spec.height > spec.width ? "1024x1536" : "1024x1024";
  const quality = spec.credits === 1 ? "low" : spec.credits === 2 ? "medium" : "high";
  const options = { signal: AbortSignal.timeout(95_000) };
  let data: string | undefined;
  for (const model of ["openai/gpt-image-1", "openai/gpt-image-2"] as const) {
    try {
      const fields = {
        model,
        prompt,
        size,
        quality,
        n: 1,
        output_format: "jpeg",
      } as const;
      const response = reference
        ? await editImage(
            {
              ...fields,
              image: new File(
                [Uint8Array.from(atob(reference.split(",")[1]!), (ch) => ch.charCodeAt(0))],
                "reference.jpg",
                { type: "image/jpeg" },
              ),
            },
            options,
          )
        : await generateImage(fields, options);
      data = response.data?.[0]?.b64_json;
      if (data && data.length >= 500) break;
    } catch {
      // try fallback image model
    }
  }
  if (!data || data.length < 500 || data.length > 9_500_000)
    throw new Error("Empty or oversized picture");
  const mime = data.startsWith("/9j/")
    ? "jpeg"
    : data.startsWith("iVBOR")
      ? "png"
      : data.startsWith("UklGR")
        ? "webp"
        : null;
  if (!mime) throw new Error("Unsupported picture data");
  return { imageUrl: "data:image/" + mime + ";base64," + data, finalPrompt: prompt };
}
