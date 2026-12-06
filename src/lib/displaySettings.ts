import type { PlayerSettings } from "@/types";

/**
 * Applies the player's display settings to the page. The Reduced Motion
 * and High Contrast toggles used to be saved but ignored (only the
 * operating-system media queries changed anything). Now they put the
 * `reduce-motion` / `high-contrast` classes on <html>, which
 * globals.css styles exactly like the matching media queries.
 */
export function applyDisplaySettings(
  settings: Pick<PlayerSettings, "reducedMotion" | "highContrast"> | null
): void {
  if (typeof document === "undefined") return;
  const root = document.documentElement;
  root.classList.toggle("reduce-motion", !!settings?.reducedMotion);
  root.classList.toggle("high-contrast", !!settings?.highContrast);
}

/** True when either the OS or the player's setting asks for reduced motion. */
export function prefersReducedMotion(): boolean {
  if (typeof window === "undefined") return false;
  const os = typeof window.matchMedia === "function" &&
    window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  return os || document.documentElement.classList.contains("reduce-motion");
}
