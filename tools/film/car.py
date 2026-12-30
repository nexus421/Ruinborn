"""
The car of the family: an old station wagon with luggage on its roof. x = forward, y = left, the origin is on the road below its middle. 1 unit = 5 cm, so
it is 4.7 m long. Its windows are real glass, whoever sits inside can be seen.
"""
import math
import random

import numpy as np

import frame  # noqa: F401, first: it knows where the models are
from iso3d import Rx, Ry, Rz, S, Scene, T, of, shade

BLUE = of((74, 104, 122), "gloss")
DARK = of((30, 31, 33), "rubber")
CHROME = of((168, 170, 170), "polish")
GLASS = of((200, 214, 214), "clear")
SEAT = of((104, 92, 76), "cloth")
AXLES, WHEEL = (28.5, -25.5), 6.3
SILL, BELT, ROOF = 5.6, 18.6, 28.8
# The children lean forward between the seats of their parents.
SEATS = {"father": (0.5, 7.4, 9.4), "mother": (0.5, -7.4, 9.4), "daughter": (-10.5, 1.9, 13.4), "son": (-12.0, -2.2, 14.6)}


def _side(z):
    """Half the width at a height: the doors bulge a little, the windows lean inwards."""
    if z <= BELT:
        k = (z - SILL) / (BELT - SILL)
        return 16.4 + 0.9 * math.sin(math.pi * min(1, max(0, k)) ** 0.8)
    return 16.4 - (z - BELT) * 0.27


def _belt(x):
    """Upper edge of the body: hood, doors, rear."""
    if x > 15:
        return BELT - 0.6 - 2.0 * ((x - 15) / 32) ** 1.6
    return BELT


