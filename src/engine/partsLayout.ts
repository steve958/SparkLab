import type { SceneAtom } from "@/types";
import { bondBetween, bondsOf, otherEnd, pieceOf, pieces, type PartsScene } from "./partsBuilder";

// Drawing rules for the advanced missions: equal bond lengths, zigzag
// chains and regular rings, like a printed structure. A port of the Android
// app's game/PartsLayout.kt.
//
// Atoms keep the shape of their own piece in the scene; `arrange` decides
// where each piece goes on the screen.

export const BOND = 64;
export const ATOM_RADIUS = 22;
const PIECE_GAP = 30;
/** Pieces larger than this keep the shape they were built in. */
const BIG = 30;
const APART = 1.45 * BOND;

export interface Point {
  x: number;
  y: number;
}
type Places = Map<string, Point>;

const distance = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y);
const angle = (from: Point, to: Point) => Math.atan2(to.y - from.y, to.x - from.x);
const mean = (v: number[]) => v.reduce((a, b) => a + b, 0) / v.length;

/**
 * New positions after two atoms were joined; the scene already holds the
 * bond. Only moved atoms are listed. `straight` keeps atoms that now have
 * two neighbours in line with them, the way sugar chains are drawn.
 */
export function layoutJoin(scene: PartsScene, aId: string, bId: string, straight = false): Places {
  const bond = bondBetween(scene, aId, bId);
  if (!bond) return new Map();
  const before = { atoms: scene.atoms, bonds: scene.bonds.filter((b) => b !== bond) };
  const at: Places = new Map(scene.atoms.map((a) => [a.id, { x: a.x, y: a.y }]));
  const pieceA = pieceOf(before, aId);
  if (pieceA.includes(bId)) return relax(scene, pieceA, at); // this bond closes a ring
  const pieceB = pieceOf(before, bId);
  // The larger piece stays put.
  const placed =
    pieceB.length > pieceA.length
      ? place(before, pieceB, pieceA, bId, aId, at, straight)
      : place(before, pieceA, pieceB, aId, bId, at, straight);
  placed.forEach((p, id) => at.set(id, p));
  const all = [...pieceA, ...pieceB];
  // A ready-made big ring is already drawn well; settling would bend it.
  return all.length <= BIG && tooClose(scene, all, at) ? relax(scene, all, at) : placed;
}

/** Turns and slides `moving` so its atom b lands one bond away from a, in the roomiest free direction. */
function place(scene: PartsScene, fixed: string[], moving: string[], a: string, b: string, at: Places, straight: boolean): Places {
  const origin = at.get(b)!;
  const from = at.get(a)!;
  let best: Places = new Map();
  let bestScore = Infinity;
  // Around a big ring the neighbours are fixed, so a new group may lean a little to find room.
  const lean = fixed.length > BIG ? [0, 0.25, -0.25, 0.5, -0.5] : [0];
  for (const out of freeDirections(scene, a, at, straight).flatMap((d) => lean.map((l) => d + l))) {
    const target = { x: from.x + Math.cos(out) * BOND, y: from.y + Math.sin(out) * BOND };
    for (const flip of [1, -1]) {
      for (const free of freeDirections(scene, b, at, straight)) {
        const turn = out + Math.PI - free * flip;
        const cos = Math.cos(turn);
        const sin = Math.sin(turn);
        const put: Places = new Map();
        for (const id of moving) {
          const p = at.get(id)!;
          const x = p.x - origin.x;
          const y = (p.y - origin.y) * flip;
          put.set(id, { x: target.x + x * cos - y * sin, y: target.y + x * sin + y * cos });
        }
        let score = 0;
        for (const x of fixed) {
          for (const [y, p] of put) {
            if (x === a && y === b) continue;
            const d = distance(at.get(x)!, p);
            const close = Math.max(0, 1.6 * BOND - d) / BOND;
            score += close * close * 100 + BOND / Math.max(1, d);
          }
        }
        if (score < bestScore - 0.01) {
          bestScore = score;
          best = put;
        }
      }
    }
  }
  return best;
}

/** Where a new bond could leave the atom: 120° from a single neighbour (180° past a triple bond), else the widest gaps. */
function freeDirections(scene: PartsScene, id: string, at: Places, straight: boolean): number[] {
  const bonds = bondsOf(scene, id);
  const angles = bonds.map((b) => angle(at.get(id)!, at.get(otherEnd(b, id))!)).sort((a, b) => a - b);
  if (angles.length === 0) return [-Math.PI / 6, Math.PI / 6];
  if (angles.length === 1) {
    if (straight || bonds[0].bondType === "covalent-triple") return [angles[0] + Math.PI];
    return [angles[0] + (2 * Math.PI) / 3, angles[0] - (2 * Math.PI) / 3];
  }
  const gaps = angles.map((from, i) => {
    const next = i === angles.length - 1 ? angles[0] + 2 * Math.PI : angles[i + 1];
    return { size: next - from, middle: (from + next) / 2 };
  });
  const widest = Math.max(...gaps.map((g) => g.size));
  return gaps.filter((g) => g.size > widest - 0.1).map((g) => g.middle);
}

