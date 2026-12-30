"""The scrapyard, the richest steel field: a crane on tracks with a lattice boom and an orange peel grab, crushed cars and a heap of scrap."""
import math
import random

import numpy as np

import parts
from iso3d import Rx, Ry, Rz, S, T, made, of, shade
from models import barrel, t

YELLOW, DARK, TRACK = of((176, 134, 52), "paint"), of((58, 58, 60), "metal"), of((66, 60, 54), "rubber")
CABLE, HOLLOW = of((44, 44, 46), "rubber"), of((30, 28, 28), "rubber")
SCRAP = [of((134, 88, 64), "sheet", 2.6), of((132, 138, 145), "sheet", 2.6), of((110, 80, 62), "paint"), of((96, 104, 112), "paint"), of((92, 74, 62), "paint"),
         of((122, 62, 50), "paint"), of((88, 100, 92), "paint")]
HEAP = (0.60, 0.42, 0.33)        # middle and radius in tiles


def lattice(sc, a, b, w0, w1, c, n):
    """Boom of four tubes with braces between them from [a] to [b], [w0] and [w1] wide, thinner towards both ends."""
    a, b = np.array(a, float), np.array(b, float)
    u = (b - a) / np.linalg.norm(b - a)
    s = np.cross(u, (0, 0, 1.0))
    s /= np.linalg.norm(s)
    v = np.cross(s, u)

    def at(q, i, j):
        w = (w0 + (w1 - w0) * q) * min(1.0, 0.35 + q * 5, 0.45 + (1 - q) * 4) / 2
        return a + (b - a) * q + s * (i * w) + v * (j * w)
    for i in (-1, 1):
        for j in (-1, 1):
            for k in range(n):
                sc.beam(at(k / n, i, j), at((k + 1) / n, i, j), 1.25, 1.25, c)
    for k in range(n):
        q0, q1, f = k / n, (k + 1) / n, 1 if k % 2 else -1
        for i in (-1, 1):
            sc.beam(at(q0, i, -f), at(q1, i, f), 0.8, 0.8, c)
        for j in (-1, 1):
            sc.beam(at(q0, -f, j), at(q1, f, j), 0.8, 0.8, c)


def grab(sc, x, y, z, r):
    """Orange peel: a hub, five curved fingers, and what they hold."""
    c = of((112, 86, 60), "paint")
    sc.prism(x, y, z - 3, z + 3, 2.6, c, n=12)
    sc.prism(x, y, z + 3, z + 5, 1.4, DARK, n=8)
    curve = [(1.6, 1.5), (r * 0.92, -1.0), (r, -r * 0.62), (r * 0.62, -r * 1.15), (r * 0.16, -r * 1.42)]
    for i in range(5):
        a = 2 * math.pi * i / 5 + 0.3
        dx, dy = math.cos(a), math.sin(a)
        for (p, h), (q, g), w in zip(curve, curve[1:], (1.8, 3.6, 3.2, 1.8)):
            sc.beam((x + dx * p, y + dy * p, z + h), (x + dx * q, y + dy * q, z + g), w, 1.3, c)
        sc.beam((x + dx * 2.2, y + dy * 2.2, z + 2.6), (x + dx * r * 0.95, y + dy * r * 0.95, z - r * 0.35), 1.0, 1.0, of((168, 168, 164), "metal"))
    rnd = random.Random(5)
    for _ in range(9):
        with sc.push(T(x + rnd.uniform(-3, 3), y + rnd.uniform(-3, 3), z - r * 0.75 + rnd.uniform(-3, 2.5)) @ Rz(rnd.uniform(0, 180)) @ Ry(rnd.uniform(-60, 60))):
            sc.box(-rnd.uniform(3, 7), -rnd.uniform(1, 2.4), -0.5, rnd.uniform(3, 7), rnd.uniform(1, 2.4), 0.6, rnd.choice(SCRAP))


