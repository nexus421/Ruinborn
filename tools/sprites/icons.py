"""Icons: small real objects, lit like everything else. generate.py scales them to fill the picture."""
import math

import numpy as np

import figures
import zombies
from iso3d import Rx, Ry, Rz, S, Scene, T, of, shade
from models import HUMAN_COLORS, P, crate, humanoid, pose_default

GOLD = of((214, 168, 72), "polish")
STEEL = of((178, 184, 190), "polish")
IRON = of((112, 118, 124), "polish")
WHITE = of((222, 220, 212), "gloss")
PAPER = of((226, 218, 198), "paper")
RED = of((166, 44, 38), "gloss")
BLUE = of((48, 88, 146), "gloss")
INK = of((52, 54, 60), "gloss")
LEATHER = of((112, 46, 38), "paper")
SKIN = P["skin"]


def _figure(sc, fn, melt=0.8):
    f = figures.Figure(sc, 0.4)
    fn(f)
    f.draw(melt)


def _plate(sc, outline, z0, z1, color, rim=None):
    """A flat piece with the given outline (x, y), standing on z0."""
    n = len(outline)
    lo, hi = [(x, y, z0) for x, y in outline], [(x, y, z1) for x, y in outline]
    c = np.mean(hi, axis=0)
    sc.poly(hi, color, inside=(c[0], c[1], z0 - 5))
    for i in range(n):
        j = (i + 1) % n
        sc.poly([lo[i], lo[j], hi[j], hi[i]], rim or color, inside=(c[0], c[1], (z0 + z1) / 2))


def food(sc):
    red, stem = of((168, 44, 34), "apple"), of((86, 62, 40), "bark")

    def apple(f):
        M = np.eye(4)
        for i in range(7):
            a = 2 * math.pi * i / 7
            f.cone(M, (5.4 * math.cos(a), 5.4 * math.sin(a), 16), 9.4, (3.6 * math.cos(a), 3.6 * math.sin(a), 9), 8.0, red)
    _figure(sc, apple, 3.0)
    sc.beam((0, 0, 22), (1.6, 0.6, 33), 1.5, 1.5, stem)
    for i in range(8):
        u, v = i / 8, (i + 1) / 8
        w = lambda q: 3.4 * math.sin(math.pi * q) ** 0.8
        p = lambda q, s: (1.4 + 12 * q, -1 - 5 * q + s * w(q), 31.5 + 4.5 * math.sin(math.pi * q * 0.9) - abs(s) * 0.7)
        for s in (-1, 1):
            sc.quad2([p(u, 0), p(v, 0), p(v, s), p(u, s)], of((86, 122, 50), "gloss"))


def wood(sc):
    with sc.push(T(0, -15, 0) @ Rx(-90)):
        for x, h in ((-8, 7.5), (8, 7.5), (0, 20.8)):
            sc.prism(x, -h, 0, 30, 7.5, P["bark"], top=P["log_end"], bottom=P["log_end"])


def steel(sc):
    def ingot(M):
        with sc.push(M):
            lo = [(-12, -6, 0), (12, -6, 0), (12, 6, 0), (-12, 6, 0)]
            hi = [(-9.6, -4, 7), (9.6, -4, 7), (9.6, 4, 7), (-9.6, 4, 7)]
            sc.solid([lo[::-1], hi] + [[lo[i], lo[(i + 1) % 4], hi[(i + 1) % 4], hi[i]] for i in range(4)], [STEEL] * 6)
            sc.poly([(-6, -1.6, 7.05), (6, -1.6, 7.05), (6, 1.6, 7.05), (-6, 1.6, 7.05)], shade(STEEL, 0.82), inside=(0, 0, 0))
    ingot(T(0, -7, 0))
    ingot(T(0, 7, 0))
    ingot(T(0, 0, 7) @ Rz(90))


def oil(sc):
    from models import barrel
    barrel(sc, 0, 0, 0, 12, 33, (62, 66, 70), (196, 108, 48))


