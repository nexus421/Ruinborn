"""
The eight fortresses inside the own base (E-137): one tile of wall at a time, a tower, the gate and the headquarters, in the material of the
picture on the map (fortresses.py). Everything is drawn around the point it stands on. `BaseStageData` in the tools places the pieces. `lamp` = height of the light on a tower.
"""
import math
import random
import zlib
from base_shapes import coil
from iso3d import Rz, S, Scene, T, shade
from models import P, t
from parts import BLUE_GLASS, GRAPHITE, LIT, PANEL, control_tower, container, masonry, ribs, stones, vary, window
import fortresses as F
import gates

# Half the opening of the gate and half the width of a post in tiles
GATE = 1.5
POST = 0.29


def along(sc, d, a0, a1, w, z0, z1, col, top=None, shift=0.0):
    """A block along the wall, from a0 to a1 tiles, w on both sides of its middle. Returns side, position and range of its visible face."""
    top = top or shade(col, 1.12)
    if d == 'x':
        sc.box(t(a0), shift - w, z0, t(a1), shift + w, z1, col, top=top, sharp=a1 - a0 > 0.3)
    else:
        sc.box(shift - w, t(a0), z0, shift + w, t(a1), z1, col, top=top, sharp=a1 - a0 > 0.3)
    return ('y' if d == 'x' else 'x', shift + w, t(a0), t(a1))


def post(sc, d, a, near, far, z1, col, width=6):
    """A post in front of the wall at a units along it."""
    if d == 'x':
        sc.box(a - width / 2, near, 0, a + width / 2, far, z1, col)
    else:
        sc.box(near, a - width / 2, 0, far, a + width / 2, z1, col)


def strip(sc, d, pos, u, v, z0, z1, col, lit=False, off=0.7):
    (sc.decal_y if d == 'x' else sc.decal_x)(pos, u, v, z0, z1, col, off=off, emissive=lit)


def rail(sc, d, a0, a1, z, col=(150, 154, 158), w=1.2):
    a, b = ((t(a0), 0, z), (t(a1), 0, z)) if d == 'x' else ((0, t(a0), z), (0, t(a1), z))
    sc.beam(a, b, w, w, col)


def pillars(sc, fn):
    """Both posts of the gate."""
    for x in (-GATE, GATE):
        with sc.push(T(t(x), 0, 0)):
            fn()


class Tin:
    """Corrugated sheet and old containers. The towers are longer than wide."""
    reach = (0.44, 0.23)
    lamp = 88

    def wall(self, sc, d, a0, a1, i):
        rnd = random.Random(i * 11 + (d == 'x'))
        n = max(2, round((a1 - a0) / 0.25))
        for k in range(n):
            u, v = a0 + (a1 - a0) * k / n, a0 + (a1 - a0) * (k + 1) / n
            c = rnd.choice((F.ZINC, F.ZINC, F.RUST, F.BLUE, F.GRAY, F.RUST))
            h = rnd.uniform(42, 56)
            side, pos, p, q = along(sc, d, u, v, 3, 0, h, c, shade(c, 1.2))
            ribs(sc, side, pos, p + 1, q - 1, 2, h - 2, c, 5)
        for z in (14, 34):
            side, pos, p, q = along(sc, d, a0, a1, 1, z, z + 3.4, P['metal_dk'], shift=3.6)

    def tower(self, sc):
        with sc.push(S(1.7)):
            F.tin_tower(sc, 0, 0, random.Random(8), True)

    def gate(self, sc):
        rnd = random.Random(3)
        colors = iter(rnd.sample((F.RUST, F.BLUE, (112, 116, 92), (150, 104, 66)), 4))

        def stack():
            container(sc, -26, -19, 26, 19, 0, next(colors), 40)
            container(sc, -22, -16, 22, 16, 40, next(colors), 34)
        pillars(sc, stack)
        sc.box(t(-GATE) + 22, -5, 60, t(GATE) - 22, 5, 72, F.ZINC, top=shade(F.ZINC, 1.15))
        ribs(sc, 'y', 5, t(-GATE) + 24, t(GATE) - 24, 61, 71, F.ZINC, 7)
        for x in (-52, 0, 52):
            sc.box(x - 5, 5, 56, x + 5, 9, 61, LIT)

    def hq(self, sc):
        with sc.push(S(1.7)):
            F.tin_hq(sc, 0, 0)