// --- Rings and crowded molecules -------------------------------------------------

interface Pull {
  a: number;
  b: number;
  length: number;
  strength: number;
}

/**
 * Settles a whole piece: bonds take their length, neighbours of an atom the
 * distance that makes regular rings and 120° chains, everything else keeps
 * apart. Tries a few fixed starting points and keeps the calmest result, so
 * the same moves always give the same picture.
 */
function relax(scene: PartsScene, ids: string[], at: Places): Places {
  const n = ids.length;
  const index = new Map(ids.map((id, i) => [id, i]));
  const links = ids.map(() => new Set<number>());
  const edges: [number, number][] = [];
  for (const b of scene.bonds) {
    const i = index.get(b.atomAId);
    const j = index.get(b.atomBId);
    if (i === undefined || j === undefined) continue;
    links[i].add(j);
    links[j].add(i);
    edges.push([i, j]);
  }
  // pull[i * n + j] with i < j
  const pull: (Pull | undefined)[] = new Array(n * n);
  for (const [i, j] of edges) {
    pull[Math.min(i, j) * n + Math.max(i, j)] = { a: i, b: j, length: BOND, strength: 1 };
  }
  for (let c = 0; c < n; c++) {
    for (const i of links[c]) {
      for (const j of links[c]) {
        if (i >= j || pull[i * n + j]) continue;
        const ring = stepsAvoiding(links, i, j, c) + 2;
        pull[i * n + j] =
          ring <= 7
            ? { a: i, b: j, length: 2 * BOND * Math.cos(Math.PI / ring), strength: 0.6 }
            : { a: i, b: j, length: Math.sqrt(3) * BOND, strength: 0.12 };
      }
    }
  }

  let best = { x: [] as number[], y: [] as number[] };
  let bestStress = Infinity;
  for (let attempt = 0; attempt < 12 && bestStress >= 0.25; attempt++) {
    const x = ids.map((id, i) => at.get(id)!.x + Math.cos(i * 2.4 + attempt) * BOND * 0.35 * attempt);
    const y = ids.map((id, i) => at.get(id)!.y + Math.sin(i * 3.7 + attempt * 2) * BOND * 0.35 * attempt);
    settle(x, y, pull);
    const s = stress(x, y, pull, edges);
    if (s < bestStress - 0.01) {
      bestStress = s;
      best = { x, y };
    }
  }
  // Keep the picture where it was.
  const dx = mean(ids.map((id) => at.get(id)!.x)) - mean(best.x);
  const dy = mean(ids.map((id) => at.get(id)!.y)) - mean(best.y);
  return new Map(ids.map((id, i) => [id, { x: best.x[i] + dx, y: best.y[i] + dy }]));
}

function settle(x: number[], y: number[], pull: (Pull | undefined)[]) {
  const n = x.length;
  const push = (a: number, b: number, want: number, strength: number) => {
    const dx = x[b] - x[a];
    const dy = y[b] - y[a];
    const d = Math.max(0.01, Math.hypot(dx, dy));
    const move = ((want - d) * strength) / 2 / d;
    x[a] -= dx * move;
    y[a] -= dy * move;
    x[b] += dx * move;
    y[b] += dy * move;
  };
  const pulls = pull.filter((p): p is Pull => p !== undefined);
  const rounds = 500;
  for (let round = 0; round < rounds; round++) {
    // At first atoms may slip past each other; then they keep their distance.
    const apart = 0.3 * Math.min(1, round / (rounds * 0.5));
    for (let i = 0; i < n; i++) {
      for (let j = i + 1; j < n; j++) {
        if (!pull[i * n + j] && Math.hypot(x[j] - x[i], y[j] - y[i]) < APART) push(i, j, APART, apart);
      }
    }
    for (const p of pulls) push(p.a, p.b, p.length, p.strength * 0.8);
  }
  // Finish on the parts that must look exact.
  for (let i = 0; i < 120; i++) {
    for (const p of pulls) if (p.strength > 0.5) push(p.a, p.b, p.length, p.strength * 0.5);
  }
}

