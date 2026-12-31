"""
Writes the fortress of the game for fortress.py. Runs with the Python of the system, the models need Pillow and scipy:
  python3 export.py            -> ~/.cache/ruinborn-film/fortress.npz
"""
import sys
from pathlib import Path

import numpy as np

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
import frame  # noqa: E402,F401  (it knows where the models are)
import iso3d  # noqa: E402
import sets  # noqa: E402

OUT = Path.home() / ".cache/ruinborn-film/fortress.npz"


def rows(sc):
    return np.concatenate([np.array(sc.tris, np.float32).reshape(-1, 32), *getattr(sc, "blocks", ())]).astype(np.float32), \
        np.concatenate([np.array(sc.things, np.float32).reshape(-1, 18), *sc.many]).astype(np.float32)


def main():
    base, things = rows(sets.base())
    left, _ = rows(sets.leaf())
    right, _ = rows(sets.leaf(True))
    layout, stage = sets.data()
    t = sets.TILE
    lamps = [(q["x"] * t, q["y"] * t, q["z"] / 0.866, bool(q["wall"]), q["dx"]) for q in stage["lamps"]]
    hq = next(p for p in layout["plots"] if p["plot"] == "HQ")
    mills = [((p["x"] + 1.0) * t, (p["y"] + 0.8) * t, 150.0) for p in layout["plots"] if p["plot"] in ("R3", "R7", "R10")]
    import gates
    np.savez(OUT, base=base, things=things, left=left, right=right, materials=np.array(iso3d.MATERIALS), kinds=np.array(sorted(iso3d.MESHES, key=iso3d.MESHES.get)), gate=np.array(sets.GATE), tile=t,
             lamps=np.array(lamps, float), fires=np.array([(q["x"] * t, q["y"] * t, 34.0) for q in stage["fires"]], float), hq=np.array(((hq["x"] + 1.5) * t, (hq["y"] + 3.3) * t, 60.0)), smoke=np.array(mills),
             guards=np.array([(g["x"] * t, g["y"] * t, g["z"] / 0.866, {"se": 0, "sw": 90, "nw": 180, "ne": 270}[g["dir"]]) for g in stage["guards"]], float), half=float(gates.GATES[f"fort{sets.STAGE}"][1]))
    print(OUT, len(base), "Dreiecke", len(things), "Dinge")


if __name__ == "__main__":
    main()
