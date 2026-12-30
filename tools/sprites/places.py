"""The eleven special places, scenery without any effect (E-135). 3 x 3 tiles, the origin is the back corner."""
import math
import random
from iso3d import Rx, Ry, Rz, S, Scene, T, made, of, shade
from models import P, sandbags, t
from parts import (CAR_COLORS, DARK, PANEL, WORN, block, bus, car, container, fence, field_tent, rubble, steam, tank, tree, truck, vary,
    wind_turbine, windows)

ROCK = of((132, 126, 116), 'masonry', 9, 5)
TIMBER = of((118, 86, 58), 'wood')
GIRDER = of((90, 95, 102), 'paint')
BRICK = of((140, 90, 70), 'masonry', 5.6, 2.4)

def tube(sc, x, y, z, a, l, r, c, tilt=0, n=14, end=None):
    with sc.push(T(x, y, z) @ Rz(a) @ Ry(90 + tilt)):
        sc.prism(0, 0, -l / 2, l / 2, r, c, n=n, top=end or (52, 50, 50), bottom=end or (52, 50, 50))

def plane_wreck(sc):
    rnd = random.Random(1)
    c = of((180, 180, 174), 'panel', 12, 30)
    tube(sc, 90, 150, 14, 24, 120, 14, c)
    with sc.push(T(90, 150, 14) @ Rz(24)):
        for q in range(-54, 54, 9):
            sc.poly([(q, 14.2, 3), (q + 4, 14.2, 3), (q + 4, 14.2, 7), (q, 14.2, 7)], DARK, inside=(q, 0, 3), casts=False)
        sc.poly([(-60, 14, -1.5), (60, 14, -1.5), (60, 14, 1), (-60, 14, 1)], (146, 78, 64), inside=(0, 0, 0), casts=False)
        sc.poly([(-10, 14, -4), (26, 14, -4), (-22, 96, 2), (-40, 96, 2)], shade(c, 0.9), two_sided=True)
        sc.box(-34, 60, -10, -8, 70, -1, (120, 122, 122))
    tube(sc, 206, 206, 13, 46, 62, 13.4, c, 6)
    with sc.push(T(206, 206, 13) @ Rz(46) @ Ry(6)):
        sc.sphere(33, 0, 0, 13, c, n=12, rings=6)
        KU = lambda e, w: (33 + math.cos(e) * math.cos(w) * 13.5, math.cos(e) * math.sin(w) * 13.5, math.sin(e) * 13.5)
        for w2 in (-0.68, -0.33, 0.02, 0.37):
            sc.poly([KU(0.32, w2), KU(0.32, w2 + 0.3), KU(0.72, w2 + 0.28), KU(0.72, w2 + 0.02)], DARK, two_sided=True, casts=False)
    with sc.push(T(22, 96, 12) @ Rz(12) @ Rx(-16)):
        sc.solid([[(-14, -1, 0), (14, -1, 0), (-2, -1, 46), (-16, -1, 46)], [(-14, 1, 0), (14, 1, 0), (-2, 1, 46), (-16, 1, 46)],
            [(14, -1, 0), (14, 1, 0), (-2, 1, 46), (-2, -1, 46)]], [(146, 78, 64)] * 3)
        sc.box(-20, -26, 8, -6, 26, 10, shade(c, 0.95))
    for x, y in [(rnd.uniform(20, 250), rnd.uniform(40, 250)) for _ in range(16)]:
        sc.box(x, y, 0, x + 7, y + 4, 4, vary(rnd, (112, 104, 96), 0.2))
    steam(sc, 118, 160, 26, 0.8, 5, 6, (92, 88, 86))

