"""Parts that the city, the outposts, the special places and the fortresses share (0.4.0). Same primitives as models.py, muted colors."""
import math
import random
import iso3d
from iso3d import Rx, Ry, Rz, S, T, live, made, material, of, shade
from models import P, t

LIT = P['window_lit']

def vary(rnd, c, a=0.08):
    """The same color, a little brighter or darker."""
    return shade(c, 1 + rnd.uniform(-a, a))

def stones(sc, side, pos, a0, a1, z0, z1, col, rnd, bw=11, bh=7, amount=0.13):
    """Stones in courses on a wall. side x: the face at x = pos, a runs along y; side y: the face at y = pos, a runs along x."""
    if material(col)[0] != 'masonry':
        (sc.decal_x if side == 'x' else sc.decal_y)(pos, a0 + 0.4, a1 - 0.4, z0, z1 - 0.4, of(col, 'masonry', bw, bh), off=0.25)

def ribs(sc, side, pos, a0, a1, z0, z1, col, step=5.0, k=0.8):
    """Corrugated sheet on a wall."""
    (sc.decal_x if side == 'x' else sc.decal_y)(pos, a0, a1, z0, z1, of(col, 'sheet', max(2.6, step * 0.8), 40), off=0.3)

def window(sc, side, pos, a, z, w=8, h=11, lit=False, frame=None):
    f = sc.decal_x if side == 'x' else sc.decal_y
    if frame:
        f(pos, a - w / 2 - 1.5, a + w / 2 + 1.5, z - 1.5, z + h + 1.5, frame, off=0.5)
    f(pos, a - w / 2, a + w / 2, z, z + h, LIT if lit else P['window'], off=0.8, emissive=lit)

def steam(sc, x, y, z, k=1.0, seed=1, n=7, col=(236, 236, 232)):
    if "smoke" in live.now:
        return sc.mark("smoke", (x, y, z), k, col)
    rnd = random.Random(seed)
    pts = [(x + rnd.uniform(-2, 2) * k + i * 2.2 * k, y - i * 2.2 * k + rnd.uniform(-2, 2) * k, z + i * 9 * k, (6 + i * 2.6) * k,
        150 - i * 17) for i in range(n)]

    def fn(d, to):
        for a, b, c, r, al in pts:
            px, py = to((a, b, c))
            q = r * iso3d.SS * iso3d.K
            d.ellipse((px - q, py - q * 0.82, px + q, py + q * 0.82), fill=(*col, max(20, al)))
    sc.overlay(fn)

def container(sc, x0, y0, x1, y1, z, c, h=21):
    c = of(c, 'sheet', 4, 60)
    sc.box(x0, y0, z, x1, y1, z + h, c, top=shade(c, 1.1))
    ribs(sc, 'x', x1, y0 + 2, y1 - 2, z + 2, z + h - 2, c, 4.4)
    ribs(sc, 'y', y1, x0 + 2, x1 - 2, z + 2, z + h - 2, c, 4.4)

def masonry(sc, x0, y0, z0, x1, y1, z1, col, rnd, top=None, bw=11, bh=7):
    sc.box(x0, y0, z0, x1, y1, z1, col, top=top or shade(col, 1.1))
    stones(sc, 'x', x1, y0, y1, z0, z1, col, rnd, bw=bw, bh=bh)
    stones(sc, 'y', y1, x0, x1, z0, z1, col, rnd, bw=bw, bh=bh)

PANEL = of((206, 210, 211), 'panel')
GRAPHITE = of((66, 70, 77), 'metal')
BLUE_GLASS = of((92, 122, 142), 'glass', 6)
STAINLESS = of((172, 179, 184), 'metal')

def control_tower(sc, x, y, h, dome=False):
    """Tower with a glazed room on top."""
    sc.prism(x, y, 0, 4, 12, GRAPHITE, n=16)
    sc.prism(x, y, 4, h, 8, PANEL, n=16, r_top=6.5)
    sc.prism(x, y, h, h + 4, 7, GRAPHITE, n=16, r_top=13)
    sc.prism(x, y, h + 4, h + 14, 12, BLUE_GLASS, n=16, r_top=14)
    for i in range(16):
        a = 2 * math.pi * i / 16
        sc.beam((x + math.cos(a) * 12.2, y + math.sin(a) * 12.2, h + 4), (x + math.cos(a) * 14.2, y + math.sin(a) * 14.2, h + 14), 0.9, 0.9, PANEL)
    sc.prism(x, y, h + 14, h + 17, 15, PANEL, n=16)
    if dome:
        sc.sphere(x, y, h + 25, 11, (228, 232, 234), n=14, rings=8)
    else:
        sc.box(x - 0.8, y - 0.8, h + 17, x + 0.8, y + 0.8, h + 34, GRAPHITE)
        sc.sphere(x, y, h + 35, 1.8, P['red'], n=6, rings=3, emissive=True)

