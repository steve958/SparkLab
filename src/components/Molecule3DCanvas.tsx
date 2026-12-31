"use client";

import { useEffect, useRef } from "react";
import { prefersReducedMotion } from "@/lib/displaySettings";
import type { BondType, Molecule, Element } from "@/types";

interface Molecule3DCanvasProps {
  molecule: Molecule;
  elements: Element[];
  width?: number;
  height?: number;
}

// Ballpark 3D geometries for common molecules (angstroms)
const PRESET_COORDS: Record<string, [number, number, number][]> = {
  water: [
    [0, 0, 0],
    [0.96, 0, 0],
    [-0.24, 0.93, 0],
  ],
  carbon_dioxide: [
    [0, 0, 0],
    [1.16, 0, 0],
    [-1.16, 0, 0],
  ],
  methane: [
    [0, 0, 0],
    [0.63, 0.63, 0.63],
    [0.63, -0.63, -0.63],
    [-0.63, 0.63, -0.63],
    [-0.63, -0.63, 0.63],
  ],
  ammonia: [
    [0, 0, 0],
    [0, 0, 1.01],
    [0.95, 0, -0.33],
    [-0.48, 0.82, -0.33],
  ],
  oxygen_gas: [
    [0, 0, 0],
    [1.21, 0, 0],
  ],
  nitrogen_gas: [
    [0, 0, 0],
    [1.10, 0, 0],
  ],
  hydrogen_gas: [
    [0, 0, 0],
    [0.74, 0, 0],
  ],
  hydrogen_chloride: [
    [0, 0, 0],
    [1.27, 0, 0],
  ],
  sodium_chloride: [
    [0, 0, 0],
    [2.36, 0, 0],
  ],
  chlorine_gas: [
    [0, 0, 0],
    [1.99, 0, 0],
  ],
  // The four below used to fall back to atoms on a 1.8 Å line, which
  // 3Dmol renders as unbonded spheres. The Android viewer mirrors this
  // table (android/engine/.../chem/Molecule3D.kt; Molecule3DTest reads
  // this file to keep the two identical).
  carbon_monoxide: [
    [0, 0, 0],
    [1.13, 0, 0],
  ],
  // H–O–O–H: O–O 1.47 Å, O–H 0.95 Å, H–O–O ≈ 95°, dihedral ≈ 111°.
  hydrogen_peroxide: [
    [-0.08, 0.95, 0],
    [0, 0, 0],
    [1.47, 0, 0],
    [1.55, -0.35, 0.88],
  ],
  // Na–O–H, linear in the gas-phase molecule.
  sodium_hydroxide: [
    [0, 0, 0],
    [1.95, 0, 0],
    [2.92, 0, 0],
  ],
  // Staggered ethane: C–C 1.54 Å, C–H 1.09 Å, tetrahedral angles.
  ethane: [
    [0, 0, 0],
    [1.54, 0, 0],
    [-0.36, 1.03, 0],
    [-0.36, -0.51, 0.89],
    [-0.36, -0.51, -0.89],
    [1.9, 0.51, 0.89],
    [1.9, -1.03, 0],
    [1.9, 0.51, -0.89],
  ],
};

const BOND_ORDER: Record<BondType, number> = {
  ionic: 1,
  "covalent-single": 1,
  "covalent-double": 2,
  "covalent-triple": 3,
};

// eslint-disable-next-line @typescript-eslint/no-explicit-any
type Viewer3D = any;

