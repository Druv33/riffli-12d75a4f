import bloom from "../../android/app/src/main/res/drawable-nodpi/riff_bloom.webp";
import arrow from "../../android/app/src/main/res/drawable-nodpi/riff_arrow.webp";
import whatsapp from "@/assets/whatsapp-icon.png.asset.json";
import whatsappBiz from "@/assets/whatsapp-business-icon.png.asset.json";
import instagram from "@/assets/instagram-icon.png.asset.json";
import gmail from "@/assets/gmail-icon.png.asset.json";
import tinder from "@/assets/tinder-icon.png.asset.json";
import bumble from "@/assets/bumble-icon.png.asset.json";
import hinge from "@/assets/hinge-icon.png.asset.json";
import telegram from "@/assets/telegram-icon.png.asset.json";
import linkedin from "@/assets/linkedin-icon.png.asset.json";
import xIcon from "@/assets/x-icon.png.asset.json";
import snapchat from "@/assets/snapchat-icon.png.asset.json";
import discord from "@/assets/discord-icon.png.asset.json";
import slack from "@/assets/slack-icon.png.asset.json";
import facebook from "@/assets/facebook-icon.png.asset.json";
import messenger from "@/assets/messenger-icon.png.asset.json";
import teams from "@/assets/teams-icon.png.asset.json";
import signal from "@/assets/signal-icon.png.asset.json";
import gMessages from "@/assets/google-messages-icon.png.asset.json";
import aisle from "@/assets/aisle-icon.png.asset.json";
import badoo from "@/assets/badoo-icon.png.asset.json";
import okcupid from "@/assets/okcupid-icon.png.asset.json";

const MASCOT_URLS = [bloom, arrow];
const ICON_URLS = [
  whatsapp.url,
  instagram.url,
  gmail.url,
  tinder.url,
  bumble.url,
  hinge.url,
  telegram.url,
  linkedin.url,
  xIcon.url,
  snapchat.url,
  discord.url,
  slack.url,
  facebook.url,
  messenger.url,
  teams.url,
  signal.url,
  gMessages.url,
  whatsappBiz.url,
  aisle.url,
  badoo.url,
  okcupid.url,
];

let started = false;

/** Warms browser/WebView image cache so Riff characters & app icons render instantly with zero pop-in. */
export function preloadCoreAssets(): void {
  if (started || typeof window === "undefined") return;
  // Avoid competing with the first tour photograph for bandwidth on a fresh install.
  if (!localStorage.getItem("riffli-state-v1")) return;
  started = true;
  // Priority 1: First onboarding pose immediately
  for (const url of MASCOT_URLS) {
    const img = new Image();
    img.decoding = "async";
    img.fetchPriority = "high";
    img.src = url;
  }
  // Priority 2: Platform icons right after first paint
  const warmIcons = () => {
    for (const url of ICON_URLS) {
      const img = new Image();
      img.decoding = "async";
      img.fetchPriority = "low";
      img.src = url;
    }
  };
  if ("requestIdleCallback" in window) {
    (
      window as Window & {
        requestIdleCallback: (cb: () => void, opts?: { timeout: number }) => void;
      }
    ).requestIdleCallback(warmIcons, { timeout: 2200 });
  } else {
    setTimeout(warmIcons, 120);
  }
}
