"""
Everything of the base that is neither ground nor building: walls of the eight stages, towers, gate and small things (E-72).
Each picture shows CANVAS x CANVAS units, the point on the ground is its middle. `paintScenery` packs them into the atlas `base`.
Lengths along the ground are tiles, heights are units.
"""
import math
import random
import zlib

import gates

from iso3d import Rx, Ry, Rz, S, Scene, T, of, shade
from models import P, barrel, crate, sandbag, t

CANVAS = 440
WALL_VARIANTS = 8
WIRE = of((150, 154, 158), "metal")
RUSTY = of((112, 82, 60), "metal")
CONCRETE = of((158, 154, 144), "concrete")
LIT = P["window_lit"]


class Fort:
    """Look of a stone wall in the last three stages."""

    def __init__(self, wall, cap, trim, height, tower, flag, roof, eaves):
        self.wall, self.cap, self.trim, self.height, self.tower, self.flag, self.roof, self.eaves = wall, cap, trim, height, tower, flag, roof, eaves


FORTS = {
    6: Fort(of((164, 156, 140), "masonry", 13, 7), of((182, 175, 160), "concrete"), None, 58, 112, (62, 104, 156), of((120, 116, 108), "roofing"), of((178, 171, 156), "concrete")),
    7: Fort(of((116, 124, 136), "panel", 22, 15), of((140, 147, 157), "panel", 22, 30), of((156, 62, 50), "paint"), 66, 128, (156, 58, 48), of((62, 64, 72), "roofing"), of((156, 62, 50), "paint")),
    8: Fort(of((80, 84, 96), "panel", 22, 15), of((102, 106, 119), "panel", 22, 30), of((188, 148, 74), "metal"), 66, 128, (190, 148, 70), of((60, 62, 70), "roofing"), of((188, 148, 74), "metal")),
}
# Number of the stage -> kinds of wall (see `Stage` in the Kotlin tools) and whether towers are built into the wall
STAGE_WALLS = {1: ("logs",), 2: ("scrap",), 3: ("scrap",), 4: ("scrap", "concrete"), 5: ("concrete",), 6: ("fort6",), 7: ("fort7",), 8: ("fort8",)}
TOWER_SIDE = {5: 0.64, 6: 0.74, 7: 0.74, 8: 0.74}


def tbox(sc, x0, y0, z0, x1, y1, z1, color, top=None, **kw):
    """Box with its ground plan in tiles."""
    return sc.box(t(x0), t(y0), z0, t(x1), t(y1), z1, color, top=top, **kw)


def coil(sc, along_x, a0, a1, z, r, step=5.0):
    """Barbed wire in loops on top of a wall."""
    n = max(8, int((t(a1) - t(a0)) / step * 9))
    pts = []
    for i in range(n + 1):
        a = t(a0) + (t(a1) - t(a0)) * i / n
        q = 2 * math.pi * i / 9
        s, h = r * math.cos(q), z + r * math.sin(q)
        pts.append((a, s, h) if along_x else (s, a, h))
    for p, q in zip(pts, pts[1:]):
        sc.beam(p, q, 0.62, 0.62, WIRE)