def body(broken=0.0, lights=True, brake=False, doors=0.0, paint=BLUE, roof=True):
    """Everything but the wheels. [broken]: 0 to 1, how much the front is crushed. [doors]: degrees by which the door of the driver stands open."""
    sc = Scene()
    rnd = random.Random(5)

    def dent(x, y, z):
        """The front folds up when it hits a tree."""
        if broken <= 0 or x < 14:
            return x, y, z
        k = (x - 14) / 33
        mid = math.exp(-(y / 9.0) ** 2)
        push = broken * k * k * (15 * mid + 4)
        return x - push, y * (1 + 0.05 * broken * k), z + broken * k * (1 - k) * 13 * (0.4 + mid) * (1 if z > 12 else 0.2) - broken * k * 0.8

    def quad(a, b, c, d, color, inside, **kw):
        p = [dent(*q) for q in (a, b, c, d)]
        sc.poly([p[0], p[1], p[2]], color, inside=inside, seed=0.4, **kw)
        sc.poly([p[0], p[2], p[3]], color, inside=inside, seed=0.4, **kw)
    xs = sorted({*np.linspace(-46, 47, 48).round(2), *[a + WHEEL * 1.22 * math.cos(t) for a in AXLES for t in np.linspace(0, math.pi, 13)]})
    middle = (0, 0, 14)

    def low(x):
        """Lower edge with the arches for the wheels."""
        for a in AXLES:
            d = abs(x - a)
            if d < WHEEL * 1.22 - 1e-6:
                return max(SILL, WHEEL + math.sqrt(max(0, (WHEEL * 1.22) ** 2 - d * d)))
        return SILL
    for s in (-1, 1):
        for x0, x1 in zip(xs, xs[1:]):
            if doors and -7.5 < x0 and x1 < 14.6 and s == 1:
                continue
            for i in range(6):
                z = [low(x) + (_belt(x) - low(x)) * (i + e) / 6 for e in (0, 1) for x in (x0, x1)]
                f = lambda x, h: 1 - 0.10 * max(0, (abs(x) - 36) / 11) ** 2                  # rounded towards both ends
                pts = [(x0, s * _side(z[0]) * f(x0, 0), z[0]), (x1, s * _side(z[1]) * f(x1, 0), z[1]), (x1, s * _side(z[3]) * f(x1, 0), z[3]), (x0, s * _side(z[2]) * f(x0, 0), z[2])]
                if z[2] - z[0] > 0.02 or z[3] - z[1] > 0.02:
                    quad(*pts, paint, middle)
        # Arches from below, a strip of rubber along the doors, handles.
        for a in AXLES:
            with sc.push(T(a, s * 10.6 - 4.6, WHEEL) @ Rx(-90)):
                sc.prism(0, 0, 0, 9.2, WHEEL * 1.2, DARK, n=24)
        for x0, x1 in ((-17.0, 19.8), (36.8, 45.5), (-44.5, -34.0)):
            if not (doors and s == 1 and x1 == 19.8):
                sc.box(x0, s * 17.15, 11.4, x1, s * 17.6, 12.3, DARK)
        for x in (-3.4, -21.0):
            if not (doors and s == 1 and x > -10):
                sc.box(x, s * 16.8, 15.8, x + 2.6, s * 17.35, 16.5, CHROME)
        for x in (14.5, -7.6, -23.6):                                                        # gaps of the doors
            if not (doors and s == 1 and x > -10):
                sc.box(x - 0.12, s * 16.5, 6.4, x + 0.12, s * (_side(12) + 0.05), BELT, DARK, sharp=True)
        # Mirrors
        if not (doors and s == 1):
            sc.box(12.6, s * 16.4, 19.2, 14.0, s * 19.6, 21.2, shade(paint, 0.9))
    # Hood, roof, rear, front, floor
    hood = [x for x in xs if x >= 14] if xs[-1] >= 47 else xs
    for x0, x1 in zip(hood, hood[1:]):
        for j in range(10):
            y0, y1 = (j / 5 - 1), ((j + 1) / 5 - 1)
            w0, w1 = _side(_belt(x0)) * (1 - 0.10 * max(0, (x0 - 36) / 11) ** 2), _side(_belt(x1)) * (1 - 0.10 * max(0, (x1 - 36) / 11) ** 2)
            up = lambda x, y: _belt(x) + 0.9 * (1 - y * y)
            quad((x0, y0 * w0, up(x0, y0)), (x1, y0 * w1, up(x1, y0)), (x1, y1 * w1, up(x1, y1)), (x0, y1 * w0, up(x0, y1)), paint, (20, 0, 5))
    wf = _side(12) * 0.90
    quad((47, -wf, SILL + 1), (47, wf, SILL + 1), (47, wf, _belt(47)), (47, -wf, _belt(47)), DARK, middle)
    quad((-46, -16.2, SILL), (-46, 16.2, SILL), (-46, 16.4, BELT), (-46, -16.4, BELT), paint, middle)
    sc.box(-45, -15.6, 3.6, 24, 15.6, 4.4, DARK)
    grille = [dent(47.1, y, z) for y, z in ((0, 13.4), (0, 9.8))]
    with sc.push(T(grille[0][0] - 47.1, 0, grille[0][2] - 13.4)):
        for z in np.arange(10.4, 15.6, 0.85):
            sc.box(47.0, -8.6, z, 47.7, 8.6, z + 0.4, CHROME)
        sc.box(47.0, -9.2, 9.8, 47.8, -8.5, 16.2, CHROME)
        sc.box(47.0, 8.5, 9.8, 47.8, 9.2, 16.2, CHROME)
    for s in (-1, 1):
        x, y, z = dent(47, s * 12.2, 13.0)
        on = lights and not (broken > 0.4 and s == 1)
        with sc.push(T(x, y, z) @ Ry(90)):
            sc.prism(0, 0, -0.4, 0.7, 2.7, CHROME, n=24)
            sc.prism(0, 0, 0.5, 0.95, 2.25, (255, 244, 214) if on else of((150, 160, 162), "glass"), n=24, emissive=on)
        sc.box(-47.0, s * 10.6, 11.0, -46.0, s * 15.8, 16.6, (255, 40, 26) if brake else of((128, 20, 18), "gloss"), emissive=brake)
        sc.box(-47.1, s * 10.6, 9.4, -46.0, s * 15.8, 10.9, of((206, 120, 40), "gloss"))
    bx, _, bz = dent(47, 0, 8)
    with sc.push(T(bx - 47, 0, 0) @ Rz(5 * broken) @ Rx(3 * broken)):
        sc.box(46.4, -16.4, 6.6, 49.4, 16.4, 9.4, CHROME)
        sc.box(49.2, -4.6, 6.9, 49.7, 4.6, 9.1, of((224, 222, 212), "plaster"))
    sc.box(-49.0, -16.2, 6.8, -45.8, 16.2, 9.4, CHROME)
    sc.box(-49.4, -4.8, 7.1, -48.9, 4.8, 9.2, of((224, 222, 212), "plaster"))
    # Pillars and roof
    front, rear = [(14.6, BELT), (4.4, ROOF)], [(-45.6, BELT), (-41.6, ROOF)]
    for s in (-1, 1):
        def bar(p, q, w):
            sc.beam((p[0], s * _side(p[1]), p[1]), (q[0], s * _side(q[1]), q[1]), w, w, paint)
        bar(front[0], front[1], 1.35)
        bar((-7.6, BELT), (-8.4, ROOF), 1.3)
        bar((-24.4, BELT), (-25.4, ROOF), 1.3)
        bar(rear[0], rear[1], 1.6)
        sc.beam((14.8, s * _side(BELT), BELT + 0.2), (-46, s * _side(BELT), BELT + 0.2), 0.7, 0.7, DARK)
        sc.beam((4.4, s * _side(ROOF), ROOF), (-41.6, s * _side(ROOF), ROOF), 1.3, 1.2, paint)
        # Windows: a little inside of the frame.
        w = lambda z: s * (_side(z) - 0.25)
        for a, b, c, d in (((13.9, 4.6), (-7.0, -7.8), 0, 0), ((-8.2, -9.0), (-23.8, -24.8), 0, 0), ((-25.0, -26.0), (-45.0, -41.4), 0, 0)):
            if doors and s == 1 and a[0] > 10:
                continue
            sc.poly([(a[0], w(BELT), BELT + 0.4), (b[0], w(BELT), BELT + 0.4), (b[1], w(ROOF), ROOF - 0.5), (a[1], w(ROOF), ROOF - 0.5)], GLASS)
    we, wr = _side(BELT) - 0.6, _side(ROOF) - 0.5
    sc.poly([(14.4, -we, BELT + 0.5), (14.4, we, BELT + 0.5), (4.5, wr, ROOF - 0.4), (4.5, -wr, ROOF - 0.4)], GLASS)
    sc.poly([(-45.5, -we, BELT + 0.5), (-45.5, we, BELT + 0.5), (-41.6, wr, ROOF - 0.4), (-41.6, -wr, ROOF - 0.4)], GLASS)
    for x0, x1 in zip(np.linspace(4.4, -41.6, 9), np.linspace(4.4, -41.6, 9)[1:]):
        for j in range(8):
            y0, y1 = j / 4 - 1, (j + 1) / 4 - 1
            up = lambda y: ROOF + 0.5 + 0.8 * (1 - y * y)
            sc.poly([(x0, y0 * wr, up(y0)), (x1, y0 * wr, up(y0)), (x1, y1 * wr, up(y1)), (x0, y1 * wr, up(y1))], paint, inside=(-18, 0, 0), seed=0.4)
            sc.poly([(x0, y0 * wr, up(y0) - 0.5), (x1, y0 * wr, up(y0) - 0.5), (x1, y1 * wr, up(y1) - 0.5), (x0, y1 * wr, up(y1) - 0.5)], of((158, 152, 138), "cloth"), inside=(-18, 0, 60), seed=0.4)
    sc.beam((4.4, -wr, ROOF + 0.2), (4.4, wr, ROOF + 0.2), 1.3, 1.0, paint)
    sc.beam((-41.6, -wr, ROOF + 0.2), (-41.6, wr, ROOF + 0.2), 1.3, 1.0, paint)
    _inside(sc)
    if doors:
        with sc.push(T(14.4, 16.4, 0) @ Rz(doors)):
            sc.box(-21.6, -0.7, 6.2, 0, 0.7, BELT, paint)
            sc.box(-21.4, -1.0, 6.4, -0.3, -0.6, BELT - 0.4, of((120, 108, 90), "cloth"))
            sc.beam((0, 0, BELT), (-9.6, -2.6, ROOF - 0.4), 1.0, 1.0, paint)
            sc.beam((-21.4, 0, BELT), (-22.0, -2.6, ROOF - 0.4), 1.0, 1.0, paint)
            sc.beam((-9.6, -2.6, ROOF - 0.4), (-22.0, -2.6, ROOF - 0.4), 1.0, 1.0, paint)
            sc.poly([(-0.6, 0, BELT + 0.3), (-21.0, 0, BELT + 0.3), (-21.6, -2.6, ROOF - 0.6), (-9.8, -2.6, ROOF - 0.6)], GLASS)
    if roof:
        _luggage(sc, rnd)
    return sc