def round_tank(sc, x, y, r, h, c=PANEL):
    sc.prism(x, y, 0, 3, r + 1, GRAPHITE, n=18)
    sc.prism(x, y, 3, h, r, c, n=18)
    sc.dome(x, y, h, r, shade(c, 1.02), n=18, rings=4)
    sc.prism(x, y, h * 0.62, h * 0.62 + 2.4, r + 0.5, (96, 116, 132), n=18)

def wind_turbine(sc, x, y, h, turn=0, k=1.0):
    sc.prism(x, y, 0, h, 2.2 * k, PANEL, n=10, r_top=1.3 * k)
    sc.box(x - 2 * k, y - 3 * k, h - 1, x + 4 * k, y + 3 * k, h + 3 * k, PANEL)
    if "rotor" in live.now and turn is not None and turn < 30:
        return sc.mark("rotor", (x, y, h), k)
    for i in range(3):
        a = math.radians(turn + 120 * i)
        sc.beam((x + 5 * k, y, h + 1), (x + 5 * k, y + math.cos(a) * 26 * k, h + 1 + math.sin(a) * 26 * k), 1.0, 2.6 * k, (232, 236, 238))

WORN = dict(concrete=of((128, 125, 119), 'concrete'), plaster=of((140, 131, 116), 'plaster'), brick=of((126, 88, 72), 'masonry', 5.2, 2.2),
    steel=of((100, 105, 110), 'paint'), dark=of((86, 85, 84), 'concrete'), roof=of((88, 86, 84), 'roofing'), glass=of((66, 80, 92), 'window'),
    rubble=of((118, 111, 102), 'concrete'), wood=of((102, 82, 64), 'wood'), moss=of((92, 108, 66), 'grass'))
DARK = of((40, 42, 48), 'hole')

def tree(sc, x, y, k=1.0):
    sc.thing('tree', x, y, 0, 40 * k, of((110, 130, 70), 'leaf'))

def windows(sc, side, pos, a0, a1, z0, z1, n, m, rnd, c=DARK, whole=0.5, wide=0.56, high=0.52):
    """n x m windows on a wall, some with glass, most of them dark."""
    for j in range(m):
        for i in range(n):
            a = a0 + (i + 0.5) * (a1 - a0) / n
            z = z0 + (j + 0.34) * (z1 - z0) / m
            w = (a1 - a0) / n * wide / 2
            h = (z1 - z0) / m * high
            q = rnd.random()
            col = c if q > whole * 0.5 else WORN['glass'] if q > 0.06 else of((104, 92, 76), 'wood')
            (sc.decal_x if side == 'x' else sc.decal_y)(pos, a - w, a + w, z, z + h, col, off=0.5)

def rubble(sc, x0, y0, x1, y1, n, rnd, h=8, colors=None):
    for _ in range(n):
        x, y, s = (rnd.uniform(x0, x1), rnd.uniform(y0, y1), rnd.uniform(2, 7))
        c = vary(rnd, rnd.choice(colors or (WORN['rubble'], WORN['concrete'], WORN['dark'], WORN['brick'])), 0.12)
        with sc.push(T(x, y, 0) @ Rz(rnd.uniform(0, 90)) @ Ry(rnd.uniform(-22, 22))):
            sc.box(-s, -s * 0.6, 0, s, s * 0.6, rnd.uniform(1.5, h), c)

def rebar(sc, x, y, z, n, rnd, l=14):
    for _ in range(n):
        sc.beam((x + rnd.uniform(-5, 5), y + rnd.uniform(-5, 5), z), (x + rnd.uniform(-9, 9), y + rnd.uniform(-9, 9), z + rnd.uniform(0.4, 1) * l),
            1, 1, (110, 78, 62))

def cells(sc, x0, y0, x1, y1, m, n, height, wall, rnd, floor=14, with_windows=True, roof=None):
    """A building of m x n cells with a height of its own each: it collapses in steps and shows its floors."""
    dx, dy = ((x1 - x0) / m, (y1 - y0) / n)
    H = [[max(0, height(i, j)) for j in range(n)] for i in range(m)]
    for i in range(m):
        for j in range(n):
            h = H[i][j]
            if h <= 0:
                continue
            c = vary(rnd, wall, 0.025)
            a, b = (x0 + i * dx, y0 + j * dy)
            sc.box(a, b, 0, a + dx, b + dy, h, c, top=roof or shade(wall, 0.78), part=900)
            nx, ny = (H[i + 1][j] if i < m - 1 else 0, H[i][j + 1] if j < n - 1 else 0)
            k = int(round(h / floor))
            for q in range(k):
                z = q * h / k
                if with_windows and z >= nx - 1:
                    if cell_window if i == m - 1 or nx < z else None:
                        cell_window(sc, 'x', a + dx, b, b + dy, z, h / k, rnd, i == m - 1)
                if with_windows and z >= ny - 1:
                    cell_window(sc, 'y', b + dy, a, a + dx, z, h / k, rnd, j == n - 1)
    return H

