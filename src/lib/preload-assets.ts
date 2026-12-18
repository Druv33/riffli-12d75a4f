import bloom from "../../android/app/src/main/res/drawable-nodpi/riff_bloom.webp";
import arrow from "../../android/app/src/main/res/drawable-nodpi/riff_arrow.webp";
import { scenes, photo } from "./tour";
export const openingArt = [bloom, arrow, "/tour/coffee.jpg"];
// Keep the five decoded tour photos and both characters alive across screen changes.
const warm = new Map<string, HTMLImageElement>();
export function preloadCoreAssets() {
  if (typeof window === "undefined" || warm.size) return;
  for (const url of new Set([...openingArt, ...scenes.map(photo)])) {
    const image = new Image();
    image.fetchPriority = openingArt.includes(url) ? "high" : "low";
    image.decoding = "async";
    image.src = url;
    warm.set(url, image);
    image.decode?.().catch(() => {
      warm.delete(url);
    });
  }
}