def funfair(sc):
    rnd = random.Random(2)
    cx, cy, cz, r = (120, 100, 84, 66)
    c = (128, 132, 136)
    for s in (-9, 9):
        for a2 in (-34, 34):
            sc.beam((cx + a2, cy + s * 2.2, 0), (cx, cy + s, cz), 4, 4, c)
    for s in (-7, 7):
        for i in range(24):
            a0, a1 = (2 * math.pi * i / 24, 2 * math.pi * (i + 1) / 24)
            sc.beam((cx + math.cos(a0) * r, cy + s, cz + math.sin(a0) * r), (cx + math.cos(a1) * r, cy + s, cz + math.sin(a1) * r), 2, 2, c)
        for i in range(12):
            a = 2 * math.pi * i / 12
            sc.beam((cx, cy + s, cz), (cx + math.cos(a) * r, cy + s, cz + math.sin(a) * r), 1.1, 1.1, shade(c, 0.85))
    for i in range(12):
        if i in (2, 7):
            continue
        a = 2 * math.pi * i / 12
        x, z = (cx + math.cos(a) * r, cz + math.sin(a) * r)
        col = ((146, 84, 70), (92, 108, 124), (150, 132, 88), (108, 116, 88))[i % 4]
        sc.box(x - 6, cy - 6, z - 14, x + 6, cy + 6, z - 5, col)
        sc.box(x - 6.6, cy - 6.6, z - 4, x + 6.6, cy + 6.6, z - 2, shade(col, 0.85))
        sc.beam((x, cy, z), (x, cy, z - 4), 1.2, 1.2, c)
    sc.prism(204, 78, 0, 20, 30, (142, 132, 112), n=12)
    sc.cone(204, 78, 20, 46, 36, of((146, 84, 70), 'cloth', 9), n=12)
    for w in [i * 0.52 for i in range(12)]:
        sc.box(204 + math.cos(w) * 27 - 1, 78 + math.sin(w) * 27 - 1, 0, 204 + math.cos(w) * 27 + 1, 78 + math.sin(w) * 27 + 1, 20, (190, 182, 160))
    for x2, cc in ((40, (142, 118, 84)), (76, (100, 112, 118)), (112, (138, 88, 74))):
        sc.box(x2, 176, 0, x2 + 26, 196, 16, vary(rnd, cc, 0.05))
        sc.gable(x2 - 2, 173, x2 + 28, 200, 16, 9, of(shade(cc, 0.8), 'cloth', 5), of(cc, 'wood'), ridge='x')
        sc.decal_y(196, x2 + 4, x2 + 22, 7, 13, DARK)
    for i2 in range(4):
        sc.beam((176 + i2 * 22, 214, 0), (176 + i2 * 22, 214, 24 + 18 * math.sin(i2 * 1.2)), 2.4, 2.4, (118, 100, 82))
    for i3 in range(3):
        sc.beam((176 + i3 * 22, 214, 24 + 18 * math.sin(i3 * 1.2)), (198 + i3 * 22, 214, 24 + 18 * math.sin((i3 + 1) * 1.2)), 3, 3, (134, 84, 68))

@made('paint')
def ship(sc):
    rnd = random.Random(3)
    c, u = ((118, 78, 66), (92, 98, 104))
    with sc.push(T(136, 136, 0) @ Rz(100) @ Rx(-6)):
        L, B, H = (118, 27, 30)
        o = [(-L, -B, H), (L * 0.72, -B, H), (L * 1.06, 0, H + 7), (L * 0.72, B, H), (-L, B, H)]
        un = [(-L * 0.94, -B * 0.7, -4), (L * 0.66, -B * 0.7, -4), (L * 0.9, 0, -4), (L * 0.66, B * 0.7, -4), (-L * 0.94, B * 0.7, -4)]
        m = [tuple((a + (b - a) * 0.45 for a, b in zip(p, q))) for p, q in zip(un, o)]
        for i in range(5):
            j = (i + 1) % 5
            pt = sc.new_part()
            sc.poly([un[i], un[j], m[j], m[i]], c, inside=(0, 0, 10), part=pt)
            sc.poly([m[i], m[j], o[j], o[i]], u, inside=(0, 0, 10), part=pt)
        sc.poly(o, (128, 116, 102), inside=(0, 0, 0))
        sc.box(-L + 6, -20, H, -L + 40, 20, H + 34, of((186, 182, 170), 'plaster'))
        sc.box(-L + 2, -24, H + 34, -L + 40, 24, H + 40, of((186, 182, 170), 'plaster'))
        for i2 in range(4):
            for q2 in (8, 22):
                sc.decal_x(-L + 40, -16 + i2 * 9, -10 + i2 * 9, H + q2, H + q2 + 7, DARK, off=0.6)
        sc.box(-L + 14, -7, H + 40, -L + 28, 7, H + 58, (134, 74, 62))
        for i in range(5):
            for j in range(3):
                if rnd.random() < 0.72:
                    k = rnd.choice(((132, 78, 64), (84, 100, 112), (112, 114, 88), (146, 118, 74)))
                    sc.box(-58 + i * 25, -21 + j * 14.4, H, -35 + i * 25, -8.4 + j * 14.4, H + 12 * rnd.choice((1, 1, 2)), of(k, 'sheet', 4, 60))
    for x, y, k2 in ((206, 60, (132, 78, 64)), (196, 196, (84, 100, 112))):
        container(sc, x, y, x + 30, y + 14, 0, k2, 13)

