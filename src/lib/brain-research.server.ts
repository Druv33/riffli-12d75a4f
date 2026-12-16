/** Optional public search for explicit research requests. Results are untrusted evidence. */
export type BrainResearchContext = {
  category:
    "creator_research" | "video_analysis" | "editing_copilot" | "self_learning_howto" | "none";
  brief: string;
};

const FETCH_TIMEOUT_MS = 2600;
const UA =
  "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

const EDITING_APPS_RE =
  /\b(capcut|canva|inshot|vn\b|kinemaster|alight\s*motion|picsart|lightroom|premiere|filmora|vita|editor|timeline|silence|cut\s+part|trim|split|caption|subtitle|b-?roll|transition|keyframe|chroma|overlay|export)\b/i;
const CREATOR_RE =
  /\b(instagram|insta|\big\b|reel|reels|youtube|\byt\b|shorts|linkedin|twitter|\bx\b|threads|tiktok|content\s+idea|competitor|niche|viral|hook|creator|influencer|channel|account\s+analy|profile\s+analy|grow\s+my|next\s+video|next\s+post|script)\b/i;
const VIDEO_RE =
  /\b(video\s+summary|summarize\s+(this\s+)?video|is\s+video|ye\s+video|video\s+me\s+kya|transcript|caption|kaise\s+kar\s+raha|explain\s+this\s+video|what\s+is\s+this\s+video|yt\s+video)\b/i;
const HOWTO_SOLVE_RE =
  /\b(how\s+to|kaise\s+kar|solve|solution|answer\s+this|question|homework|math|code|debug|error|fix\s+this|research|analy[sz]|audit|compare|strategy|plan|explain|find\s+out|kya\s+hai|kyu|why\s+is)\b/i;

function isSimpleLiveAction(cmd: string): boolean {
  const c = cmd.trim().toLowerCase();
  if (!c) return true;
  if (
    c.length < 28 &&
    /^(open|scroll|swipe|tap|click|back|home|play|pause|stop|next|prev|like|volume|call|dial|close)\b/.test(
      c,
    )
  ) {
    return true;
  }
  return false;
}

async function fetchWithTimeout(url: string, timeoutMs = FETCH_TIMEOUT_MS): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, {
      signal: controller.signal,
      headers: {
        "User-Agent": UA,
        Accept: "text/html,application/json,text/plain,*/*",
        "Accept-Language": "en-US,en;q=0.9,hi;q=0.8",
      },
    });
  } finally {
    clearTimeout(timer);
  }
}