def wall(sc, kind, along_x, i, r, lo=-0.5):
    hi = 0.5
    fort = FORTS.get(int(kind[4:])) if kind.startswith("fort") else None

    def bx(a, b, z0, z1, c, top=None, w=0.15, shift=0.0, **kw):
        if along_x:
            tbox(sc, a, shift - w, z0, b, shift + w, z1, c, top, **kw)
        else:
            tbox(sc, shift - w, a, z0, shift + w, b, z1, c, top, **kw)

    def at(a, w, z):
        return (t(a), t(w), z) if along_x else (t(w), t(a), z)

    def face(a0, a1, z0, z1, c, w, **kw):
        (sc.decal_y if along_x else sc.decal_x)(t(w), t(a0), t(a1), z0, z1, c, **kw)

    def plank():
        k = r.uniform(0.86, 1.10)
        return shade(of(r.choice(((142, 108, 76), (128, 100, 74), (150, 118, 86), (120, 98, 78))), "wood", -1), k)
    if kind == "logs":
        if i == 5:                                          # a gap, the camp is not finished
            for a in (lo + 0.1, lo + 0.27):
                sc.prism(*at(a, 0, 0)[:2], 0, r.uniform(7, 12), 5.4, P["bark"], top=P["log_end"])
            return
        n = 8
        for k in range(n):
            a = lo + (k + 0.5) * (hi - lo) / n
            h = r.uniform(33, 44)
            x, y, _ = at(a, r.uniform(-0.008, 0.008), 0)
            rad = t(1) * (hi - lo) / n / 2 * r.uniform(1.0, 1.10)
            c = shade(of((132, 104, 78), "bark"), r.uniform(0.92, 1.25))
            sc.prism(x, y, -1, h - 8, rad, c, r_top=rad * 0.94)
            sc.prism(x, y, h - 8, h, rad * 0.94, of((184, 146, 102), "logend"), r_top=0.0)
        for z in (15, 27):
            sc.beam(at(lo, 0.085, z), at(hi, 0.085, z), 2.6, 3.4, of((112, 84, 60), "wood", -1))
            for k in range(n):
                if r.random() < 0.8:
                    a = lo + (k + 0.5) * (hi - lo) / n
                    sc.beam(at(a - 0.045, 0.075, z - 2.4), at(a + 0.045, 0.105, z + 2.4), 1.0, 1.0, of((150, 134, 100), "cloth"))
    elif kind == "scrap":
        if i % 4 < 2:
            n = 7
            for k in range(n):
                a, b = lo + k * (hi - lo) / n, lo + (k + 1) * (hi - lo) / n
                bx(a + 0.004, b - 0.004, 0, r.uniform(41, 56), plank(), w=0.045, shift=r.uniform(-0.008, 0.012))
            for z in (12, 31):
                bx(lo, hi, z, z + 4.6, of((104, 78, 56), "wood", -1), w=0.022, shift=0.068)
            bx(lo + 0.02, lo + 0.10, 0, 58, of((104, 78, 56), "wood", -1), w=0.05, shift=0.055)
            if i % 4 == 1:
                sc.beam(at(lo + 0.14, 0.10, 14), at(hi - 0.08, 0.10, 33), 3.2, 1.6, of((112, 86, 62), "wood", -1))
        else:
            c = (RUST1, SHEET1, SHEET2, RUST2)[(i // 4) * 2 + i % 2]
            m = 0.5 * (lo + hi)
            h0, h1 = r.uniform(43, 52), r.uniform(43, 52)
            bx(lo, m + 0.02, 0, h0, c, w=0.03)
            bx(m - 0.02, hi, 0, h1, shade(of(c, *("sheet", 5.2, 45)), r.uniform(0.82, 1.1)), w=0.03, shift=0.022)
            for z in (11, 34):
                bx(lo, hi, z, z + 3.0, RUSTY, w=0.016, shift=0.062)
            bx(lo - 0.05, lo + 0.05, 0, max(h0, h1) + 6, of((108, 80, 56), "wood", -1), w=0.07)
            if i % 2 == 0:
                face(lo + 0.22, hi - 0.30, 13, 27, of((146, 112, 78), "wood", 4.6), 0.082, off=0.6)
            coil(sc, along_x, lo, hi, max(h0, h1) + 5, 4.2)
    elif kind == "concrete":
        c = shade(CONCRETE, r.uniform(0.95, 1.05))
        for k in range(2 if lo < 0 else 1):
            w = (hi - lo) / (2 if lo < 0 else 1)
            bx(lo + k * w, lo + (k + 1) * w, 0, 46, shade(c, r.uniform(0.96, 1.04)))
        bx(lo, hi, 0, 7, shade(c, 0.93), w=0.19)
        bx(lo, hi, 46, 51, of((170, 166, 156), "concrete"), w=0.18, sharp=True)
        if i % 2 == 1:
            bx(lo + 0.02, lo + 0.24, 0, 42, shade(c, 0.9), w=0.05, shift=0.2)
        if i % 3 == 0 and lo < 0:
            for q in (0.38, 0.62):
                face(lo + q - 0.03, lo + q + 0.03, 30, 33, of((70, 62, 54), "rubber"), 0.15, off=0.3)
        for a in (lo + 0.06, (lo + hi) / 2, hi - 0.06):
            sc.beam(at(a, 0, 51), at(a, 0, 62), 1.2, 1.2, WIRE)
        coil(sc, along_x, lo, hi, 57, 5.4, 6.0)
    else:
        f, h = fort, fort.height
        c = shade(f.wall, r.uniform(0.97, 1.03))
        bx(lo, hi, 0, h, c, w=0.2, sharp=True)
        bx(lo, hi, 0, 8, shade(c, 0.9), w=0.235, sharp=True)
        bx(lo, hi, h, h + 6, f.cap, w=0.25, sharp=True)
        if f.trim:
            face(lo, hi, h - 9, h - 3, f.trim, 0.2, off=0.5)
        for m in (-0.38, 0.12):
            if m > lo:
                bx(m, m + 0.26, h + 6, h + 15, c, f.cap, w=0.22)
        if i % 2 == 1:
            bx(lo + 0.02, lo + 0.24, 0, h - 12, shade(c, 0.94), w=0.05, shift=0.25)
        if i % 4 == 2:
            face(lo + 0.41, lo + 0.59, h * 0.50, h * 0.72, LIT, 0.2, emissive=True)


RUST1 = of((136, 90, 64), "sheet", 5.2, 45)
SHEET1 = of((98, 112, 120), "sheet", 5.2, 45)
SHEET2 = of((108, 114, 84), "sheet", 5.2, 45)
RUST2 = of((138, 84, 68), "sheet", 5.2, 45)


def warning(sc, w, z):
    """Worn yellow and black stripes on a gate post."""
    for k in range(7):
        a0 = -w + 2 * w * k / 7
        c = of((196, 152, 58), "paint") if k % 2 == 0 else of((46, 45, 44), "paint")
        sc.decal_y(t(w), t(a0), t(a0 + 2 * w / 7), z, z + 6, c, off=0.4)
        sc.decal_x(t(w), t(a0), t(a0 + 2 * w / 7), z, z + 6, c, off=0.4)


def gate_post(sc, c, cap, h):
    tbox(sc, -0.36, -0.36, 0, 0.36, 0.36, h, c)
    tbox(sc, -0.40, -0.40, 0, 0.40, 0.40, 7, shade(c, 0.9))
    tbox(sc, -0.43, -0.43, h, 0.43, 0.43, h + 7, cap)
    warning(sc, 0.36, 14)
    for side in "xy":
        (sc.decal_x if side == "x" else sc.decal_y)(t(0.36), -9, 9, h - 26, h - 12, LIT, emissive=True)


def wood_post(sc, h):
    """Gate post of the early stages: beams around a frame of boards."""
    wood = of((132, 100, 70), "wood", 5.5)
    tbox(sc, -0.32, -0.32, 0, 0.32, 0.32, h, wood)
    for x in (-0.33, 0.33):
        for y in (-0.33, 0.33):
            tbox(sc, x - 0.04, y - 0.04, 0, x + 0.04, y + 0.04, h + 4, of((102, 76, 54), "wood", -1))
    for z in (24, h - 18):
        tbox(sc, -0.355, -0.355, z, 0.355, 0.355, z + 4, RUSTY)
    tbox(sc, -0.43, -0.43, h, 0.43, 0.43, h + 6, of((112, 108, 100), "sheet", 5))
    warning(sc, 0.32, 10)


def concrete_tower(sc):
    w = 0.52
    c = of((152, 148, 138), "concrete")
    tbox(sc, -w, -w, 0, w, w, 84, c)
    tbox(sc, -w - 0.04, -w - 0.04, 0, w + 0.04, w + 0.04, 9, shade(c, 0.92))
    slit = of((40, 42, 48), "hole", 3)
    for a in (-0.30, 0.10):
        sc.decal_x(t(w), t(a), t(a + 0.2), 66, 74, slit)
        sc.decal_y(t(w), t(a), t(a + 0.2), 66, 74, slit)
    tbox(sc, -w - 0.1, -w - 0.1, 84, w + 0.1, w + 0.1, 90, of((136, 132, 123), "concrete"))


def concrete_tower_front(sc):
    """Lamp and parapet in front of the guard on the tower."""
    w = 0.52
    c = of((154, 150, 140), "concrete")
    tbox(sc, -w - 0.1, w, 90, w + 0.1, w + 0.1, 97, c)
    tbox(sc, w, -w - 0.1, 90, w + 0.1, w + 0.1, 97, c)
    x = t(w + 0.03)
    sc.prism(x, x, 96, 106, 1.3, P["metal_dk"])
    with sc.push(T(x, x, 108) @ Rz(45) @ Ry(100)):
        sc.prism(0, 0, -2, 4, 2.6, P["metal_dk"], r_top=4.0)
        sc.prism(0, 0, 4, 4.4, 3.5, (255, 240, 200), emissive=True)


def fort_tower(sc, f, left, right):
    """Where a wall leaves the tower on its left or right side there is no window behind it."""
    w, h = 0.6, f.tower
    tbox(sc, -w, -w, 0, w, w, h, f.wall)
    tbox(sc, -w - 0.045, -w - 0.045, 0, w + 0.045, w + 0.045, 10, shade(f.wall, 0.9))
    for z in (h * 0.42, h * 0.72):
        for o in (-0.32, 0.14):
            hidden = z < f.height + 15
            if not (hidden and right):
                sc.decal_x(t(w), t(o), t(o + 0.18), z, z + 15, LIT, emissive=True)
            if not (hidden and left):
                sc.decal_y(t(w), t(o), t(o + 0.18), z, z + 15, LIT, emissive=True)
    tbox(sc, -w - 0.12, -w - 0.12, h, w + 0.12, w + 0.12, h + 8, f.eaves)
    tbox(sc, -w - 0.04, -w - 0.04, h + 8, w + 0.04, w + 0.04, h + 13, f.roof)
    z = h + 13
    sc.prism(0, 0, z, z + 37, 0.9, P["metal_dk"])
    sc._ball(0, 0, z + 38, 1.4, of((196, 164, 84), "polish"), 0.0, 1.0, False)
    cloth(sc, z + 36, f.flag)


def cloth(sc, z, color, length=26.0, height=15.0):
    """A flag that hangs to the right on the screen."""
    import numpy as np
    d, s = np.array([math.sqrt(0.5), -math.sqrt(0.5), 0]), np.array([math.sqrt(0.5), math.sqrt(0.5), 0])

    def at(u, v):
        return d * (1 + u * length) + s * (math.sin(u * 5.4 - 0.6 + v * 0.6) * 2.6 * u ** 0.7) + np.array([0, 0, z - u * u * 3 - v * height + math.sin(u * 5.4) * 0.8 * u])
    n, m = 16, 5
    for i in range(n):
        for j in range(m):
            q = [at(a / n, b / m) for a, b in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))]
            sc.quad2(q, of(color, "cloth"), seed=0.3)