def train(sc):
    c1, c2 = ((134, 70, 58), (96, 104, 110))

    @made('paint')
    def coach(x, y, a, c, tilt=0, engine=False, l=30):
        with sc.push(T(x, y, 3) @ Rz(a) @ Rx(tilt)):
            for q in (-l * 0.62, l * 0.62):
                sc.box(q - 5, -7, -2, q + 5, 7, 3, (46, 46, 48))
            sc.box(-l, -8, 3, l, 8, 24, c, top=shade(c, 0.7))
            for i in range(int(l / 5) - 1):
                sc.decal_y(8, -l + 5 + i * 10, -l + 12 + i * 10, 11, 19, DARK)
            sc.decal_y(8, -l, l, 5.5, 8, (188, 178, 152))
            if engine:
                sc.decal_x(l, -6, 6, 13, 20, WORN['glass'])
    coach(240, 118, 0, c1, 0, True, 32)
    coach(170, 124, 10, c2)
    coach(106, 150, 34, c2, -14)
    coach(60, 196, 62, (120, 110, 88), -70)
    for i in range(4):
        sc.box(180 + i * 14, 62 + i % 2 * 6, 0, 188 + i * 14, 68 + i % 2 * 6, 9, (118, 92, 66))
    sc.box(28, 40, 0, 112, 78, 22, (136, 120, 98))
    sc.gable(24, 34, 116, 86, 22, 17, (98, 74, 66), (136, 120, 98), ridge='x')
    for i in range(5):
        sc.decal_y(78, 34 + i * 15, 43 + i * 15, 4, 16, DARK)
    sc.box(24, 86, 0, 126, 100, 4, (142, 138, 128))

def bridge(sc, H=17, R0=74):
    b = (146, 143, 135)
    edge = (116, 108, 84)
    for x0, x1 in ((-30, 96), (186, 300)):
        sc.box(x0, 104, H, x1, 156, H + 6, b, top=(82, 82, 86))
        for y2 in (103, 154.6):
            sc.box(x0, y2, H + 6, x1, y2 + 2.4, H + 11, b)
        for x2 in range(int(x0) + 4, int(x1) - 9, 18):
            sc.decal_z(H + 6, [(x2, 129), (x2 + 9, 129), (x2 + 9, 131), (x2, 131)], (188, 176, 128))
    for x3 in (24, 78, 206, 262):
        sc.box(x3 - 7, 110, 0, x3 + 7, 150, H, shade(b, 0.92))
    for x0, x1 in ((-30 - R0, -30), (300, 300 + R0)):
        zl, zh = (0, H + 6) if x0 < 0 else (H + 6, 0)
        m = ((x0 + x1) / 2, 130, -40)
        sc.solid([[(x0, 104, zl), (x1, 104, zh), (x1, 156, zh), (x0, 156, zl)], [(x0, 156, 0), (x1, 156, 0), (x1, 156, zh), (x0, 156, zl)],
            [(x0, 104, 0), (x1, 104, 0), (x1, 104, zh), (x0, 104, zl)], [(x0, 104, 0), (x0, 156, 0), (x0, 156, zl), (x0, 104, zl)], [(x1, 104, 0),
                (x1, 156, 0), (x1, 156, zh), (x1, 104, zh)]], [(82, 82, 86), edge, edge, edge, edge])
        for k in range(4):
            u, v = ((k + 0.3) / 4, (k + 0.75) / 4)
            sc.poly([(x0 + u * R0, 129, zl + (zh - zl) * u + 0.5), (x0 + v * R0, 129, zl + (zh - zl) * v + 0.5),
                (x0 + v * R0, 131, zl + (zh - zl) * v + 0.5), (x0 + u * R0, 131, zl + (zh - zl) * u + 0.5)], (188, 176, 128), inside=m, casts=False)
    with sc.push(T(97, 104, H) @ Ry(math.degrees(math.asin(H / 54)))):
        sc.box(0, 0, 0, 54, 52, 6, b, top=(82, 82, 86))
    for x, y, a, i in ((40, 118, 4, 0), (66, 141, 178, 1), (230, 118, -8, 2), (252, 142, 186, 5), (6, 141, 180, 3)):
        with sc.push(T(0, 0, H + 6)):
            car(sc, x, y, a, CAR_COLORS[i], i == 2)
    car(sc, 170, 190, 70, CAR_COLORS[6], True)
    rubble(sc, 146, 104, 182, 158, 12, random.Random(4), 8)

