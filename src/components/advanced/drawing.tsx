import type { BondType, Element, SceneBond } from "@/types";
import { isGroup, sticks } from "@/engine/partsBuilder";
import { ATOM_RADIUS, type Point } from "@/engine/partsLayout";

// SVG pieces shared by the bench and the tray, in layout units.

/** Blocks such as "Phytyl", which stand for many atoms, have no element colour. */
const GROUP_COLOR = "#475569";

export const elementColor = (elements: Element[], symbol: string) =>
  elements.find((e) => e.symbol === symbol)?.colorToken ?? GROUP_COLOR;

/** White, or dark on light colours such as sulfur's yellow. */
function inkOn(color: string): string {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(color.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b > 0.4 ? "#1e293b" : "#ffffff";
}

/** An atom with its hydrogens written in: "CH₃". */
export function AtomDrawing({ label, color, tag, selected }: { label: string; color: string; tag?: string; selected?: boolean }) {
  const r = ATOM_RADIUS;
  if (isGroup(label)) {
    return (
      <g>
        <rect
          x={-1.55 * r} y={-0.75 * r} width={3.1 * r} height={1.5 * r} rx={0.75 * r}
          fill={color} stroke={selected ? "#f59e0b" : "none"} strokeWidth={4}
        />
        <Text size={0.75 * r} fill="#ffffff">{label}</Text>
      </g>
    );
  }
  return (
    <g>
      {selected && <circle r={r + 5} fill="none" stroke="#f59e0b" strokeWidth={4} />}
      <circle r={r} fill={color} stroke="#0f172a" strokeOpacity={0.5} strokeWidth={1.5} />
      <ellipse cx={-0.28 * r} cy={-0.38 * r} rx={0.45 * r} ry={0.32 * r} fill="#ffffff" opacity={0.22} />
      <Text size={r * (label.length === 1 ? 1 : label.length === 2 ? 0.8 : 0.68)} fill={inkOn(color)}>{label}</Text>
      {tag && (
        <g transform={`translate(${-0.8 * r} ${-0.8 * r})`}>
          <circle r={10} fill="#ffffff" stroke="#1e293b" strokeWidth={1.5} />
          <Text size={12} fill="#1e293b">{tag}</Text>
        </g>
      )}
    </g>
  );
}

function Text({ size, fill, children }: { size: number; fill: string; children: string }) {
  return (
    <text
      fontSize={size} fontWeight={700} fill={fill} textAnchor="middle" dominantBaseline="central"
      fontFamily="system-ui, -apple-system, sans-serif" className="select-none pointer-events-none"
    >
      {children}
    </text>
  );
}

/** One, two or three sticks in the colours of their atoms; dashed purple where a nitrogen lends its electrons. */
export function BondDrawing({ from, to, type, colors, selected }: { from: Point; to: Point; type: BondType; colors: [string, string]; selected?: boolean }) {
  const length = Math.hypot(to.x - from.x, to.y - from.y) || 1;
  const across = { x: -(to.y - from.y) / length, y: (to.x - from.x) / length };
  const line = (key: string, a: Point, b: Point, width: number, stroke: string, extra = {}) => (
    <line key={key} x1={a.x} y1={a.y} x2={b.x} y2={b.y} stroke={stroke} strokeWidth={width} strokeLinecap="round" {...extra} />
  );
  const count = sticks(type);
  const middle = { x: (from.x + to.x) / 2, y: (from.y + to.y) / 2 };
  return (
    <g style={{ pointerEvents: "none" }}>
      {selected && line("glow", from, to, 20, "#f59e0b", { opacity: 0.45 })}
      {count === 0 && line("lent", from, to, 4, "#7c3aed", { strokeDasharray: "9 7" })}
      {Array.from({ length: count }, (_, i) => {
        const off = (i - (count - 1) / 2) * 7;
        const shift = (p: Point) => ({ x: p.x + across.x * off, y: p.y + across.y * off });
        const width = count === 1 ? 6 : 3.5;
        return (
          <g key={i}>
            {line("rim", shift(from), shift(to), width + 2, "#0f172a")}
            {line("a", shift(from), shift(middle), width, colors[0], { strokeLinecap: "butt" })}
            {line("b", shift(middle), shift(to), width, colors[1], { strokeLinecap: "butt" })}
          </g>
        );
      })}
    </g>
  );
}

export const bondColors = (elements: Element[], bond: SceneBond, symbolOf: (id: string) => string): [string, string] => [
  elementColor(elements, symbolOf(bond.atomAId)),
  elementColor(elements, symbolOf(bond.atomBId)),
];