def hourglass(sc):
    for z in (0, 31):
        sc.prism(0, 0, z, z + 3.2, 12, of((120, 82, 52), "wood", -1))
    glass, sand = of((172, 190, 196), "gloss"), of((206, 176, 116), "sand")
    sc._lathe([(0, 0, 3, 8.4), (0, 0, 7, 8.2), (0, 0, 11, 5.4)], [sand] * 2, (None, None))
    sc._lathe([(0, 0, 11, 5.4), (0, 0, 15.5, 2.0), (0, 0, 17, 1.3), (0, 0, 18.5, 2.0), (0, 0, 21, 4.6)], [glass, sand, sand, sand], (None, None))
    sc._lathe([(0, 0, 21, 4.6), (0, 0, 26, 8.0), (0, 0, 31, 8.4)], [glass] * 2, (None, None))
    for a in (30, 150, 270):
        x, y = 10.2 * math.cos(math.radians(a)), 10.2 * math.sin(math.radians(a))
        sc.prism(x, y, 3, 31, 0.95, of((104, 70, 46), "wood", -1))


def shield(sc):
    """Heater shield, curved, with a steel rim and a white cross."""
    def at(u, v, d=0.0):
        """u from -1 to 1 across, v from 0 (tip) to 1 (top)."""
        w = 12.5 * min(1.0, (v / 0.62)) ** 0.62
        y = u * w
        return 4.5 - 0.030 * y * y + d, y, 32 * v - 1.2 * (1 - u * u) * (v > 0.98)
    n, m = 14, 18
    with sc.push(Rz(24)):
        for i in range(n):
            for j in range(m):
                u0, u1, v0, v1 = -1 + 2 * i / n, -1 + 2 * (i + 1) / n, 0.01 + 0.99 * j / m, 0.01 + 0.99 * (j + 1) / m
                um, vm = (u0 + u1) / 2, (v0 + v1) / 2
                w = 12.5 * min(1.0, vm / 0.62) ** 0.62
                rim = abs(um) > 1 - 2.0 / w or vm > 0.94 or vm < 0.05
                cross = abs(um * w) < 2.0 or abs(vm - 0.64) < 0.07
                c = STEEL if rim else WHITE if cross else BLUE
                d = 0.7 if rim else 0.25 if cross else 0
                sc.quad2([at(u0, v0, d), at(u1, v0, d), at(u1, v1, d), at(u0, v1, d)], c, seed=0.4)
        for i in range(n):
            u0, u1 = -1 + 2 * i / n, -1 + 2 * (i + 1) / n
            a, b = at(u0, 1, 0.7), at(u1, 1, 0.7)
            sc.quad2([a, b, (b[0] - 1.8, b[1], b[2]), (a[0] - 1.8, a[1], a[2])], STEEL)


def chest(sc):
    crate(sc, -13, -13, 0, 13, 13, 22)


def book(sc):
    sc.box(-10, -14, 0, 10, 14, 1.2, LEATHER)
    sc.box(-9.2, -13.6, 1.2, 9.2, 13.2, 6.4, PAPER)
    sc.box(-10, -14, 6.4, 10, 14, 7.8, LEATHER)
    sc.box(-10, -14.6, 0, 10, -13.4, 7.8, shade(LEATHER, 0.85))
    for x in (-8.6, 8.6):
        for y in (-12, 12.6):
            sc.box(x - 1.4, y - 1.4, 7.8, x + 1.4, y + 1.4, 8.2, GOLD)
    sc.decal_z(7.8, [(4 * math.cos(a), 4 * math.sin(a)) for a in np.linspace(0, 2 * math.pi, 24, endpoint=False)], GOLD)
    sc.box(9.6, 2, 3, 10.6, 4.4, 8.3, GOLD)