def village(sc):
    rnd = random.Random(5)
    for x, y, w, d, r, k in ((26, 34, 40, 30, 'x', 0), (30, 104, 30, 42, 'y', 1), (28, 186, 42, 30, 'x', 0), (196, 26, 42, 30, 'x', 0),
        (214, 96, 30, 40, 'y', 0), (194, 186, 42, 32, 'x', 1), (108, 214, 40, 30, 'x', 0)):
        c = vary(rnd, rnd.choice(((168, 154, 130), (150, 128, 106), (158, 146, 132))), 0.05)
        sc.box(x, y, 0, x + w, y + d, 21, c, top=(60, 54, 50))
        windows(sc, 'x', x + w, y + 3, y + d - 3, 2, 21, 2, 1, rnd, whole=0.9)
        windows(sc, 'y', y + d, x + 3, x + w - 3, 2, 21, 3, 1, rnd, whole=0.9)
        if not k:
            sc.gable(x - 3, y - 3, x + w + 3, y + d + 3, 21, 19, vary(rnd, (120, 76, 62), 0.08), c, ridge=r)
        elif r == 'x':
            for q in range(5):
                sc.beam((x + 3 + q * (w - 6) / 4, y + d, 21), (x + 3 + q * (w - 6) / 4, y + d / 2, 37), 1.8, 1.8, (74, 58, 50))
        else:
            for q in range(5):
                sc.beam((x + w, y + 3 + q * (d - 6) / 4, 21), (x + w / 2, y + 3 + q * (d - 6) / 4, 37), 1.8, 1.8, (74, 58, 50))
    c = (168, 160, 144)
    sc.box(100, 96, 0, 158, 126, 28, c)
    sc.gable(97, 93, 158, 129, 28, 24, (92, 82, 80), c, ridge='x')
    for i in range(4):
        sc.decal_y(126, 106 + i * 13, 111 + i * 13, 7, 21, DARK)
    sc.box(158, 98, 0, 182, 124, 62, c)
    sc.decal_x(182, 106, 116, 0, 14, WORN['wood'])
    for z in (28, 46):
        sc.decal_x(182, 107, 115, z, z + 9, DARK)
    sc.prism(170, 111, 62, 100, 18, (92, 82, 80), n=4, r_top=1.4, rot=45)
    for x2, y2, k2 in ((88, 60, 1.0), (150, 60, 0.8), (92, 164, 0.9), (170, 160, 1.0), (246, 160, 0.9), (60, 158, 0.7)):
        tree(sc, x2, y2, k2)

def wind_farm(sc):
    wind_turbine(sc, 60, 70, 126, 20, 1.6)
    wind_turbine(sc, 190, 60, 116, 74, 1.6)
    sc.prism(120, 200, 0, 62, 4.4, PANEL, n=10, r_top=3.6)
    for dx, dy in ((-2, 2), (2, -3)):
        sc.beam((120 + dx, 200, 62), (120 + dx * 2, 200 + dy, 70), 1.2, 1.2, (150, 152, 152))
    with sc.push(T(150, 214, 4) @ Rz(14) @ Ry(88)):
        sc.prism(0, 0, 0, 74, 3.4, PANEL, n=10, r_top=2.6)
    for a in (0.4, 2.5, 4.6):
        sc.beam((226, 232, 6), (226 + math.cos(a) * 46, 232 + math.sin(a) * 46, 3 + 4 * (a > 3)), 1.6, 5, (222, 226, 226))
    sc.box(238, 116, 0, 262, 136, 14, (146, 150, 146))
    sc.decal_y(136, 243, 250, 1, 11, WORN['steel'])
    for x, y in ((100, 110), (170, 130), (40, 190), (230, 150)):
        sc.sphere(x, y, 2, 5, P['bush'], n=7, rings=4, z_scale=0.7)

