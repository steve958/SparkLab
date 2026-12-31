import type {
  AtomGroup,
  BondGraph,
  BondType,
  Mission,
  Molecule,
  MoleculePart,
  SceneAtom,
  SceneBond,
} from "@/types";
import { BOND } from "./partsLayout";

// Rules for the advanced missions, a port of the Android app's
// game/PartsBuilder.kt (both run the `checkParts` golden fixtures).
//
// The scene holds just the heavy atoms: hydrogens fill whatever bonds an
// atom has left, as in the structures chemists draw. Simple valences
// replace bond_rules.json here, so the children's missions and the
// sandbox aren't affected.

export interface PartsScene {
  atoms: SceneAtom[];
  bonds: SceneBond[];
}

/** The metal that sits in chlorophyll's ring. It never carries hydrogens. */
const METAL = "Mg";

const VALENCE: Record<string, number> = { C: 4, N: 3, O: 2, S: 2, [METAL]: 2, Phytyl: 1 };

/** What a block of atoms (see AtomGroup) adds to the formula. */
const GROUPS: Record<string, Record<string, number>> = { Phytyl: { C: 20, H: 39 } };

export const isGroup = (symbol: string) => symbol in GROUPS;
export const valence = (element: string) => VALENCE[element] ?? 0;

const COVALENT: BondType[] = ["covalent-single", "covalent-double", "covalent-triple"];

/** Electron pairs the atom itself spends. A nitrogen lending its pair to the metal ("ionic") keeps all its own bonds. */
export const sticks = (type: BondType) => COVALENT.indexOf(type) + 1;

export const atomOf = (scene: PartsScene, id: string) => scene.atoms.find((a) => a.id === id);
export const bondsOf = (scene: PartsScene, id: string) =>
  scene.bonds.filter((b) => b.atomAId === id || b.atomBId === id);
export const otherEnd = (bond: SceneBond, id: string) => (bond.atomAId === id ? bond.atomBId : bond.atomAId);

/** Groups of connected atoms (single atoms too), in scene order. */
export function pieces(scene: PartsScene): string[][] {
  const near = new Map<string, string[]>(scene.atoms.map((a) => [a.id, []]));
  for (const b of scene.bonds) {
    near.get(b.atomAId)?.push(b.atomBId);
    near.get(b.atomBId)?.push(b.atomAId);
  }
  const seen = new Set<string>();
  const out: string[][] = [];
  for (const { id } of scene.atoms) {
    if (seen.has(id)) continue;
    seen.add(id);
    const piece = [id];
    for (const at of piece) {
      for (const next of near.get(at) ?? []) {
        if (!seen.has(next)) {
          seen.add(next);
          piece.push(next);
        }
      }
    }
    out.push(piece);
  }
  return out;
}

export const pieceOf = (scene: PartsScene, id: string) => pieces(scene).find((p) => p.includes(id)) ?? [];

/** Hydrogens on the atom: the bonds it hasn't used. */
export function hydrogens(scene: PartsScene, id: string): number {
  const atom = atomOf(scene, id);
  if (!atom || atom.elementId === METAL) return 0;
  const used = bondsOf(scene, id).reduce((n, b) => n + sticks(b.bondType), 0);
  return Math.max(0, valence(atom.elementId) - used);
}

const subscript = (n: number) =>
  n === 1 ? "" : String(n).replace(/\d/g, (d) => String.fromCharCode(0x2080 + Number(d)));

/** "CH₃", "NH", "O"; a lone oxygen or sulfur is written the usual way round, "H₂O". */
export function label(scene: PartsScene, id: string): string {
  const element = atomOf(scene, id)?.elementId ?? "";
  const h = hydrogens(scene, id);
  const hydrogen = h === 0 ? "" : `H${subscript(h)}`;
  return h === 2 && valence(element) === 2 ? hydrogen + element : element + hydrogen;
}

export const bondBetween = (scene: PartsScene, a: string, b: string) =>
  scene.bonds.find((x) => (x.atomAId === a && x.atomBId === b) || (x.atomAId === b && x.atomBId === a));