def cell_window(sc, side, pos, a0, a1, z, h, rnd, outside):
    f = sc.decal_x if side == 'x' else sc.decal_y
    w = a1 - a0
    if outside:
        q = rnd.random()
        f(pos, a0 + w * 0.2, a1 - w * 0.2, z + h * 0.3, z + h * 0.82, DARK if q > 0.3 else WORN['glass'] if q > 0.08 else of((106, 92, 74), 'wood'), off=0.5)
    else:
        f(pos, a0 + 0.6, a1 - 0.6, z + 1.6, z + h - 1, of((58, 54, 52), 'hole', 9), off=0.4)

# Side views (x, z) from the back bumper over the roof to the front, and the faces that are windows
SEDAN = ((-10.5, 1.7), (-10.7, 3.4), (-10.2, 5.2), (-6.6, 5.7), (-4.3, 8.9), (1.2, 9.0), (4.7, 5.9), (9.4, 5.1), (10.6, 3.6), (10.5, 1.7)), (3, 5)
WAGON = ((-10.5, 1.7), (-10.7, 3.4), (-10.3, 5.6), (-9.0, 8.9), (1.4, 9.1), (4.9, 5.9), (9.4, 5.1), (10.6, 3.6), (10.5, 1.7)), (2, 4)

@made('paint')
def car(sc, x, y, a, c, burnt=False, k=1.0):
    """A small car, sedan or wagon."""
    wagon = (c[0] + c[1] * 3) % 3 == 0
    profile, glass = WAGON if wagon else SEDAN
    c = of(shade(c, 0.62) if burnt else c, 'paint')
    with sc.push(T(x, y, 0) @ Rz(a) @ S(k)):
        for dx in (-6.4, 6.4):
            for dy in (-4.1, 4.1):
                sc.wheel(dx, dy, 2.0, 1.7)
        sc.box(-10.0, -4.4, 1.3, 10.0, 4.4, 2.4, (44, 44, 46))
        sc.hull(profile, lambda z: 4.75 if z <= 5.95 else 4.75 - (z - 5.95) * 0.34, c, () if burnt else glass)
        pane = of((58, 68, 76) if not burnt else (26, 25, 25), 'glass' if not burnt else 'rubber')
        back, top0 = (-9.3, -8.7) if wagon else (-5.6, -3.9)
        for s in (-1, 1):
            for x0, x1, t0, t1 in ((back + 0.6, -1.4, top0 + 0.3, -1.4), (-0.7, 3.4, -0.7, 0.9)):
                y0, y1 = s * 4.79, s * 3.98
                sc.quad2([(x0, y0, 6.1), (x1, y0, 6.1), (t1, y1, 8.4), (t0, y1, 8.4)], pane)
        for s in (-3.4, 3.4):
            sc.box(10.2, s - 0.8, 3.4, 10.75, s + 0.8, 4.4, of((214, 210, 196), 'panel'))
            sc.box(-10.9, s - 0.8, 3.7, -10.4, s + 0.8, 4.7, of((120, 36, 30), 'paint'))

CAR_COLORS = ((112, 66, 58), (86, 98, 112), (128, 124, 116), (94, 100, 82), (76, 76, 80), (138, 116, 78), (104, 82, 70))

@made('paint')
def bus(sc, x, y, a, c=(142, 116, 70)):
    with sc.push(T(x, y, 0) @ Rz(a)):
        sc.box(-25, -6.5, 2, 25, 6.5, 17, c, top=shade(c, 1.1))
        for dx in (-16, 16):
            sc.box(dx - 3, -7, 0, dx + 3, 7, 5, (34, 34, 36))
        for i in range(6):
            sc.decal_y(6.5, -22 + i * 7.4, -16.5 + i * 7.4, 9, 14.5, DARK if i % 3 else WORN['glass'])
        sc.decal_x(25, -5, 5, 8, 15, WORN['glass'])

PAINT = dict(white=of((192, 190, 182), 'plaster'), red=of((152, 62, 52), 'paint'), sheet=of((140, 146, 148), 'sheet', 3.2), yellow=of((164, 134, 68), 'paint'),
    olive=of((98, 104, 74), 'paint'), rust=of((134, 88, 66), 'paint'), concrete=of((150, 147, 139), 'concrete'), roof=of((92, 92, 92), 'roofing'),
    light=of((172, 165, 150), 'plaster'))

