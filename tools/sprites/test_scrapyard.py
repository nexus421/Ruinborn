"""Nobody works under a hanging load or inside of the scrap (E-149). Run it with: python3 -m unittest discover tools/sprites"""
import re
import unittest
from pathlib import Path

import numpy as np

import scrapyard
import world
from iso3d import TILE

APP = Path(__file__).resolve().parent.parent.parent / "core/src/main/kotlin/bayern/kickner/ruinborn/client/render/FieldWork.kt"
PLACE = np.array([float(v) for v in re.search(r"SCRAP\(UnitAction\.WORK, ([\d.]+)f, ([\d.]+)f", APP.read_text()).groups()]) * TILE


class ScrapyardTest(unittest.TestCase):
    def test_the_grab_hangs_over_the_heap_and_not_over_the_worker(self):
        hung, grab = [], scrapyard.grab

        def note(sc, x, y, z, r):
            hung.append((sc.xf([(x, y, z)])[0], r))
            return grab(sc, x, y, z, r)
        scrapyard.grab = note
        try:
            world.field("steel")(3)
        finally:
            scrapyard.grab = grab
        (at, r), = hung
        self.assertGreater(np.linalg.norm(at[:2] - PLACE), r + 12)
        self.assertLess(np.linalg.norm(at[:2] - np.array(scrapyard.HEAP[:2]) * TILE), scrapyard.HEAP[2] * TILE, "daneben")
        self.assertGreater(at[2] - 1.5 * r, 28, "er stößt in den Haufen")

    def test_the_worker_stands_beside_the_scrap(self):
        for step in (1, 2, 3):
            sc = world.field("steel")(step)
            corners = np.array([t[:9] for t in sc.tris]).reshape(-1, 3)
            corners = corners[(corners[:, 2] > 5) & (corners[:, 2] < 34)]
            self.assertGreater(np.linalg.norm(corners[:, :2] - PLACE, axis=1).min(), 3, f"Stufe {step}")


if __name__ == "__main__":
    unittest.main()
