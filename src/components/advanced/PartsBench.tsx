"use client";

import { useCallback, useEffect, useMemo, useRef, useState, type PointerEvent } from "react";
import { useTranslation } from "react-i18next";
import { Maximize2 } from "lucide-react";
import { bondsOf, label, type PartsScene } from "@/engine/partsBuilder";
import { arrange, ATOM_RADIUS, type Point } from "@/engine/partsLayout";
import { prefersReducedMotion } from "@/lib/displaySettings";
import type { Element } from "@/types";
import { AtomDrawing, BondDrawing, bondColors, elementColor } from "./drawing";

interface PartsBenchProps {
  scene: PartsScene;
  elements: Element[];
  selectedAtomId: string | null;
  selectedBondId: string | null;
  onJoin: (from: string, to: string) => void;
  onAtomTap: (id: string) => void;
  onBondTap: (id: string) => void;
  onBackgroundTap: () => void;
}

/** Room at the rim, so a selected atom's ring isn't cut off. */
const MARGIN = 16;
const MAX_ZOOM = 4;

interface View {
  zoom: number;
  x: number;
  y: number;
}
const WHOLE: View = { zoom: 1, x: 0, y: 0 };

/**
 * The bench of an advanced mission. Pieces arrange themselves and always
 * fit: slide from one atom to another to join them, or click both. Clicking
 * a bond selects it. The mouse wheel or two fingers zoom in on large
 * molecules, and dragging empty space then moves the view.
 */
