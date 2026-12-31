// The advanced missions (public/data/advanced.json), played the way a
// player would: parts are added and joined, and every picture must stay tidy.
import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import {
  bondBetween, checkParts, choices, condensation, cutWith, formula, fullAtom, label, metalSeats,
  moleculeFormula, pieces, singlePart, spawn, sticks, type PartsScene,
} from "@/engine/partsBuilder";
import { arrange, ATOM_RADIUS, BOND, layoutJoin } from "@/engine/partsLayout";
import type { BondGraph, BondType, Element, Mission, Molecule, MoleculePart } from "@/types";

const load = <T,>(file: string): T =>
  JSON.parse(readFileSync(resolve(__dirname, "../../public/data", file), "utf8")) as T;
const elements = load<Element[]>("elements.json");
const advanced = load<{ missions: Mission[]; parts: MoleculePart[]; molecules: Molecule[] }>("advanced.json");
const mission = (id: string) => advanced.missions.find((m) => m.missionId === id)!;
const target = (id: string) => advanced.molecules.find((m) => m.moleculeId === mission(id).allowedMolecules[0])!;

/** Repeatable "random" numbers. */
function seeded(seed: number) {
  return () => {
    seed = (seed * 1664525 + 1013904223) % 4294967296;
    return seed / 4294967296;
  };
}
const shuffled = <T,>(list: T[], random: () => number) =>
  list.map((v) => [random(), v] as const).sort((a, b) => a[0] - b[0]).map(([, v]) => v);

class Bench {
  scene: PartsScene = { atoms: [], bonds: [] };
  private next = 0;
  private id = () => `x${this.next++}`;

  add(part: string): string[] {
    const made = spawn(
      advanced.parts.find((p) => p.partId === part) ?? singlePart(part),
      (s) => elements.find((e) => e.symbol === s)?.atomicNumber ?? 0,
      this.id
    );
    this.scene = { atoms: [...this.scene.atoms, ...made.atoms], bonds: [...this.scene.bonds, ...made.bonds] };
    return made.atoms.map((a) => a.id);
  }

  join(a: string, b: string, type: BondType = "covalent-single", straight = false) {
    expect(fullAtom(this.scene, a, b)).toBeNull();
    this.scene.bonds = [...this.scene.bonds, { id: this.id(), atomAId: a, atomBId: b, bondType: "covalent-single" }];
    const moved = layoutJoin(this.scene, a, b, straight);
    this.scene.atoms = this.scene.atoms.map((atom) => ({ ...atom, ...moved.get(atom.id) }));
    const bond = bondBetween(this.scene, a, b)!;
    expect(choices(this.scene, bond)).toContain(type);
    this.scene.bonds = this.scene.bonds.map((x) => (x === bond ? { ...bond, bondType: type } : x));
  }

  link(from: string, to: string) {
    const c = condensation(this.scene, from, to)!;
    this.scene = {
      atoms: this.scene.atoms.filter((a) => a.id !== c.water),
      bonds: this.scene.bonds.filter((b) => b.atomAId !== c.water && b.atomBId !== c.water),
    };
    this.join(c.carbon, c.bridge, "covalent-single", true);
  }

  tidy(what: string) {
    const { atoms } = this.scene;
    atoms.forEach((a, i) =>
      atoms.slice(i + 1).forEach((b) => {
        const d = Math.hypot(a.x - b.x, a.y - b.y) / BOND;
        if (bondBetween(this.scene, a.id, b.id)) {
          expect(Math.abs(d - 1), `${what}: bond length ${d}`).toBeLessThan(0.15);
        } else {
          expect(d, `${what}: ${a.elementId} and ${b.elementId} are too close`).toBeGreaterThan(1.2);
        }
      })
    );
  }
}

/** Where a part sits inside a target, bond orders included. */
function embed(part: MoleculePart, g: BondGraph, taken: Set<number>, at: number[] = []): number[] | null {
  if (at.length === part.nodes.length) return at;
  const order = (a: number, b: number) =>
    g.edges.filter((e) => (e.from === a && e.to === b) || (e.from === b && e.to === a)).map((e) => sticks(e.type))[0];
  for (let n = 0; n < g.nodes.length; n++) {
    if (taken.has(n) || at.includes(n) || g.nodes[n].elementId !== part.nodes[at.length]) continue;
    const here = [...at, n];
    const fits = part.bonds.every(([a, b, o]) => Math.max(a, b) !== at.length || order(here[a], here[b]) === o);
    const found = fits && embed(part, g, taken, here);
    if (found) return found;
  }
  return null;
}