def relocate(sc):
    sc.box(-10, -10, 0, 10, 10, 14, P["wall"])
    sc.gable(-11.5, -11.5, 11.5, 11.5, 14, 11, P["roof_red"], P["wall"], ridge="x")
    sc.decal_x(10, -3, 3, 0, 9, P["door"])
    sc.decal_y(10, -4, 4, 5, 10.5, P["window_lit"], emissive=True)
    arrow = of((206, 158, 52), "gloss")
    _plate(sc, [(13, -2.6), (23, -2.6), (23, -7), (33, 0), (23, 7), (23, 2.6), (13, 2.6)], 0, 3.4, arrow)


def _sword(sc):
    """Blade along z, the grip at the origin."""
    for s in (-1, 1):
        for t in (-1, 1):
            sc.poly([(s * 2.1, 0, 9), (0, t * 0.75, 9), (0, t * 0.75, 37), (s * 1.8, 0, 37)], STEEL, inside=(0, 0, 20))
            sc.poly([(s * 1.8, 0, 37), (0, t * 0.75, 37), (0, 0, 43)], STEEL, inside=(0, 0, 38))
    sc.box(-6.5, -1.0, 7.4, 6.5, 1.0, 9.2, GOLD)
    for s in (-1, 1):
        sc._ball(s * 6.6, 0, 8.3, 1.4, GOLD, 0.0, 1.0, False)
    sc.prism(0, 0, 0, 7.5, 1.15, of((78, 52, 38), "paper"))
    sc._ball(0, 0, -1.0, 1.9, GOLD, 0.0, 1.0, False)


def sword(sc):
    with sc.push(Rz(-45) @ Ry(40)):
        _sword(sc)


def power(sc):
    """Two crossed swords."""
    for sgn in (-1, 1):
        with sc.push(Rz(-45) @ T(0, sgn * 0.9, 0) @ Ry(sgn * 34) @ T(0, 0, -21)):
            _sword(sc)


def clock(sc):
    with sc.push(Ry(90)):
        sc._lathe([(0, 0, -3.5, 13), (0, 0, -2, 14), (0, 0, 2.4, 14), (0, 0, 3.4, 13), (0, 0, 3.4, 12.2), (0, 0, 2.2, 12)], [GOLD] * 5, (GOLD, WHITE))
    for i in range(12):
        a = math.pi * i / 6
        r0 = 9.2 if i % 3 == 0 else 10.2
        sc.beam((2.4, r0 * math.cos(a), r0 * math.sin(a)), (2.4, 11.2 * math.cos(a), 11.2 * math.sin(a)), 0.9 if i % 3 == 0 else 0.6, 0.4, INK)
    sc.beam((2.9, 0, 0), (2.9, 0, 8.6), 0.9, 0.5, INK)
    sc.beam((2.9, 0, 0), (2.9, 5.6, 2.4), 1.2, 0.5, INK)
    sc._ball(3.0, 0, 0, 1.0, GOLD, 0.0, 1.0, False)


def scout(sc):
    black = of((50, 51, 54), "gloss")
    for y in (-6, 6):
        with sc.push(T(0, y, 6) @ Ry(90)):
            sc._lathe([(0, 0, -11, 2.9), (0, 0, -7, 3.1), (0, 0, -5, 4.0), (0, 0, 2, 5.2), (0, 0, 7.6, 5.5), (0, 0, 9, 5.5)], [black] * 5, (black, None))
            sc._lathe([(0, 0, 6.8, 5.6), (0, 0, 9.2, 5.6), (0, 0, 9.2, 4.6), (0, 0, 8.2, 4.4)], [IRON] * 3, (None, of((74, 112, 138), "gloss")))
    sc.box(-5, -3, 3.5, 2, 3, 8.5, black)
    sc.prism(-2, 0, 8.4, 10.4, 1.6, IRON)