@made("paint")
def crane(sc, x, y, a):
    """[a]: where the boom points to."""
    c, d = YELLOW, shade(YELLOW, 0.8)
    with sc.push(T(x, y, 2.4) @ Rz(a)):
        with sc.push(Rz(28)):                                               # the tracks do not stand along the boom
            for s in (-1, 1):
                y0, y1 = sorted((s * 7.2, s * 13.2))
                sc.box(-13, y0, 1.6, 13, y1, 7.4, TRACK)
                for e in (-13, 13):
                    with sc.push(T(e, (y0 + y1) / 2, 4.5) @ Rx(90)):
                        sc.prism(0, 0, -3, 3, 2.9, TRACK, n=14)
                for k in range(9):
                    sc.box(-13.6 + k * 3.3, y0 - 0.3, 7.2, -12.0 + k * 3.3, y1 + 0.3, 8.0, of((90, 84, 76), "metal"))
                for k in range(4):
                    with sc.push(T(-9 + k * 6, s * 13.3, 4.2) @ Rx(90)):
                        sc.prism(0, 0, -0.5, 0.5, 2.0, of((104, 96, 84), "metal"), n=12)
            sc.box(-9, -7.4, 3.4, 9, 7.4, 8.2, DARK)
        sc.prism(0, 0, 8, 10.4, 7.2, DARK, n=18)
        sc.box(-17, -8.2, 10.4, 9, 8.2, 12.4, shade(DARK, 1.1))
        # Engine house with its counterweight, and the cabin.
        sc.box(-15, -8, 12.4, 2.5, 3.4, 23, c, top=d)
        for k in range(5):
            sc.decal_y(3.4, -13 + k * 2.7, -11.4 + k * 2.7, 14.5, 20.5, of((52, 48, 42), "rubber"))
        for u, v in ((-3, -7), (-9, 2)):
            sc.decal_z(23, [(u, v), (u + 4, v), (u + 4, v + 3.4), (u, v + 3.4)], shade(c, 0.62))
        sc.prism(-11, -3.5, 23, 27.5, 0.9, DARK, n=8)
        sc.box(-21, -8.6, 10.8, -15, 8.6, 21, of((82, 78, 74), "concrete"))
        sc.box(1.5, 3.0, 12.4, 10, 9.2, 16.5, c)
        sc.box(1.9, 3.4, 16.5, 9.6, 8.8, 23.6, of((72, 92, 102), "glass"))
        sc.box(1.2, 2.8, 23.6, 10.4, 9.4, 24.9, c)
        for u, v in ((1.8, 3.3), (9.7, 3.3), (1.8, 8.9), (9.7, 8.9)):
            sc.box(u - 0.5, v - 0.5, 16.4, u + 0.5, v + 0.5, 23.8, d)
        # The boom, held by ropes over a frame behind it.
        foot, tip, head = np.array((8.5, -1.6, 13.5)), np.array((45, -1.6, 85.0)), np.array((-9.5, -1.6, 44))
        lattice(sc, foot, tip, 7.4, 5.0, c, 9)
        with sc.push(T(*tip) @ Rx(90)):
            for k in (-1.5, 1.5):
                sc.prism(0, 0, k - 0.6, k + 0.6, 3.2, DARK, n=14)
        for s in (-4, 4):
            sc.beam((-3, -1.6 + s, 22), head + (0, s * 0.5, 0), 1.5, 1.5, c)
            sc.beam((-14, -1.6 + s, 22), head + (0, s * 0.5, 0), 1.2, 1.2, c)
            sc.beam(head + (0, s * 0.5, 0), tip + (-2, s * 0.35, 1.5), 0.55, 0.55, CABLE)
        sc.beam(head - (0, 2.4, 0), head + (0, 2.4, 0), 1.6, 1.6, DARK)
        with sc.push(T(-6, -2, 24) @ Rx(90)):
            sc.prism(0, 0, -4, 4, 3.0, of((120, 112, 100), "metal"), n=14)
        sc.beam((-6, -1.6, 27), tip + (0, 0, 3), 0.5, 0.5, CABLE)
        z = 47.0
        for s in (-1.0, 1.0):
            sc.beam((tip[0] + 3, tip[1] + s, tip[2]), (tip[0] + 3, tip[1] + s * 0.5, z + 5), 0.55, 0.55, CABLE)
        grab(sc, tip[0] + 3, tip[1], z, 8.2)


@made("paint")
def crushed(sc, x, y, z, a, c, rnd):
    """A car pressed flat."""
    with sc.push(T(x, y, z) @ Rz(a) @ Ry(rnd.uniform(-4, 4))):
        sc.box(-11, -5, 0, 11, 5, 3.2, shade(c, 0.75))
        sc.box(-6.5, -4.6, 3.2, 5.5, 4.6, 4.9, c)
        sc.decal_y(5, -9.5, 9.5, 0.6, 1.5, of((34, 34, 36), "rubber"))
        for u in (-7, 7):
            sc.decal_y(5, u - 1.8, u + 1.8, 0.2, 2.2, of((30, 30, 32), "rubber"))
        sc.decal_y(4.6, -5, 4, 3.4, 4.5, of((40, 44, 48), "rubber"))
        sc.decal_x(11, -4, 4, 1.2, 2.4, of((150, 150, 146), "metal"))


def stack(sc, x, y, cars, rnd):
    """Crushed cars on top of each other as (color, angle), from below."""
    for k, (c, a) in enumerate(cars):
        with sc.push(T(x, y, 2.4 + k * 5.9) @ S(1.2)):
            crushed(sc, 0, 0, 0, a, c, rnd)


