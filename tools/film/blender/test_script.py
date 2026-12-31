"""
The rescue makes sense (E-149): whoever fires aims at an undead that still stands, nobody of the family is near his line, and nobody stands in somebody else.
Run it with: python3 -m unittest discover tools/film/blender
"""
import math
import sys
import types
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
try:
    import mathutils  # noqa: F401
except ImportError:                                               # outside of Blender only the numbers are needed
    for name in ("bpy", "bmesh", "mathutils", "mathutils.bvhtree"):
        sys.modules.setdefault(name, types.SimpleNamespace(Vector=None, Matrix=None, BVHTree=None, Euler=None))
import script as F  # noqa: E402


class RescueTest(unittest.TestCase):
    moments = [i / F.FPS for i in range(round(F.SPAN * F.FPS))]

    def test_every_shot_is_aimed_at_an_undead_that_still_stands(self):
        fired = dict.fromkeys(F.SQUAD, 0)
        for k in self.moments:
            for who in F.SQUAD:
                if F.fires(who, k):
                    fired[who] += 1
                    x, y, turn = F.soldier_at(who, k)
                    off = [abs(F.apart(turn, F.heading((x, y), F.prey_at(i, k)[:2]))) for i, p in enumerate(F.PREY) if k <= p[2] + 0.05]
                    self.assertTrue(off and min(off) < 6, f"{who} schießt bei {k:.2f} s auf nichts: {off}")
        self.assertTrue(all(fired.values()), f"{fired}")

    def test_nobody_aims_at_the_family(self):
        for k in self.moments:
            for who in F.SQUAD:
                x, y, turn = F.soldier_at(who, k)
                for name, p in F.FAMILY.items():                                      # how far the line of the barrel passes them
                    off = abs(F.apart(turn, F.heading((x, y), p)))
                    self.assertTrue(off > 90 or math.dist((x, y), p[:2]) * math.sin(math.radians(off)) > 1.1, f"{who} zielt bei {k:.2f} s fast auf {name}")

    def test_nobody_shoots_through_another_soldier(self):
        for k in self.moments:
            for who in F.SQUAD:
                if F.fires(who, k):
                    x, y, turn = F.soldier_at(who, k)
                    for other in F.SQUAD:
                        if other != who:
                            u, v, _ = F.soldier_at(other, k)
                            d = math.dist((x, y), (u, v))
                            off = abs(F.apart(turn, F.heading((x, y), (u, v))))
                            self.assertTrue(off > 90 or d * math.sin(math.radians(off)) > 0.5, f"{who} schießt bei {k:.2f} s auf {other}")

    def test_every_undead_falls_to_a_shot_and_before_it_reaches_the_family(self):
        for i, (who, _, hit, _, by) in enumerate(F.PREY):
            self.assertTrue(any(F.fires(by, hit - d / 24) for d in range(9)), f"{who} fällt ohne Schuss")
            for k in self.moments:
                near = min(math.dist(F.prey_at(i, k)[:2], p[:2]) for p in F.FAMILY.values())
                self.assertGreater(near, 1.2, f"{who} ist bei {k:.2f} s schon bei der Familie")

    def test_nobody_stands_in_somebody_else(self):
        for k in self.moments:
            men = [(w, F.soldier_at(w, k)) for w in F.SQUAD]
            for n, (w, a) in enumerate(men):
                for v, b in men[n + 1:]:
                    self.assertGreater(math.dist(a[:2], b[:2]), 0.75, f"{w} und {v} bei {k:.2f} s")
                for i, p in enumerate(F.PREY):
                    x, y, turn = F.prey_at(i, k)
                    # Whoever has fallen lies on his back, his head away from where he looked.
                    for s in [0.0] if k < p[2] else [0.0, 0.45, 0.9, 1.35, 1.75]:
                        q = (x - math.sin(math.radians(turn)) * s, y + math.cos(math.radians(turn)) * s)
                        self.assertGreater(math.dist(a[:2], q), 0.6, f"{w} steht bei {k:.2f} s in {p[0]}")
            up = [(p[0], F.prey_at(i, k)) for i, p in enumerate(F.PREY) if k < p[2]]
            for n, (v, a) in enumerate(up):
                for w, b in up[n + 1:]:
                    self.assertGreater(math.dist(a[:2], b[:2]), 0.6, f"{v} und {w} ineinander bei {k:.2f} s")

    def test_whoever_has_fallen_does_not_lie_in_somebody_else(self):
        bodies = []
        for i, p in enumerate(F.PREY):
            x, y, turn = F.prey_at(i, 9)
            bodies.append((p[0], [(x - math.sin(math.radians(turn)) * s, y + math.cos(math.radians(turn)) * s) for s in (0.0, 0.45, 0.9, 1.35, 1.75)]))
        for n, (v, a) in enumerate(bodies):
            for w, b in bodies[n + 1:]:
                self.assertGreater(min(math.dist(p, q) for p in a for q in b), 0.42, f"{v} liegt in {w}")