def chat(sc):
    def bubble(f):
        M = np.eye(4)
        for y in (-9, 9):
            for z in (13, 21):
                f.cone(M, (0, y, z), 4.6, (0, y, z + 0.02), 4.6, WHITE)
        f.cone(M, (0, -9, 13), 4.6, (0, 9, 13), 4.6, WHITE)
        f.cone(M, (0, -9, 21), 4.6, (0, 9, 21), 4.6, WHITE)
        f.cone(M, (0, -9, 17), 4.6, (0, 9, 17), 4.6, WHITE)
        f.cone(M, (0, 7, 11), 3.4, (0, 11.5, 2), 0.6, WHITE)
    with sc.push(Rz(12)):
        _figure(sc, bubble, 1.0)
        for y in (-7, 0, 7):
            sc._ball(3.3, y, 16.0, 1.9, BLUE, 0.0, 1.0, False)


def report(sc):
    """A letter with a wax seal."""
    with sc.push(Ry(24)):
        sc.box(-10, -15, 0, 10, 15, 1.6, PAPER)
        fold = shade(PAPER, 0.93)
        sc.solid([[(-10, -15, 1.7), (-10, 15, 1.7), (1.5, 0, 3.0)]], [fold])
        sc.quad2([(-10, -15, 1.75), (-10, 15, 1.75), (1.5, 0, 3.0)], PAPER)
        for s in (-1, 1):
            sc.beam((-10, s * 15, 1.8), (1.5, 0, 3.05), 0.35, 0.3, shade(PAPER, 0.72))
            sc.beam((10, s * 15, 1.7), (0.5, s * 1.6, 1.9), 0.3, 0.25, shade(PAPER, 0.78))
        sc._lathe([(1.0, 0, 2.6, 3.4), (1.0, 0, 3.8, 3.2), (1.0, 0, 4.0, 2.4)], [RED] * 2, (None, shade(RED, 0.8)))


def alliance(sc):
    from models import flag
    for y, c in ((-7, (52, 92, 150)), (7, (152, 48, 42))):
        flag(sc, 0, y + 6, 0, 33, c, 0 if y < 0 else 2, 4, 12.5, 9)
    sc.prism(0, 0, 0, 2.6, 13.5, P["concrete"])


def gear(sc):
    outline = []
    for k in range(10):
        a = 2 * math.pi * k / 10
        for d, r in ((-0.20, 11), (-0.13, 14.6), (0.13, 14.6), (0.20, 11)):
            outline.append(((r) * math.cos(a + d), r * math.sin(a + d)))
    with sc.push(Ry(18)):
        _plate(sc, outline, 0, 5.4, IRON)
        sc._lathe([(0, 0, 5.4, 9), (0, 0, 6.4, 8.4), (0, 0, 6.4, 5.4), (0, 0, 5.0, 5.0)], [STEEL] * 3, (None, of((38, 39, 42), "gloss")))
        for k in range(5):
            a = 2 * math.pi * k / 5
            sc.prism(6.9 * math.cos(a), 6.9 * math.sin(a), 6.3, 7.1, 0.8, IRON)


def lock(sc):
    with sc.push(Rz(-8)):
        sc.box(-9.5, -4, 0, 9.5, 4, 16, GOLD)
        for z in (1.6, 14.0):
            sc.box(-9.9, -4.4, z, 9.9, 4.4, z + 1.0, shade(GOLD, 0.86))
        pts = [(-6.2, 15)] + [(-6.2 * math.cos(math.pi * k / 14), 20 + 7.4 * math.sin(math.pi * k / 14)) for k in range(15)] + [(6.2, 15)]
        for (a, b), (c, d) in zip(pts, pts[1:]):
            sc.beam((a, 0, b), (c, 0, d), 2.7, 2.7, STEEL)
            sc._ball(c, 0, d, 1.35, STEEL, 0.0, 1.0, False)
        with sc.push(T(0, 4.1, 9) @ Rx(-90)):
            sc.prism(0, 0, 0, 0.3, 2.0, of((30, 28, 26), "gloss"))
        sc.decal_y(4.1, -0.9, 0.9, 3.6, 9, of((30, 28, 26), "gloss"))


