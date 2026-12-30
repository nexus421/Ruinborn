"""The eight fortresses (E-137): each one is a design of its own, from corrugated iron to nuclear fusion. Two tiles wide."""
import math
import random
from iso3d import Rx, Ry, Rz, S, Scene, T, of, shade
from base_shapes import coil
from models import P, barrel, crate, flag, sandbags, t
from parts import (BLUE_GLASS, GRAPHITE, LIT, PANEL, STAINLESS, container, control_tower, masonry, ribs, round_tank, steam, vary, wind_turbine,
    window)

def crenels(sc, x0, y0, x1, y1, z, col, h=7, w=7, gap=6, inset=0, front=False):
    """[front]: only the two sides one sees from outside, whoever stands behind them is drawn in between."""

    def run(ax, ay, bx, by, dx, dy):
        L = math.hypot(bx - ax, by - ay)
        n = max(1, int(round((L + gap) / (w + gap))))
        st = (L - w) / max(1, n - 1)
        for i in range(n):
            px, py = (ax + (bx - ax) * (i * st) / L, ay + (by - ay) * (i * st) / L)
            sc.box(px, py, z, px + (w if dx else 4), py + (w if dy else 4), z + h, col, top=shade(col, 1.15))
    if not front:
        run(x0, y0, x1, y0, 1, 0)
        run(x0, y0, x0, y1, 0, 1)
    run(x0, y1 - 4, x1, y1 - 4, 1, 0)
    run(x1 - 4, y0, x1 - 4, y1, 0, 1)

def round_tower(sc, x, y, r, h, col, roof=None, rnd=None, z0=0, roof_h=30, over=4, slit=True, n=18, band=True):
    sc.prism(x, y, z0, z0 + 5, r + 2.5, shade(col, 0.86), n=n)
    sc.prism(x, y, z0, z0 + h, r, col, n=n)
    if band:
        sc.prism(x, y, z0 + h - 7, z0 + h, r + 3, shade(col, 1.06), n=n)
    if slit:
        for a in (18, 72):
            q = math.radians(a)
            cx, cy = (x + math.cos(q) * (r + 0.2), y + math.sin(q) * (r + 0.2))
            ux, uy = (-math.sin(q) * 2.6, math.cos(q) * 2.6)
            z = z0 + h * 0.5
            sc.poly([(cx - ux, cy - uy, z), (cx + ux, cy + uy, z), (cx + ux, cy + uy, z + 12), (cx - ux, cy - uy, z + 12)], LIT, inside=(x, y, z),
                casts=False, emissive=True)
    if roof:
        sc.cone(x, y, z0 + h, z0 + h + roof_h, r + over, roof, n=n)
    else:
        for i in range(0, n, 2):
            a = 2 * math.pi * (i + 0.5) / n
            sc.box(x + math.cos(a) * r - 2.6, y + math.sin(a) * r - 2.6, z0 + h, x + math.cos(a) * r + 2.6, y + math.sin(a) * r + 2.6, z0 + h + 7,
                shade(col, 1.08))

# Where the flag of each headquarters flies: x, y, foot and top of its pole
FLAGS = dict(tin=(46, -34, 0, 74), castle=(-16, -16, 129, 166), citadel=(12, 14, 68, 104), mine=(58, 6, 0, 74), power_plant=(58, -8, 0, 66),
    rocket_base=(58, -12, 0, 72), research_center=(60, -4, 0, 66), fusion_fortress=(12, -12, 121, 160))

def raise_flag(sc, name, f, n):
    """With n = 0 only the pole: inside the base the app draws the cloth itself, so that it moves."""
    x, y, z0, z1 = FLAGS[name]
    if n:
        flag(sc, x, y, z0, z1, P['blue'], f, n, 24, 14)
    else:
        sc.box(x - 1.2, y - 1.2, z0, x + 1.2, y + 1.2, z1 + 3, (96, 96, 104))
        sc.sphere(x, y, z1 + 4, 1.8, P['yellow'], n=6, rings=3)

def court(sc, N, c, inset=0.05):
    sc.box(t(inset), t(inset), 0, t(N - inset), t(N - inset), 0.6, c, ground=True, casts=False)

NEAR = 0.1
FAR = 1.9

def back_first():
    a, b = (NEAR, FAR)
    return [(a, a, b, a, 'x'), (a, a, a, b, 'y'), (a, b, b, b, 'x'), (b, a, b, 0.78, 'y'), (b, 1.22, b, b, 'y')]

ZINC = of((154, 159, 162), 'sheet', 3.6)
RUST = of((140, 92, 64), 'sheet', 3.6)
BLUE = of((98, 113, 122), 'sheet', 3.6)
GRAY = of((122, 120, 108), 'sheet', 3.6)

def tin_wall(sc, rnd):
    for x0, y0, x1, y1, d in back_first():
        L = x1 - x0 or y1 - y0
        n = max(2, round(L / 0.26))
        for i in range(n):
            c = rnd.choice((ZINC, ZINC, RUST, BLUE, GRAY, RUST))
            h = rnd.uniform(24, 34)
            u, v = (i / n, (i + 1) / n)
            if d == 'x':
                xa, xb = (t(x0 + L * u), t(x0 + L * v))
                sc.box(xa, t(y0) - 2, 0, xb, t(y0) + 2, h, c, top=shade(c, 1.2))
                ribs(sc, 'y', t(y0) + 2, xa + 1, xb - 1, 1, h - 1, c, 4)
            else:
                ya, yb = (t(y0 + L * u), t(y0 + L * v))
                sc.box(t(x0) - 2, ya, 0, t(x0) + 2, yb, h, c, top=shade(c, 1.2))
                ribs(sc, 'x', t(x0) + 2, ya + 1, yb - 1, 1, h - 1, c, 4)

def tin_tower(sc, x, y, rnd, flip=False):
    a, b = (19, 10) if flip else (10, 19)
    c1, c2 = rnd.sample((RUST, BLUE, (112, 116, 92), (150, 104, 66)), 2)
    container(sc, x - a, y - b, x + a, y + b, 0, c1, 23)
    container(sc, x - b, y - a, x + b, y + a, 23, c2, 21)
    for dx, dy in ((-7, -7), (7, -7), (-7, 7), (7, 7)):
        sc.box(x + dx - 1, y + dy - 1, 44, x + dx + 1, y + dy + 1, 62, P['metal_dk'])
    sc.box(x - 11, y - 11, 62, x + 11, y + 11, 64.5, ZINC, top=shade(ZINC, 1.12))
    sc.box(x - 9, y - 9, 44, x + 9, y + 9, 50, (150, 134, 100))

