"""Buildings of the ruined city in the middle of the map (E-132). The origin is the back corner of the lot, s picks the variant."""
import math
import random
from iso3d import Ry, Rz, S, Scene, T, shade
from models import t
from parts import (CAR_COLORS, DARK, WORN, bus, car, cells, masonry, rebar, rubble, tree, vary, windows)

def moss(sc, x0, y0, x1, y1, z, n, rnd):
    for _ in range(n):
        sc.sphere(rnd.uniform(x0, x1), rnd.uniform(y0, y1), z, rnd.uniform(2.5, 5.5),
            vary(rnd, rnd.choice((WORN['moss'], (82, 104, 62), (100, 112, 70))), 0.1), n=7, rings=4, z_scale=0.6)

def lot(sc, w, d):
    sc.box(1, 1, 0, t(w) - 1, t(d) - 1, 0.5, WORN['concrete'], ground=True, casts=False)

def slab_block(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    c = rnd.choice((WORN['plaster'], WORN['concrete'], (128, 118, 110)))
    m = 7
    e = rnd.choice((0, 1))
    H = rnd.choice((56, 70))
    f = lambda i, j: H - (max(0, i - 3) * rnd.choice((14, 28)) if e == 0 else max(0, 3 - i) * 14)
    cells(sc, 16, 26, 166, 78, m, 3, f, c, rnd)
    cells(sc, 16, 78, 62, 160, 2, 4, lambda i, j: 42 - max(0, j - 1) * 14, shade(c, 0.95), rnd)
    rubble(sc, 100, 84, 168, 160, 16, rnd, 9)
    rebar(sc, 128, 50, 28, 6, rnd)
    moss(sc, *((20, 30, 72, 74) if e == 0 else (104, 30, 160, 74)), H + 1, 6, rnd)
    return sc

def office_tower(s):
    """Office tower as a skeleton: floors and columns, at the bottom the rest of the facade."""
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    x0, y0, x1, y1 = (30, 30, 142, 142)
    st = 7 + s % 3
    h = 15
    c = WORN['steel']
    for k in range(st):
        z = k * h
        q = max(0, k - st + 4) * 17
        bx, by = (x1 - q * (1 if s % 2 else 0.5), y1 - q * (0.5 if s % 2 else 1))
        sc.box(x0, y0, z + h - 2, bx, by, z + h, shade(WORN['concrete'], 1.02), top=shade(WORN['concrete'], 0.84), part=600 + k)
        if k < st * 0.55:
            sc.box(x0 + 1, y0 + 1, z, bx - 1.5, by - 1.5, z + h - 2, (70, 80, 88), part=600 + k)
            for side in 'xy':
                for i in range(int(((by if side == 'x' else bx) - 34) / 12.6)):
                    (sc.decal_x if side == 'x' else sc.decal_y)((bx if side == 'x' else by) - 1.5, 32 + i * 12.6, 42 + i * 12.6, z + 2, z + h - 4,
                        rnd.choice((DARK, WORN['glass'], WORN['glass'], (88, 104, 114), (56, 60, 66))), off=0.5)
        else:
            sc.box(64, 64, z, 98, 98, z + h - 2, (92, 90, 88), part=600 + k)
            for X in range(int(x0) + 2, int(bx), 27):
                for Y in range(int(y0) + 2, int(by), 27):
                    if X > bx - 30 or Y > by - 30:
                        sc.box(X, Y, z, X + 3.4, Y + 3.4, z + h - 2, WORN['concrete'], part=600 + k)
    rebar(sc, 60, 60, st * h, 10, rnd, 20)
    rubble(sc, 120, 120, 172, 172, 14, rnd, 8)
    rubble(sc, 10, 146, 120, 172, 8, rnd, 7)
    return sc

def old_town(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    c = rnd.choice((WORN['brick'], (132, 116, 96), (122, 104, 92)))
    d = (94, 74, 66)
    for i, (x0, y0, x1, y1, h, intact) in enumerate(((18, 18, 82, 82, 46, True), (86, 18, 164, 82, 40, s % 2 == 0),
        (18, 88, 82, 164, 42, s % 3 != 0))):
        sc.box(x0, y0, 0, x1, y1, h, vary(rnd, c, 0.06), top=(58, 54, 52))
        windows(sc, 'x', x1, y0 + 4, y1 - 4, 3, h, 4, 3, rnd)
        windows(sc, 'y', y1, x0 + 4, x1 - 4, 3, h, 4, 3, rnd)
        sc.box(x0 - 1.5, y0 - 1.5, h - 2, x1 + 1.5, y1 + 1.5, h, shade(c, 1.12), top=(58, 54, 52))
        if intact:
            sc.gable(x0 - 2, y0 - 2, x1 + 2, y1 + 2, h, 20, d, shade(c, 0.92), ridge='x' if x1 - x0 >= y1 - y0 else 'y')
            sc.box(x0 + 14, y0 + 14, h + 6, x0 + 21, y0 + 21, h + 28, WORN['brick'])
        else:
            for k in range(6):
                sc.beam((x0 + 4 + k * (x1 - x0 - 8) / 5, y1 - 1, h), (x0 + 4 + k * (x1 - x0 - 8) / 5, (y0 + y1) / 2, h + 17), 2, 2, (72, 58, 50))
            sc.beam((x0 + 2, (y0 + y1) / 2, h + 17), (x1 - 10, (y0 + y1) / 2, h + 17), 2, 2, (72, 58, 50))
    rubble(sc, 92, 92, 160, 160, 9, rnd, 7)
    if s % 2:
        tree(sc, 126, 126, 0.75)
    else:
        moss(sc, 96, 96, 156, 156, 1, 7, rnd)
    return sc

def supermarket(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    c = (142, 136, 124)
    sc.box(12, 12, 0, 168, 86, 21, c, top=WORN['roof'])
    sc.box(10, 10, 21, 170, 88, 24, (118, 72, 62), top=shade(WORN['roof'], 0.9))
    sc.box(30, 24, 24, 62, 52, 30, WORN['steel'])
    sc.box(84, 30, 24, 100, 46, 29, WORN['steel'])
    for i2 in range(10):
        sc.decal_y(86, 18 + i2 * 14.6, 30 + i2 * 14.6, 2, 15, rnd.choice((DARK, WORN['glass'], DARK, (112, 96, 76))))
    sc.box(66, 86, 24, 112, 89, 35, (150, 142, 124))
    sc.decal_y(89, 70, 108, 26.5, 32.5, (118, 72, 62))
    for i in range(8):
        sc.decal_z(0.5, [(16 + i * 20, 118), (17 + i * 20, 118), (17 + i * 20, 146), (16 + i * 20, 146)], (188, 184, 172))
    for i in range(7):
        if rnd.random() < 0.62:
            car(sc, 26 + i * 20, 132 + rnd.uniform(-3, 3), 90 + rnd.uniform(-9, 9), rnd.choice(CAR_COLORS), rnd.random() < 0.3)
    rubble(sc, 130, 90, 168, 108, 4, rnd, 4)
    return sc

def church(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    c = (136, 130, 118)
    masonry(sc, 22, 60, 0, 134, 112, 44, c, rnd, bw=12, bh=8)
    for i in range(5):
        sc.decal_y(112, 34 + i * 20, 42 + i * 20, 10, 34, DARK)
    sc.gable(20, 58, 82, 114, 44, 32, (84, 78, 76), c)
    for i in range(5):
        sc.beam((88 + i * 11, 113, 44), (88 + i * 11, 86, 75), 2.4, 2.4, (74, 60, 52))
    for i in range(5):
        sc.beam((88 + i * 11, 59, 44), (88 + i * 11, 86, 75), 2.4, 2.4, (74, 60, 52))
    masonry(sc, 134, 68, 0, 168, 104, 86, c, rnd, bw=12, bh=8)
    sc.decal_x(168, 78, 94, 0, 22, WORN['wood'])
    for z in (34, 62):
        sc.decal_x(168, 80, 92, z, z + 13, DARK)
    for z in (34, 62):
        sc.decal_y(104, 145, 157, z, z + 13, DARK)
    sc.prism(151, 86, 86, 122, 25, (84, 78, 76), n=4, r_top=3, rot=45)
    sc.box(150.2, 85.2, 122, 151.8, 86.8, 136, (60, 58, 56))
    sc.box(150.2, 82, 130, 151.8, 90, 131.6, (60, 58, 56))
    for i in range(7):
        sc.box(30 + i * 15, 136 + i % 2 * 12, 0, 33 + i * 15, 142 + i % 2 * 12, 9, (126, 124, 118))
    tree(sc, 34, 30, 0.9)
    tree(sc, 152, 146, 0.8)
    return sc

def parking_garage(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    for k in range(4):
        z = k * 14
        e = 158 - (26 if k == 3 else 0)
        sc.box(20, 22, z, e, 158, z + 3, WORN['concrete'], top=(98, 97, 94), part=700 + k)
        if k < 3:
            sc.box(24, 26, z + 3, e - 6, 152, z + 14, (52, 50, 50), part=700 + k)
            for X, Y in [(154, 24 + i * 32) for i in range(5)] + [(22 + i * 33, 154) for i in range(5)]:
                if X < e:
                    sc.box(X, Y, z + 3, X + 4, Y + 4, z + 14, WORN['concrete'], part=700 + k)
        sc.box(e - 3, 22, z + 3, e, 158, z + 7, shade(WORN['concrete'], 1.06), part=700 + k)
        sc.box(20, 155, z + 3, e, 158, z + 7, shade(WORN['concrete'], 1.06), part=700 + k)
    for x, y, a in ((44, 50, 0), (44, 74, 4), (44, 122, 0), (98, 50, 180), (98, 98, 176), (98, 122, 180)):
        with sc.push(T(0, 0, 45)):
            car(sc, x, y, a, rnd.choice(CAR_COLORS), rnd.random() < 0.4)
    rubble(sc, 138, 60, 172, 150, 10, rnd, 7)
    return sc

def gas_station(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    for x in (62, 128):
        for y in (92, 132):
            sc.box(x, y, 0, x + 4, y + 4, 26, (150, 148, 142))
    sc.box(50, 82, 26, 142, 146, 32, (150, 148, 142), top=(134, 132, 126))
    sc.box(49, 81, 27.5, 143, 147, 30.5, (126, 74, 60))
    for x in (80, 106):
        sc.box(x, 108, 0, x + 6, 118, 12, (134, 74, 60))
    sc.box(20, 22, 0, 132, 62, 20, (140, 134, 122), top=WORN['roof'])
    for i in range(7):
        sc.decal_y(62, 26 + i * 15, 38 + i * 15, 2, 14, rnd.choice((DARK, WORN['glass'])))
    sc.box(156, 150, 0, 160, 154, 50, WORN['steel'])
    sc.box(153, 142, 38, 163, 162, 56, (126, 74, 60))
    car(sc, 94, 128, 8, CAR_COLORS[1])
    car(sc, 150, 40, 100, CAR_COLORS[4], True)
    car(sc, 36, 120, 60, CAR_COLORS[5])
    return sc

def building_site(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    for k in range(4):
        z = k * 15
        b = 126 - (34 if k == 3 else 0)
        sc.box(22, 22, z + 13, b, 126, z + 15, WORN['concrete'], top=(104, 102, 98), part=650 + k)
        for X in range(24, b - 3, 32):
            for Y in (24, 56, 88, 120):
                sc.box(X, Y, z, X + 4, Y + 4, z + 13, WORN['concrete'], part=650 + k)
    for i in range(3):
        for j in range(4):
            sc.beam((26 + i * 30, 26 + j * 32, 60), (26 + i * 30, 26 + j * 32, 72), 1, 1, (120, 84, 66))
    c = (150, 122, 62)
    x, y = (146, 40)
    for dx in (-4, 4):
        for dy in (-4, 4):
            sc.box(x + dx - 1, y + dy - 1, 0, x + dx + 1, y + dy + 1, 120, c)
    for z2 in range(0, 118, 12):
        sc.beam((x + 4, y - 4, z2), (x + 4, y + 4, z2 + 12), 1.2, 1.2, c)
    for z3 in range(0, 118, 12):
        sc.beam((x - 4, y + 4, z3), (x + 4, y + 4, z3 + 12), 1.2, 1.2, c)
    sc.beam((x, y - 34, 122), (x, y + 96, 122), 4, 4, c)
    sc.beam((x, y, 138), (x, y + 90, 124), 1, 1, c)
    sc.beam((x, y, 138), (x, y - 32, 124), 1, 1, c)
    sc.box(x - 2, y - 2, 120, x + 2, y + 2, 138, c)
    sc.box(x - 5, y - 40, 112, x + 5, y - 26, 122, WORN['concrete'])
    sc.beam((x, y + 70, 122), (x, y + 70, 70), 0.7, 0.7, (60, 60, 62))
    rubble(sc, 30, 136, 120, 168, 10, rnd, 5)
    return sc

def debris(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    for _ in range(26):
        x, y = (rnd.gauss(90, 30), rnd.gauss(90, 30))
        x, y = (min(150, max(26, x)), min(150, max(26, y)))
        q = max(0.2, 1 - math.hypot(x - 90, y - 90) / 80)
        w = rnd.uniform(9, 24)
        with sc.push(T(x, y, 0) @ Rz(rnd.uniform(0, 180)) @ Ry(rnd.uniform(-26, 26))):
            sc.box(-w, -w * rnd.uniform(0.4, 0.8), 0, w, w * 0.6, rnd.uniform(5, 26) * q,
                vary(rnd, rnd.choice((WORN['concrete'], WORN['rubble'], WORN['brick'], WORN['plaster'])), 0.1))
    [lambda: cells(sc, 24, 24, 70, 54, 3, 2, lambda i, j: (52, 38, 24)[i], WORN['plaster'], rnd),
        lambda: (masonry(sc, 20, 22, 0, 26, 120, 34, WORN['brick'], rnd), masonry(sc, 26, 22, 0, 96, 28, 46, WORN['brick'], rnd),
            [sc.decal_y(28, 34 + i * 16, 42 + i * 16, 12, 28, DARK) for i in range(4)]), lambda: None,
                lambda: cells(sc, 96, 22, 158, 56, 4, 2, lambda i, j: (12, 26, 40, 54)[i], WORN['brick'],
                    rnd), lambda: (sc.prism(44, 44, 0, 74, 9, WORN['brick'], n=12, r_top=7), sc.box(24, 70, 0, 60, 110, 16, WORN['concrete'],
                        top=WORN['roof']))][s % 5]()
    rebar(sc, 96, 92, 14, 9, rnd, 18)
    rubble(sc, 16, 16, 166, 166, 26, rnd, 6)
    moss(sc, 40, 100, 150, 160, 2, 8, rnd)
    return sc

def terraces(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    for r, y in enumerate((20, 108)):
        for i in range(4):
            x = 14 + i * 38
            c = vary(rnd, rnd.choice(((136, 122, 104), WORN['brick'], (128, 124, 116), (116, 106, 98))), 0.06)
            sc.box(x, y, 0, x + 37, y + 40, 24, c, top=(54, 50, 48))
            broken = rnd.random() < 0.3
            if not broken:
                sc.gable(x - 0.5, y - 2, x + 37.5, y + 42, 24, 17, vary(rnd, (102, 74, 64), 0.1), c, ridge='x')
            else:
                for k in range(4):
                    sc.beam((x + 4 + k * 9, y + 40, 24), (x + 4 + k * 9, y + 20, 40), 1.8, 1.8, (70, 56, 48))
            for a in (6, 24):
                for z in (3.5, 14):
                    sc.decal_y(y + 40, x + a, x + a + 7, z, z + 8, DARK if rnd.random() < 0.7 else WORN['glass'])
            sc.decal_y(y + 40, x + 15, x + 21, 0, 10, WORN['wood'])
        for a in (8, 25):
            sc.decal_x(165.5, y + a, y + a + 7, 13, 20, DARK)
    moss(sc, 16, 64, 164, 100, 1, 12, rnd)
    for a in (40, 122):
        tree(sc, a, 86, 0.55)
    car(sc, 84, 162, 4, rnd.choice(CAR_COLORS), True)
    return sc

def factory(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 2, 2)
    c = WORN['brick']
    sc.box(16, 20, 0, 140, 132, 28, c, top=WORN['roof'])
    windows(sc, 'x', 140, 26, 128, 2, 28, 7, 1, rnd, high=0.6)
    windows(sc, 'y', 132, 22, 136, 2, 28, 8, 1, rnd, high=0.6)
    for i in range(5):
        x = 16 + i * 24.8
        if i == 3:
            continue
        sc.solid([[(x, 20, 28), (x + 24.8, 20, 28), (x + 24.8, 132, 28), (x, 132, 28)],
            [(x, 20, 28), (x, 132, 28), (x + 20, 132, 44), (x + 20, 20, 44)], [(x + 20, 20, 44), (x + 20, 132, 44), (x + 24.8, 132, 28),
                (x + 24.8, 20, 28)], [(x, 132, 28), (x + 24.8, 132, 28), (x + 20, 132, 44)], [(x, 20, 28), (x + 24.8, 20, 28), (x + 20, 20, 44)]],
                    [WORN['roof'], (94, 90, 86), (74, 80, 84), c, c])
    sc.prism(158, 38, 0, 92, 8, c, n=12, r_top=6)
    sc.prism(158, 38, 88, 92, 7, shade(c, 0.8), n=12)
    for y in (76, 98):
        sc.prism(156, y, 0, 22, 9, WORN['steel'], n=12)
    rubble(sc, 90, 138, 168, 168, 9, rnd, 6)
    return sc

def cottage(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 1, 1)
    c = vary(rnd, rnd.choice(((134, 120, 102), WORN['brick'], WORN['plaster'])), 0.06)
    sc.box(16, 18, 0, 74, 70, 26, c, top=(54, 50, 48))
    windows(sc, 'x', 74, 22, 66, 2, 26, 3, 2, rnd)
    windows(sc, 'y', 70, 20, 70, 2, 26, 3, 2, rnd)
    if s % 3:
        sc.gable(13, 15, 77, 73, 26, 20, (98, 72, 62), c, ridge='x')
    else:
        for k in range(5):
            sc.beam((22 + k * 11, 70, 26), (22 + k * 11, 44, 44), 2, 2, (70, 56, 48))
    rubble(sc, 10, 72, 80, 84, 4, rnd, 4)
    return sc

def tv_tower(s):
    sc = Scene()
    lot(sc, 2, 2)
    c = WORN['concrete']
    sc.prism(90, 90, 0, 8, 46, shade(c, 0.9), n=20)
    sc.prism(90, 90, 8, 150, 11, c, n=16, r_top=6)
    sc.prism(90, 90, 150, 158, 9, WORN['dark'], n=18, r_top=26)
    sc.prism(90, 90, 158, 170, 26, WORN['glass'], n=18, r_top=28)
    sc.prism(90, 90, 170, 177, 28, c, n=18, r_top=12)
    sc.prism(90, 90, 177, 210, 4, (138, 74, 62), n=8, r_top=1.6)
    sc.beam((90, 90, 208), (101, 82, 226), 1.6, 1.6, (150, 146, 140))
    rubble(sc, 30, 126, 150, 168, 12, random.Random(3), 7)
    return sc

def stadium(s):
    rnd = random.Random(s)
    sc = Scene()
    lot(sc, 4, 4)
    cx = cy = t(2)
    n = 40
    for k in range(5):
        r0, r1, z = (104 + k * 13, 104 + (k + 1) * 13, 8 + k * 9)
        for i in range(n):
            if 6 <= i <= 10 and k > 1:
                continue
            a0, a1 = (2 * math.pi * i / n, 2 * math.pi * (i + 1) / n)
            p = lambda r, a, zz: (cx + math.cos(a) * r, cy + math.sin(a) * r * 0.94, zz)
            col = vary(rnd, (128, 124, 116) if i // 5 % 2 else (112, 104, 98), 0.04)
            part = 5000 + k
            sc.poly([p(r0, a0, z), p(r0, a1, z), p(r1, a1, z), p(r1, a0, z)], col, inside=(cx, cy, z - 20), part=part)
            sc.poly([p(r0, a0, z), p(r0, a1, z), p(r0, a1, z - 9), p(r0, a0, z - 9)], shade(col, 0.8), inside=p(r1, (a0 + a1) / 2, z - 5), part=part)
            if k == 4 or (k == 1 and 5 <= i <= 11):
                sc.poly([p(r1, a0, 0), p(r1, a1, 0), p(r1, a1, z), p(r1, a0, z)], (118, 114, 108), inside=(cx, cy, 10), part=part + 50)
                if i % 2:
                    sc.poly([p(r1 + 0.6, a0 + 0.03, 4), p(r1 + 0.6, a1 - 0.03, 4), p(r1 + 0.6, a1 - 0.03, z - 8), p(r1 + 0.6, a0 + 0.03, z - 8)],
                        DARK, inside=(cx, cy, 10), casts=False, part=part + 50)
    sc.poly([(cx + math.cos(2 * math.pi * i / 40) * 103, cy + math.sin(2 * math.pi * i / 40) * 97, 1) for i in range(40)], (94, 108, 68),
        inside=(cx, cy, 0))
    for i2 in range(5):
        sc.decal_z(1, [(cx - 70 + i2 * 28, cy - 56), (cx - 56 + i2 * 28, cy - 56), (cx - 56 + i2 * 28, cy + 56), (cx - 70 + i2 * 28, cy + 56)],
            (100, 114, 74))
    for a in (45, 135, 225, 315):
        q = math.radians(a)
        X, Y = (cx + math.cos(q) * 166, cy + math.sin(q) * 160)
        sc.box(X - 2, Y - 2, 0, X + 2, Y + 2, 84 if a != 315 else 46, WORN['steel'])
        if a != 315:
            sc.box(X - 9, Y - 9, 80, X + 9, Y + 9, 90, (150, 148, 140))
    rubble(sc, cx + 90, cy + 60, cx + 150, cy + 150, 12, rnd, 8)
    return sc

def _small(fn):
    sc = Scene()
    sc.box(-60, -60, 0, 60, 60, 0.5, WORN['concrete'], ground=True, casts=False)
    fn(sc)
    return sc

# Name, edge length in tiles, variants and scene. Everything of one kind stands behind each other in the catalog.
BUILDINGS = [('slab_block', 2, (1, 2), slab_block), ('office_tower', 2, (0, 2), office_tower), ('old_town', 2, (0, 1, 2, 5), old_town),
    ('supermarket', 2, (0, 1), supermarket), ('church', 2, (0,), church), ('parking_garage', 2, (0,), parking_garage), ('gas_station', 2, (0,), gas_station),
    ('building_site', 2, (0,), building_site), ('debris', 2, (0, 1, 2, 3, 4), debris), ('terraces', 2, (0, 1, 2, 3), terraces), ('factory', 2, (0, 1), factory),
    ('tv_tower', 2, (0,), tv_tower), ('cottage', 1, (0, 1, 2, 3, 4), cottage), ('stadium', 4, (0,), stadium)]

# Things without a lot: they stand on a point. Cars are parked along x or y or left on a street, every fourth one is burnt out.
SMALL = [('city_tree', (0,), lambda i: _small(lambda sc: tree(sc, 0, 0))),
    ('car_x', range(8), lambda i: _small(lambda sc: car(sc, 0, 0, i * 5 % 11 - 5 + (180 if i % 3 == 1 else 0), CAR_COLORS[i % 7], i % 4 == 0))),
    ('car_y', range(8), lambda i: _small(lambda sc: car(sc, 0, 0, 90 + i * 5 % 11 - 5, CAR_COLORS[i % 7], i % 4 == 0))),
    ('left_x', range(7), lambda i: _small(lambda sc: car(sc, 0, 0, i * 13 % 50 - 25, CAR_COLORS[i], i % 3 == 0))),
    ('left_y', range(7), lambda i: _small(lambda sc: car(sc, 0, 0, 90 + i * 13 % 50 - 25, CAR_COLORS[i], i % 3 == 0))),
    ('bus_x', (0,), lambda i: _small(lambda sc: bus(sc, 0, 0, 8))), ('bus_y', (0,), lambda i: _small(lambda sc: bus(sc, 0, 0, 98)))]