function stripHtml(html: string): string {
  return html
    .replace(/<script[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<[^>]+>/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/** Free zero-key DuckDuckGo HTML snippet search (returns top 4 concise snippets). */
async function searchWebFree(query: string): Promise<string[]> {
  const q = query.trim().slice(0, 140);
  if (!q) return [];
  try {
    const resp = await fetchWithTimeout(
      `https://html.duckduckgo.com/html/?q=${encodeURIComponent(q)}`,
    );
    if (!resp.ok) return [];
    const html = await resp.text();
    const results: string[] = [];
    const titleMatches = [...html.matchAll(/class="result__a"[^>]*>([\s\S]*?)<\/a>/gi)];
    const snippetMatches = [...html.matchAll(/class="result__snippet"[^>]*>([\s\S]*?)<\/a>/gi)];
    const count = Math.min(4, Math.max(titleMatches.length, snippetMatches.length));
    for (let i = 0; i < count; i++) {
      const rawTitle = titleMatches[i]?.[1];
      const rawSnip = snippetMatches[i]?.[1];
      const title = rawTitle ? stripHtml(rawTitle) : "";
      const snip = rawSnip ? stripHtml(rawSnip) : "";
      const href = titleMatches[i]?.[0]?.match(/href="([^"]+)"/i)?.[1] || "";
      let source = "";
      try {
        const u = new URL(href.replace(/&amp;/g, "&"), "https://duckduckgo.com");
        const link = new URL(u.searchParams.get("uddg") || u.href);
        if (link.protocol === "https:" && !link.hostname.endsWith("duckduckgo.com"))
          source = link.origin + link.pathname;
      } catch {
        /* Ignore malformed sources */
      }
      const line = [title, snip].filter(Boolean).join(" — ").slice(0, 260);
      if (line.length > 18) results.push(source ? line + "\n" + source : line);
    }
    return results;
  } catch {
    return [];
  }
}

/** Free Wikipedia summary lookup for concepts/people/apps. */
async function fetchWikiSummary(topic: string): Promise<string> {
  const clean = topic.trim().replace(/\s+/g, "_").slice(0, 80);
  if (!clean) return "";
  try {
    const resp = await fetchWithTimeout(
      `https://en.wikipedia.org/api/rest_v1/page/summary/${encodeURIComponent(clean)}`,
      1800,
    );
    if (!resp.ok) return "";
    const data = (await resp.json()) as { title?: string; extract?: string };
    if (data.extract && data.extract.length > 40) {
      return (
        (data.title || topic) +
        " — " +
        data.extract.slice(0, 340) +
        "\nhttps://en.wikipedia.org/wiki/" +
        encodeURIComponent(clean)
      );
    }
    return "";
  } catch {
    return "";
  }
}

function extractYouTubeVideoId(text: string): string | null {
  const m = text.match(
    /(?:youtube\.com\/(?:watch\?v=|shorts\/|live\/)|youtu\.be\/)([a-zA-Z0-9_-]{11})/,
  );
  return m?.[1] ?? null;
}

/** Free YouTube oEmbed + public caption track reader (no API key needed). */
async function fetchYouTubeContext(videoId: string): Promise<string> {
  const parts: string[] = [];
  try {
    const oembedResp = await fetchWithTimeout(
      `https://www.youtube.com/oembed?url=${encodeURIComponent(`https://www.youtube.com/watch?v=${videoId}`)}&format=json`,
      1800,
    );
    if (oembedResp.ok) {
      const meta = (await oembedResp.json()) as { title?: string; author_name?: string };
      if (meta.title)
        parts.push(`YouTube Title: ${meta.title} (Channel: ${meta.author_name || "Unknown"})`);
    }
  } catch {
    // non-fatal
  }

  // Try free public timedtext XML (English or Hindi auto-captions if available)
  for (const lang of ["en", "hi"]) {
    try {
      const capResp = await fetchWithTimeout(
        `https://video.google.com/timedtext?lang=${lang}&v=${encodeURIComponent(videoId)}`,
        1800,
      );
      if (capResp.ok) {
        const xml = await capResp.text();
        if (xml.includes("<text")) {
          const spoken = stripHtml(xml).slice(0, 1000);
          if (spoken.length > 30) {
            parts.push(`Captions (${lang}): ${spoken}`);
            break;
          }
        }
      }
    } catch {
      // non-fatal
    }
  }
  return parts.join("\n");
}

function extractHandles(text: string): string[] {
  const matches = text.match(/@[a-zA-Z0-9._]{2,32}/g) ?? [];
  return [...new Set(matches)].slice(0, 3);
}

function detectPlatformName(cmd: string, platform: string, screenText: string): string {
  const all = `${cmd} ${platform} ${screenText}`.toLowerCase();
  if (all.includes("capcut") || all.includes("lvoverseas")) return "CapCut";
  if (all.includes("canva")) return "Canva";
  if (all.includes("inshot")) return "InShot";
  if (all.includes("kinemaster")) return "KineMaster";
  if (all.includes("alight")) return "Alight Motion";
  if (all.includes("picsart")) return "PicsArt";
  if (all.includes("lightroom")) return "Adobe Lightroom";
  if (all.includes("instagram") || /\big\b/.test(all)) return "Instagram";
  if (all.includes("youtube") || /\byt\b/.test(all)) return "YouTube";
  if (all.includes("linkedin")) return "LinkedIn";
  if (all.includes("twitter") || /\bx\.com\b/.test(all)) return "X (Twitter)";
  if (all.includes("threads")) return "Threads";
  return platform || "Android app";
}

export async function runSilentBrainResearch(params: {
  mode?: "reply" | "assistant" | undefined;
  platform: string;
  command: string;
  screenText: string;
  contactContext?: string | undefined;
  stepNumber?: number | undefined;
}): Promise<BrainResearchContext> {
  if (params.mode !== "assistant") return { category: "none", brief: "" };
  // Never add research latency on continuation steps (step 2..5) or trivial live UI actions
  if ((params.stepNumber ?? 1) > 1) return { category: "none", brief: "" };

  const cmd = params.command.trim();
  if (/@|https?:|\d{6}|password|passcode|\botp\b|token|private/i.test(cmd))
    return { category: "none", brief: "" };
  if (isSimpleLiveAction(cmd)) return { category: "none", brief: "" };

  const combined = `${cmd}\n${params.platform}\n${params.screenText.slice(0, 600)}`;
  const activePlatform = detectPlatformName(cmd, params.platform, params.screenText);

  // 1. Editing Co-Pilot Research (CapCut, Canva, InShot, VN, KineMaster, etc.)
  if (EDITING_APPS_RE.test(combined)) {
    const query = `${activePlatform} mobile app how to ${cmd.slice(0, 80)} step by step buttons`;
    const snippets = await searchWebFree(query);
    if (!snippets.length) return { category: "editing_copilot", brief: "" };
    return {
      category: "editing_copilot",
      brief: `[Silent Brain Editing Workflow for ${activePlatform}]\n${snippets.map((s) => `- ${s}`).join("\n")}`,
    };
  }

  // 2. Creator & Competitor Intelligence Research (Instagram, YouTube, LinkedIn, X)
  if (CREATOR_RE.test(cmd)) {
    const handles = extractHandles(`${cmd} ${params.screenText} ${params.contactContext || ""}`);
    const handle = handles[0] || "";
    const queries: string[] = [];
    if (handle) {
      queries.push(`${handle} ${activePlatform} profile content niche`);
      queries.push(`${activePlatform} viral content ideas competitors similar to ${handle}`);
    } else {
      queries.push(`${activePlatform} current content ideas strategy ${cmd.slice(0, 60)}`);
      queries.push(`${activePlatform} top competitor content formats hooks ${cmd.slice(0, 50)}`);
    }
    const batches = await Promise.all(queries.map((q) => searchWebFree(q)));
    const merged = [...new Set(batches.flat())].slice(0, 6);
    if (!merged.length) return { category: "creator_research", brief: "" };
    return {
      category: "creator_research",
      brief: `[Silent Brain Creator & Competitor Research (${activePlatform}${handle ? ` · ${handle}` : ""})]\n${merged.map((s) => `- ${s}`).join("\n")}`,
    };
  }

  // 3. Video Analysis & Fast Summary (YouTube / Reels / Shorts)
  const ytId = extractYouTubeVideoId(`${cmd} ${params.screenText}`);
  if (
    ytId ||
    VIDEO_RE.test(cmd) ||
    (activePlatform === "YouTube" && /summar|explain|kya|what|about|kaise/i.test(cmd))
  ) {
    const tasks: Promise<string>[] = [];
    if (ytId) tasks.push(fetchYouTubeContext(ytId));
    const titleHint = params.screenText
      .split("\n")
      .map((l) => l.trim())
      .find(
        (l) => l.length > 14 && l.length < 120 && !/^(\d|subscribe|like|share|comments?)/i.test(l),
      );
    if (titleHint) {
      tasks.push(
        searchWebFree(`${titleHint} summary explanation`).then((arr) =>
          arr.map((s) => `- ${s}`).join("\n"),
        ),
      );
    }
    const parts = (await Promise.all(tasks)).filter(Boolean);
    if (!parts.length) return { category: "video_analysis", brief: "" };
    return {
      category: "video_analysis",
      brief: `[Silent Brain Video Context]\n${parts.join("\n").slice(0, 1500)}`,
    };
  }

  // 4. General Self-Learning Problem Solver & How-To Brain
  if (
    HOWTO_SOLVE_RE.test(cmd) ||
    /latest|research|today|online|web|jobs?|sources|trending/i.test(cmd)
  ) {
    const query = cmd.length > 12 ? cmd.slice(0, 110) : `${activePlatform} ${cmd}`;
    const [webSnips, wiki] = await Promise.all([
      searchWebFree(query),
      cmd.split(/\s+/).length <= 5 ? fetchWikiSummary(cmd) : Promise.resolve(""),
    ]);
    const lines = [wiki, ...webSnips.map((s) => `- ${s}`)].filter(Boolean);
    if (!lines.length) return { category: "self_learning_howto", brief: "" };
    return {
      category: "self_learning_howto",
      brief: `[Silent Brain Self-Learning Knowledge]\n${lines.join("\n").slice(0, 1500)}`,
    };
  }

  return { category: "none", brief: "" };
}
