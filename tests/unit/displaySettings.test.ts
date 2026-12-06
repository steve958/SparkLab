import { afterEach, describe, expect, it, vi } from "vitest";
import { applyDisplaySettings, prefersReducedMotion } from "@/lib/displaySettings";

describe("display settings", () => {
  afterEach(() => {
    applyDisplaySettings(null);
    vi.unstubAllGlobals();
  });

  it("puts the in-app toggles on <html>", () => {
    applyDisplaySettings({ reducedMotion: true, highContrast: true });
    const root = document.documentElement.classList;
    expect(root.contains("reduce-motion")).toBe(true);
    expect(root.contains("high-contrast")).toBe(true);

    applyDisplaySettings({ reducedMotion: false, highContrast: true });
    expect(root.contains("reduce-motion")).toBe(false);
    expect(root.contains("high-contrast")).toBe(true);
  });

  it("clears both when there is no profile", () => {
    applyDisplaySettings({ reducedMotion: true, highContrast: true });
    applyDisplaySettings(null);
    expect(document.documentElement.className).not.toMatch(/reduce-motion|high-contrast/);
  });

  it("reduced motion follows the in-app setting even when the OS doesn't ask", () => {
    vi.stubGlobal("matchMedia", (q: string) => ({ matches: false, media: q }));
    expect(prefersReducedMotion()).toBe(false);
    applyDisplaySettings({ reducedMotion: true, highContrast: false });
    expect(prefersReducedMotion()).toBe(true);
  });
});