class Castle:
    """Stone walls with battlements, round towers with slate roofs."""
    reach = 0.36
    lamp = 86

    def wall(self, sc, d, a0, a1, i):
        rnd = random.Random(i * 7 + (d == 'x'))
        w = 13
        side, pos, u, v = along(sc, d, a0, a1, w, 0, 50, F.STONE)
        stones(sc, side, pos, u, v, 0, 50, F.STONE, rnd, bw=15, bh=10)
        along(sc, d, a0, a1, w + 2.5, 46, 50, shade(F.STONE, 0.95))
        m = max(1, round((v - u) / 22.6))
        for k in range(m):
            q = (u + (k + 0.22) * (v - u) / m) / t(1)
            for shift in (w - 1.2, -w + 1.2):
                along(sc, d, q, q + 12.4 / t(1), 3.7, 50, 61, F.STONE, shade(F.STONE, 1.18), shift)

    def tower(self, sc):
        F.round_tower(sc, 0, 0, 33, 104, F.STONE, F.SLATE, roof_h=62, over=8, n=22)

    def gate(self, sc):
        rnd = random.Random(5)

        def pillar():
            masonry(sc, -26, -26, 0, 26, 26, 92, F.STONE, rnd, bw=15, bh=10)
            sc.box(-29, -29, 86, 29, 29, 92, shade(F.STONE, 0.95))
            F.crenels(sc, -29, -29, 29, 29, 92, F.STONE, 11, 11, 9)
            window(sc, 'y', 26, 0, 44, 7, 20, True)
            window(sc, 'x', 26, 0, 44, 7, 20, True)
        pillars(sc, pillar)
        masonry(sc, t(-GATE) + 26, -15, 58, t(GATE) - 26, 15, 80, F.STONE, rnd, bw=15, bh=10)
        F.crenels(sc, t(-GATE) + 28, -17, t(GATE) - 28, 17, 80, F.STONE, 10, 11, 9)
        for i in range(12):
            sc.box(t(-GATE) + 30 + i * 18.6, -1, 44, t(-GATE) + 32.4 + i * 18.6, 1, 60, (70, 66, 62))

    def hq(self, sc):
        with sc.push(T(-6, -4, 0) @ S(1.72)):
            F.castle_hq(sc, 0, 0)