def tin_hq(sc, f=0, n=1):
    sc.halfcyl(-52, 34, -14, 0, 34, ZINC, shade(ZINC, 0.8), n=14)
    for x in range(-48, 34, 8):
        sc.halfcyl(x, x + 2.2, -14, 0, 34.8, shade(ZINC, 0.84), n=14)
    sc.decal_x(34, -26, -2, 0, 23, (74, 66, 60))
    sc.decal_x(34, -14.6, -13.4, 0, 23, (44, 40, 38), off=0.8)
    window(sc, 'x', 34, -14, 25, 9, 5, True)
    sc.prism(-22, -20, 28, 60, 3, P['metal_dk'], n=8)
    sc.prism(-22, -20, 60, 63, 5, P['metal_dk'], n=8)
    steam(sc, -22, -20, 68, 0.7, 3, 5, (150, 148, 146))
    container(sc, -44, 32, 2, 52, 0, BLUE, 21)
    container(sc, -38, 32, -4, 50, 21, RUST, 19)
    container(sc, 44, 18, 62, 50, 0, (112, 116, 92), 20)
    for i in range(3):
        sc.poly([(-34 + i * 10, 34, 41), (-26 + i * 10, 34, 41), (-26 + i * 10, 45, 46), (-34 + i * 10, 45, 46)][::-1], (48, 62, 84), two_sided=True)
    barrel(sc, 26, 36, 0, 5, 15, RUST)
    barrel(sc, 36, 38, 0, 5, 15, (92, 98, 88))
    crate(sc, 18, 46, 0, 30, 58, 11)
    raise_flag(sc, 'tin', f, n)

def tin(f=0, n=1):
    sc = Scene()
    rnd = random.Random(4)
    court(sc, 2, P['dirt'])
    tin_wall(sc, rnd)
    for i, (x, y) in enumerate(((NEAR, NEAR), (FAR, NEAR), (NEAR, FAR), (FAR, FAR))):
        tin_tower(sc, t(x), t(y), rnd, i % 2 == 0)
    with sc.push(T(t(0.98), t(0.98)) @ S(0.98)):
        tin_hq(sc, f, n)
    return sc

STONE = of((156, 149, 136), 'masonry', 11, 6)
SLATE = of((78, 83, 93), 'tiles')
WOOD = of((108, 80, 56), 'wood')

def castle_wall(sc, rnd):
    for x0, y0, x1, y1, d in back_first():
        w = 5
        xa, ya, xb, yb = (t(x0) - (w if d == 'y' else 0), t(y0) - (w if d == 'x' else 0), t(x1) + (w if d == 'y' else 0),
            t(y1) + (w if d == 'x' else 0))
        masonry(sc, xa, ya, 0, xb, yb, 34, STONE, rnd)
        L = xb - xa if d == 'x' else yb - ya
        m = int(L / 13)
        for i in range(m):
            q = (i + 0.25) * L / m
            if d == 'x':
                sc.box(xa + q, yb - 3.5, 34, xa + q + 7, yb, 41, STONE, top=shade(STONE, 1.18))
            else:
                sc.box(xb - 3.5, ya + q, 34, xb, ya + q + 7, 41, STONE, top=shade(STONE, 1.18))

def castle_hq(sc, f=0, n=1):
    rnd = random.Random(9)
    masonry(sc, -44, -44, 0, 12, 12, 92, STONE, rnd)
    sc.box(-47, -47, 86, 15, 15, 92, shade(STONE, 0.94), top=shade(STONE, 1.05))
    crenels(sc, -47, -47, 15, 15, 92, STONE, 8, 7, 6)
    sc.prism(-16, -16, 92, 128, 34, SLATE, n=4, r_top=6, rot=45)
    sc.prism(-16, -16, 128, 131, 7, shade(SLATE, 1.3), n=4, rot=45)
    for z in (26, 58):
        for a in (-32, -16, 0):
            window(sc, 'x', 12, a, z, 5, 13, z == 58)
            window(sc, 'y', 12, a, z, 5, 13, z == 26)
    round_tower(sc, 12, -44, 11, 116, STONE, SLATE, roof_h=34, n=16)
    masonry(sc, -44, 24, 0, 24, 54, 30, (166, 158, 144), rnd)
    sc.gable(-48, 20, 28, 58, 30, 27, SLATE, (166, 158, 144))
    for i, a2 in enumerate((-34, -18, -2, 14)):
        window(sc, 'y', 54, a2, 9, 5, 14, i % 2 == 0)
    sc.decal_x(24, 34, 44, 0, 18, WOOD)
    raise_flag(sc, 'castle', f, n)
    sc.prism(44, 14, 0, 8, 8, STONE, n=10, top=(40, 44, 52))
    for d in (-7, 7):
        sc.box(44 + d - 1, 13, 8, 44 + d + 1, 15, 24, WOOD)
    sc.gable(34, 6, 54, 22, 24, 8, WOOD, ridge='x')

def gatehouse(sc, x, h, col, rnd, roof=None):
    for y in (0.74, 1.26):
        masonry(sc, x - 9, t(y) - 9, 0, x + 9, t(y) + 9, h, col, rnd)
        crenels(sc, x - 10, t(y) - 10, x + 10, t(y) + 10, h, col, 6, 5, 4)
    sc.box(x - 6, t(0.8), h - 22, x + 6, t(1.2), h - 6, col, top=shade(col, 1.12))
    sc.box(x - 2, t(0.84), 0, x + 1, t(1.16), h - 22, WOOD)

def castle(f=0, n=1):
    sc = Scene()
    rnd = random.Random(2)
    court(sc, 2, (124, 118, 88))
    castle_wall(sc, rnd)
    gatehouse(sc, t(FAR), 50, STONE, rnd)
    for x, y in ((NEAR, NEAR), (FAR, NEAR), (NEAR, FAR), (FAR, FAR)):
        round_tower(sc, t(x), t(y), 15, 60, STONE, SLATE, roof_h=32)
    with sc.push(T(t(0.95), t(0.95)) @ S(0.92)):
        castle_hq(sc, f, n)
    return sc

BRICK = of((146, 94, 74), 'masonry', 6, 2.6)
LEDGE = of((190, 180, 160), 'concrete')
GRASS = of((104, 118, 66), 'grass')
TILES = of((146, 86, 62), 'tiles', 4, 4, 1)

