export const PLATFORMS: Record<string, string[]> = {
  Device: ["Home screen"],
  Messaging: ["WhatsApp", "WhatsApp Business", "Telegram", "Signal", "Google Messages", "Messenger", "Discord"],
  Social: ["Instagram", "Snapchat", "X", "Facebook"],
  Dating: ["Tinder", "Bumble", "Hinge", "OkCupid", "Badoo", "Aisle", "Other dating"],
  Professional: ["LinkedIn", "Slack", "Teams", "Gmail", "Business chat"],
  "Photos & media": ["Gallery", "Google Photos", "YouTube", "Threads", "Pinterest", "Files"],
  "Work & shopping": ["Chrome", "ChatGPT", "Gemini", "Claude", "Google Keep", "Google Docs", "Amazon", "Flipkart", "Blinkit"],
  Other: ["Other App"],
};
export const TONES = ["Auto", "Natural", "Friendly", "Funny", "Witty", "Playful", "Confident", "Romantic", "Caring", "Professional", "Polite", "Direct", "Calm", "Mature"];
export const LANGUAGES = ["Auto", "English", "Roman Hinglish", "Hindi", "Gujarati", "Roman Gujarati", "Marathi", "Punjabi", "Bengali", "Tamil", "Telugu", "Kannada", "Malayalam", "Urdu", "Arabic", "Spanish", "French", "German", "Portuguese", "Indonesian", "Korean", "Japanese"];
export const GOALS = ["Reply to a message", "Ask anything", "Understand the message", "Summarize this screen", "Guide me", "Start a conversation", "Keep it going", "Rewrite my reply", "Make it less awkward", "Say no politely", "Apologize naturally", "Flirt respectfully", "Professional follow-up", "Close the deal", "Payment reminder", "Translate", "Set a boundary", "Scan this feed", "Caption & title ideas", "Improve my dating profile", "Find photos to clean up"];
export const TWEAKS = ["Shorter", "More natural", "Funnier", "More confident", "Less formal", "More professional", "Less cringe", "Remove emojis"];

export const TONE_EMOJIS: Record<string, string> = {
  Auto: "✨",
  Natural: "🌿",
  Friendly: "😊",
  Funny: "😂",
  Witty: "⚡",
  Playful: "😉",
  Confident: "💪",
  Romantic: "❤️",
  Caring: "🤍",
  Professional: "💼",
  Polite: "🙏",
  Direct: "🎯",
  Calm: "🌊",
  Mature: "🧠",
};
export function toneLabel(tone: string, autoLabel = "Auto"): string {
  const emoji = TONE_EMOJIS[tone] || "";
  const label = tone === "Auto" ? autoLabel : tone;
  return emoji ? `${emoji} ${label}` : label;
}