class Citadel:
    """Low, thick ramparts of brick with grass on top, bastions with cannons."""
    reach = 0.44
    lamp = 0

    def wall(self, sc, d, a0, a1, i):
        def cut(a, w0, w1, h):
            """Outline of the rampart at a tiles along it: slanted sides."""
            return [(t(a), s, z) if d == 'x' else (s, t(a), z) for s, z in ((-w0, 0), (w0, 0), (w1, h), (-w1, h))]
        h = 40
        p, q = cut(a0, 21, 14, h), cut(a1, 21, 14, h)
        sc.solid([[p[0], p[1], q[1], q[0]], [p[3], p[2], q[2], q[3]], [p[1], p[2], q[2], q[1]], [p[0], p[3], q[3], q[0]], [p[0], p[1], p[2], p[3]],
            [q[0], q[1], q[2], q[3]]], [F.FACADE] * 6)
        for z in (12, 25):
            s = 21 - 7 * z / h + 0.4
            a, b = [((t(a), s, z) if d == 'x' else (s, t(a), z)) for a in (a0, a1)]
            up = lambda p: (p[0], p[1], p[2] + 1.6)
            sc.poly([a, b, up(b), up(a)], shade(F.FACADE, 0.82), inside=(0, 0, z), casts=False)
        along(sc, d, a0, a1, 16, h, h + 5, F.SANDSTONE)
        along(sc, d, a0, a1, 11, h + 5, h + 6, F.GRASS, F.GRASS)

    def tower(self, sc):
        q = 40
        F.rampart(sc, [(-q, -q), (q, -q), (q, q), (-q, q)], 58, 10, F.FACADE, F.GRASS, ledge=F.SANDSTONE)
        with sc.push(T(4, 4, 63) @ Rz(45) @ S(1.7)):
            F.cannon(sc, 0, 0, 0, 0)

    def gate(self, sc):
        rnd = random.Random(6)

        def pillar():
            masonry(sc, -26, -26, 0, 26, 26, 70, F.FACADE, rnd, bw=14, bh=9)
            sc.box(-30, -30, 70, 30, 30, 76, F.SANDSTONE)
            window(sc, 'y', 26, 0, 32, 8, 18, True)
            window(sc, 'x', 26, 0, 32, 8, 18, True)
        pillars(sc, pillar)
        sc.box(t(-GATE) - 26, -20, 76, t(GATE) + 26, 20, 96, F.PLASTER)
        for i in range(16):
            x = t(-GATE) - 24 + i * (t(2 * GATE) + 48) / 15
            sc.beam((x, 20.6, 76), (x, 20.6, 96), 2.6, 2.6, F.FRAME)
        for z in (77, 95):
            sc.beam((t(-GATE) - 26, 20.6, z), (t(GATE) + 26, 20.6, z), 2.6, 2.6, F.FRAME)
        for i in range(5):
            window(sc, 'y', 20, -108 + i * 54, 81, 9, 11, i % 2 == 0)
        sc.gable(t(-GATE) - 32, -26, t(GATE) + 32, 26, 96, 26, F.SHINGLES, F.PLASTER, ridge='x')

    def hq(self, sc):
        q = 124
        F.rampart(sc, [(-q, -q), (q, -q), (q, q), (-q, q)], 20, 6, shade(F.FACADE, 0.94), (128, 112, 84), ledge=F.SANDSTONE)
        for i in range(4):
            sc.box(q - 8 + i * 5, -16, 0, q - 2 + i * 5, 16, 20 - i * 5, F.SANDSTONE)
        with sc.push(T(0, 0, 25) @ S(1.72)):
            F.citadel_hq(sc, 0, 0)


class Mine:
    """Brick between steel posts, with cables above it, and towers of lattice steel."""
    reach = 0.17
    lamp = 100

    def wall(self, sc, d, a0, a1, i):
        rnd = random.Random(i * 5 + (d == 'x'))
        side, pos, u, v = along(sc, d, a0, a1, 6, 0, 38, F.CLINKER, (150, 146, 138))
        stones(sc, side, pos, u, v, 0, 36, F.CLINKER, rnd, bw=10, bh=6, amount=0.09)
        along(sc, d, a0, a1, 7.6, 36, 40, (150, 146, 138))
        m = max(1, round((v - u) / 45))
        for k in range(m):
            post(sc, d, u + 4 + k * (v - u) / m, 4, 10, 60, F.DARK_STEEL)
        for z in (45, 51, 57):
            rail(sc, d, a0, a1, z)

    def tower(self, sc):
        # A brick pier between the legs closes the wall at the corner.
        masonry(sc, -12.5, -12.5, 0, 12.5, 12.5, 38, F.CLINKER, random.Random(9), bw=10, bh=6)
        sc.box(-14, -14, 38, 14, 14, 42, (150, 146, 138))
        with sc.push(S(1.7)):
            F.spotlight(sc, 0, 0, 54)

    def gate(self, sc):
        rnd = random.Random(2)

        def pillar():
            masonry(sc, -20, -20, 0, 20, 20, 46, F.CLINKER, rnd, bw=10, bh=6)
            sc.box(-23, -23, 46, 23, 23, 51, (150, 146, 138))
            F.lattice_tower(sc, 0, 0, 96, F.RED_STEEL, 15, 11)
        pillars(sc, pillar)
        for z in (88, 104):
            for y in (-9, 9):
                sc.beam((t(-GATE) - 14, y, z), (t(GATE) + 14, y, z), 4, 4, F.RED_STEEL)
        for i in range(11):
            x = t(-GATE) + i * t(2 * GATE) / 11
            sc.beam((x, 9, 88 if i % 2 else 104), (x + t(2 * GATE) / 11, 9, 104 if i % 2 else 88), 2.4, 2.4, F.RED_STEEL)
        F.wheel(sc, 0, 13, 96, 13, 15)

    def hq(self, sc):
        with sc.push(T(4, 6, 0) @ S(1.62)):
            F.mine_hq(sc, 0, 0)