def rampart(sc, pts, h, inset, col, top, ledge=LEDGE, z0=0):
    cx = sum((p[0] for p in pts)) / len(pts)
    cy = sum((p[1] for p in pts)) / len(pts)

    def ins(p, d):
        dx, dy = (p[0] - cx, p[1] - cy)
        L = math.hypot(dx, dy)
        return (cx + dx * (L - d) / L, cy + dy * (L - d) / L)
    up = [ins(p, inset) for p in pts]
    cap = [ins(p, inset - 1.5) for p in pts]
    inner = [ins(p, inset + 6) for p in pts]
    n = len(pts)
    for i in range(n):
        j = (i + 1) % n
        mx, my = ((pts[i][0] + pts[j][0]) / 2, (pts[i][1] + pts[j][1]) / 2)
        ex, ey = (pts[j][1] - pts[i][1], pts[i][0] - pts[j][0])
        if ex * (mx - cx) + ey * (my - cy) < 0:
            ex, ey = (-ex, -ey)
        L = math.hypot(ex, ey)
        q = (mx - ex / L * 20, my - ey / L * 20, h / 2 - 10)
        part = sc.new_part()
        sc.poly([(*pts[i], z0), (*pts[j], z0), (*up[j], h), (*up[i], h)], col, inside=q, part=part)
        for z in (0.33, 0.62):
            u = lambda p, r: (p[0] + (r[0] - p[0]) * z, p[1] + (r[1] - p[1]) * z, h * z)
            a, b = (u(pts[i], up[i]), u(pts[j], up[j]))
            d = 1.1
            sc.poly([(a[0] + ex / L * 0.3, a[1] + ey / L * 0.3, a[2]), (b[0] + ex / L * 0.3, b[1] + ey / L * 0.3, b[2]),
                (b[0] + ex / L * 0.3, b[1] + ey / L * 0.3, b[2] + d), (a[0] + ex / L * 0.3, a[1] + ey / L * 0.3, a[2] + d)], shade(col, 0.84),
                    inside=q, casts=False, part=part)
        sc.poly([(*cap[i], h), (*cap[j], h), (*cap[j], h + 4), (*cap[i], h + 4)], ledge, inside=q)
    sc.poly([(*p, h + 4) for p in cap], ledge, inside=(cx, cy, 0))
    sc.poly([(*p, h + 4.4) for p in inner], top, inside=(cx, cy, 0))

def star(c, a, b, e):
    q = [(-a + b, -a), (a - b, -a), (a - b * 0.55, -a - e * 0.55), (a + e, -a - e), (a + e * 0.55, -a + b * 0.55), (a, -a + b), (a, a - b),
        (a + e * 0.55, a - b * 0.55), (a + e, a + e), (a - b * 0.55, a + e * 0.55), (a - b, a), (-a + b, a), (-a + b * 0.55, a + e * 0.55), (-a - e,
            a + e), (-a - e * 0.55, a - b * 0.55), (-a, a - b), (-a, -a + b), (-a - e * 0.55, -a + b * 0.55), (-a - e, -a - e),
                (-a + b * 0.55, -a - e * 0.55)]
    return [(c + x, c + y) for x, y in q]

def long_house(sc, x0, y0, x1, y1, h, r, ridge, wall=(206, 192, 166), z=0, roof=TILES):
    sc.box(x0, y0, z, x1, y1, z + h, wall)
    sc.gable(x0 - 3, y0 - 3, x1 + 3, y1 + 3, z + h, r, roof, wall, ridge=ridge)
    L = x1 - x0
    m = max(1, int(L / 13))
    for i in range(m):
        window(sc, 'y', y1, x0 + (i + 0.5) * L / m, z + h * 0.35, 5, 9, i % 3 == 1)
    L = y1 - y0
    m = max(1, int(L / 13))
    for i in range(m):
        window(sc, 'x', x1, y0 + (i + 0.5) * L / m, z + h * 0.35, 5, 9, i % 3 == 0)

def cannon(sc, x, y, z, a):
    with sc.push(T(x, y, z) @ Rz(a)):
        sc.box(-6, -4, 0, 4, 4, 3, WOOD)
        sc.beam((-5, 0, 5.5), (13, 0, 7), 4.6, 4.6, (54, 56, 60))

def wheel(sc, x, y, z, r, turn=0):
    with sc.push(T(x, y, z) @ Rx(90)):
        for a in range(20):
            p, q = (2 * math.pi * a / 20, 2 * math.pi * (a + 1) / 20)
            sc.beam((math.cos(p) * r, math.sin(p) * r, 0), (math.cos(q) * r, math.sin(q) * r, 0), 3.4, 3.4, (58, 62, 70))
        for a in range(6):
            p = math.radians(turn + a * 60)
            sc.beam((0, 0, 0), (math.cos(p) * r, math.sin(p) * r, 0), 1.5, 1.5, (112, 116, 124))
        sc.prism(0, 0, -3, 3, 3.6, (74, 78, 86), n=10)

def chimney(sc, x, y, r, h, c, rim=None, seed=5, k=1.0):
    sc.prism(x, y, 0, h, r, c, n=14, r_top=r * 0.72)
    sc.prism(x, y, h - 5, h, r * 0.9, rim or shade(c, 0.8), n=14)
    sc.prism(x, y, h, h + 0.6, r * 0.5, (30, 28, 30), n=14)
    steam(sc, x, y, h + 6, k, seed, 7, (150, 148, 146))

CONCRETE = of((180, 177, 168), 'concrete')
SHEET = of((126, 138, 146), 'sheet', 3.6)
STRIPE = of((160, 64, 52), 'paint')

def cooling_tower(sc, x, y, r, h, seed):
    n = 26
    Z = 13
    profile = lambda u: r * (1 - 0.4 * math.sin(min(1, u / 0.78) * math.pi / 2) + 0.08 * max(0, (u - 0.78) / 0.22))
    part = sc.new_part()
    for i in range(Z):
        u0, u1 = (i / Z, (i + 1) / Z)
        r0, r1 = (profile(u0), profile(u1))
        c = shade(CONCRETE, 1.03 if i % 2 else 0.985)
        for j in range(n):
            a, b = (2 * math.pi * j / n, 2 * math.pi * (j + 1) / n)
            sc.poly([(x + math.cos(a) * r0, y + math.sin(a) * r0, 7 + u0 * (h - 7)), (x + math.cos(b) * r0, y + math.sin(b) * r0, 7 + u0 * (h - 7)),
                (x + math.cos(b) * r1, y + math.sin(b) * r1, 7 + u1 * (h - 7)), (x + math.cos(a) * r1, y + math.sin(a) * r1, 7 + u1 * (h - 7))], c,
                    inside=(x, y, h * (u0 + u1) / 2), part=part)
    for j in range(n):
        a = 2 * math.pi * j / n
        sc.beam((x + math.cos(a) * r * 1.03, y + math.sin(a) * r * 1.03, 0), (x + math.cos(a + 0.12) * r, y + math.sin(a + 0.12) * r, 7.5), 1.7, 1.7,
            (150, 148, 142))
    sc.prism(x, y, 0, 7, r * 0.9, (58, 62, 66), n=n)
    q = profile(1)
    sc.prism(x, y, h - 1.5, h + 1, q + 1.6, shade(CONCRETE, 0.93), n=n, top=shade(CONCRETE, 0.93))
    sc.prism(x, y, h + 1, h + 1.4, q - 2, (70, 74, 78), n=n)
    steam(sc, x, y - 2, h + 9, 1.25, seed, 5)