def tent(sc, c):
    w, d = t(0.42), t(0.5)
    c = of(c, "cloth", 12)
    sc.gable(-d, -w, d, w, 0, 34, c, shade(c, 0.86))
    sc.poly([(d + 0.5, -t(0.13), 0.2), (d + 0.5, t(0.13), 0.2), (d + 0.5, 0, 25)], of((34, 31, 28), "rubber"), inside=(0, 0, 10))
    for s in (-1, 1):
        for x in (-d * 0.9, 0, d * 0.9):
            sc.beam((x, s * w, 1.5), (x, s * (w + 7), 0.2), 0.45, 0.45, of((176, 164, 134), "cloth"))
    sc.prism(d, 0, 0, 35.5, 0.9, of((120, 88, 60), "wood", -1))


def fire_pit(sc):
    for k in range(11):
        a = 2 * math.pi * k / 11
        sc.thing("rock", 20 * math.cos(a), 20 * math.sin(a), 1.2, sc.rnd.uniform(3.8, 5.2), P["rock"], height=sc.rnd.uniform(3, 4.4))
    sc.prism(0, 0, 0, 0.5, 17, of((58, 52, 48), "dirt"))
    for k in range(5):
        a = k * 1.26 + 0.2
        sc.beam((-12 * math.cos(a), -12 * math.sin(a), 1.4), (10 * math.cos(a), 10 * math.sin(a), 5.0), 3.0, 3.0, of((62, 48, 40), "bark"))