export default function Molecule3DCanvas({
  molecule,
  width = 400,
  height = 300,
}: Molecule3DCanvasProps) {
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;

    let destroyed = false;
    let viewer: Viewer3D | null = null;

    async function init() {
      const mod = await import("3dmol");
      if (destroyed) return;

      const createViewer =
        mod.createViewer ||
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
        ((mod as unknown as Record<string, any>).default?.createViewer);

      if (typeof createViewer !== "function") {
        console.error("3Dmol createViewer not found");
        return;
      }

      viewer = createViewer(container, { backgroundColor: "white" });
      if (!viewer || destroyed) return;

      const coords = molecule.coords3d ?? PRESET_COORDS[molecule.moleculeId];
      const { nodes, edges } = molecule.allowedBondGraph;
      const positions = nodes.map((_, i) => {
        const [x, y, z] = coords?.[i] ?? [i * 1.8, 0, 0];
        return { x, y, z };
      });

      // Bonds come from the bond graph, so O₂ shows two sticks and N₂
      // three. (Loading as XYZ made 3Dmol guess bonds from distances and
      // draw every one as a single stick.)
      const covalent = edges.filter((e) => e.type !== "ionic");
      viewer.addModel().addAtoms(
        nodes.map((node, i) => {
          const own = covalent.filter((e) => e.from === i || e.to === i);
          return {
            elem: node.elementId,
            serial: i,
            ...positions[i],
            bonds: own.map((e) => (e.from === i ? e.to : e.from)),
            bondOrder: own.map((e) => BOND_ORDER[e.type]),
          };
        })
      );

      // Ball-and-stick with element colors; balls small enough to show the bonds
      viewer.setStyle({}, { stick: { radius: 0.15 }, sphere: { scale: 0.22 } });

      // Ionic bonds share no electrons: dashed purple, as on the 2D canvas.
      for (const e of edges) {
        if (e.type !== "ionic") continue;
        viewer.addCylinder({
          start: positions[e.from],
          end: positions[e.to],
          radius: 0.07,
          color: "#7c3aed",
          dashed: true,
          dashLength: 0.18,
          gapLength: 0.12,
        });
      }

      // In a straight molecule 3Dmol stacks the sticks of a double bond along
      // the line of sight, where the spin never shows them. Tip those upright
      // (O₂, CO₂); triple bonds already lie the right way.
      const tipped =
        positions.every((p) => p.y === 0 && p.z === 0) &&
        edges.some((e) => e.type === "covalent-double");
      if (tipped) viewer.rotate(90, "x");
      // The spin turns about the model's own axes; this one is vertical on screen.
      const spinAxis = tipped ? "z" : "y";

      viewer.zoomTo();
      // zoomTo leaves small molecules tiny; large ones already fill the view.
      viewer.zoom(nodes.length <= 10 ? 1.8 : nodes.length <= 30 ? 1.3 : 1);
      viewer.render();

      // Default spin about the vertical axis so the player sees the 3D shape
      // without having to click-drag to rotate it. Skipped for
      // reduced-motion users — they get the same static
      // ball-and-stick render desktop chemistry textbooks use.
      // The 3dmol API is `spin(axis, speed)`; speed is a multiplier
      // of the default rate, 0.5 is a gentle slow turn that lets
      // the geometry register without feeling busy. Wrapped in try
      // so an older bundle without the spin method just no-ops.
      // OS preference or the in-app Reduced Motion setting.
      const reduceMotion = prefersReducedMotion();
      if (!reduceMotion && typeof viewer.spin === "function") {
        try {
          viewer.spin(spinAxis, 0.5);
        } catch {
          // Older 3dmol versions might not support the speed arg.
          try {
            viewer.spin(spinAxis);
          } catch {
            // No spin available — fall back to the static render.
          }
        }
      }
    }

    init();

    return () => {
      destroyed = true;
      if (viewer) {
        // Stop auto-rotation before tearing the viewer down so the
        // RAF loop the spin runs on doesn't try to render against a
        // destroyed canvas.
        if (typeof viewer.spin === "function") {
          try {
            viewer.spin(false);
          } catch {
            // ignore — viewer may already be torn down
          }
        }
        viewer.removeAllModels();
        viewer.removeAllLabels();
        viewer.removeAllSurfaces();
        if (typeof viewer.destroy === "function") {
          viewer.destroy();
        }
      }
      if (container) container.innerHTML = "";
    };
  }, [molecule]);

  return (
    <div
      ref={containerRef}
      style={{ width, height, position: "relative" }}
      className="rounded-xl overflow-hidden border border-slate-200 bg-white"
    />
  );
}