def power_hq(sc, f=0, n=1):
    cooling_tower(sc, -34, -32, 31, 104, 11)
    cooling_tower(sc, 32, -40, 27, 90, 12)
    sc.box(-54, 12, 0, 24, 44, 40, SHEET, top=shade(SHEET, 0.86))
    ribs(sc, 'y', 44, -53, 23, 20, 39, SHEET, 5, 0.9)
    ribs(sc, 'x', 24, 13, 43, 20, 39, SHEET, 5, 0.9)
    for i, a in enumerate(range(-46, 22, 15)):
        window(sc, 'y', 44, a, 5, 10, 11, i % 3 != 1)
    window(sc, 'x', 24, 28, 0, 13, 16, False)
    sc.box(-48, 17, 40, 16, 38, 47, shade(SHEET, 0.92))
    for a in (-36, -16, 4):
        sc.prism(a, 27, 47, 53, 5, (150, 156, 160), n=10)
    x, y = (42, 22)
    sc.prism(x, y, 0, 132, 6.5, CONCRETE, n=14, r_top=4.6)
    for z in (92, 108, 124):
        sc.prism(x, y, z, z + 8, 5.7 - (z - 92) / 40, STRIPE, n=14)
    steam(sc, x, y, 137, 0.5, 4, 4, (170, 168, 166))
    for z, yy in ((6, 47.5), (11, 47.5)):
        sc.beam((-54, yy, z), (30, yy, z), 3, 3, (150, 154, 158))
    raise_flag(sc, 'power_plant', f, n)

def concrete_wall(sc, h, col, rnd, head=None):
    for x0, y0, x1, y1, d in back_first():
        w = 4
        xa, ya, xb, yb = (t(x0) - (w if d == 'y' else 0), t(y0) - (w if d == 'x' else 0), t(x1) + (w if d == 'y' else 0),
            t(y1) + (w if d == 'x' else 0))
        L = xb - xa if d == 'x' else yb - ya
        m = max(2, round(L / 21))
        for i in range(m):
            u, v = (i * L / m, (i + 1) * L / m)
            c = vary(rnd, col, 0.04)
            if d == 'x':
                sc.box(xa + u, ya, 0, xa + v, yb, h, c, top=shade(c, 1.12))
                sc.box(xa + u - 1.2, yb - 1, 0, xa + u + 1.2, yb + 2, h + 2, shade(col, 0.84))
            else:
                sc.box(xa, ya + u, 0, xb, ya + v, h, c, top=shade(c, 1.12))
                sc.box(xb - 1, ya + u - 1.2, 0, xb + 2, ya + u + 1.2, h + 2, shade(col, 0.84))
        if head:

            def fn(xa=xa, ya=ya, xb=xb, yb=yb, d=d, L=L):
                if d == 'x':
                    with sc.push(T(0, (ya + yb) / 2, 0)):
                        coil(sc, True, xa / t(1), (xa + L) / t(1), h + 4, 3.4, 5)
                else:
                    with sc.push(T((xa + xb) / 2, 0, 0)):
                        coil(sc, False, ya / t(1), (ya + L) / t(1), h + 4, 3.4, 5)
            head.append(fn)

def flood_light(sc, x, y, h, col):
    sc.box(x - 11, y - 11, 0, x + 11, y + 11, h, col, top=shade(col, 0.8))
    sc.box(x - 13, y - 13, h, x + 13, y + 13, h + 4, shade(col, 0.82))
    for s in 'xy':
        window(sc, s, (x if s == 'x' else y) + 11, y if s == 'x' else x, h - 15, 13, 8, True)
    sc.box(x - 1.5, y - 1.5, h + 4, x + 1.5, y + 1.5, h + 24, P['metal_dk'])
    sc.box(x - 1, y - 8, h + 22, x + 2.5, y + 8, h + 28, (70, 74, 80))
    for q in (-5, 0, 5):
        sc.sphere(x + 3, y + q, h + 25, 2.4, (255, 246, 214), n=7, rings=4, emissive=True)

def power_plant(f=0, n=1):
    sc = Scene()
    rnd = random.Random(7)
    court(sc, 2, (128, 126, 118))
    late = []
    concrete_wall(sc, 26, (160, 158, 150), rnd, late)
    for x, y in ((NEAR, NEAR), (FAR, NEAR), (NEAR, FAR), (FAR, FAR)):
        flood_light(sc, t(x), t(y), 44, (150, 150, 146))
    with sc.push(T(t(0.97), t(1.0)) @ S(0.95)):
        power_hq(sc, f, n)
    for i, fn in enumerate(late):
        if i >= 2:
            fn()
    return sc

def slope(sc, x0, y0, x1, y1, z0, z1, ins, col, top=None):
    v = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0 + ins, y0 + ins, z1), (x1 - ins, y0 + ins, z1), (x1 - ins, y1 - ins, z1),
        (x0 + ins, y1 - ins, z1)]
    sc.solid([[v[0], v[1], v[2], v[3]], [v[4], v[5], v[6], v[7]], [v[1], v[2], v[6], v[5]], [v[0], v[3], v[7], v[4]], [v[3], v[2], v[6], v[7]],
        [v[0], v[1], v[5], v[4]]], [col, top or shade(col, 1.1), col, col, col, col])
    for q in (0.36, 0.68):
        z = z0 + (z1 - z0) * q
        i = ins * q
        sc.poly([(x1 - i + 0.4, y0 + i, z), (x1 - i + 0.4, y1 - i, z), (x1 - i + 0.3, y1 - i, z + 1), (x1 - i + 0.3, y0 + i, z + 1)],
            shade(col, 0.82), inside=(x0, y0, z), casts=False)
        sc.poly([(x0 + i, y1 - i + 0.4, z), (x1 - i, y1 - i + 0.4, z), (x1 - i, y1 - i + 0.3, z + 1), (x0 + i, y1 - i + 0.3, z + 1)],
            shade(col, 0.82), inside=(x0, y0, z), casts=False)

def closed_sides(sc, w, fn):
    for x0, y0, x1, y1, d in back_first():
        fn(t(x0) - (w if d == 'y' else 0), t(y0) - (w if d == 'x' else 0), t(x1) + (w if d == 'y' else 0), t(y1) + (w if d == 'x' else 0), d)

CORNERS = ((NEAR, NEAR), (FAR, NEAR), (NEAR, FAR), (FAR, FAR))

def window_band(sc, side, pos, a0, a1, z0, z1, c, n=0, off=0.6, lit=False, bars=(60, 64, 70)):
    f = sc.decal_x if side == 'x' else sc.decal_y
    f(pos, a0, a1, z0, z1, c, off=off, emissive=lit)
    for i in range(1, n):
        a = a0 + (a1 - a0) * i / n
        f(pos, a - 0.5, a + 0.5, z0, z1, bars, off=off + 0.3)

FACADE = of((136, 106, 84), 'masonry', 7, 3.2)
SHINGLES = of((100, 74, 58), 'tiles', 3.6, 3.6, 1)
PLASTER = of((160, 146, 122), 'plaster')
SANDSTONE = of((156, 140, 117), 'masonry', 16, 9)
FRAME = of((86, 64, 48), 'wood')