def fire_barrel(sc):
    barrel(sc, 0, 0, 0, 7.6, 19, (118, 76, 54))
    sc.prism(0, 0, 18.4, 18.8, 6.6, of((168, 62, 22), "ember"), emissive=True)


def lamp(sc):
    steel = of((112, 117, 124), "metal")
    sc.prism(0, 0, 0, 5, 3.4, P["concrete"])
    sc.prism(0, 0, 0, 74, 1.35, steel, r_top=0.95)
    d = math.sqrt(0.5)
    pts = [(0, 0, 73), (2.4 * d, -2.4 * d, 78), (7 * d, -7 * d, 80), (12 * d, -12 * d, 79.6)]
    for a, b in zip(pts, pts[1:]):
        sc.beam(a, b, 1.7, 1.7, steel)
    with sc.push(T(13 * d, -13 * d, 78.6) @ Rz(-45)):
        sc.box(-4, -2.2, 0, 4.5, 2.2, 1.8, steel)
        sc.box(-3, -1.6, -0.5, 3.6, 1.6, 0.1, (255, 236, 190), emissive=True)


def crates(sc):
    crate(sc, t(-0.32), t(-0.10), 0, t(0.0), t(0.22), 19)
    crate(sc, t(0.06), t(-0.22), 0, t(0.34), t(0.08), 16)
    crate(sc, t(-0.22), t(-0.04), 19, t(0.02), t(0.18), 32)


