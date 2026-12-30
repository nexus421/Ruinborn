"""
The rescue makes sense (E-149): whoever fires aims at a zombie that still stands, nobody of the family is near his line, and nobody stands in somebody
else. Needs numpy, scipy and Pillow. Run it with: python3 -m unittest discover tools/film
"""
import math
import unittest

import shots


def between(a, b):
    return abs((a - b + 180) % 360 - 180)


def heading(p, q):
    return math.degrees(math.atan2(q[1] - p[1], q[0] - p[0]))


class RescueTest(unittest.TestCase):
    moments = [i / 24 for i in range(round((shots.HAND - shots.RESCUE) * 24))]
    family = {w: tuple(shots.at(*place)[:2, 3]) for w, (place, _) in shots.HUDDLE.items()}

    def test_every_shot_is_aimed_at_a_zombie_that_still_stands(self):
        fired = {w: 0 for w in shots.SQUAD}
        for k in self.moments:
            for who in shots.SQUAD:
                if not shots.shots_of(who, k):
                    continue
                fired[who] += 1
                x, y, yaw = shots.soldier_at(who, k)
                off = [between(yaw, heading((x, y), shots.prey_at(i, k)[:2])) for i, p in enumerate(shots.PREY) if k <= p[3] + 0.05]
                self.assertTrue(off and min(off) < 6, f"{who} schießt bei {k:.2f} s auf nichts: {off}")
        self.assertTrue(all(fired.values()), f"{fired}")

    def test_nobody_aims_at_the_family(self):
        for k in self.moments:
            for who in shots.SQUAD:
                x, y, yaw = shots.soldier_at(who, k)
                for name, p in self.family.items():
                    self.assertGreater(between(yaw, heading((x, y), p)), 25, f"{who} zielt bei {k:.2f} s auf {name}")

    def test_every_zombie_falls_to_a_shot_and_before_it_reaches_the_family(self):
        for i, (kind, _, _, hit, _, by) in enumerate(shots.PREY):
            self.assertTrue(any(shots.shots_of(by, hit - d / 24) for d in range(9)), f"{kind} {i} fällt ohne Schuss")
            for k in self.moments:
                near = min(math.dist(shots.prey_at(i, k)[:2], p) for p in self.family.values())
                self.assertGreater(near, 30, f"{kind} {i} ist bei {k:.2f} s schon bei der Familie")

    def test_nobody_stands_in_somebody_else(self):
        for k in self.moments:
            men = [(w, shots.soldier_at(w, k)) for w in shots.SQUAD]
            for n, (w, a) in enumerate(men):
                for v, b in men[n + 1:]:
                    self.assertGreater(math.dist(a[:2], b[:2]), 14, f"{w} und {v} bei {k:.2f} s")
                for i, p in enumerate(shots.PREY):
                    x, y, yaw = shots.prey_at(i, k)
                    # Whoever has fallen lies on his back, his head away from where he looked.
                    body = [0.0] if k < p[3] else [0.0, 12.0, 24.0, 36.0]
                    for s in body:
                        q = (x - math.cos(math.radians(yaw)) * s, y - math.sin(math.radians(yaw)) * s)
                        self.assertGreater(math.dist(a[:2], q), 13, f"{w} steht bei {k:.2f} s in {p[0]} {i}")
            up = [shots.prey_at(i, k) for i, p in enumerate(shots.PREY) if k < p[3]]
            for n, a in enumerate(up):
                for b in up[n + 1:]:
                    self.assertGreater(math.dist(a[:2], b[:2]), 11, f"zwei Zombies ineinander bei {k:.2f} s")


if __name__ == "__main__":
    unittest.main()