def lying(x, y, turn):
    """Points along somebody who has fallen on his back, his head away from where he looked."""
    return [(x - math.sin(math.radians(turn)) * s, y + math.cos(math.radians(turn)) * s) for s in (0.0, 0.45, 0.9, 1.35, 1.75)]


def moments(name):
    return [n / F.FPS - F.BEGIN[name] for n in F.pictures(name)]


class CameraTest(unittest.TestCase):
    def test_every_picture_belongs_to_a_shot_or_is_black(self):
        self.assertEqual(F.FRAMES, 773)
        seen = [n for name, *_ in F.SHOTS for n in F.pictures(name)]
        self.assertEqual(len(seen), len(set(seen)))
        black = sorted(set(range(F.FRAMES)) - set(seen))
        self.assertTrue(all(13.9 <= n / F.FPS < 14.3 or 21.5 <= n / F.FPS < 21.8 for n in black), black)

    def test_the_camera_never_stands_in_somebody(self):
        for k in moments("rescue"):
            eye = F.camera("rescue", k)[0]
            people = [F.soldier_at(w, k)[:2] for w in F.SQUAD] + [F.prey_at(i, k)[:2] for i, p in enumerate(F.PREY) if k < p[2] + 0.5] + [p[:2] for p in F.FAMILY.values()]
            self.assertGreater(min(math.dist(eye[:2], p) for p in people), 0.7, f"Rettung bei {k:.2f} s")
        for k in moments("hand"):
            eye = F.camera("hand", k)[0]
            self.assertGreater(min(math.dist(eye[:2], p[:2]) for p in F.STAND.values()), 1.0, f"Hand bei {k:.2f} s")
            lie = [(*q, 0.15) for i in range(len(F.PREY)) for q in lying(*F.prey_at(i, 9))]                    # it goes over the fallen
            self.assertGreater(min(math.dist(eye, p) for p in lie), 0.9, f"Hand bei {k:.2f} s")
        for k in moments("home"):
            eye = F.camera("home", k)[0]
            self.assertGreater(min(math.dist(eye[:2], F.group_at(w, k)[:2]) for w in F.GROUP), 1.5, f"Heimkehr bei {k:.2f} s")
        for k in moments("crash"):
            eye = F.camera("crash", k)[0]
            x, y, *_ = F.drive("crash", k)
            self.assertGreater(math.dist(eye[:2], (x, y)), 4.0, f"Unfall bei {k:.2f} s")
            self.assertGreater(math.dist(eye[:2], F.TREE), 1.0)

    def test_no_picture_is_blurred_across_a_cut(self):
        for name, cuts in (("family", F.FAMILY_CUTS), ("rescue", F.CUTS)):
            for k in moments(name):
                end = F.shutter(name, k)
                self.assertTrue(k < end <= k + 0.5 / F.FPS + 1e-9)
                self.assertFalse(any(k < c <= end for c in cuts), f"{name} bei {k:.3f} s")

    def test_the_camera_shows_whom_the_shot_is_about(self):
        def off(shot, k, p):
            eye, to, lens, *_ = F.camera(shot, k)
            a = math.atan2(p[0] - eye[0], p[1] - eye[1]) - math.atan2(to[0] - eye[0], to[1] - eye[1])
            return abs(math.degrees((a + math.pi) % (2 * math.pi) - math.pi)) / math.degrees(math.atan(9 / lens))
        for shot, k, points in (("rescue", 0.3, F.FAMILY), ("rescue", 3.6, F.FAMILY), ("hand", 1.5, F.STAND)):
            for name, p in points.items():
                self.assertLess(off(shot, k, p), 1.0, f"{name} ist bei {k} s nicht im Bild ({shot})")
        for k in (0.0, 2.0, 3.7):                                          # both head lights
            x, y, *_ = F.drive("road", k)
            for side in (-0.86, 0.86):
                self.assertLess(off("road", k, (x - 2.4, y + side)), 0.95, f"Fahrt bei {k} s")
        for k in (0.0, 2.0, 3.5):
            self.assertLess(off("crash", k, F.drive("crash", k)[:2]), 0.8)
        for k in (0.0, 4.0, 9.0):
            self.assertLess(off("home", k, F.group_at("father", k)[:2]), 0.8)


    def test_no_undead_hides_a_face_of_the_family(self):
        for k in moments("rescue"):
            if k < F.CUTS[0]:
                eye = F.camera("rescue", k)[0]
                look = lambda p: math.degrees(math.atan2(p[0] - eye[0], p[1] - eye[1]))
                for i, p in enumerate(F.PREY):
                    x, y, _ = F.prey_at(i, k)
                    wide = math.degrees(math.atan(0.55 / math.dist(eye[:2], (x, y))))                # with his arms half raised
                    for name, q in F.FAMILY.items():
                        if math.dist(eye[:2], (x, y)) < math.dist(eye[:2], q[:2]):
                            self.assertGreater(abs(F.apart(look((x, y)), look(q))), wide, f"{p[0]} steht bei {k:.2f} s vor {name}")