def checkpoint(sc):
    ol = (96, 104, 74)
    for x in (8, 40, 72, 162, 194, 226):
        sc.solid([[(x, 128, 0), (x + 28, 128, 0), (x + 28, 142, 0), (x, 142, 0)], [(x, 133, 13), (x + 28, 133, 13), (x + 28, 137, 13), (x, 137, 13)],
            [(x + 28, 128, 0), (x + 28, 142, 0), (x + 28, 137, 13), (x + 28, 133, 13)], [(x, 142, 0), (x + 28, 142, 0), (x + 28, 137, 13),
                (x, 137, 13)]], [WORN['concrete']] * 4)
    sc.box(101, 146, 0, 106, 151, 15, (150, 150, 146))
    for k in range(6):
        sc.beam((104 + k * 9.4, 148.5, 13), (113.4 + k * 9.4, 148.5, 13), 2.6, 2.6, (172, 70, 60) if k % 2 == 0 else (200, 196, 186))
    tank(sc, 34, 172, 88, ol)
    tank(sc, 222, 172, 92, ol)
    truck(sc, 58, 100, 4, ol)
    field_tent(sc, 176, 34, 40, 26, 18, ol, False)
    field_tent(sc, 224, 34, 40, 26, 18, ol, False)
    for x2 in (178, 191, 204):
        sc.box(x2, 82, 0, x2 + 11, 91, 8, (118, 104, 76))
    with sc.push(T(40, 44, 0)):
        for a in (-12, 12):
            for b in (-12, 12):
                sc.beam((a, b, 0), (a * 0.8, b * 0.8, 46), 3, 3, TIMBER)
        sc.box(-14, -14, 46, 14, 14, 49, shade(TIMBER, 1.1))
        sandbags(sc, -13, 9, 13, 13, 49, 2, 'x')
        sandbags(sc, 9, -13, 13, 9, 49, 2)
        for a in (-11, 11):
            for b in (-11, 11):
                sc.box(a - 1, b - 1, 49, a + 1, b + 1, 68, TIMBER)
        sc.box(-16, -16, 68, 16, 16, 71, (110, 112, 104))
    sandbags(sc, 74, 150, 98, 156, 0, 3, 'x')
    sandbags(sc, 164, 150, 188, 156, 0, 3, 'x')
    bus(sc, 117, 196, 90)
    for x3, y, a, k, z in ((117, 242, 91, 1, False), (118, 266, 87, 4, True), (145, 252, 92, 5, False)):
        car(sc, x3, y, a, CAR_COLORS[k], z)

@made('paint')
def pit_excavator(sc):
    c, d = ((142, 112, 74), (108, 104, 100))
    for i2 in range(2):
        for j in range(2):
            sc.box(60 + i2 * 34, 118 + j * 40, 0, 86 + i2 * 34, 134 + j * 40, 12, (62, 60, 60))
    sc.box(62, 122, 12, 118, 170, 20, d)
    sc.prism(90, 146, 20, 32, 22, d, n=16)
    sc.box(66, 124, 32, 116, 168, 62, c)
    windows(sc, 'y', 168, 70, 112, 34, 62, 4, 2, random.Random(3))
    sc.box(76, 134, 62, 104, 158, 78, shade(c, 0.92))
    for a in (-16, 16):
        for b in (-16, 16):
            sc.beam((86 + a, 146 + b, 60), (90, 146, 132), 3.4, 3.4, c)
    sc.beam((116, 146, 48), (232, 146, 62), 9, 9, c)
    sc.beam((116, 146, 60), (232, 146, 72), 3, 3, c)
    for i3 in range(6):
        sc.beam((116 + i3 * 19, 146, 52), (126 + i3 * 19, 146, 64), 1.8, 1.8, c)
    sc.beam((90, 146, 132), (226, 146, 70), 1.4, 1.4, d)
    sc.beam((66, 146, 48), (6, 146, 66), 7, 7, c)
    sc.box(-4, 132, 52, 18, 160, 74, d)
    sc.beam((90, 146, 132), (8, 146, 74), 1.4, 1.4, d)
    with sc.push(T(244, 146, 56) @ Rx(90)):
        for i in range(20):
            a0, a1 = (2 * math.pi * i / 20, 2 * math.pi * (i + 1) / 20)
            sc.beam((math.cos(a0) * 30, math.sin(a0) * 30, 0), (math.cos(a1) * 30, math.sin(a1) * 30, 0), 5, 9, (92, 84, 78))
        for a in [i * math.pi / 4 for i in range(8)]:
            sc.beam((0, 0, 0), (math.cos(a) * 30, math.sin(a) * 30, 0), 2.4, 2.4, d)
        for a in [i * math.pi / 5 for i in range(10)]:
            sc.box(math.cos(a) * 34 - 4, math.sin(a) * 34 - 4, -6, math.cos(a) * 34 + 4, math.sin(a) * 34 + 4, 6, (74, 70, 68))
    for x, y, h, r, k in ((214, 224, 22, 30, (112, 92, 72)), (160, 236, 15, 22, (126, 104, 80)), (232, 60, 18, 26, (96, 82, 70))):
        sc.cone(x, y, 0, h, r, of(k, 'dirt'), n=11)