def citadel_hq(sc, f=0, n=1):
    """Half-timbered barracks around a brick tower."""
    for x0, y0, x1, y1, h, r, ridge in ((-46, -48, 34, -24, 22, 17, 'x'), (-48, -14, -24, 46, 22, 17, 'y')):
        long_house(sc, x0, y0, x1, y1, h, r, ridge, wall=PLASTER, roof=SHINGLES)
        for q in range(int((x1 - x0) / 13) + 1):
            X = x0 + q * (x1 - x0) / int((x1 - x0) / 13)
            sc.beam((X, y1 + 0.5, 0), (X, y1 + 0.5, h), 1.6, 1.6, FRAME)
        for q in range(int((y1 - y0) / 12) + 1):
            Y = y0 + q * (y1 - y0) / int((y1 - y0) / 12)
            sc.beam((x1 + 0.5, Y, 0), (x1 + 0.5, Y, h), 1.6, 1.6, FRAME)
        sc.beam((x0, y1 + 0.5, h - 1), (x1, y1 + 0.5, h - 1), 1.8, 1.8, FRAME)
        sc.beam((x1 + 0.5, y0, h - 1), (x1 + 0.5, y1, h - 1), 1.8, 1.8, FRAME)
    masonry(sc, -6, -4, 0, 30, 32, 44, FACADE, random.Random(4), bw=9, bh=6)
    crenels(sc, -8, -6, 32, 34, 44, FACADE, 7, 6, 5)
    sc.prism(12, 14, 44, 70, 22, SHINGLES, n=4, r_top=3, rot=45)
    for a in (4, 20):
        window(sc, 'x', 30, a, 18, 4.5, 11, a == 4)
        window(sc, 'y', 32, a, 18, 4.5, 11, a == 20)
    sc.decal_x(30, 10, 18, 0, 13, WOOD)
    raise_flag(sc, 'citadel', f, n)

def citadel(f=0, n=1):
    sc = Scene()
    court(sc, 2, (118, 112, 74))
    c = t(1.0)
    rampart(sc, star(c, t(0.74), t(0.36), t(0.19)), 26, 8, FACADE, GRASS, ledge=SANDSTONE)
    rampart(sc, [(c - 58, c - 58), (c + 58, c - 58), (c + 58, c + 58), (c - 58, c + 58)], 35, 3, shade(FACADE, 0.94), (128, 112, 84),
        ledge=SANDSTONE, z0=30)
    for x, y, a in ((0.14, 1.84, 100), (1.84, 0.14, -10), (1.8, 1.8, 45)):
        cannon(sc, t(x), t(y), 31, a)
    sc.decal_x(c + t(0.74) - 4, c - 9, c + 9, 0, 20, (48, 38, 32), off=4)
    with sc.push(T(c - 2, c - 2, 39) @ S(0.88)):
        citadel_hq(sc, f, n)
    return sc

CLINKER = of((134, 82, 64), 'masonry', 5.6, 2.4)
RED_STEEL = of((114, 66, 53), 'paint')
DARK_STEEL = of((70, 74, 79), 'metal')

def grid(sc, side, pos, a0, a1, z0, z1, n, m):
    f = sc.decal_x if side == 'x' else sc.decal_y
    for i in range(n + 1):
        a = a0 + i * (a1 - a0) / n
        f(pos, a - 0.8, a + 0.8, z0, z1, RED_STEEL, off=0.7)
    for i in range(m + 1):
        z = z0 + i * (z1 - z0) / m
        f(pos, a0, a1, z - 0.7, z + 0.7, RED_STEEL, off=0.7)

def hall(sc, x0, y0, z0, x1, y1, z1, nx, ny, m, windows_on=(0.45, 0.72)):
    sc.box(x0, y0, z0, x1, y1, z1, CLINKER, top=(96, 98, 100))
    sc.box(x0 - 1, y0 - 1, z1, x1 + 1, y1 + 1, z1 + 2, RED_STEEL, top=(88, 90, 94))
    h = z1 - z0
    grid(sc, 'x', x1, y0, y1, z0, z1, ny, m)
    grid(sc, 'y', y1, x0, x1, z0, z1, nx, m)
    a, b = (z0 + h * windows_on[0], z0 + h * windows_on[1])
    window_band(sc, 'x', x1, y0 + 2, y1 - 2, a, b, LIT, ny * 2, 0.9, True, RED_STEEL)
    window_band(sc, 'y', y1, x0 + 2, x1 - 2, a, b, P['window'], nx * 2, 0.9, False, RED_STEEL)

def lattice_tower(sc, x, y, h, c=DARK_STEEL, b=9, b1=5):
    for dx in (-1, 1):
        for dy in (-1, 1):
            sc.beam((x + dx * b, y + dy * b, 0), (x + dx * b1, y + dy * b1, h), 2.4, 2.4, c)
    k = max(2, int(h / 15))
    for i in range(k):
        z0, z1 = (i * h / k, (i + 1) * h / k)
        q = lambda z: b + (b1 - b) * z / h
        a0, a1 = (q(z0), q(z1))
        sc.beam((x + a0, y - a0, z0), (x + a1, y + a1, z1), 1.5, 1.5, c)
        sc.beam((x + a0, y + a0, z0), (x + a1, y - a1, z1), 1.5, 1.5, c)
        sc.beam((x - a0, y + a0, z0), (x + a1, y + a1, z1), 1.5, 1.5, c)
        sc.beam((x + a0, y + a0, z0), (x - a1, y + a1, z1), 1.5, 1.5, c)

def spotlight(sc, x, y, h, c=DARK_STEEL):
    lattice_tower(sc, x, y, h, c)
    sc.box(x - 9, y - 9, h, x + 9, y + 9, h + 2, shade(c, 1.2))
    sc.box(x - 7, y - 7, h + 2, x + 7, y + 7, h + 13, (150, 156, 158))
    for s in 'xy':
        window_band(sc, s, (x if s == 'x' else y) + 7, (y if s == 'x' else x) - 6, (y if s == 'x' else x) + 6, h + 5, h + 11, LIT, 3, 0.6, True)
    sc.box(x - 9, y - 9, h + 13, x + 9, y + 9, h + 15, c)

