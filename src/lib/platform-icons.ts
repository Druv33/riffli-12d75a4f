import icon0 from "@/assets/whatsapp-icon.png.asset.json";
import icon1 from "@/assets/whatsapp-business-icon.png.asset.json";
import icon2 from "@/assets/telegram-icon.png.asset.json";
import icon3 from "@/assets/signal-icon.png.asset.json";
import icon4 from "@/assets/google-messages-icon.png.asset.json";
import icon5 from "@/assets/messenger-icon.png.asset.json";
import icon6 from "@/assets/discord-icon.png.asset.json";
import icon7 from "@/assets/instagram-icon.png.asset.json";
import icon8 from "@/assets/snapchat-icon.png.asset.json";
import icon9 from "@/assets/x-icon.png.asset.json";
import icon10 from "@/assets/facebook-icon.png.asset.json";
import icon11 from "@/assets/tinder-icon.png.asset.json";
import icon12 from "@/assets/bumble-icon.png.asset.json";
import icon13 from "@/assets/hinge-icon.png.asset.json";
import icon14 from "@/assets/okcupid-icon.png.asset.json";
import icon15 from "@/assets/badoo-icon.png.asset.json";
import icon16 from "@/assets/aisle-icon.png.asset.json";
import icon17 from "@/assets/linkedin-icon.png.asset.json";
import icon18 from "@/assets/slack-icon.png.asset.json";
import icon19 from "@/assets/teams-icon.png.asset.json";
import icon20 from "@/assets/gmail-icon.png.asset.json";

const svg = (markup: string) => `data:image/svg+xml;utf8,${encodeURIComponent(markup)}`;