def radio_telescope(sc):
    c = of((194, 196, 194), 'panel', 13, 16)
    sc.prism(130, 120, 0, 10, 40, (146, 144, 138), n=24)
    for a in (-28, 28):
        for b in (-28, 28):
            sc.beam((130 + a, 120 + b, 10), (130 + a * 0.3, 120 + b * 0.3, 70), 5, 5, c)
    sc.box(118, 108, 64, 142, 132, 80, c)
    with sc.push(T(132, 128, 100) @ Rz(100) @ Ry(48)):
        n = 26
        profile = [(0.4, 0), (8, 0), (24, 3), (40, 9), (56, 18), (68, 28)]
        pt = sc.new_part()
        for (r0, z0), (r1, z1) in zip(profile, profile[1:]):
            for i in range(n):
                a0, a1 = (2 * math.pi * i / n, 2 * math.pi * (i + 1) / n)
                sc.poly([(math.cos(a0) * r0, math.sin(a0) * r0, z0), (math.cos(a1) * r0, math.sin(a1) * r0, z0),
                    (math.cos(a1) * r1, math.sin(a1) * r1, z1), (math.cos(a0) * r1, math.sin(a0) * r1, z1)], shade(c, 0.98 if i % 2 else 0.93),
                        two_sided=True, part=pt)
        for a in (0.5, 2.6, 4.7):
            sc.beam((math.cos(a) * 58, math.sin(a) * 58, 20), (0, 0, 62), 1.8, 1.8, (150, 152, 152))
        sc.prism(0, 0, 56, 68, 6, (120, 122, 124), n=10)
    block(sc, 34, 190, 118, 236, 24, (164, 158, 144), 1, random.Random(4))
    sc.dome(220, 212, 0, 26, (208, 208, 202), n=18, rings=6)
    fence(sc, 14, 14, 258, 258, (0.5, 0.7), h=12)

def camp_site(sc):
    rnd = random.Random(9)

    @made('panel', 34, 30)
    def caravan(x, y, a, c):
        with sc.push(T(x, y, 0) @ Rz(a)):
            for q in (-4, 4):
                sc.box(q - 2.4, -8, 0, q + 2.4, 8, 5, (40, 40, 42))
            sc.box(-17, -7.5, 3, 17, 7.5, 19, c)
            sc.decal_y(7.5, -17, 17, 7, 9, (146, 92, 72))
            for q in (-13, 5):
                sc.decal_y(7.5, q, q + 7, 11, 16, DARK)
            sc.box(-1, 7.5, 4, 5, 8.4, 16, shade(c, 0.85))
    for x2, y2, a2, c2 in ((44, 60, 90, (196, 192, 180)), (46, 120, 84, (178, 176, 164)), (52, 184, 96, (188, 180, 160)),
        (120, 222, 6, (196, 192, 180))):
        caravan(x2, y2, a2, c2)
    for x3, y3, c3 in ((84, 88, (146, 104, 74)), (92, 148, (92, 112, 104)), (146, 196, (132, 86, 72))):
        field_tent(sc, x3, y3, 26, 18, 14, c3, False)
    block(sc, 30, 14, 92, 34, 18, (150, 128, 100), 1, rnd)
    sc.box(150, 96, 1, 200, 106, 3, (128, 100, 74))
    for x4 in (152, 174, 196):
        for y4 in (97, 103):
            sc.box(x4, y4, 0, x4 + 2, y4 + 2, 5, (96, 76, 58))
    for x5, y5, k in ((128, 22, 1.0), (18, 226, 0.9), (84, 262, 0.8)):
        tree(sc, x5, y5, k)
    sc.box(206, 124, 0.6, 226, 131, 3.4, (126, 90, 66), top=(82, 60, 46))

PLACES = [('plane_wreck', plane_wreck), ('funfair', funfair), ('ship', ship), ('train', train), ('bridge', bridge), ('village', village), ('wind_farm', wind_farm),
    ('checkpoint', checkpoint), ('pit_excavator', pit_excavator), ('radio_telescope', radio_telescope), ('camp_site', camp_site)]

def place(name):
    """A whole place on its 3 x 3 tiles."""
    sc = Scene()
    sc.box(2, 2, 0, t(3) - 2, t(3) - 2, 0.5, (128, 124, 114), ground=True, casts=False)
    dict(PLACES)[name](sc)
    return sc