def research(sc):
    """A flask with a glowing liquid."""
    glass, liquid = of((176, 196, 200), "gloss"), of((62, 150, 146), "gloss")
    sc._lathe([(0, 0, 0, 10.4), (0, 0, 1.4, 11.6), (0, 0, 9.5, 7.6)], [liquid] * 2, (liquid, None))
    sc._lathe([(0, 0, 9.5, 7.6), (0, 0, 16.5, 3.8), (0, 0, 18.5, 3.2), (0, 0, 27, 3.2), (0, 0, 27.6, 4.3), (0, 0, 29, 4.3)], [glass] * 5, (None, of((88, 100, 102), "gloss")))
    for x, y, z, r in ((8.6, 3.0, 5.6, 1.1), (6.4, 6.2, 3.6, 0.8), (3.6, 7.6, 6.6, 0.7)):
        sc._ball(x, y, z, r, of((190, 226, 220), "gloss"), 0.0, 1.0, False)


CROSS = [(-4, -11), (4, -11), (4, -4), (11, -4), (11, 4), (4, 4), (4, 11), (-4, 11), (-4, 4), (-11, 4), (-11, -4), (-4, -4)]


def hospital(sc):
    """First aid box."""
    with sc.push(Rz(0)):
        sc.box(-8, -14, 0, 8, 14, 20, WHITE)
        sc.box(-8.3, -14.3, 12.4, 8.3, 14.3, 13.2, shade(WHITE, 0.62))
        for y in (-4.5, 4.5):
            sc.box(-1, y - 0.8, 20, 1, y + 0.8, 22.6, IRON)
        sc.box(-1, -5.3, 22.4, 1, 5.3, 24, IRON)
        sc.decal_x(8, -2.1, 2.1, 3.4, 17.4, RED, off=0.45)
        sc.decal_x(8, -7, 7, 8.4, 12.3, RED, off=0.5)
        sc.decal_z(20, [(x * 0.55, y * 0.55 + 0) for x, y in CROSS], RED)


def gift(sc):
    sc.box(-11, -11, 0, 11, 11, 14, RED)
    sc.box(-11.8, -11.8, 14, 11.8, 11.8, 18.4, shade(RED, 1.1))
    sc.box(-2, -11.9, 0, 2, 11.9, 14.2, GOLD)
    sc.box(-11.9, -2, 0, 11.9, 2, 14.2, GOLD)
    sc.box(-2.2, -12.3, 13.9, 2.2, 12.3, 18.9, GOLD)
    sc.box(-12.3, -2.2, 13.9, 12.3, 2.2, 18.9, GOLD)

    def bow(f):
        M = np.eye(4)
        for s in (-1, 1):
            pts = [(0, 0, 19.6), (s * 3.0, -s * 2.0, 23.6), (s * 7.4, -s * 4.6, 24.4), (s * 7.6, -s * 4.8, 20.8), (s * 3.0, -s * 1.8, 19.6)]
            for a, b in zip(pts, pts[1:]):
                f.cone(M, a, 1.25, b, 1.25, GOLD)
        f.cone(M, (0, 0, 20.4), 2.1, (0, 0, 21), 2.1, GOLD)
    f = figures.Figure(sc, 0.4)
    bow(f)
    sc.body(f.cones, 0.6, 0.42, 0.4)


def star(sc):
    pts = []
    for i in range(10):
        r = 15 if i % 2 == 0 else 6.4
        a = math.pi / 2 + i * math.pi / 5
        pts.append((0, r * math.cos(a), 15 + r * math.sin(a)))
    with sc.push(Rz(25)):
        for i in range(10):
            a, b = pts[i], pts[(i + 1) % 10]
            sc.poly([a, b, (5.0, 0, 15)], GOLD, inside=(-3, 0, 15))
            sc.poly([a, b, (-4.0, 0, 15)], GOLD, inside=(3, 0, 15))