def wheel():
    """One wheel around its hub."""
    sc = Scene()
    with sc.push(T(0, 0, -WHEEL)):
        sc.wheel(0, 0, WHEEL, 4.2)
        for s in (-1, 1):
            for i in range(5):
                a = i * 1.257
                x, z = WHEEL * 0.32 * math.cos(a), WHEEL + WHEEL * 0.32 * math.sin(a)
                sc.box(x - 0.5, s * 2.1, z - 0.5, x + 0.5, s * 2.35, z + 0.5, DARK)
    return sc


def hubs(steer=0.0, turn=0.0):
    """Where the four wheels are, for the front ones turned by [steer]. [turn]: how far they have rolled, in degrees."""
    return [T(x, s * 14.6, WHEEL) @ Rz(steer if x > 0 else 0) @ Ry(turn) for x in AXLES for s in (-1, 1)]


def _inside(sc):
    trim, black = of((86, 78, 66), "cloth"), of((44, 43, 42), "rubber")
    sc.box(10.6, -14.6, 9.0, 15.4, 14.6, BELT + 0.6, black)
    sc.box(9.8, 3.6, 15.0, 13.0, 11.6, BELT + 1.4, black)
    # Steering wheel in front of the driver, on the left.
    with sc.push(T(9.2, 7.4, 16.6) @ Ry(-62)):
        pts = [(3.5 * math.cos(a), 3.5 * math.sin(a), 0) for a in np.linspace(0, 2 * math.pi, 25)]
        for a, b in zip(pts, pts[1:]):
            sc.beam(a, b, 0.55, 0.55, black)
        sc.beam((-3.4, 0, 0), (3.4, 0, 0), 0.5, 0.9, black)
        sc.prism(0, 0, -0.5, 0.4, 0.95, black, n=16)
    for x, wide in ((0.0, False), (-17.5, True)):
        places = (0.0,) if wide else (-7.4, 7.4)
        for y in places:
            w = 13.8 if wide else 5.4
            sc.box(x - 4.2, y - w, 4.4, x + 5.0, y + w, 8.6, SEAT)
            with sc.push(T(x - 4.6, y, 8.6) @ Ry(-14)):
                sc.box(-1.6, -w, 0, 1.4, w, 12.4 if not wide else 11.2, SEAT)
                for h in ((-7.2, 7.2) if wide else (0.0,)):
                    sc.box(-1.1, h - 2.3, 12.6 if not wide else 11.4, 0.9, h + 2.3, 15.4 if not wide else 13.8, SEAT)
    # Bags behind the back seats, so that one sees: they have taken everything they could.
    for i, (x, y, z, a, b, c, col) in enumerate(((-33, -9, 7.4, 9, 6, 8, (122, 74, 54)), (-32, 4, 7.4, 8, 8, 7, (76, 84, 62)), (-40, 8, 7.4, 4, 6, 9, (148, 126, 88)), (-38, -4, 7.4, 5, 5, 11, (92, 96, 108)))):
        with sc.push(T(x, y, z) @ Rz(i * 9 - 14)):
            sc.box(-a, -b / 1.2, 0, a * 0.6, b / 1.2, c, of(col, "cloth"))