class PowerPlant:
    """Concrete panels under razor wire, blocks with flood lights."""
    reach = 0.33
    lamp = 116

    def wall(self, sc, d, a0, a1, i):
        rnd = random.Random(i * 3 + (d == 'x'))
        col = (160, 158, 150)
        n = max(1, round((a1 - a0) / 0.5))
        for k in range(n):
            u, v = a0 + (a1 - a0) * k / n, a0 + (a1 - a0) * (k + 1) / n
            c = vary(rnd, col, 0.045)
            _, pos, p, q = along(sc, d, u, v, 7, 0, 44, c)
            strip(sc, d, pos, p + 5, q - 5, 8, 36, shade(c, 0.93), off=0.4)
            post(sc, d, p + 2.5, 5, 10.5, 47, shade(col, 0.84), 5)
        coil(sc, d == 'x', a0, a1, 50, 5.4, 6.4)

    def tower(self, sc):
        with sc.push(S(1.7)):
            F.flood_light(sc, 0, 0, 44, (150, 150, 146))

    def gate(self, sc):
        def pillar():
            sc.box(-26, -26, 0, 26, 26, 72, (150, 150, 146))
            sc.box(-30, -30, 72, 30, 30, 79, (122, 122, 118))
            for s in 'xy':
                window(sc, s, 26, 0, 44, 26, 16, True)
            for z in (6, 18):
                for q in range(4):
                    sc.decal_y(26, -25 + q * 13, -19 + q * 13, z, z + 8, (188, 150, 62) if q % 2 == 0 else (52, 54, 56), off=0.6)
        pillars(sc, pillar)
        sc.box(t(-GATE) + 26, -7, 56, t(GATE) - 26, 7, 68, F.SHEET, top=shade(F.SHEET, 0.9))
        ribs(sc, 'y', 7, t(-GATE) + 28, t(GATE) - 28, 57, 67, F.SHEET, 8, 0.88)
        for x in (-60, 0, 60):
            sc.box(x - 9, 7, 50, x + 9, 11, 56, (70, 74, 80))
            sc.decal_y(11, x - 7, x + 7, 51, 55, (255, 246, 214), off=0.6, emissive=True)

    def hq(self, sc):
        with sc.push(T(0, 6, 0) @ S(1.62)):
            F.power_hq(sc, 0, 0)