def logs(sc):
    with sc.push(T(0, 0, 0) @ Rz(-90) @ Rx(-90)):
        r = t(0.1)
        for x, z in ((-2, 1), (0, 1), (2, 1), (-1, 2.72), (1, 2.72)):
            sc.prism(x * r, -z * r, -t(0.45) + sc.rnd.uniform(-2, 2), t(0.45) + sc.rnd.uniform(-2, 2), r * 0.99, P["bark"], top=P["log_end"], bottom=P["log_end"])


def container(sc, c):
    c = of(c, "sheet", 4.6, 200)
    frame = shade(of(c, "paint"), 0.86)
    x, y, h = t(0.75), t(0.3), 34
    sc.box(-x, -y, 0, x, y, h, c, top=of(shade(c, 1.05), "sheet", 4.6, 200))
    for a in (-1, 1):
        for b in (-1, 1):
            sc.box(a * x - 1.4, b * y - 1.4, 0, a * x + 1.4, b * y + 1.4, h + 0.6, frame)
        for z in (0, h - 2.4):
            sc.box(-x, a * y - 1.2, z, x, a * y + 1.2, z + 3, frame)
            sc.box(a * x - 1.2, -y, z, a * x + 1.2, y, z + 3, frame)
    for q in (-0.5, 0.5):                                   # locking bars of the doors
        sc.beam((x + 1.4, q * y - 2.4, 3), (x + 1.4, q * y - 2.4, h - 3), 0.8, 0.8, of((140, 142, 142), "metal"))
        sc.beam((x + 1.4, q * y + 2.4, 3), (x + 1.4, q * y + 2.4, h - 3), 0.8, 0.8, of((140, 142, 142), "metal"))
    sc.box(x + 0.6, -0.4, 2, x + 1.3, 0.4, h - 2, shade(frame, 0.6))


def bags(sc):
    for r in range(3):
        for i in range(5 - r):
            sandbag(sc, t(-0.4 + r * 0.11 + i * 0.22), 0, r * 6.6, 0, 21, 15, 8.4, P["sand"] if (i + r) % 2 else P["sand_dk"])