describe("advanced missions", () => {
  const plain = advanced.missions.filter((m) => m.parts && !m.condense && !m.allowedElements.includes("Mg"));

  it("covers every building mission", () => {
    expect(advanced.missions.filter((m) => m.parts)).toHaveLength(25);
    expect(plain).toHaveLength(23);
  });

  for (const m of plain) {
    it(`${m.title}: any order works and stays tidy`, () => {
      const random = seeded(m.missionId.length * 31);
      const g = target(m.missionId).allowedBondGraph;
      for (let round = 0; round < 6; round++) {
        const b = new Bench();
        const idOf = new Map<number, string>();
        for (const p of m.parts!) {
          const at = embed(advanced.parts.find((x) => x.partId === p)!, g, new Set(idOf.keys()))!;
          b.add(p).forEach((id, i) => idOf.set(at[i], id));
        }
        g.nodes.forEach((n, i) => {
          if (n.elementId !== "H" && !idOf.has(i)) idOf.set(i, b.add(n.elementId)[0]);
        });
        for (const e of shuffled(g.edges, random)) {
          const x = idOf.get(e.from);
          const y = idOf.get(e.to);
          if (x && y && !bondBetween(b.scene, x, y)) b.join(x, y, e.type);
        }
        expect(checkParts(b.scene, target(m.missionId))).toEqual({ kind: "correct" });
        b.tidy(`${m.missionId} round ${round}`);
      }
    });
  }

  it("fills in hydrogens as atoms join", () => {
    const b = new Bench();
    const [c1] = b.add("C");
    const [c2] = b.add("C");
    const [o] = b.add("O");
    expect([c1, c2, o].map((id) => label(b.scene, id))).toEqual(["CH₄", "CH₄", "H₂O"]);
    b.join(c1, c2);
    b.join(c2, o);
    expect([c1, c2, o].map((id) => label(b.scene, id))).toEqual(["CH₃", "CH₂", "OH"]);
  });

  it("starch: three glucose units linked 1 to 4, and a 1 to 6 link is a branch", () => {
    // –OH on carbon 1 is atom 8, on carbon 4 atom 11, on carbon 6 atom 7.
    const b = new Bench();
    const [u, v, w] = [0, 1, 2].map(() => b.add("glucose"));
    b.link(u[8], v[11]);
    b.link(v[8], w[11]);
    expect(checkParts(b.scene, target("a06_starch"))).toEqual({ kind: "correct" });
    b.tidy("starch");
    const tall = arrange(b.scene, 340, 600, 1.35);
    const wide = arrange(b.scene, 600, 340, 1.35);
    expect(Math.abs(tall.scale - wide.scale), "a long chain turns to fit the screen").toBeLessThan(0.05);

    const branched = new Bench();
    const [p, q, r] = [0, 1, 2].map(() => branched.add("glucose"));
    branched.link(p[8], q[11]);
    branched.link(r[8], q[7]);
    expect(checkParts(branched.scene, target("a06_starch"))).toEqual({ kind: "isomer" });
    expect(condensation(branched.scene, p[11], q[8]), "same piece").toBeNull();
  });

  it("chlorophyll: magnesium takes four nitrogens and every group has its place", () => {
    const build = (vinyl: string, ethyl: string) => {
      const b = new Bench();
      const ring = b.add("chlorin_ring");
      const [mg] = b.add("Mg");
      const at = (tag: string) => b.scene.atoms.find((a) => a.tag === tag)!.id;
      const seats = metalSeats(b.scene, mg, ring[0])!;
      expect([...seats.values()].sort()).toEqual(["covalent-single", "covalent-single", "ionic", "ionic"]);
      const around = b.scene.atoms.filter((a) => seats.has(a.id));
      const middle = { x: around.reduce((s, a) => s + a.x, 0) / 4, y: around.reduce((s, a) => s + a.y, 0) / 4 };
      b.scene = {
        atoms: b.scene.atoms.map((a) => (a.id === mg ? { ...a, ...middle } : a)),
        bonds: [...b.scene.bonds, ...[...seats].map(([n, bondType]) => ({ id: `m${n}`, atomAId: mg, atomBId: n, bondType }))],
      };
      const [v1, v2, methyl, e1, e2] = [0, 1, 2, 3, 4].map(() => b.add("C")[0]);
      b.join(v1, v2, "covalent-double");
      b.join(at(vinyl), v1);
      b.join(at("7"), methyl);
      b.join(e1, e2);
      b.join(at(ethyl), e1);
      b.join(at("17"), b.add("phytyl_tail")[0]);
      return { b, mg };
    };
    const { b, mg } = build("3", "8");
    expect(formula(b.scene)).toBe("C₅₅H₇₂MgN₄O₅");
    expect(formula(b.scene)).toBe(moleculeFormula(target("a07_chlorophyll")));
    expect(checkParts(b.scene, target("a07_chlorophyll"))).toEqual({ kind: "correct" });
    expect(checkParts(build("8", "3").b.scene, target("a07_chlorophyll"))).toEqual({ kind: "isomer" });

    const bond = b.scene.bonds.find((x) => x.bondType === "ionic")!;
    expect(cutWith(b.scene, bond)).toHaveLength(4);
    expect(choices(b.scene, bond)).toEqual([]);
    const [second] = b.add("Mg");
    expect(metalSeats(b.scene, second, mg), "the ring is taken").toBeNull();
  });

  it("sets pieces out inside the screen without touching", () => {
    const b = new Bench();
    ["uracil_ring", "n_c_n_bridge", "C", "C", "C"].forEach((p) => b.add(p));
    for (const [w, h] of [[360, 420], [700, 220], [200, 200]]) {
      const { at, scale } = arrange(b.scene, w, h, 1.2);
      const all = [...at.values()];
      all.forEach((p, i) => {
        expect(Math.min(p.x, p.y)).toBeGreaterThan(ATOM_RADIUS - 0.5);
        expect(p.x).toBeLessThan(w / scale - ATOM_RADIUS + 0.5);
        expect(p.y).toBeLessThan(h / scale - ATOM_RADIUS + 0.5);
        all.slice(i + 1).forEach((q) => expect(Math.hypot(p.x - q.x, p.y - q.y)).toBeGreaterThan(2 * ATOM_RADIUS - 1));
      });
      expect(pieces(b.scene)).toHaveLength(5);
    }
  });
});