def fence(sc, x0, y0, x1, y1, gap=None, h=15, c=(116, 120, 122)):
    """Wire fence around a yard. gap: the part of the front right side that stays open for the road."""

    def run(ax, ay, bx, by, front):
        L = math.hypot(bx - ax, by - ay)
        n = max(2, round(L / 17))
        for i in range(n + 1):
            q = i / n
            X, Y = (ax + (bx - ax) * q, ay + (by - ay) * q)
            if front and gap and (gap[0] < q < gap[1]):
                continue
            sc.box(X - 0.9, Y - 0.9, 0, X + 0.9, Y + 0.9, h, c)
            if i < n and (not (front and gap and (gap[0] < (i + 1) / n < gap[1]))):
                X2, Y2 = (ax + (bx - ax) * (i + 1) / n, ay + (by - ay) * (i + 1) / n)
                for z in (h * 0.35, h * 0.68, h - 0.6):
                    sc.beam((X, Y, z), (X2, Y2, z), 0.7, 0.7, c)
    run(x0, y0, x1, y0, False)
    run(x0, y0, x0, y1, False)
    run(x0, y1, x1, y1, False)
    run(x1, y0, x1, y1, True)

@made('paint')
def truck(sc, x, y, a, c=(98, 104, 96), load=None):
    with sc.push(T(x, y, 0) @ Rz(a)):
        for dx in (-15, -8, 14):
            sc.box(dx - 2.6, -7, 0, dx + 2.6, 7, 5, (34, 34, 36))
        sc.box(-22, -6, 4, 20, 6, 6.5, (60, 62, 64))
        sc.box(10, -6, 6, 21, 6, 17, c)
        sc.decal_x(21, -5, 5, 11, 16, WORN['glass'])
        sc.box(-22, -6.5, 6.5, 8, 6.5, 16 if not load else 9, shade(c, 0.92) if not load else (84, 80, 74))
        if load == 'logs':
            for j in range(2):
                for i in range(3 - j):
                    sc.box(-22, -5 + i * 4, 9 + j * 3.6, 8, -1.6 + i * 4, 12.4 + j * 3.6, P['bark'])

@made('paint')
def tank(sc, x, y, a, c=(96, 104, 72)):
    with sc.push(T(x, y, 0) @ Rz(a)):
        sc.box(-16, -9, 0, 16, -5, 6, (52, 52, 50))
        sc.box(-16, 5, 0, 16, 9, 6, (52, 52, 50))
        sc.box(-15, -7, 3, 15, 7, 9, c)
        sc.prism(-2, 0, 9, 14, 7, shade(c, 1.05), n=10, r_top=5.6)
        sc.beam((3, 0, 11.5), (24, 0, 12.5), 1.8, 1.8, shade(c, 0.8))

def field_tent(sc, x, y, l=40, b=24, h=19, c=PAINT['white'], cross=True):
    c = of(c, 'cloth', 11)
    sc.gable(x, y, x + l, y + b, 0, h, c, shade(c, 0.85), ridge='x')
    if cross:
        for u0, u1, v0, v1 in ((-5, 5, -1.7, 1.7), (-1.7, 1.7, -5, 5)):
            sc.poly([(x + l / 2 + u0, y + b * 0.78 + v0 * 0.5, h * 0.44 - v0 * 0.78),
                (x + l / 2 + u1, y + b * 0.78 + v0 * 0.5, h * 0.44 - v0 * 0.78), (x + l / 2 + u1, y + b * 0.78 + v1 * 0.5,
                    h * 0.44 - v1 * 0.78), (x + l / 2 + u0, y + b * 0.78 + v1 * 0.5, h * 0.44 - v1 * 0.78)], PAINT['red'], inside=(x + l / 2, y, 0),
                        casts=False)

def block(sc, x0, y0, x1, y1, h, c, m, rnd, z=0, roof=None, k=1.0):
    sc.box(x0, y0, z, x1, y1, z + h, c, top=roof or PAINT['roof'])
    sc.box(x0 - 1.4, y0 - 1.4, z + h, x1 + 1.4, y1 + 1.4, z + h + 2.6, shade(c, 1.06), top=roof or PAINT['roof'])
    windows(sc, 'x', x1, y0 + 2, y1 - 2, z + 2, z + h, max(1, round((y1 - y0) / 13)), m, rnd, whole=0.9)
    windows(sc, 'y', y1, x0 + 2, x1 - 2, z + 2, z + h, max(1, round((x1 - x0) / 13)), m, rnd, whole=0.9)