class RocketBase:
    """White panels with a line of light, control towers with radomes."""
    reach = 0.23
    lamp = 96

    def wall(self, sc, d, a0, a1, i):
        along(sc, d, a0, a1, 8, 0, 9, GRAPHITE)
        _, pos, u, v = along(sc, d, a0, a1, 7, 9, 38, PANEL)
        along(sc, d, a0, a1, 9, 38, 43, GRAPHITE, shade(GRAPHITE, 1.25))
        for k in range(1, max(2, round((v - u) / 45))):
            a = u + k * (v - u) / max(2, round((v - u) / 45))
            strip(sc, d, pos, a - 0.8, a + 0.8, 9, 38, shade(PANEL, 0.72), off=0.4)
        strip(sc, d, pos, u + 1, v - 1, 28.5, 31.5, (226, 240, 246), True)
        if i == 2:
            strip(sc, d, pos, (u + v) / 2 - 30, (u + v) / 2 - 12, 13, 24, GRAPHITE)

    def tower(self, sc):
        with sc.push(S(1.8)):
            control_tower(sc, 0, 0, 42, True)

    def gate(self, sc):
        def pillar():
            sc.box(-24, -24, 0, 24, 24, 10, GRAPHITE)
            sc.box(-22, -22, 10, 22, 22, 74, PANEL)
            sc.box(-25, -25, 74, 25, 25, 80, GRAPHITE, top=shade(GRAPHITE, 1.25))
            for s in 'xy':
                F.window_band(sc, s, 22, -17, 17, 44, 62, BLUE_GLASS, 3)
            sc.decal_y(22, -20, 20, 30, 33, (226, 240, 246), off=0.7, emissive=True)
            sc.decal_x(22, -20, 20, 30, 33, (226, 240, 246), off=0.7, emissive=True)
        pillars(sc, pillar)
        sc.box(t(-GATE) + 22, -13, 56, t(GATE) - 22, 13, 61, GRAPHITE)
        sc.box(t(-GATE) + 22, -11, 61, t(GATE) - 22, 11, 74, BLUE_GLASS, top=shade(PANEL, 0.96))
        for i in range(1, 9):
            x = t(-GATE) + 22 + i * (t(2 * GATE) - 44) / 9
            sc.decal_y(11, x - 0.9, x + 0.9, 61, 74, PANEL, off=0.5)
        sc.box(t(-GATE) + 22, -13, 74, t(GATE) - 22, 13, 78, PANEL)

    def hq(self, sc):
        with sc.push(T(0, 4, 0) @ S(1.62)):
            F.rocket_hq(sc, 0, 0)


class ResearchCenter:
    """Glass between white pillars behind a green strip, and six-sided light towers."""
    reach = 0.25
    lamp = 88

    def wall(self, sc, d, a0, a1, i):
        rnd = random.Random(i * 13 + (d == 'x'))
        along(sc, d, a0, a1, 7, 0, 12, PANEL)
        _, pos, u, v = along(sc, d, a0, a1, 3.4, 12, 40, BLUE_GLASS)
        along(sc, d, a0, a1, 6, 40, 44, PANEL, shade(PANEL, 1.05))
        m = max(1, round((v - u) / 30))
        for k in range(m):
            a = u + k * (v - u) / m
            if d == 'x':
                sc.box(a, -5, 12, a + 5, 5.4, 40, PANEL)
            else:
                sc.box(-5, a, 12, 5.4, a + 5, 40, PANEL)
        strip(sc, d, pos, u, v, 36, 38, (226, 240, 246), True, 0.9)
        n = max(2, round((v - u) / 13))
        for k in range(n):
            a = u + (k + 0.5) * (v - u) / n
            q = 11 + rnd.uniform(0, 2)
            sc.sphere(*((a, q) if d == 'x' else (q, a)), 4, rnd.uniform(5, 6.6), vary(rnd, (92, 116, 70), 0.08), n=7, rings=4, z_scale=0.9)

    def tower(self, sc):
        with sc.push(S(1.72)):
            sc.prism(0, 0, 0, 4, 13, GRAPHITE, n=6)
            sc.prism(0, 0, 4, 50, 11, PANEL, n=6, r_top=7)
            sc.prism(0, 0, 50, 60, 7.5, LIT, n=6, emissive=True)
            sc.prism(0, 0, 60, 64, 11, GRAPHITE, n=6)

    def gate(self, sc):
        def pillar():
            sc.prism(0, 0, 0, 7, 28, GRAPHITE, n=6)
            sc.prism(0, 0, 7, 66, 24, PANEL, n=6, r_top=17)
            sc.prism(0, 0, 66, 78, 16, LIT, n=6, emissive=True)
            sc.prism(0, 0, 78, 84, 22, GRAPHITE, n=6)
        pillars(sc, pillar)
        part = 16
        for i in range(part):
            a, b = [t(-GATE) + 18 + (t(2 * GATE) - 36) * k / part for k in (i, i + 1)]
            za, zb = [58 + 20 * math.sin(math.pi * k / part) for k in (i, i + 1)]
            sc.beam((a, 0, za), (b, 0, zb), 7, 9, PANEL)
            sc.beam((a, 0, za - 6), (b, 0, zb - 6), 2.4, 5, (226, 240, 246))

    def hq(self, sc):
        with sc.push(T(0, 2, 0) @ S(1.66)):
            F.research_hq(sc, 0, 0)