/** The atom that has no bond left for joining a and b, or null when they can join. */
export const fullAtom = (scene: PartsScene, a: string, b: string) =>
  [a, b].find((id) => hydrogens(scene, id) === 0) ?? null;

export const isMetal = (scene: PartsScene, id: string) => atomOf(scene, id)?.elementId === METAL;
const holdsMetal = (scene: PartsScene, b: SceneBond) => isMetal(scene, b.atomAId) || isMetal(scene, b.atomBId);

/** Bond types this bond could have, its own included. Empty for the metal's bonds, which can't change. */
export function choices(scene: PartsScene, bond: SceneBond): BondType[] {
  if (holdsMetal(scene, bond)) return [];
  const room =
    sticks(bond.bondType) + Math.min(hydrogens(scene, bond.atomAId), hydrogens(scene, bond.atomBId));
  return COVALENT.filter((t) => sticks(t) <= room);
}

/** Every bond that goes when `bond` is cut: the metal lets go of all its nitrogens at once. */
export function cutWith(scene: PartsScene, bond: SceneBond): SceneBond[] {
  const metal = [bond.atomAId, bond.atomBId].find((id) => isMetal(scene, id));
  return metal ? bondsOf(scene, metal) : [bond];
}

/** A plain element as a part of one atom. */
export const singlePart = (element: string): MoleculePart => ({
  partId: element,
  name: element,
  nodes: [element],
  bonds: [],
  coords: [[0, 0]],
});

/** A new part's atoms and bonds. */
export function spawn(
  part: MoleculePart,
  atomicNumber: (symbol: string) => number,
  newId: () => string
): PartsScene {
  const atoms = part.nodes.map((elementId, i): SceneAtom => {
    const n = atomicNumber(elementId);
    const [x, y] = part.coords[i];
    const tag = part.tags?.[i];
    return {
      id: newId(), elementId, x: x * BOND, y: y * BOND, protons: n, neutrons: 0, electrons: n,
      ...(tag ? { tag } : {}),
    };
  });
  const bonds = part.bonds.map(([a, b, order]): SceneBond => ({
    id: newId(), atomAId: atoms[a].id, atomBId: atoms[b].id, bondType: COVALENT[order - 1],
  }));
  return { atoms, bonds };
}

// --- Formulas ----------------------------------------------------------------

type Counts = Record<string, number>;

function countsOf(scene: PartsScene): Counts {
  const out: Counts = {};
  const add = (element: string, n: number) => {
    if (n > 0) out[element] = (out[element] ?? 0) + n;
  };
  for (const a of scene.atoms) {
    const group = GROUPS[a.elementId];
    if (group) for (const [e, n] of Object.entries(group)) add(e, n);
    else add(a.elementId, 1);
    add("H", hydrogens(scene, a.id));
  }
  return out;
}

const countsOfMolecule = (m: Molecule): Counts =>
  m.allowedBondGraph.nodes.reduce<Counts>((c, n) => ({ ...c, [n.elementId]: (c[n.elementId] ?? 0) + 1 }), {});

/** Hill order: C, H, then the alphabet. */
const write = (c: Counts) =>
  ["C", "H", ...Object.keys(c).filter((e) => e !== "C" && e !== "H").sort()]
    .filter((e) => c[e])
    .map((e) => e + subscript(c[e]))
    .join("");

/** Hydrogens included; "" for an empty bench. */
export const formula = (scene: PartsScene) => write(countsOf(scene));
export const moleculeFormula = (m: Molecule) => write(countsOfMolecule(m));

// --- Check -------------------------------------------------------------------

export type PartsCheck =
  | { kind: "correct" }
  | { kind: "empty" }
  | { kind: "separate"; pieces: number }
  | { kind: "wrong-formula"; yours: string; target: string }
  // All the heavy atoms are there; only double bonds or rings are off.
  | { kind: "wrong-hydrogens"; yours: string; target: string }
  // Same atoms, joined differently.
  | { kind: "isomer" };

