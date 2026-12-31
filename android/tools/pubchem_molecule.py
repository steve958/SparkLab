"""Turns PubChem SDF files into an entry for public/data/advanced.json.

    python pubchem_molecule.py <molecule id> <2d.sdf> <3d.sdf>

Download both files from (record_type=2d and record_type=3d):
https://pubchem.ncbi.nlm.nih.gov/rest/pug/compound/cid/<CID>/record/SDF?record_type=3d

Prints the bond graph (hydrogens included, heavy atoms first), the flat
drawing (coords2d, y down) and the real shape in angstroms (coords3d).
Names and texts are written by hand.
"""
import json
import sys

ORDER = {1: "covalent-single", 2: "covalent-double", 3: "covalent-triple"}


def read(path):
    lines = open(path, encoding="utf-8").read().splitlines()
    atoms, bonds = int(lines[3][:3]), int(lines[3][3:6])
    rows = [l.split() for l in lines[4:4 + atoms]]
    edges = [(*sorted((int(l[:3]) - 1, int(l[3:6]) - 1)), int(l[6:9])) for l in lines[4 + atoms:4 + atoms + bonds]]
    return [r[3] for r in rows], [tuple(map(float, r[:3])) for r in rows], edges


def molecule(flat_path, real_path):
    symbols, flat, edges = read(flat_path)
    symbols3, real, edges3 = read(real_path)
    assert symbols == symbols3 and sorted(edges) == sorted(edges3), "2D and 3D files list the atoms differently"
    heavy = [i for i, s in enumerate(symbols) if s != "H"]
    assert heavy == list(range(len(heavy))), "expected heavy atoms first"
    counts = {s: symbols.count(s) for s in symbols}
    hill = [s for s in ("C", "H") if s in counts] + sorted(s for s in counts if s not in ("C", "H"))
    return {
        "formulaHill": "".join(s + (str(counts[s]) if counts[s] > 1 else "") for s in hill),
        "allowedBondGraph": {
            "nodes": [{"elementId": s} for s in symbols],
            "edges": [{"from": a, "to": b, "type": ORDER[o]} for a, b, o in edges],
        },
        "coords2d": [[round(x, 3), round(-y, 3)] for x, y, _ in flat],
        "coords3d": [[round(c, 3) for c in p] for p in real],
    }


if __name__ == "__main__":
    name, flat_path, real_path = sys.argv[1:]
    print(json.dumps({"moleculeId": name, **molecule(flat_path, real_path)}, ensure_ascii=False))
