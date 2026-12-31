import { describe, it, expect } from "vitest";
import { shuffledIndices } from "@/lib/shuffle";

describe("shuffledIndices", () => {
  it("keeps every index exactly once", () => {
    for (const n of [0, 1, 3, 6]) {
      expect(shuffledIndices(n).sort((a, b) => a - b)).toEqual(
        Array.from({ length: n }, (_, i) => i)
      );
    }
  });

  it("puts the first option in every position about equally often", () => {
    const seen = [0, 0, 0];
    for (let i = 0; i < 3000; i++) seen[shuffledIndices(3).indexOf(0)]++;
    for (const count of seen) expect(count).toBeGreaterThan(800);
  });
});