export function checkParts(scene: PartsScene, target: Molecule): PartsCheck {
  if (scene.atoms.length === 0) return { kind: "empty" };
  const count = pieces(scene).length;
  if (count > 1) return { kind: "separate", pieces: count };
  const yours = formula(scene);
  const wanted = moleculeFormula(target);
  if (yours !== wanted) {
    const heavy = (c: Counts) => write({ ...c, H: 0 });
    const same = heavy(countsOf(scene)) === heavy(countsOfMolecule(target));
    return { kind: same ? "wrong-hydrogens" : "wrong-formula", yours, target: wanted };
  }
  const built = sceneSkeleton(scene);
  return { kind: forms(target).some((f) => matches(built, f)) ? "correct" : "isomer" };
}

/** Molecules a sorting mission's answers (molecule id to group number) put in the wrong group. */
export const misplaced = (mission: Mission, answers: ReadonlyMap<string, number>) =>
  [...answers].filter(([id, bin]) => !mission.bins?.[bin]?.moleculeIds.includes(id)).map(([id]) => id);

// --- Comparing structures ------------------------------------------------------

/** Heavy atoms as "element + hydrogens", and the bond order between each bonded pair. */
interface Skeleton {
  labels: string[];
  links: Map<number, number>[];
}

const link = (s: Skeleton, a: number, b: number, order: number) => {
  s.links[a].set(b, order);
  s.links[b].set(a, order);
};

function sceneSkeleton(scene: PartsScene): Skeleton {
  const index = new Map(scene.atoms.map((a, i) => [a.id, i]));
  const s: Skeleton = {
    labels: scene.atoms.map((a) => a.elementId + hydrogens(scene, a.id)),
    links: scene.atoms.map(() => new Map()),
  };
  for (const b of scene.bonds) link(s, index.get(b.atomAId)!, index.get(b.atomBId)!, sticks(b.bondType));
  return s;
}

/** Content lists heavy atoms first, so their numbers stay the same without the hydrogens. */
export function withoutHydrogens(graph: BondGraph): BondGraph {
  const heavy = graph.nodes.filter((n) => n.elementId !== "H").length;
  return {
    nodes: graph.nodes.slice(0, heavy),
    edges: graph.edges.filter((e) => e.from < heavy && e.to < heavy),
  };
}

function graphSkeleton(graph: BondGraph, changes: number[][] = []): Skeleton {
  const { nodes, edges } = withoutHydrogens(graph);
  const s: Skeleton = { labels: [], links: nodes.map(() => new Map()) };
  for (const e of edges) link(s, e.from, e.to, sticks(e.type));
  for (const [a, b, order] of changes) link(s, a, b, order);
  s.labels = nodes.map(({ elementId }, i) => {
    const used = [...s.links[i].values()].reduce((x, y) => x + y, 0);
    return elementId + (elementId === METAL ? 0 : valence(elementId) - used);
  });
  return s;
}

/** Replaces the group's atoms with one stand-in atom that keeps their bonds to the rest. */
function collapse(s: Skeleton, group: AtomGroup): Skeleton {
  const inside = new Set(group.atoms);
  const keep = s.labels.map((_, i) => i).filter((i) => !inside.has(i));
  const index = new Map(keep.map((old, i) => [old, i]));
  const out: Skeleton = {
    labels: [...keep.map((i) => s.labels[i]), `${group.symbol}0`],
    links: [...keep, -1].map(() => new Map()),
  };
  for (const i of keep) {
    for (const [j, order] of s.links[i]) link(out, index.get(i)!, index.get(j) ?? keep.length, order);
  }
  return out;
}

/** The target as authored, and its other correct drawings. */
const forms = (target: Molecule): Skeleton[] =>
  [[], ...(target.alternateBonds ?? [])].map((changes) =>
    (target.groups ?? []).reduce(collapse, graphSkeleton(target.allowedBondGraph, changes))
  );