def heap(sc, cx, cy, r, h, n, rnd):
    """Scrap thrown on a pile: sheets, beams, pipes, boxes and wheels, all of them lie on its slope."""
    sc.cone(cx, cy, 2, 2 + h * 0.82, r * 0.92, of((92, 76, 64), "dirt"), n=16)
    slope = math.degrees(math.atan2(h * 0.84, r))
    for _ in range(n):
        q = rnd.random() ** 0.72 * 0.9
        a = rnd.uniform(0, 2 * math.pi)
        x, y, z = cx + math.cos(a) * r * q, cy + math.sin(a) * r * q, 2 + h * 0.86 * (1 - q)
        c = shade(rnd.choice(SCRAP), rnd.uniform(0.82, 1.12))
        kind = rnd.random()
        with sc.push(T(x, y, z) @ Rz(math.degrees(a)) @ Ry(slope * 0.9 + rnd.uniform(-14, 14)) @ Rz(rnd.uniform(0, 180))):
            if kind < 0.52:
                w, d = rnd.uniform(4.5, 9), rnd.uniform(3.5, 6.5)
                sc.box(-w, -d, 0, w, d, rnd.uniform(0.7, 1.6), c)
            elif kind < 0.68:
                w = rnd.uniform(6, 10)
                sc.beam((-w, 0, 1.4), (w, 0, 1.4 + rnd.uniform(0, 4)), 1.8, 2.6, rnd.choice((of((110, 74, 54), "paint"), of((86, 92, 98), "paint"))))
            elif kind < 0.80:
                w = rnd.uniform(5, 8)
                with sc.push(T(0, 0, 1.8) @ Ry(90)):
                    sc.prism(0, 0, -w, w, rnd.uniform(1.2, 2.0), rnd.choice((of((104, 82, 68), "paint"), of((92, 96, 98), "paint"))), n=10, top=HOLLOW, bottom=HOLLOW)
            elif kind < 0.92:
                w = rnd.uniform(2.6, 4.6)
                sc.box(-w, -w * 0.8, -1, w, w * 0.8, w * 1.4, c)
            else:
                sc.wheel(0, 0, 1.6, 3.2)
    for _ in range(26):                                                     # small pieces around it
        a, q, k = rnd.uniform(0, 2 * math.pi), rnd.uniform(0.8, 1.18), rnd.uniform(1.4, 3.2)
        sc.thing("rubble", cx + math.cos(a) * r * q, cy + math.sin(a) * r * q, 2 + k * 0.2, k, rnd.choice([(128, 88, 66), (120, 124, 128), (92, 84, 78)]), height=k * 0.8)


def wreck(sc, x, y, z, turn, k=1.2, c=2):
    """A burnt-out car, [turn] is how it lies."""
    with sc.push(T(x, y, z) @ turn):
        parts.car(sc, 0, 0, 0, parts.CAR_COLORS[c], burnt=True, k=k)


def drum(sc, x, y, a, c):
    """An oil drum that lies on its side."""
    with sc.push(T(x, y, 6.4) @ Rz(a) @ Ry(90)):
        sc.prism(0, 0, -7, 7, 4.4, c, n=16, top=shade(c, 0.6), bottom=shade(c, 0.6))
        for z in (-2.4, 2.4):
            sc.prism(0, 0, z - 0.4, z + 0.4, 4.75, shade(c, 0.85), n=16)


def scrapyard(sc, step=3):
    """
    The richer the field, the more there is: a small heap, a bigger one with wrecks, and one with a crane. Whoever gathers here stands at the right edge
    (`FieldWork` in the app), so the grab hangs over the heap and not over him.
    """
    rnd = random.Random(11)
    x, y, r = (t(v) for v in HEAP)
    blue, ochre, red = (parts.CAR_COLORS[i] for i in (1, 5, 0))
    if step == 1:
        heap(sc, x + 3, y + 3, r * 0.70, 13, 38, rnd)
        drum(sc, t(0.24), t(0.62), 24, of((112, 66, 54), "paint"))
        drum(sc, t(0.34), t(0.80), -38, of((84, 94, 100), "paint"))
        barrel(sc, t(0.20), t(0.36), 2.4, 4.4, 14, (122, 98, 58))
        return
    if step == 2:
        heap(sc, x, y, r * 0.88, 20, 66, rnd)
        stack(sc, t(0.53), t(0.93), ((blue, 3), (ochre, -6)), rnd)
        wreck(sc, t(0.13), t(0.60), 2.4, Rz(64), 1.3, 6)
        return
    heap(sc, x, y, r, 26, 92, rnd)
    stack(sc, t(0.53), t(0.94), ((blue, 3), (ochre, -6), (red, 6)), rnd)
    wreck(sc, x - 7, y + 13, 14, Rz(-22) @ Rx(-30) @ Ry(8))
    crane(sc, t(0.17), t(0.74), -41)
