import { Riff, isAndroidApp } from "./native";

export async function readClipboard() {
  const text = isAndroidApp()
    ? (await Riff.readClipboard()).text
    : await navigator.clipboard.readText();
  return text.slice(0, 6000);
}

export async function copyText(text: string) {
  if (isAndroidApp()) {
    try {
      await Riff.writeClipboard({ text });
      return;
    } catch {
      /* Older native builds */
    }
  }
  try {
    await navigator.clipboard.writeText(text);
    return;
  } catch {
    const previous = document.activeElement;
    const field = document.createElement("textarea");
    field.value = text;
    field.readOnly = true;
    field.style.cssText = "position:fixed;top:0;left:0;opacity:0;pointer-events:none";
    document.body.appendChild(field);
    try {
      field.select();
      field.setSelectionRange(0, text.length);
      if (!document.execCommand("copy")) throw new Error("Unable to copy");
    } finally {
      field.remove();
      if (previous instanceof HTMLElement) previous.focus({ preventScroll: true });
    }
  }
}