def mine_hq(sc, f=0, n=1):
    hall(sc, -58, -56, 0, -4, -14, 44, 6, 5, 4)
    hall(sc, -46, -48, 46, -18, -22, 74, 3, 3, 3)
    hall(sc, 14, -58, 0, 56, -30, 30, 5, 3, 3)
    chimney(sc, -52, -64, 7, 138, CLINKER, k=0.7)
    cx, cy = (-6, 18)
    c = RED_STEEL
    for dy in (-11, 11):
        for s_, e in ((1, 34), (-1, -34)):
            sc.beam((cx + e, cy + dy * 1.5, 0), (cx + s_ * 7, cy + dy * 0.8, 104), 5, 5, c)
        sc.beam((cx - 9, cy + dy * 0.8, 104), (cx + 9, cy + dy * 0.8, 104), 5, 5, c)
        sc.beam((cx - 24, cy + dy * 1.35, 32), (cx + 24, cy + dy * 1.35, 32), 3, 3, c)
        sc.beam((cx - 15, cy + dy * 1.1, 68), (cx + 15, cy + dy * 1.1, 68), 3, 3, c)
        sc.beam((cx + 24, cy + dy * 1.35, 32), (cx - 15, cy + dy * 1.1, 68), 2, 2, c)
        sc.beam((cx - 24, cy + dy * 1.35, 32), (cx + 15, cy + dy * 1.1, 68), 2, 2, c)
    for e in (-34, 34):
        k = 1 if e > 0 else -1
        for z in (4, 30, 56, 80):
            sc.beam((cx + e + (k * 7 - e) * z / 104, cy - 16 + 7 * z / 104, z), (cx + e + (k * 7 - e) * (z + 24) / 104, cy + 16 - 7 * (z + 24) / 104,
                z + 24), 2, 2, c)
    sc.box(cx - 11, cy - 11, 103, cx + 11, cy + 11, 106, shade(c, 1.2))
    wheel(sc, cx, cy + 6, 121, 14, 10)
    wheel(sc, cx, cy - 6, 121, 14, 40)
    sc.box(cx - 9, cy - 9, 0, cx + 9, cy + 9, 30, CLINKER, top=DARK_STEEL)
    grid(sc, 'x', cx + 9, cy - 9, cy + 9, 0, 30, 2, 3)
    grid(sc, 'y', cy + 9, cx - 9, cx + 9, 0, 30, 2, 3)
    sc.beam((cx + 9, cy - 4, 22), (34, -36, 38), 9, 9, (120, 74, 58))
    for y in (45, 51):
        sc.box(-56, y, 0, 60, y + 1.4, 1.6, (128, 130, 136))
    for x in range(-54, 60, 8):
        sc.box(x, 43, 0, x + 3, 55, 0.9, (84, 68, 56))
    for q in (-44, -20, 4):
        sc.box(q, 42, 3, q + 20, 55, 14, (74, 78, 84), top=(48, 46, 46))
        for i in range(3):
            sc.sphere(q + 4 + i * 6, 48 + i % 2 * 3, 14.5, 3.8, (56, 54, 54), n=7, rings=4)
    raise_flag(sc, 'mine', f, n)

def mine_wall(sc):

    def s(xa, ya, xb, yb, d):
        sc.box(xa, ya, 0, xb, yb, 24, CLINKER, top=(150, 146, 138))
        L = xb - xa if d == 'x' else yb - ya
        m = max(2, round(L / 20))
        for i in range(m + 1):
            q = i * (L - 3) / m
            if d == 'x':
                sc.box(xa + q, yb - 1, 0, xa + q + 3, yb + 1.5, 36, DARK_STEEL)
            else:
                sc.box(xb - 1, ya + q, 0, xb + 1.5, ya + q + 3, 36, DARK_STEEL)
        for z in (28, 32, 35.5):
            if d == 'x':
                sc.beam((xa, (ya + yb) / 2 + 1.5, z), (xb, (ya + yb) / 2 + 1.5, z), 0.9, 0.9, (150, 154, 158))
            else:
                sc.beam(((xa + xb) / 2 + 1.5, ya, z), ((xa + xb) / 2 + 1.5, yb, z), 0.9, 0.9, (150, 154, 158))
    closed_sides(sc, 4, s)

def mine(f=0, n=1):
    sc = Scene()
    court(sc, 2, (104, 98, 92))
    mine_wall(sc)
    for x, y in CORNERS:
        spotlight(sc, t(x), t(y), 54)
    with sc.push(T(t(0.98), t(0.98)) @ S(0.94)):
        mine_hq(sc, f, n)
    return sc

def panel_wall(sc, h=22, col=PANEL, light=True):

    def s(xa, ya, xb, yb, d):
        L = xb - xa if d == 'x' else yb - ya
        m = max(2, round(L / 26))
        sc.box(xa, ya, 0, xb, yb, 5, GRAPHITE)
        sc.box(xa, ya, 5, xb, yb, h, col, top=shade(col, 1.05))
        sc.box(xa - 1, ya - 1, h, xb + 1, yb + 1, h + 3, GRAPHITE, top=shade(GRAPHITE, 1.25))
        for i in range(1, m):
            q = i * L / m
            if d == 'x':
                sc.decal_y(yb, xa + q - 0.5, xa + q + 0.5, 5, h, shade(col, 0.72), off=0.5)
            else:
                sc.decal_x(xb, ya + q - 0.5, ya + q + 0.5, 5, h, shade(col, 0.72), off=0.5)
        if light:
            if d == 'x':
                sc.decal_y(yb, xa + 2, xb - 2, h - 5.4, h - 3.8, (226, 240, 246), off=0.7, emissive=True)
            else:
                sc.decal_x(xb, ya + 2, yb - 2, h - 5.4, h - 3.8, (226, 240, 246), off=0.7, emissive=True)
    closed_sides(sc, 4, s)

def rocket(sc, x, y, z, r, h):
    sc.prism(x, y, z, z + h * 0.47, r, STAINLESS, n=20)
    for q2 in (0.1, 0.2, 0.3, 0.4):
        sc.prism(x, y, z + h * q2, z + h * q2 + 1, r + 0.25, shade(STAINLESS, 0.82), n=20)
    sc.prism(x, y, z + h * 0.47, z + h * 0.5, r + 0.4, GRAPHITE, n=20)
    sc.prism(x, y, z + h * 0.5, z + h * 0.82, r, shade(STAINLESS, 1.06), n=20)
    for q, w in ((0.82, 1), (0.88, 0.9), (0.93, 0.72), (0.97, 0.42)):
        nx = {0.82: (0.88, 0.9), 0.88: (0.93, 0.72), 0.93: (0.97, 0.42), 0.97: (1.0, 0.02)}[q]
        sc.prism(x, y, z + h * q, z + h * nx[0], r * w, shade(STAINLESS, 1.06), n=20, r_top=max(0.3, r * nx[1]))
    for a in (45, 135, 225, 315):
        q = math.radians(a)
        ux, uy = (math.cos(q), math.sin(q))
        sc.quad2([(x + ux * r, y + uy * r, z + h * 0.52), (x + ux * (r + 7), y + uy * (r + 7), z + h * 0.52),
            (x + ux * (r + 7), y + uy * (r + 7), z + h * 0.57), (x + ux * r, y + uy * r, z + h * 0.64)], GRAPHITE)
        sc.quad2([(x + ux * r, y + uy * r, z + h * 0.8), (x + ux * (r + 5), y + uy * (r + 5), z + h * 0.8),
            (x + ux * (r + 4), y + uy * (r + 4), z + h * 0.84), (x + ux * r, y + uy * r, z + h * 0.88)], GRAPHITE)