function stress(x: number[], y: number[], pull: (Pull | undefined)[], edges: [number, number][]): number {
  const n = x.length;
  let total = 0;
  for (let i = 0; i < n; i++) {
    for (let j = i + 1; j < n; j++) {
      const d = Math.hypot(x[j] - x[i], y[j] - y[i]);
      const p = pull[i * n + j];
      const off = (p ? d - p.length : Math.max(0, APART - d)) / BOND;
      total += off * off * (p?.strength ?? 1);
    }
  }
  const side = (a: number, b: number, c: number) =>
    (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a]);
  edges.forEach(([a, b], i) => {
    for (const [c, d] of edges.slice(i + 1)) {
      if (a === c || a === d || b === c || b === d) continue;
      if (side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0) total += 5; // crossing bonds
    }
  });
  return total;
}

function stepsAvoiding(links: Set<number>[], from: number, to: number, avoid: number): number {
  const steps = new Map([[from, 0]]);
  for (const [i, n] of steps) {
    if (i === to) return n;
    for (const j of links[i]) if (j !== avoid && !steps.has(j)) steps.set(j, n + 1);
  }
  return 1000;
}

const tooClose = (scene: PartsScene, ids: string[], at: Places) =>
  ids.some((a, i) =>
    ids.slice(i + 1).some((b) => distance(at.get(a)!, at.get(b)!) < 0.9 * BOND && !bondBetween(scene, a, b))
  );

// --- On the screen -----------------------------------------------------------------

export interface Arranged {
  at: Places;
  /** Screen units per layout unit, so everything fits. */
  scale: number;
}

/** Sets the pieces out in rows, using the split that lets them be drawn largest, centred in width × height. */
export function arrange(scene: PartsScene, width: number, height: number, maxScale: number): Arranged {
  const upright = arrangeUpright(scene, width, height, maxScale);
  if (scene.atoms.length < 20) return upright;
  // A long chain gets a quarter turn when that shows it clearly larger.
  const atoms = scene.atoms.map((a) => ({ ...a, x: -a.y, y: a.x }));
  const turned = arrangeUpright({ atoms, bonds: scene.bonds }, width, height, maxScale);
  return turned.scale > upright.scale * 1.15 ? turned : upright;
}

function arrangeUpright(scene: PartsScene, width: number, height: number, maxScale: number): Arranged {
  if (scene.atoms.length === 0 || width <= 0 || height <= 0) return { at: new Map(), scale: maxScale };
  const byId = new Map(scene.atoms.map((a) => [a.id, a]));
  const boxes = pieces(scene).map((ids) => {
    const atoms: SceneAtom[] = ids.map((id) => byId.get(id)!);
    const left = Math.min(...atoms.map((a) => a.x)) - ATOM_RADIUS;
    const top = Math.min(...atoms.map((a) => a.y)) - ATOM_RADIUS;
    return {
      atoms, left, top,
      w: Math.max(...atoms.map((a) => a.x)) + ATOM_RADIUS - left,
      h: Math.max(...atoms.map((a) => a.y)) + ATOM_RADIUS - top,
    };
  });
  type Rows = (typeof boxes)[];
  const rowsFor = (limit: number): Rows => {
    const rows: Rows = [[]];
    let used = 0;
    for (const b of boxes) {
      if (rows[rows.length - 1].length > 0 && used + b.w > limit) {
        rows.push([]);
        used = 0;
      }
      rows[rows.length - 1].push(b);
      used += b.w + PIECE_GAP;
    }
    return rows;
  };
  const rowWidth = (row: typeof boxes) => row.reduce((w, b) => w + b.w, 0) + PIECE_GAP * (row.length - 1);
  const rowHeight = (row: typeof boxes) => Math.max(...row.map((b) => b.h));
  const rowsHeight = (rows: Rows) => rows.reduce((h, r) => h + rowHeight(r), 0) + PIECE_GAP * (rows.length - 1);
  const scaleOf = (rows: Rows) =>
    Math.min(width / Math.max(...rows.map(rowWidth)), height / rowsHeight(rows), maxScale);

  const total = rowWidth(boxes);
  const widest = Math.max(...boxes.map((b) => b.w));
  let rows = rowsFor(Math.max(total, widest) + 1);
  for (let i = 2; i <= boxes.length; i++) {
    const split = rowsFor(Math.max(total / i, widest) + 1);
    if (scaleOf(split) > scaleOf(rows)) rows = split;
  }
  const scale = scaleOf(rows);

  const at: Places = new Map();
  let y = (height / scale - rowsHeight(rows)) / 2;
  for (const row of rows) {
    const h = rowHeight(row);
    let x = (width / scale - rowWidth(row)) / 2;
    for (const b of row) {
      for (const a of b.atoms) at.set(a.id, { x: a.x - b.left + x, y: a.y - b.top + y + (h - b.h) / 2 });
      x += b.w + PIECE_GAP;
    }
    y += h + PIECE_GAP;
  }
  return { at, scale };
}