def water_tank(sc):
    """Water tank on a platform. The legs stand under the platform and carry it."""
    wood = of((124, 94, 68), "wood", -1)
    q, h = t(0.215), 50
    for x in (-q, q):
        for y in (-q, q):
            sc.box(x - 2.6, y - 2.6, 0, x + 2.6, y + 2.6, h, wood)
    for a, b in (((-q, -q), (q, -q)), ((-q, -q), (-q, q)), ((-q, q), (q, q)), ((q, -q), (q, q))):
        sc.beam((*a, 8), (*b, h - 7), 2.0, 2.0, wood)
        sc.beam((*b, 8), (*a, h - 7), 2.0, 2.0, wood)
    w = t(0.29)
    sc.box(-w, -w, h, w, w, h + 5, of((140, 108, 78), "wood", 5))
    r, z0, z1 = 24.4, h + 5, h + 43
    steel = of((160, 166, 170), "metal")
    sc.prism(0, 0, z0, z1, r, steel)
    for z in (z0 + 1, z0 + 12, z0 + 25, z1 - 2.4):
        sc.prism(0, 0, z, z + 1.6, r + 0.6, shade(steel, 0.72))
    sc.cone(0, 0, z1, z1 + 20, r + 3.5, of((138, 86, 64), "sheet", 6.4, 300))
    sc.prism(0, 0, z1 + 18.6, z1 + 22, 2.0, shade(steel, 0.8))
    sc.beam((t(0.12), w + 0.6, 0), (t(0.12), w + 0.6, z0 + 4), 2, 2, shade(steel, 0.8))
    for z in range(4, h + 4, 7):                            # ladder
        sc.beam((w + 1.4, -4.5, z), (w + 1.4, 4.5, z), 0.9, 0.9, wood)
    for y in (-4.5, 4.5):
        sc.beam((w + 1.4, y, 0), (w + 1.4, y, h + 9), 1.4, 1.4, wood)


def clothes_line(sc):
    wood = of((124, 92, 64), "wood", -1)
    for x in (-0.475, 0.475):
        tbox(sc, x - 0.022, -0.022, 0, x + 0.022, 0.022, 35, wood)
        sc.beam((t(x), -7, 33.6), (t(x), 7, 33.6), 1.6, 1.6, wood)
    line = lambda x: 33.4 - 2.2 * (1 - (x / 0.475) ** 2)
    for k in range(12):
        a, b = -0.475 + 0.95 * k / 12, -0.475 + 0.95 * (k + 1) / 12
        sc.beam((t(a), 0, line(a)), (t(b), 0, line(b)), 0.4, 0.4, of((190, 182, 160), "cloth"))
    for o, w, h, c in ((-0.38, 0.17, 17, (188, 184, 172)), (-0.15, 0.13, 13, (104, 128, 152)), (0.03, 0.16, 18, (150, 88, 76)), (0.25, 0.13, 12, (126, 128, 100))):
        n = 8
        for i in range(n):
            for j in range(5):
                f = lambda u, v: (t(o + w * u), math.sin(u * 9 + o * 20) * (0.5 + v) * 0.9, line(o + w * u) - v * h * (1 - 0.05 * math.sin(u * 7)))
                sc.quad2([f(i / n, j / 5), f((i + 1) / n, j / 5), f((i + 1) / n, (j + 1) / 5), f(i / n, (j + 1) / 5)], of(c, "cloth"), seed=o)


def shapes():
    """Name of the file -> function that draws it into a scene."""
    out = {}
    for stage, kinds in STAGE_WALLS.items():
        for kind in kinds:
            for d in "xy":
                for i in range(WALL_VARIANTS):
                    out.setdefault(f"wall-{kind}-{d}_{i}", lambda sc, k=kind, d=d, i=i, r=None: wall(sc, k, d == "x", i, random.Random(zlib.crc32(f"{k}{d}{i}".encode()))))
                if stage in TOWER_SIDE:                      # pieces that start at the side of a tower instead of in the middle of it
                    out[f"wall-{kind}-{d}-start_0"] = lambda sc, k=kind, d=d, s=stage: wall(sc, k, d == "x", 0, random.Random(3), TOWER_SIDE[s] - 0.5)
    out["tower-concrete_0"] = concrete_tower
    out["tower-concrete-front_0"] = concrete_tower_front
    out["post-logs_0"] = lambda sc: (sc.prism(0, 0, 0, 50, t(0.13), of((140, 110, 82), "bark"), r_top=t(0.12)), sc.prism(0, 0, 50, 56, t(0.12), P["log_end"], r_top=t(0.05)))
    out["post-scrap_0"] = lambda sc: wood_post(sc, 82)
    out["post-concrete_0"] = lambda sc: gate_post(sc, of((146, 142, 133), "concrete"), of((96, 100, 106), "metal"), 82)
    out["gate_0"] = gate
    for n, f in FORTS.items():
        for i in range(4):
            out[f"tower-fort{n}_{i}"] = lambda sc, f=f, i=i: fort_tower(sc, f, bool(i & 1), bool(i & 2))
        out[f"post-fort{n}_0"] = lambda sc, f=f: gate_post(sc, f.wall, f.cap, f.height + 34)
    out["tent_0"] = lambda sc: tent(sc, (108, 114, 76))
    out["tent_1"] = lambda sc: tent(sc, (158, 142, 108))
    out["firepit_0"] = fire_pit
    out["barrel_0"] = fire_barrel
    out["lamp_0"] = lamp
    out["crates_0"] = crates
    out["logs_0"] = logs
    for i, c in enumerate(((138, 78, 60), (84, 104, 118), (104, 112, 78))):
        out[f"container_{i}"] = lambda sc, c=c: container(sc, c)
    for kind in ("scrap", "concrete", *(f"fort{n}" for n in FORTS)):
        out[f"leaf-{kind}_0"] = lambda sc, k=kind: gates.leaf(k)
    out["bags_0"] = bags
    out["watertank_0"] = water_tank
    out["line_0"] = clothes_line
    return out