def rocket_hq(sc, f=0, n=1):
    sc.prism(0, -4, 0, 5, 44, (150, 152, 152), n=32, top=(162, 164, 164))
    sc.prism(0, -4, 5, 5.5, 33, (120, 122, 124), n=32, top=(124, 126, 128))
    for i in range(6):
        a = math.radians(i * 60 + 15)
        sc.beam((math.cos(a) * 17, -4 + math.sin(a) * 17, 5), (math.cos(a) * 14, -4 + math.sin(a) * 14, 19), 4, 4, GRAPHITE)
    sc.prism(0, -4, 19, 23, 18, GRAPHITE, n=24, top=shade(GRAPHITE, 1.3))
    rocket(sc, 0, -4, 23, 11.5, 122)
    x, y = (-27, -31)
    c = (84, 90, 98)
    for dx in (-8, 8):
        for dy in (-8, 8):
            sc.box(x + dx - 1.5, y + dy - 1.5, 0, x + dx + 1.5, y + dy + 1.5, 142, c)
    for i in range(9):
        z = i * 15.6
        sc.box(x - 9, y - 9, z + 14, x + 9, y + 9, z + 15.6, shade(c, 1.15))
        sc.beam((x + 8, y - 8, z), (x + 8, y + 8, z + 14), 1.6, 1.6, c)
        sc.beam((x - 8, y + 8, z), (x + 8, y + 8, z + 14), 1.6, 1.6, c)
    sc.box(x - 10, y - 10, 142, x + 10, y + 10, 147, shade(c, 1.2))
    sc.box(x - 1, y - 1, 147, x + 1, y + 1, 164, c)
    sc.sphere(x, y, 165, 2, P['red'], n=6, rings=3, emissive=True)
    for z in (96, 70):
        sc.beam((x + 6, y + 8, z), (-6, 6, z), 4, 4, c)
        sc.beam((x + 8, y + 4, z), (6, -14, z), 4, 4, c)
    for a2, b in ((-52, 14), (-52, 36), (-32, 40)):
        round_tank(sc, a2, b, 8.5, 34)
    sc.beam((-44, 14, 6), (-20, 0, 6), 2.6, 2.6, STAINLESS)
    sc.beam((-32, 32, 6), (-14, 10, 6), 2.6, 2.6, STAINLESS)
    sc.box(10, 30, 0, 56, 56, 17, PANEL, top=(196, 200, 204))
    window_band(sc, 'y', 56, 12, 54, 5, 13, BLUE_GLASS, 8)
    window_band(sc, 'x', 56, 32, 54, 5, 13, LIT, 5, 0.6, True)
    sc.box(8, 28, 17, 58, 58, 20, GRAPHITE, top=shade(GRAPHITE, 1.3))
    for i2 in range(4):
        sc.box(15 + i2 * 11, 35, 20, 23 + i2 * 11, 50, 21.4, (40, 56, 82), top=(48, 68, 100))
    raise_flag(sc, 'rocket_base', f, n)

def rocket_base(f=0, n=1):
    sc = Scene()
    court(sc, 2, (136, 138, 138))
    panel_wall(sc)
    for i, (x, y) in enumerate(CORNERS):
        control_tower(sc, t(x), t(y), 40, i in (1, 2))
    with sc.push(T(t(0.99), t(0.99)) @ S(0.94)):
        rocket_hq(sc, f, n)
    return sc

def glass_ring(sc, x, y, r0, r1, z0, h, floor=2, n=40):
    sc.prism(x, y, z0, z0 + 2, r1 + 2, GRAPHITE, n=n)
    for k in range(floor):
        z = z0 + 2 + k * h
        sc.prism(x, y, z, z + h * 0.68, r1, BLUE_GLASS, n=n)
        sc.prism(x, y, z + h * 0.68, z + h, r1 + 2.5, PANEL, n=n, top=PANEL)
        for i2 in range(28):
            sc.beam((x + math.cos(2 * math.pi * i2 / 28) * (r1 + 0.5), y + math.sin(2 * math.pi * i2 / 28) * (r1 + 0.5), z),
                (x + math.cos(2 * math.pi * i2 / 28) * (r1 + 0.5), y + math.sin(2 * math.pi * i2 / 28) * (r1 + 0.5), z + h * 0.68), 0.9, 0.9, PANEL)
    top = z0 + 2 + floor * h
    for i in range(16):
        a0, a1 = (2 * math.pi * (i + 0.08) / 16, 2 * math.pi * (i + 0.92) / 16)
        R0, R1 = (r0 + 3, r1 - 2)
        sc.poly([(x + math.cos(a0) * R0, y + math.sin(a0) * R0, top + 0.5), (x + math.cos(a0) * R1, y + math.sin(a0) * R1, top + 0.5),
            (x + math.cos(a1) * R1, y + math.sin(a1) * R1, top + 0.5), (x + math.cos(a1) * R0, y + math.sin(a1) * R0, top + 0.5)], (46, 64, 92),
                inside=(x, y, 0), casts=False)
    return top

def research_hq(sc, f=0, n=1):
    top = glass_ring(sc, -4, 0, 22, 46, 0, 13, 2)
    sc.prism(-4, 0, top, top + 0.4, 21, (112, 134, 86), n=30)
    sc.prism(-4, 0, top, 74, 14, BLUE_GLASS, n=24)
    for i2 in range(4):
        sc.prism(-4, 0, top + 9 + i2 * 11, top + 13 + i2 * 11, 15.6, PANEL, n=24)
    sc.prism(-4, 0, 74, 78, 17, PANEL, n=24)
    sc.sphere(-4, 0, 95, 18, (230, 234, 236), n=18, rings=10)
    for i in range(6):
        a = 2 * math.pi * i / 6
        sc.sphere(-4 + math.cos(a) * 18, math.sin(a) * 18, top + 3, 4.2, P['leaf'], n=7, rings=4)
    sc.prism(46, 44, 0, 3, 16, (150, 154, 156), n=24, top=(120, 124, 128))
    sc.prism(46, 44, 3, 3.3, 12.5, PANEL, n=24)
    sc.prism(46, 44, 3.3, 3.5, 11, (120, 124, 128), n=24)
    sc.box(41, 41, 6, 51, 47, 9, GRAPHITE)
    for a2 in (-8, 8):
        for b in (-6, 6):
            sc.prism(46 + a2, 44 + b, 8, 9, 4.6, (150, 156, 160), n=10)
    wind_turbine(sc, 44, -46, 78, 20 + 30 * f, 0.9)
    wind_turbine(sc, -50, 48, 66, 75 + 30 * f, 0.8)
    raise_flag(sc, 'research_center', f, n)