def _luggage(sc, rnd):
    top = ROOF + 1.5
    for x in (-2.0, -34.0):
        sc.beam((x, -13.6, top + 0.5), (x, 13.6, top + 0.5), 0.9, 0.8, DARK)
        for y in (-12.6, 12.6):
            sc.box(x - 1.0, y - 0.7, ROOF, x + 1.0, y + 0.7, top + 0.4, DARK)
    for y in (-12.8, 12.8):
        sc.beam((2.0, y, top + 1.0), (-38.0, y, top + 1.0), 0.8, 0.8, DARK)
    items = ((-11, -6.0, 9.4, 5.6, 5.2, (128, 82, 54), 3), (-12, 6.4, 8.4, 5.2, 6.4, (72, 88, 74), -5), (-28, -5.2, 7.6, 6.4, 6.0, (96, 74, 62), -2), (-28.5, 7.2, 6.8, 4.6, 4.6, (150, 136, 104), 6))
    for x, y, a, b, h, col, turn in items:
        with sc.push(T(x, y, top + 0.9) @ Rz(turn)):
            sc.box(-a, -b, 0, a, b, h, of(col, "cloth"))
            for k in (-0.55, 0.55):
                sc.box(a * k - 0.35, -b - 0.12, -0.1, a * k + 0.35, b + 0.12, h + 0.14, of((56, 46, 38), "rubber"))
            sc.box(-1.4, b, h * 0.45, 1.4, b + 0.7, h * 0.62, of((56, 46, 38), "rubber"))
    # A rolled blanket, a teddy that somebody could not leave behind.
    with sc.push(T(-20.0, -11.0, top + 8.0) @ Rx(-90)):
        sc.prism(0, 0, 0, 21.0, 2.2, of((156, 70, 58), "cloth"), n=18)
    for p in ((-12.0, 0.0), (-28.0, 0.0)):
        sc.beam((p[0], -13.2, top + 1.0), (p[0], -6, top + 7.6), 0.35, 0.35, of((186, 150, 60), "cloth"))
        sc.beam((p[0], -6, top + 7.6), (p[0], 6, top + 7.9), 0.35, 0.35, of((186, 150, 60), "cloth"))
        sc.beam((p[0], 6, top + 7.9), (p[0], 13.2, top + 1.0), 0.35, 0.35, of((186, 150, 60), "cloth"))