export default function PartsBench({
  scene, elements, selectedAtomId, selectedBondId, onJoin, onAtomTap, onBondTap, onBackgroundTap,
}: PartsBenchProps) {
  const { t } = useTranslation();
  const svgRef = useRef<SVGSVGElement>(null);
  const [size, setSize] = useState({ w: 0, h: 0 });
  useEffect(() => {
    const svg = svgRef.current;
    if (!svg) return;
    const observer = new ResizeObserver(([entry]) =>
      setSize({ w: entry.contentRect.width, h: entry.contentRect.height })
    );
    observer.observe(svg);
    return () => observer.disconnect();
  }, []);

  const target = useMemo(() => {
    const { at, scale } = arrange(scene, size.w - 2 * MARGIN, size.h - 2 * MARGIN, 1.35);
    return {
      scale,
      at: new Map([...at].map(([id, p]) => [id, { x: p.x * scale + MARGIN, y: p.y * scale + MARGIN }])),
    };
  }, [scene, size]);
  const { at, scale } = useGliding(target, size.h + 40);

  // The player's own zoom, on top of the automatic fit.
  const [view, setView] = useState<View>(WHOLE);
  const look = useCallback(
    (change: (v: View) => View) =>
      setView((v) => {
        const next = change(v);
        const zoom = Math.min(MAX_ZOOM, Math.max(1, next.zoom));
        const keep = (p: number, room: number) => Math.min(0, Math.max(room * (1 - zoom), p));
        return { zoom, x: keep(next.x, size.w), y: keep(next.y, size.h) };
      }),
    [size]
  );
  const zoomAt = useCallback(
    (p: Point, factor: number) =>
      look((v) => {
        const zoom = Math.min(MAX_ZOOM, Math.max(1, v.zoom * factor));
        return { zoom, x: p.x - ((p.x - v.x) * zoom) / v.zoom, y: p.y - ((p.y - v.y) * zoom) / v.zoom };
      }),
    [look]
  );
  useEffect(() => {
    // React's onWheel is passive, so it can't stop the page from scrolling.
    const svg = svgRef.current;
    if (!svg) return;
    const onWheel = (e: WheelEvent) => {
      e.preventDefault();
      const box = svg.getBoundingClientRect();
      zoomAt({ x: e.clientX - box.left, y: e.clientY - box.top }, Math.exp(-e.deltaY * 0.0015));
    };
    svg.addEventListener("wheel", onWheel, { passive: false });
    return () => svg.removeEventListener("wheel", onWheel);
  }, [zoomAt]);

  // --- Pointers ---------------------------------------------------------------
  const pointers = useRef(new Map<number, Point>());
  const press = useRef<{ start: Point; atom: string | null; moved: boolean; pinched: boolean } | null>(null);
  const [slide, setSlide] = useState<{ from: string; to: Point } | null>(null);

  const screenPoint = (e: PointerEvent): Point => {
    const box = svgRef.current!.getBoundingClientRect();
    return { x: e.clientX - box.left, y: e.clientY - box.top };
  };
  const onBench = (p: Point): Point => ({ x: (p.x - view.x) / view.zoom, y: (p.y - view.y) / view.zoom });

  const nearest = <T,>(items: T[], where: (item: T) => Point | undefined, p: Point, reach: number): T | null => {
    let best: T | null = null;
    let bestDistance = reach;
    for (const item of items) {
      const q = where(item);
      const d = q ? Math.hypot(q.x - p.x, q.y - p.y) : Infinity;
      if (d <= bestDistance) {
        best = item;
        bestDistance = d;
      }
    }
    return best;
  };
  const atomAt = (p: Point) =>
    nearest(scene.atoms, (a) => target.at.get(a.id), p, Math.max(ATOM_RADIUS * target.scale + 8 / view.zoom, 22 / view.zoom))?.id ?? null;
  const bondAt = (p: Point) =>
    nearest(
      scene.bonds,
      (b) => {
        const u = target.at.get(b.atomAId);
        const v = target.at.get(b.atomBId);
        return u && v && { x: (u.x + v.x) / 2, y: (u.y + v.y) / 2 };
      },
      p,
      Math.max(14 * target.scale, 9 / view.zoom)
    )?.id ?? null;

  const onPointerDown = (e: PointerEvent) => {
    if (e.pointerType === "mouse" && e.button !== 0) return;
    svgRef.current?.setPointerCapture(e.pointerId);
    const p = screenPoint(e);
    pointers.current.set(e.pointerId, p);
    if (pointers.current.size === 1) {
      press.current = { start: p, atom: atomAt(onBench(p)), moved: false, pinched: false };
    } else if (press.current) {
      press.current.pinched = true;
      setSlide(null);
    }
  };

  const onPointerMove = (e: PointerEvent) => {
    const before = pointers.current.get(e.pointerId);
    const now = press.current;
    if (!before || !now) return;
    const p = screenPoint(e);
    if (now.pinched) {
      const other = [...pointers.current].find(([id]) => id !== e.pointerId)?.[1];
      if (other) {
        const spread = (q: Point) => Math.max(1, Math.hypot(q.x - other.x, q.y - other.y));
        zoomAt({ x: (p.x + other.x) / 2, y: (p.y + other.y) / 2 }, spread(p) / spread(before));
        look((v) => ({ ...v, x: v.x + (p.x - before.x) / 2, y: v.y + (p.y - before.y) / 2 }));
      }
    } else {
      if (Math.hypot(p.x - now.start.x, p.y - now.start.y) > 6) now.moved = true;
      if (now.moved && now.atom) setSlide({ from: now.atom, to: onBench(p) });
      else if (now.moved) look((v) => ({ ...v, x: v.x + p.x - before.x, y: v.y + p.y - before.y }));
    }
    pointers.current.set(e.pointerId, p);
  };

  const onPointerEnd = (e: PointerEvent) => {
    if (!pointers.current.delete(e.pointerId)) return;
    if (pointers.current.size > 0) return;
    const done = press.current;
    press.current = null;
    setSlide(null);
    if (!done || done.pinched || e.type === "pointercancel") return;
    const end = screenPoint(e);
    const p = onBench(end);
    if (done.moved || Math.hypot(end.x - done.start.x, end.y - done.start.y) > 6) {
      const to = atomAt(p);
      if (done.atom && to && to !== done.atom) onJoin(done.atom, to);
      return;
    }
    // Atoms sit close together, so the middle of a bond gets its own target, ahead of them.
    const bond = bondAt(p);
    if (bond) onBondTap(bond);
    else if (done.atom) onAtomTap(done.atom);
    else onBackgroundTap();
  };

  const place = (id: string): Point => {
    const p = at.get(id) ?? { x: size.w / 2, y: size.h + 40 };
    return { x: p.x / scale, y: p.y / scale };
  };
  const symbolOf = (id: string) => scene.atoms.find((a) => a.id === id)?.elementId ?? "";
  const from = slide && place(slide.from);

  return (
    // select-none: Safari would select an atom's letters and then drag that text instead of joining.
    <div className="absolute inset-0 select-none">
      <svg
        ref={svgRef}
        className="w-full h-full touch-none"
        data-testid="parts-bench"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerEnd}
        onPointerCancel={onPointerEnd}
      >
        <g transform={`translate(${view.x} ${view.y}) scale(${view.zoom * scale})`}>
          {slide && from && (
            <line
              x1={from.x} y1={from.y} x2={slide.to.x / scale} y2={slide.to.y / scale}
              stroke="#f59e0b" strokeWidth={14} strokeLinecap="round" opacity={0.75}
            />
          )}
          {scene.bonds.map((b) => (
            <BondDrawing
              key={b.id} from={place(b.atomAId)} to={place(b.atomBId)} type={b.bondType}
              colors={bondColors(elements, b, symbolOf)} selected={b.id === selectedBondId}
            />
          ))}
          {scene.atoms.map((a) => {
            const p = place(a.id);
            const text = label(scene, a.id);
            return (
              <g
                key={a.id}
                transform={`translate(${p.x} ${p.y})`}
                className="cursor-pointer focus:outline-none [&:focus-visible>circle]:opacity-100"
                role="button"
                tabIndex={0}
                aria-pressed={a.id === selectedAtomId}
                aria-label={t("parts.atom_aria", { atom: a.tag ? `${text} ${a.tag}` : text, bonds: bondsOf(scene, a.id).length })}
                onKeyDown={(e) => {
                  if (e.key !== "Enter" && e.key !== " ") return;
                  e.preventDefault();
                  onAtomTap(a.id);
                }}
              >
                <circle r={ATOM_RADIUS + 9} fill="none" stroke="#0369a1" strokeWidth={4} opacity={0} />
                <AtomDrawing
                  label={text} color={elementColor(elements, a.elementId)} tag={a.tag}
                  selected={a.id === selectedAtomId || a.id === slide?.from}
                />
              </g>
            );
          })}
        </g>
      </svg>
      {view.zoom > 1.02 && (
        <button
          onClick={() => setView(WHOLE)}
          className="absolute bottom-2 right-2 p-3 rounded-full bg-white shadow-md border border-slate-200 text-slate-700 hover:bg-slate-50 touch-target"
          aria-label={t("parts.fit")}
          title={t("parts.fit")}
        >
          <Maximize2 className="w-5 h-5" />
        </button>
      )}
    </div>
  );
}

interface Placement {
  at: Map<string, Point>;
  scale: number;
}

/** Moves atoms smoothly to where they belong; new ones slide in from below. With reduced motion they appear in place. */
function useGliding(target: Placement, entryY: number): Placement {
  const [shown, setShown] = useState<Placement>(target);
  const latest = useRef(shown);
  useEffect(() => {
    const start = latest.current;
    const instant = prefersReducedMotion() || start.at.size === 0;
    const began = performance.now();
    let frame = requestAnimationFrame(function step(now) {
      const t = instant ? 1 : Math.min(1, Math.max(0, now - began) / 260);
      const ease = 1 - (1 - t) ** 3;
      const mix = (a: number, b: number) => a + (b - a) * ease;
      const next: Placement = {
        scale: mix(start.scale, target.scale),
        at: new Map(
          [...target.at].map(([id, to]) => {
            const from = start.at.get(id) ?? { x: to.x, y: entryY };
            return [id, { x: mix(from.x, to.x), y: mix(from.y, to.y) }];
          })
        ),
      };
      latest.current = next;
      setShown(next);
      if (t < 1) frame = requestAnimationFrame(step);
    });
    return () => cancelAnimationFrame(frame);
  }, [target, entryY]);
  return shown;
}