def ruin(sc, i):
    """What is left of a house outside of the wall."""
    r = random.Random(i * 13 + 4)
    c = of(((128, 90, 74), (140, 132, 118), (122, 118, 110))[i % 3], *(("masonry", 6, 2.6) if i % 3 == 0 else ("plaster",) if i % 3 == 1 else ("concrete",)))
    w = r.uniform(0.5, 0.95)
    top = r.uniform(26, 62)
    for along_x in (True, False):
        n = 7
        for k in range(n):
            a0, a1 = -w + 1.6 * w * k / n, -w + 1.6 * w * (k + 1) / n
            h = max(5.0, top * (1 - k / n) ** 1.2 * r.uniform(0.75, 1.1)) if along_x else max(4.0, top * 0.85 * (1 - k / n) ** 1.6 * r.uniform(0.7, 1.1))
            if along_x:
                tbox(sc, a0, -w - 0.06, 0, a1, -w + 0.06, h, c)
            else:
                tbox(sc, -w - 0.06, a0, 0, -w + 0.06, a1, h, c)
    for z in (12, 34):
        if z + 14 < top * 0.8:
            sc.decal_y(t(-w + 0.06), t(-w + 0.18), t(-w + 0.34), z, z + 13, of((40, 42, 48), "hole", 6))
            sc.decal_x(t(-w + 0.06), t(-w + 0.16), t(-w + 0.30), z, z + 13, of((40, 42, 48), "hole", 6))
    for _ in range(26):
        x, y = t(r.uniform(-w, w * 0.9)), t(r.uniform(-w, w * 0.9))
        k = r.uniform(2, 7) * (1.2 if x + y < 0 else 0.8)
        sc.thing("rubble", x, y, k * 0.2, k, shade(c, r.uniform(0.8, 1.15)), height=k * 0.7)
    for _ in range(16):
        sc.thing("grass", t(r.uniform(-w, w)), t(r.uniform(-w, w)), 0, 4.5, (112, 112, 68), height=r.uniform(4, 8))
    if i % 2:
        sc.thing("bush", t(-w + 0.3), t(-w + 0.3), 0, 13, P["bush"], height=15)


def gate(sc):
    """Beam over the open gate."""
    c = of((112, 116, 122), "paint")
    tbox(sc, -1.55, -0.14, 62, 1.55, 0.14, 78, c)
    for z in (62, 75):
        tbox(sc, -1.55, -0.17, z, 1.55, 0.17, z + 3, shade(c, 0.8))
    for k in range(9):
        x = -1.35 + k * 0.3375
        sc.beam((t(x), t(0.15), 64), (t(x + (0.16 if k % 2 else -0.16)), t(0.15), 76), 2.2, 1.6, shade(c, 0.8))
    for x in (-0.95, 0, 0.95):
        sc.box(t(x) - 6, t(0.15), 57, t(x) + 6, t(0.15) + 5, 62, P["metal_dk"])
        sc.box(t(x) - 4.6, t(0.15) + 0.8, 56.4, t(x) + 4.6, t(0.15) + 4.4, 57.2, (255, 238, 196), emissive=True)


def scene(name):
    sc = Scene()
    sc.rnd.seed(zlib.crc32(name.encode()))
    sc.shift = zlib.crc32(name.encode()) % 997
    own = shapes()[name](sc)
    return own if isinstance(own, Scene) else sc