def research_center(f=0, n=1):
    sc = Scene()
    court(sc, 2, (122, 134, 92))
    panel_wall(sc, 18)
    for x, y in CORNERS:
        X, Y = (t(x), t(y))
        sc.prism(X, Y, 0, 4, 13, GRAPHITE, n=6)
        sc.prism(X, Y, 4, 50, 11, PANEL, n=6, r_top=7)
        sc.prism(X, Y, 50, 60, 7.5, LIT, n=6, emissive=True)
        sc.prism(X, Y, 60, 64, 11, GRAPHITE, n=6)
    with sc.push(T(t(0.99), t(0.99)) @ S(0.96)):
        research_hq(sc, f, n)
    return sc

ARMOR = of((182, 187, 190), 'panel', 18, 11)
COLD_LIGHT = (214, 236, 244)

def wedge_wall(sc, h=28, col=ARMOR):

    def s(xa, ya, xb, yb, d):
        w = 9
        m = 0
        slope(sc, xa - (w if d == 'y' else 0), ya - (w if d == 'x' else 0), xb + (w if d == 'y' else 0), yb + (w if d == 'x' else 0), 0, h, 7, col)
        L = xb - xa if d == 'x' else yb - ya
        k = max(2, round(L / 30))
        yy, xx = (yb + w - 7 * 0.55, xb + w - 7 * 0.55)
        for i in range(k):
            a, b = (i * L / k + 5, (i + 1) * L / k - 5)
            if d == 'x':
                sc.poly([(xa + a, yb + w - 7 * 0.34 + 0.5, h * 0.34), (xa + b, yb + w - 7 * 0.34 + 0.5, h * 0.34),
                    (xa + b, yb + w - 7 * 0.44 + 0.5, h * 0.44), (xa + a, yb + w - 7 * 0.44 + 0.5, h * 0.44)], COLD_LIGHT, inside=(xa, ya, 0),
                        casts=False, emissive=True)
            else:
                sc.poly([(xb + w - 7 * 0.34 + 0.5, ya + a, h * 0.34), (xb + w - 7 * 0.34 + 0.5, ya + b, h * 0.34),
                    (xb + w - 7 * 0.44 + 0.5, ya + b, h * 0.44), (xb + w - 7 * 0.44 + 0.5, ya + a, h * 0.44)], COLD_LIGHT, inside=(xa, ya, 0),
                        casts=False, emissive=True)
        sc.box(xa + (0 if d == 'x' else 2), ya + (0 if d == 'y' else 2), h, xb - (0 if d == 'x' else 2), yb - (0 if d == 'y' else 2), h + 3,
            GRAPHITE, top=shade(GRAPHITE, 1.3))
    closed_sides(sc, 2, s)

def pylon(sc, x, y, h=64):
    sc.prism(x, y, 0, 6, 20, GRAPHITE, n=6)
    sc.prism(x, y, 6, h * 0.5, 17, ARMOR, n=6, r_top=12)
    sc.prism(x, y, h * 0.5, h * 0.5 + 5, 11.5, COLD_LIGHT, n=6, emissive=True)
    sc.prism(x, y, h * 0.5 + 5, h, 12, ARMOR, n=6, r_top=8)
    sc.prism(x, y, h, h + 4, 10, GRAPHITE, n=6)
    for a in (0, 120, 240):
        q = math.radians(a + 30)
        sc.beam((x + math.cos(q) * 7, y + math.sin(q) * 7, h + 4), (x + math.cos(q) * 3, y + math.sin(q) * 3, h + 22), 2.4, 2.4, GRAPHITE)
    sc.sphere(x, y, h + 14, 4.6, COLD_LIGHT, n=10, rings=6, emissive=True)

def torus(sc, x, y, z, R, r, c, n=30, m=10, seg=None):
    for i in range(n):
        a0, a1 = (2 * math.pi * i / n, 2 * math.pi * (i + 1) / n)
        col = seg(i) if seg else c
        part = sc.new_part()
        for j in range(m):
            b0, b1 = (2 * math.pi * j / m, 2 * math.pi * (j + 1) / m)
            p = lambda a, b: (x + math.cos(a) * (R + r * math.cos(b)), y + math.sin(a) * (R + r * math.cos(b)), z + r * math.sin(b))
            am = (a0 + a1) / 2
            sc.poly([p(a0, b0), p(a1, b0), p(a1, b1), p(a0, b1)], col[0], inside=(x + math.cos(am) * R, y + math.sin(am) * R, z), part=part,
                emissive=col[1])

def fusion_hq(sc, f=0, n=1):
    sc.prism(0, 0, 0, 12, 60, GRAPHITE, n=12, top=(110, 116, 122))
    sc.prism(0, 0, 12, 14, 57, ARMOR, n=12)
    torus(sc, 0, 0, 40, 40, 17, ARMOR, 36, 12, lambda i: (COLD_LIGHT, True) if i % 6 == 0 else (ARMOR, False) if i % 6 in (2, 3,
        4) else (shade(ARMOR, 0.82), False))
    for i in range(6):
        a = 2 * math.pi * (i * 6 + 3.5) / 36
        X, Y = (math.cos(a), math.sin(a))
        sc.beam((X * 61, Y * 61, 12), (X * 58, Y * 58, 44), 7, 9, GRAPHITE)
    sc.prism(0, 0, 14, 70, 15, GRAPHITE, n=12)
    for i2 in range(4):
        sc.prism(0, 0, 24 + i2 * 12, 29 + i2 * 12, 16, COLD_LIGHT, n=12, emissive=True)
    sc.prism(0, 0, 70, 76, 22, ARMOR, n=12)
    sc.prism(0, 0, 76, 104, 13, ARMOR, n=12, r_top=9)
    sc.prism(0, 0, 104, 108, 17, GRAPHITE, n=12)
    sc.prism(0, 0, 108, 118, 15, BLUE_GLASS, n=12, r_top=17)
    sc.prism(0, 0, 118, 121, 18, PANEL, n=12)
    sc.box(-1, -1, 121, 1, 1, 150, GRAPHITE)
    sc.sphere(0, 0, 151, 2.4, COLD_LIGHT, n=8, rings=4, emissive=True)
    raise_flag(sc, 'fusion_fortress', f, n)

def fusion_fortress(f=0, n=1):
    sc = Scene()
    court(sc, 2, (134, 138, 136))
    wedge_wall(sc)
    for x, y in CORNERS:
        pylon(sc, t(x), t(y))
    with sc.push(T(t(0.99), t(0.99)) @ S(0.92)):
        fusion_hq(sc, f, n)
    return sc

# Skin of the game and the scene for its picture on the map
FORTRESSES = [('tin', tin), ('castle', castle), ('citadel', citadel), ('mine', mine), ('power_plant', power_plant), ('rocket_base', rocket_base),
    ('research_center', research_center), ('fusion_fortress', fusion_fortress)]