/** A benzene ring's double bonds can be drawn two ways and mean the same, so all six bonds count as one kind. */
function withBenzeneRings(s: Skeleton): Skeleton {
  const out: Skeleton = { labels: s.labels, links: s.links.map((m) => new Map(m)) };
  const walk = (path: number[]) => {
    const wanted = path.length % 2 === 1 ? 1 : 2;
    const last = s.links[path[path.length - 1]];
    if (path.length === 6) {
      if (last.get(path[0]) === wanted) path.forEach((a, i) => link(out, a, path[(i + 1) % 6], 9));
      return;
    }
    for (const [next, order] of last) if (order === wanted && !path.includes(next)) walk([...path, next]);
  };
  s.labels.forEach((_, i) => walk([i]));
  return out;
}

/** Walks along bonds, so a wrong turn is dropped at the first atom that doesn't fit: fast for large molecules. */
function matches(one: Skeleton, other: Skeleton): boolean {
  const a = withBenzeneRings(one);
  const b = withBenzeneRings(other);
  const n = a.labels.length;
  if (n !== b.labels.length || [...a.labels].sort().join() !== [...b.labels].sort().join()) return false;

  const order: number[] = [];
  const seen = new Set<number>();
  for (let start = 0; start < n; start++) {
    if (seen.has(start)) continue;
    seen.add(start);
    order.push(start);
    for (let i = order.length - 1; i < order.length; i++) {
      for (const next of a.links[order[i]].keys()) {
        if (!seen.has(next)) {
          seen.add(next);
          order.push(next);
        }
      }
    }
  }

  const to = new Map<number, number>();
  const taken = new Set<number>();
  const place = (k: number): boolean => {
    if (k === n) return true;
    const x = order[k];
    const known = [...a.links[x]].filter(([neighbour]) => to.has(neighbour));
    const options = known.length ? [...b.links[to.get(known[0][0])!].keys()] : b.labels.map((_, i) => i);
    for (const y of options) {
      if (taken.has(y) || a.labels[x] !== b.labels[y] || a.links[x].size !== b.links[y].size) continue;
      if (known.some(([neighbour, kind]) => b.links[y].get(to.get(neighbour)!) !== kind)) continue;
      to.set(x, y);
      taken.add(y);
      if (place(k + 1)) return true;
      to.delete(x);
      taken.delete(y);
    }
    return false;
  };
  return place(0);
}

// --- Magnesium in the big ring, and water from sugars ----------------------------

/**
 * The nitrogens that would hold the metal if it were dropped on any atom of
 * a chlorin: its four ring nitrogens, with the bond each makes (plain where
 * it gives up its hydrogen, "ionic", drawn dashed, where it lends a pair).
 * Null when there is no free place for a metal.
 */
export function metalSeats(scene: PartsScene, metalId: string, atomId: string): Map<string, BondType> | null {
  if (bondsOf(scene, metalId).length > 0) return null;
  const piece = pieceOf(scene, atomId);
  if (piece.some((id) => isMetal(scene, id))) return null;
  const seats = piece.filter((id) => atomOf(scene, id)!.elementId === "N" && bondsOf(scene, id).length === 2);
  if (seats.length !== 4) return null;
  return new Map(seats.map((id) => [id, hydrogens(scene, id) > 0 ? "covalent-single" : "ionic"]));
}

/** Two –OH groups about to join: `water` leaves with a hydrogen from the other, and `carbon` bonds to `bridge`. */
export interface Condensation {
  water: string;
  carbon: string;
  bridge: string;
}

export function condensation(scene: PartsScene, from: string, to: string): Condensation | null {
  const carbonOf = (id: string) => {
    const own = bondsOf(scene, id);
    return atomOf(scene, id)?.elementId === "O" && hydrogens(scene, id) === 1 && own.length === 1
      ? otherEnd(own[0], id)
      : null;
  };
  const a = carbonOf(from);
  const b = carbonOf(to);
  if (!a || !b || pieceOf(scene, from).includes(to)) return null;
  // In sugars it is carbon 1 that loses its –OH.
  const swap = atomOf(scene, a)?.tag !== "1" && atomOf(scene, b)?.tag === "1";
  return swap ? { water: to, carbon: b, bridge: from } : { water: from, carbon: a, bridge: to };
}