def trophy(sc):
    sc.box(-7.5, -7.5, 0, 7.5, 7.5, 5, of((70, 46, 34), "wood", -1))
    sc.decal_x(7.5, -4, 4, 1.4, 3.6, GOLD)
    prof = [(5, 5.4), (6.2, 5.0), (7.4, 2.4), (10, 1.5), (12.4, 1.7), (13.4, 3.4), (15.5, 6.4), (19, 8.4), (24, 9.3), (29, 9.8), (29.8, 10.3), (30.4, 10.0), (30.2, 9.0), (25, 8.4)]
    sc._lathe([(0, 0, z, r) for z, r in prof], [GOLD] * (len(prof) - 1), (None, shade(GOLD, 0.55)))
    for s in (-1, 1):
        q = [(0, s * 9.0, 27.0), (0, s * 13.0, 27.6), (0, s * 14.6, 24.4), (0, s * 13.0, 20.4), (0, s * 8.0, 17.4)]
        for a, b in zip(q, q[1:]):
            sc.beam(a, b, 1.4, 1.4, GOLD)
            sc._ball(*b, 0.7, GOLD, 0.0, 1.0, False)


def task(sc):
    with sc.push(Ry(22)):
        sc.box(-11, -9, 0, 11, 9, 1.4, of((136, 98, 64), "wood", -1))
        sc.box(-9.4, -7.6, 1.4, 10.0, 7.6, 1.9, PAPER)
        for k in range(4):
            x = -5.4 + k * 4.0
            sc.box(x - 0.45, -2.4, 1.9, x + 0.45, 6.2, 2.1, INK)
            sc.box(x - 1.2, -6.4, 1.9, x + 1.2, -4.0, 2.1, of((84, 132, 70), "gloss") if k < 2 else shade(PAPER, 0.7))
        sc.box(-11.6, -3.6, 1.6, -8.2, 3.6, 3.6, STEEL)
        sc.box(-12.6, -1.6, 1.8, -10.8, 1.6, 4.6, STEEL)


def globe(sc):
    sc.prism(0, 0, 0, 1.8, 8.4, of((104, 72, 48), "wood", -1))
    sc.prism(0, 0, 1.8, 6, 1.2, GOLD)
    sc._ball(0, 0, 18, 12.4, of((58, 98, 142), "globe"), 0.0, 1.0, False)
    with sc.push(T(0, 0, 18) @ Rz(-45) @ Rx(20)):
        for k in range(26):
            a, b = math.radians(-92 + k * 7.1), math.radians(-92 + (k + 1) * 7.1)
            sc.beam((14 * math.cos(a), 0, 14 * math.sin(a)), (14 * math.cos(b), 0, 14 * math.sin(b)), 1.3, 1.3, GOLD)
        for z in (-1, 1):
            sc.beam((0, 0, z * 12), (0, 0, z * 14.4), 1.2, 1.2, GOLD)


def base(sc):
    sc.box(-13, -13, 0, 13, 13, 17, P["wall"], top=P["roof_dk"])
    sc.box(-14, -14, 17, 14, 14, 19, P["roof_dk"])
    sc.box(-6, -6, 19, 6, 6, 29, P["wall2"])
    sc.box(-7, -7, 29, 7, 7, 31, P["roof_dk"])
    sc.decal_x(13, -3, 3, 0, 10, P["door"])
    for y in (-8.6, 8.6):
        sc.decal_x(13, y - 2.4, y + 2.4, 6, 12, P["window_lit"], emissive=True)
    for x in (-8, 0, 8):
        sc.decal_y(13, x - 2.4, x + 2.4, 6, 12, P["window"])
    sc.decal_x(6, -2.6, 2.6, 21.6, 27, P["window_lit"], emissive=True)
    sc.decal_y(6, -2.6, 2.6, 21.6, 27, P["window_lit"], emissive=True)