const EXTRA_ICONS: Record<string, string> = {
  "Gallery": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#FF5A5F"/><circle cx="17" cy="17" r="4" fill="#FFE066"/><path d="M8 35l10-12 7 8 5-6 10 10z" fill="#FFF"/></svg>`),
  "Google Photos": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#FFF"/><path d="M24 24V10a7 7 0 0 1 14 0 7 7 0 0 1-7 7h-7z" fill="#EA4335" transform="rotate(-90 24 24)"/><path d="M24 24h14a7 7 0 0 1 0 14 7 7 0 0 1-7-7v-7z" fill="#FBBC05" transform="rotate(-90 24 24)"/><path d="M24 24v14a7 7 0 0 1-14 0 7 7 0 0 1 7-7h7z" fill="#4285F4" transform="rotate(-90 24 24)"/><path d="M24 24H10a7 7 0 0 1 0-14 7 7 0 0 1 7 7v7z" fill="#34A853" transform="rotate(-90 24 24)"/></svg>`),
  "YouTube": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#FF0000"/><path d="M19 16l14 8-14 8z" fill="#FFF"/></svg>`),
  "Threads": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#111"/><text x="24" y="33" text-anchor="middle" font-family="system-ui,sans-serif" font-weight="800" font-size="28" fill="#FFF">@</text></svg>`),
  "Pinterest": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#E60023"/><path d="M24 11c-7.2 0-11 4.9-11 9.5 0 2.6 1 5 3.1 5.9.3.1.6 0 .7-.4l.4-1.6c.1-.3 0-.5-.2-.8-.6-.8-1-1.9-1-3.3 0-3.5 2.7-6.6 7-6.6 3.8 0 6.1 2.3 6.1 5.6 0 4.1-1.9 7.4-4.7 7.4-1.5 0-2.7-1.2-2.3-2.8.4-1.9 1.3-3.9 1.3-5.2 0-1.2-.6-2.2-2-2.2-1.6 0-2.8 1.6-2.8 3.8 0 1.4.5 2.3.5 2.3l-1.9 8.1c-.5 2.2-.1 5 0 5.3.1.2.3.2.4.1.2-.2 2.2-2.8 2.9-5.3l1.1-4.3c.6 1.1 2.2 2 4 2 5.3 0 8.9-4.8 8.9-11.1C34.5 14.9 30.1 11 24 11z" fill="#FFF"/></svg>`),
  "Files": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#1A73E8"/><path d="M11 16a3 3 0 0 1 3-3h7l3 3h10a3 3 0 0 1 3 3v14a3 3 0 0 1-3 3H14a3 3 0 0 1-3-3z" fill="#FFF"/><path d="M11 20h26v13a3 3 0 0 1-3 3H14a3 3 0 0 1-3-3z" fill="#8AB4F8"/></svg>`),
  "Chrome": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#FFF"/><circle cx="24" cy="24" r="16" fill="#EA4335"/><path d="M24 24l13.8-8A16 16 0 0 1 24 40z" fill="#FBBC05"/><path d="M24 24L10.2 16A16 16 0 0 0 24 40z" fill="#34A853"/><circle cx="24" cy="24" r="7.5" fill="#FFF"/><circle cx="24" cy="24" r="5.5" fill="#4285F4"/></svg>`),
  "ChatGPT": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#10A37F"/><g fill="none" stroke="#FFF" stroke-width="2.5"><circle cx="24" cy="18" r="6"/><circle cx="29" cy="21" r="6"/><circle cx="29" cy="27" r="6"/><circle cx="24" cy="30" r="6"/><circle cx="19" cy="27" r="6"/><circle cx="19" cy="21" r="6"/></g></svg>`),
  "Gemini": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#4285F4"/><stop offset="50%" stop-color="#9B72CB"/><stop offset="100%" stop-color="#D96570"/></linearGradient></defs><rect width="48" height="48" rx="12" fill="#0F172A"/><path d="M24 9c1.5 9 6 13.5 15 15-9 1.5-13.5 6-15 15-1.5-9-6-13.5-15-15 9-1.5 13.5-6 15-15z" fill="url(#g)"/></svg>`),
  "Claude": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#D97757"/><g stroke="#FFF" stroke-width="3" stroke-linecap="round"><line x1="24" y1="11" x2="24" y2="37"/><line x1="11" y1="24" x2="37" y2="24"/><line x1="14.8" y1="14.8" x2="33.2" y2="33.2"/><line x1="33.2" y1="14.8" x2="14.8" y2="33.2"/></g></svg>`),
  "Google Keep": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#FBBC04"/><path d="M24 12a8 8 0 0 0-5 14.3V30a1 1 0 0 0 1 1h8a1 1 0 0 0 1-1v-3.7A8 8 0 0 0 24 12z" fill="#FFF"/><rect x="20" y="33" width="8" height="3" rx="1.5" fill="#FFF"/></svg>`),
  "Google Docs": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#4285F4"/><rect x="14" y="11" width="20" height="26" rx="3" fill="#FFF"/><rect x="18" y="17" width="12" height="2.5" rx="1" fill="#4285F4"/><rect x="18" y="22.5" width="12" height="2.5" rx="1" fill="#4285F4"/><rect x="18" y="28" width="8" height="2.5" rx="1" fill="#4285F4"/></svg>`),
  "Amazon": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#232F3E"/><text x="24" y="27" text-anchor="middle" font-family="system-ui,sans-serif" font-weight="800" font-size="22" fill="#FFF">a</text><path d="M13 31c6 4.5 16 4.5 22 0" fill="none" stroke="#FF9900" stroke-width="3" stroke-linecap="round"/><path d="M32 29l4 1.5-2 3.5" fill="none" stroke="#FF9900" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"/></svg>`),
  "Flipkart": svg(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="12" fill="#2874F0"/><path d="M16 14h16l-2 22H18z" fill="#FFE500"/><text x="24" y="30" text-anchor="middle" font-family="system-ui,sans-serif" font-weight="900" font-size="18" fill="#2874F0">f</text></svg>`),
};

export const PLATFORM_ICONS: Record<string, string> = {
  "WhatsApp": icon0.url,
  "WhatsApp Business": icon1.url,
  "Telegram": icon2.url,
  "Signal": icon3.url,
  "Google Messages": icon4.url,
  "Messenger": icon5.url,
  "Discord": icon6.url,
  "Instagram": icon7.url,
  "Snapchat": icon8.url,
  "X": icon9.url,
  "Facebook": icon10.url,
  "Tinder": icon11.url,
  "Bumble": icon12.url,
  "Hinge": icon13.url,
  "OkCupid": icon14.url,
  "Badoo": icon15.url,
  "Aisle": icon16.url,
  "LinkedIn": icon17.url,
  "Slack": icon18.url,
  "Teams": icon19.url,
  "Gmail": icon20.url,
  ...EXTRA_ICONS,
};