class DriveTest(unittest.TestCase):
    def test_the_car_stays_on_its_lane_until_it_skids(self):
        for shot in ("road", "family", "horde"):
            for k in moments(shot):
                y = F.drive(shot, k)[1]
                self.assertTrue(-3.1 + 0.86 < y < -0.86, f"{shot} bei {k:.2f} s: {y}")

    def test_the_car_goes_forwards_and_never_jumps(self):
        for shot in ("road", "family", "horde", "crash"):
            t = moments(shot)
            for a, b in zip(t, t[1:]):
                p, q = F.drive(shot, a), F.drive(shot, b)
                self.assertLess(math.dist(p[:2], q[:2]), 1.15 * F.SPEED / F.FPS, f"{shot} springt bei {b:.2f} s")
                if shot != "crash" or b < F.CRASH:
                    self.assertLess(q[0], p[0], f"{shot} fährt bei {b:.2f} s rückwärts")

    def test_it_ends_where_the_wreck_stands_at_night(self):
        end = F.drive("crash", 3.6)
        for a, b in zip(end[:4], F.WRECK):
            self.assertAlmostEqual(a, b, delta=0.05)

    def test_the_front_meets_the_tree(self):
        x, y, _, turn, *_ = F.drive("crash", F.CRASH)
        a = math.radians(turn)
        along = (F.TREE[0] - x) * -math.cos(a) + (F.TREE[1] - y) * -math.sin(a)
        beside = abs((F.TREE[0] - x) * -math.sin(a) + (F.TREE[1] - y) * math.cos(a))
        self.assertTrue(2.2 < along < 3.0 and beside < 0.7, f"{along:.2f} m vor der Mitte des Autos, {beside:.2f} m daneben")

    def test_nobody_is_run_over(self):
        for shot, front, n in (("horde", -46.0, 46), ("crash", -13.5, 24)):
            for k in moments(shot):
                x = F.drive(shot, k)[0]
                near = max(q[1] + F.UNDEAD_PACE * k for q in F.horde(front, n))
                self.assertGreater(x - 2.5 - near, 2.0, f"{shot} bei {k:.2f} s")

    def test_the_horde_does_not_stand_in_itself(self):
        who = F.horde()
        for i, a in enumerate(who):
            for b in who[i + 1:]:
                self.assertGreater(math.dist(a[1:3], b[1:3]), 0.8)


class HandTest(unittest.TestCase):
    def test_nobody_stands_on_the_fallen_or_in_somebody_else(self):
        people = list(F.STAND.items())
        for n, (w, a) in enumerate(people):
            for v, b in people[n + 1:]:
                self.assertGreater(math.dist(a[:2], b[:2]), 0.40, f"{w} und {v}")
            for i, p in enumerate(F.PREY):
                self.assertGreater(min(math.dist(a[:2], q) for q in lying(*F.prey_at(i, 9))), 0.55, f"{w} steht auf {p[0]}")

    def test_the_fallen_lie_still_before_the_performance_ends(self):
        for i, p in enumerate(F.PREY):
            self.assertGreaterEqual(F.prey_frames(i) / F.FPS, p[2] + 1.3, f"{p[0]} hängt in der nächsten Szene mitten im Sturz")

    def test_the_hands_can_reach_each_other(self):
        self.assertLess(math.dist(F.STAND["daughter"][:2], F.GRASP[:2]), 0.60)
        self.assertLess(math.dist(F.STAND["soldier_b"][:2], F.GRASP[:2]), 0.70)


class HomeTest(unittest.TestCase):
    def test_they_walk_behind_the_jeep_through_the_gate(self):
        for k in moments("home"):
            jeep = F.jeep_at(k)
            for w in F.GROUP:
                x, y, _ = F.group_at(w, k)
                self.assertGreater(jeep[1] - 1.9 - y, 1.2, f"{w} läuft bei {k:.2f} s in den Jeep")
                self.assertLess(abs(x), 4.2, f"{w} läuft gegen das Tor")
                for g in F.GUARDS:
                    self.assertGreater(math.dist((x, y), g[:2]), 1.0)

    def test_the_gate_is_open_before_the_jeep_reaches_it(self):
        for k in moments("home"):
            if F.jeep_at(k)[1] + 1.9 > -0.8:                                                   # the wings swing into the yard
                self.assertGreater(F.gate_open(k), 0.85, f"bei {k:.2f} s")

    def test_who_holds_hands_walks_beside_each_other(self):
        for a, b in (("father", "son"), ("son", "mother"), ("mother", "daughter")):
            (x, y), (u, v) = F.GROUP[a], F.GROUP[b]
            self.assertTrue(0.45 < x - u < 0.60 and abs(y - v) < 0.15, f"{a} und {b}")


if __name__ == "__main__":
    unittest.main()
