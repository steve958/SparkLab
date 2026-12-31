"use client";

import { useState } from "react";
import { useTranslation } from "react-i18next";
import { X } from "lucide-react";
import type { Element, Molecule } from "@/types";
import Molecule3DViewer from "./Molecule3DViewer";

interface Molecule3DModalProps {
  molecules: Molecule[];
  elements: Element[];
  onClose: () => void;
}

/** "View 3D": one molecule, or a row of tabs when a mission has several targets. */
export default function Molecule3DModal({ molecules, elements, onClose }: Molecule3DModalProps) {
  const { t } = useTranslation();
  const [index, setIndex] = useState(0);
  const safeIndex = Math.min(index, molecules.length - 1);
  const activeMolecule = molecules[safeIndex];

  return (
    <div
      className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 p-2 sm:p-4"
      onClick={onClose}
    >
      <div
        className="bg-white rounded-2xl p-3 sm:p-6 max-w-[95vw] sm:max-w-lg w-full max-h-[90vh] overflow-y-auto shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between mb-3 sm:mb-4">
          <h3 className="text-base sm:text-lg font-bold">
            {t("game.view_3d_title")}
          </h3>
          <button
            onClick={onClose}
            className="p-2 rounded-lg hover:bg-slate-100"
            aria-label={t("common.close")}
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Molecule tabs — only render when there's more than
            one to switch between. Single-target missions skip
            the row entirely so the modal stays minimal. */}
        {molecules.length > 1 && (
          <div className="flex flex-wrap gap-1.5 mb-3 justify-center">
            {molecules.map((m, i) => (
              <button
                key={m.moleculeId}
                onClick={() => setIndex(i)}
                className={`px-3 py-1 rounded-full text-xs font-semibold transition-colors ${
                  i === safeIndex
                    ? "bg-sky-600 text-white"
                    : "bg-sky-50 text-sky-700 hover:bg-sky-100"
                }`}
                aria-pressed={i === safeIndex}
              >
                {m.displayName}
              </button>
            ))}
          </div>
        )}

        <div className="flex justify-center">
          <Molecule3DViewer
            // key forces a remount when the tab changes so the
            // 3dmol viewer re-initializes against the new
            // molecule's xyz data instead of trying to update
            // an existing scene in place.
            key={activeMolecule.moleculeId}
            molecule={activeMolecule}
            elements={elements}
            width={Math.min(
              400,
              typeof window !== "undefined"
                ? window.innerWidth - 64
                : 400
            )}
            height={Math.min(
              300,
              typeof window !== "undefined"
                ? Math.max(220, window.innerHeight * 0.45)
                : 300
            )}
          />
        </div>
        <p className="text-center text-sm text-slate-500 mt-3">
          {activeMolecule.displayName}
        </p>
      </div>
    </div>
  );
}