class FusionFortress:
    """Slanted armor with cold light and pylons that carry the field."""
    reach = 0.36
    lamp = 128

    def wall(self, sc, d, a0, a1, i):
        def cut(a, z):
            s = 20 - 13 * z / 46
            return (t(a), s, z) if d == 'x' else (s, t(a), z)
        back = lambda p: (p[0], -p[1], p[2]) if d == 'x' else (-p[0], p[1], p[2])
        a, b, c, e = cut(a0, 0), cut(a1, 0), cut(a1, 46), cut(a0, 46)
        sc.solid([[a, b, c, e], [back(a), back(b), back(c), back(e)], [a, back(a), back(e), e], [b, back(b), back(c), c], [e, c, back(c), back(e)],
            [a, b, back(b), back(a)]], [F.ARMOR] * 6)
        out = lambda p, o: (p[0], p[1] + o, p[2]) if d == 'x' else (p[0] + o, p[1], p[2])
        for z0, z1, o, col, lit in ((15, 16.4, 0.4, shade(F.ARMOR, 0.76), False), (31, 32.4, 0.4, shade(F.ARMOR, 0.76), False)):
            sc.poly([out(cut(a0, z0), o), out(cut(a1, z0), o), out(cut(a1, z1), o), out(cut(a0, z1), o)], col, inside=(0, 0, z0), casts=False)
        n = max(1, round((a1 - a0) / 0.5))
        for k in range(n):
            u, v = a0 + (a1 - a0) * (k + 0.18) / n, a0 + (a1 - a0) * (k + 0.82) / n
            sc.poly([out(cut(u, 21), 0.6), out(cut(v, 21), 0.6), out(cut(v, 25), 0.6), out(cut(u, 25), 0.6)], F.COLD_LIGHT, inside=(0, 0, 21),
                casts=False, emissive=True)
        along(sc, d, a0, a1, 8.4, 46, 51, GRAPHITE, shade(GRAPHITE, 1.3))

    def tower(self, sc):
        with sc.push(S(1.7)):
            F.pylon(sc, 0, 0)

    def gate(self, sc):
        def pillar():
            sc.box(-30, -30, 0, 30, 30, 9, GRAPHITE)
            F.slope(sc, -27, -27, 27, 27, 9, 84, 9, F.ARMOR)
            sc.box(-20, -20, 84, 20, 20, 91, GRAPHITE, top=shade(GRAPHITE, 1.3))
            sc.decal_y(24.5, -9, 9, 38, 62, F.COLD_LIGHT, off=1.4, emissive=True)
            sc.decal_x(24.5, -9, 9, 38, 62, F.COLD_LIGHT, off=1.4, emissive=True)
        pillars(sc, pillar)
        sc.box(t(-GATE) + 18, -12, 72, t(GATE) - 18, 12, 88, F.ARMOR)
        sc.box(t(-GATE) + 18, -14, 88, t(GATE) - 18, 14, 92, GRAPHITE, top=shade(GRAPHITE, 1.3))
        sc.box(t(-GATE) + 20, -8, 69, t(GATE) - 20, 8, 72, F.COLD_LIGHT)
        sc.decal_y(12, t(-GATE) + 26, t(GATE) - 26, 78, 82, F.COLD_LIGHT, off=0.8, emissive=True)

    def hq(self, sc):
        with sc.push(S(1.6)):
            F.fusion_hq(sc, 0, 0)