def hand(sc):
    """A helping hand."""
    cuff = of((86, 96, 70), "cloth")

    def draw(f):
        M = Rz(12)
        for y in (-3.6, -1.2, 1.2, 3.6):
            f.cone(M, (0, y * 0.95, 13), 2.5, (0, y, 19.4), 2.15, SKIN)
        for y, l in ((-4.6, 8.4), (-1.6, 10.8), (1.5, 10.2), (4.5, 7.4)):
            f.cone(M, (0.2, y, 20), 1.62, (0.7, y * 1.12, 20 + l * 0.55), 1.5, SKIN)
            f.cone(M, (0.7, y * 1.12, 20 + l * 0.55), 1.46, (0.4, y * 1.2, 20 + l), 1.12, SKIN)
        f.cone(M, (0.3, 4.2, 12.6), 2.2, (1.0, 8.2, 16.2), 1.7, SKIN)
        f.cone(M, (1.0, 8.2, 16.2), 1.62, (1.2, 10.0, 20.4), 1.2, SKIN)
        f.cone(M, (0, 0, 7), 3.6, (0, 0, 12), 4.0, SKIN)
        f.cone(M, (0, -1.4, 1.5), 4.6, (0, 1.4, 6), 4.7, cuff, 0.3)
        f.cone(M, (0, 1.4, 1.5), 4.6, (0, -1.4, 6), 4.7, cuff, 0.3)
    _figure(sc, draw, 0.55)


def siren(sc):
    sc._lathe([(0, 0, 0, 13), (0, 0, 3.4, 13), (0, 0, 5.4, 10.6)], [IRON] * 2, (IRON, IRON))
    red = of((190, 40, 32), "gloss")
    prof = [(5.4, 9.6), (15, 9.4), (19, 8.4), (22, 6.2), (23.6, 3.2), (24, 0.05)]
    sc._lathe([(0, 0, z, r) for z, r in prof], [red] * 5, (None, None))
    for z in (8.4, 11.4, 14.4):
        sc.prism(0, 0, z, z + 0.6, 9.9, shade(red, 0.7))
    sc._ball(5.4, 5.4, 13, 4.6, (255, 190, 150), 0.0, 1.0, True)
    for y, z, dy, dz in ((14, 13, 6, 0), (12.6, 21, 5, 4), (-14, 13, -6, 0), (-12.6, 21, -5, 4), (0, 28, 0, 6)):
        with sc.push(Rz(45)):
            sc.beam((0, y, z), (0, y + dy, z + dz), 1.7, 1.7, (255, 206, 112), emissive=True)


def hero(sc, kind, turn=20):
    pose = pose_default(kind)
    if kind in ("hero_hermes", "hero_zeus"):
        pose = dict(armL=6, armR=52, armL_side=14, armR_side=10)
    pose["yaw"] = turn
    humanoid(sc, kind, pose)
    if kind == "hero_zeus":
        with sc.push(Rz(turn)):
            sc.prism(8.6, -5.0, 0, 38, 0.6, GOLD)
            sc._ball(8.6, -5.0, 39, 1.6, (170, 210, 255), 0.0, 1.0, True)
    if kind == "hero_hermes":
        with sc.push(Rz(turn)):
            sc.prism(8.8, -5.0, 12, 33, 0.5, GOLD)
            sc._ball(8.8, -5.0, 33.6, 1.2, GOLD, 0.0, 1.0, False)


DRAW = dict(food=food, wood=wood, steel=steel, oil=oil, speedup=hourglass, shield=shield, crate=chest, book=book, relocate=relocate, sword=sword, clock=clock,
            scout=scout, chat=chat, report=report, alliance=alliance, gear=gear, lock=lock, research=research, hospital=hospital, gift=gift, star=star,
            trophy=trophy, skull=lambda sc: zombies.skull(sc, pole=False), task=task, map=globe, base=base, troops=lambda sc: hero(sc, "soldier"), help=hand,
            power=power, siren=siren)
ICONS = [*DRAW, *(k for k in HUMAN_COLORS if k.startswith("hero_"))]


def scene(name, scale=1.0):
    """Icon object. generate.py chooses scale so the icon fills 64x64 well."""
    sc = Scene()
    with sc.push(S(scale)):
        hero(sc, name) if name.startswith("hero_") else DRAW[name](sc)
    return sc
