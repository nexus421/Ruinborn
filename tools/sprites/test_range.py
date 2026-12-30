"""
Whoever practises at the shooting range hits a target and nothing else (E-149): the line from the muzzle goes through the model of every stage.
Run it with: python3 -m unittest discover tools/sprites
"""
import json
import unittest
from pathlib import Path

import numpy as np

import models
import stages
from iso3d import TILE, Scene, live

LAYOUT = json.loads((Path(__file__).resolve().parent.parent.parent / "assets" / "base_layout.json").read_text())
PLOT = next(p for p in LAYOUT["plots"] if p["plot"] == "SCHIESSSTAND")
YAW = dict(se=0, sw=90, nw=180, ne=270)
STAGES = range(1, len(stages.TROOP_STEPS) + 1)


def muzzle(yaw):
    """Where the flash of a shooter is, from the point he stands on."""
    found, flame = [], Scene.flame

    def note(self, x, y, z, height, *a, **k):
        found.append(self.xf([(x, y, z)])[0])
        return flame(self, x, y, z, height, *a, **k)
    Scene.flame = note
    try:
        for f in range(3):
            models.unit_scene("shooter", 1.0, "attack", f, 3, yaw)
    finally:
        Scene.flame = flame
    return found[0]


def shooters():
    """Muzzle and direction of everybody who practises, in the units of the model."""
    for unit, x, y, look in LAYOUT["standing"]:
        if unit == "shooter":
            at = np.array([(x - PLOT["x"]) * TILE, (y - PLOT["y"]) * TILE, 0]) + muzzle(YAW[look])
            yield at, np.array([np.cos(np.radians(YAW[look])), np.sin(np.radians(YAW[look])), 0]).round()


def first_hit(sc, at, d):
    """Distance to the first surface on the line, None = nothing there. Bags and barrels are meshes, for them their ball counts."""
    tris = np.array([t[:9] for t in sc.tris]).reshape(-1, 3, 3)
    a, e1, e2 = tris[:, 0], tris[:, 1] - tris[:, 0], tris[:, 2] - tris[:, 0]
    p = np.cross(d, e2)
    det = (e1 * p).sum(1)
    ok = np.abs(det) > 1e-9
    inv = np.where(ok, 1 / np.where(ok, det, 1), 0)
    s = at - a
    u = (s * p).sum(1) * inv
    q = np.cross(s, e1)
    v = (q @ d) * inv
    far = (e2 * q).sum(1) * inv
    hits = [float(f) for f in far[ok & (u >= 0) & (v >= 0) & (u + v <= 1) & (far > 0)]]
    for t in sc.things:
        m, c = np.array(t[2:11]).reshape(3, 3), np.array(t[11:14])
        along = (c - at) @ d
        if along > 0 and np.linalg.norm(c - at - along * d) < np.linalg.norm(m, axis=0).max() / 2:
            hits.append(float(along))
    return min(hits, default=None)


class RangeTest(unittest.TestCase):
    def test_every_shot_hits_a_target_of_its_own(self):
        lines = list(shooters())
        self.assertEqual(2, len(lines))
        for s in STAGES:
            with live("flag", "smoke", "fire"):
                sc = stages.shooting_range(s)
            targets = [np.array(p) for kind, p, *_ in sc.marks if kind == "target"]
            hit = []
            for at, d in lines:
                with self.subTest(stage=s, y=round(float(at[1] / TILE), 2)):
                    far = first_hit(sc, at, d)
                    self.assertIsNotNone(far, "der Schuss geht ins Leere")
                    end = at + d * far
                    near = [i for i, p in enumerate(targets) if np.linalg.norm(p - end) < 7]
                    self.assertTrue(near, f"trifft bei {(end / TILE).round(2)} etwas anderes, Scheiben: {[(p / TILE).round(2).tolist() for p in targets]}")
                    self.assertGreater(far, TILE, "die Scheibe steht direkt vor dem Lauf")
                    hit += near
            self.assertEqual(len(hit), len(set(hit)), f"Stufe {s}: zwei schießen auf dieselbe Scheibe")


if __name__ == "__main__":
    unittest.main()