DESIGNS = dict(tin=Tin(), castle=Castle(), citadel=Citadel(), mine=Mine(), power_plant=PowerPlant(), rocket_base=RocketBase(),
    research_center=ResearchCenter(), fusion_fortress=FusionFortress())

# How the headquarters is moved and enlarged, so that the app finds the top of the flag pole again
HQ = dict(tin=(0, 0, 0, 1.7), castle=(-6, -4, 0, 1.72), citadel=(0, 0, 25, 1.72), mine=(4, 6, 0, 1.62), power_plant=(0, 6, 0, 1.62),
    rocket_base=(0, 4, 0, 1.62), research_center=(0, 2, 0, 1.66), fusion_fortress=(0, 0, 0, 1.6))


# Where the guards of a fortress stand or sit: (x, y, height) in units from the middle of a tower and of a pillar of its gate. Behind the windows
# of a tower nobody sees them, then only the flash of their shots.
STANDS = dict(tin=((0, 8, 92, False), (4, 6, 74)), castle=((14, 26, 74, False), (-2, 2, 92)), citadel=((-20, 26, 63, True), None), mine=((8, 8, 102, False), None),
    power_plant=((18, 18, 58, False), (6, 10, 79)), rocket_base=((14, 14, 96, False), (4, 8, 80)), research_center=((8, 8, 96, False), (0, 6, 84)),
    fusion_fortress=((0, 0, 128, False), (2, 6, 91)))


def pieces(name):
    """
    Every piece of wall as (file name, direction, from, to, look). Pieces run half a tile to both sides of their middle. Beside a tower they
    stop at its side ([reach] tiles from the corner, in both directions or along x and y), at a corner without one they overlap a little, and
    right of the gate they begin at its post.
    """
    far = DESIGNS[name].reach
    out = []
    for d in 'xy':
        reach = far['xy'.index(d)] if isinstance(far, tuple) else far
        out += [(f'wall-{d}_{i}', d, -0.5, 0.5, i) for i in range(4)]
        out += [(f'wall-{d}-from-tower_0', d, -0.5 + reach, 0.5, 0), (f'wall-{d}-to-tower_0', d, -0.5, 0.5 - reach * 0.6, 1),
            (f'wall-{d}-from-corner_0', d, -0.64, 0.5, 2), (f'wall-{d}-to-corner_0', d, -0.5, 0.64, 3)]
    return out + [('wall-x-from-gate_0', 'x', -0.5 + POST, 0.5, 0)]


def piece(name, file):
    """One scene: a piece of wall, 'tower', 'gate', 'leaf' (of the gate), 'crenels' or 'hq'."""
    sc = Scene()
    sc.rnd.seed(zlib.crc32((name + file).encode()))
    sc.shift = zlib.crc32(file.encode()) % 997
    design = DESIGNS[name]
    if file == 'leaf':
        return gates.leaf(name)
    if file == 'crenels':                                       # over the guards on the gate of the castle
        pillars(sc, lambda: F.crenels(sc, -29, -29, 29, 29, 92, F.STONE, 11, 11, 9, front=True))
        return sc
    if file in ('tower', 'gate', 'hq'):
        getattr(design, file)(sc)
    else:
        _, d, a0, a1, i = next(p for p in pieces(name) if p[0] == file)
        design.wall(sc, d, a0, a1, i)
    return sc


def flag_top(name):
    """The top of the flag pole of the headquarters in units, from the middle of its plot."""
    x, y, _, z = F.FLAGS[name]
    dx, dy, dz, k = HQ[name]
    return dx + x * k, dy + y * k, dz + z * k
