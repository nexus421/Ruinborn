"""The nine outposts, 3 x 3 tiles (E-134): intact while an alliance holds them, ruins of the same place while the zombies do."""
import math
import random
from contextlib import contextmanager
from iso3d import Rx, Ry, Rz, S, Scene, T, made, of, shade
from models import P, barrel, crate, flag, sandbags, t
from parts import (CAR_COLORS, DARK, GRAPHITE, LIT, PAINT, WORN, block, car, cells, control_tower, fence, field_tent, rebar, ribs, round_tank, rubble, tank, tree,
    truck, vary, window, windows)

LIME = of((200, 193, 178), 'masonry', 14, 7)
PATINA = of((104, 138, 124), 'metal')
LIME_DARK = of((172, 165, 152), 'masonry', 14, 7)

def pole(sc, x, y, z0, z1):
    """Where a flag flies. The app draws the cloth in the color of whoever holds the place, see FLAGS."""
    sc.box(x - 1.2, y - 1.2, z0, x + 1.2, y + 1.2, z1 + 3, (96, 96, 104))
    sc.sphere(x, y, z1 + 4, 1.8, P['yellow'], n=6, rings=3)

def columns(sc, side, pos, a0, a1, z0, z1, n, r=2.4):
    for i in range(n):
        a = a0 + i * (a1 - a0) / (n - 1)
        x, y = (pos, a) if side == 'x' else (a, pos)
        sc.box(x - r - 0.8, y - r - 0.8, z0, x + r + 0.8, y + r + 0.8, z0 + 2, LIME)
        sc.prism(x, y, z0 + 2, z1 - 2, r, shade(LIME, 1.05), n=9)
        sc.box(x - r - 0.8, y - r - 0.8, z1 - 2, x + r + 0.8, y + r + 0.8, z1, LIME)

def wing(sc, x0, y0, x1, y1, h, nx, ny):
    sc.box(x0, y0, 0, x1, y1, h, LIME, top=(120, 124, 128))
    sc.box(x0 - 2, y0 - 2, h, x1 + 2, y1 + 2, h + 4, shade(LIME, 1.05), top=shade(LIME, 1.1))
    sc.box(x0 + 3, y0 + 3, h + 4, x1 - 3, y1 - 3, h + 4.5, (124, 128, 132))
    sc.box(x0 - 1, y0 - 1, 0, x1 + 1, y1 + 1, 5, LIME_DARK)
    for r, z in enumerate((9, 9 + (h - 8) / 2)):
        for i in range(nx):
            window(sc, 'y', y1, x0 + (i + 0.5) * (x1 - x0) / nx, z, 5, 10, (i + r) % 3 == 0, shade(LIME, 0.9))
        for i in range(ny):
            window(sc, 'x', x1, y0 + (i + 0.5) * (y1 - y0) / ny, z, 5, 10, (i + r) % 3 == 1, shade(LIME, 0.9))

def cupola(sc, x, y, z, r, n=18, rings=True):
    sc.prism(x, y, z, z + 3, r + 3.5, LIME, n=n)
    for i2 in range(14):
        sc.prism(x + math.cos(2 * math.pi * i2 / 14) * r, y + math.sin(2 * math.pi * i2 / 14) * r, z + 3, z + 19, 1.7, shade(LIME, 1.05), n=7)
    sc.prism(x, y, z + 3, z + 19, r - 3.5, shade(LIME, 0.8), n=n)
    sc.prism(x, y, z + 19, z + 23, r + 2.5, LIME, n=n)
    sc.dome(x, y, z + 23, r * 0.98, PATINA, n=n, rings=7)
    for i in range(10):
        a = 2 * math.pi * i / 10
        for j in range(6):
            p, q = (math.pi / 2 * j / 7, math.pi / 2 * (j + 1) / 7)
            R = r + 0.2
            sc.beam((x + math.cos(a) * math.cos(p) * R, y + math.sin(a) * math.cos(p) * R, z + 23 + math.sin(p) * R),
                (x + math.cos(a) * math.cos(q) * R, y + math.sin(a) * math.cos(q) * R, z + 23 + math.sin(q) * R), 1.5, 1.5, shade(PATINA, 1.16))
    h = z + 23 + r * 0.97
    sc.prism(x, y, h - 1, h + 11, r * 0.19, LIME, n=10)
    sc.prism(x, y, h + 2, h + 9, r * 0.195, LIT, n=10, emissive=True)
    sc.cone(x, y, h + 11, h + 21, r * 0.26, PATINA, n=10)
    return h + 21

def capitol(sc):
    wing(sc, -58, -34, -18, 26, 34, 4, 5)
    wing(sc, -34, -58, 26, -18, 34, 5, 4)
    sc.box(-32, -32, 0, 30, 30, 46, LIME, top=(124, 128, 132))
    sc.box(-34, -34, 46, 32, 32, 51, shade(LIME, 1.05))
    sc.box(-33, -33, 0, 31, 31, 6, LIME_DARK)
    for i in range(5):
        sc.box(30, -24 + i * 0.8, 0, 58 - i * 4, 24 - i * 0.8, 2 + i * 2, shade(LIME, 1.02 + i * 0.012), top=shade(LIME, 1.1))
    for a in (-14, 0, 14):
        window(sc, 'x', 30, a, 12, 7, 24, a == 0)
    for a in (-22, -9, 5, 19):
        window(sc, 'y', 30, a, 12, 6.5, 26, a == -9, shade(LIME, 0.88))
    for a in (-29, -15.5, -2, 12, 27):
        sc.box(a - 1.8, 30, 6, a + 1.8, 33.2, 44, shade(LIME, 1.05))
    columns(sc, 'x', 40, -20, 20, 10, 44, 6, 2.7)
    sc.box(28, -25, 44, 44, 25, 49, LIME)
    sc.gable(28, -26, 45, 26, 49, 13, (124, 128, 132), shade(LIME, 1.02), ridge='x')
    sc.poly([(45.4, -15, 51.5), (45.4, 15, 51.5), (45.4, 0, 59)], shade(LIME, 0.86), inside=(0, 0, 50), casts=False)
    h = cupola(sc, -1, -1, 51, 25)
    pole(sc, -1, -1, h - 2, h + 32)

@made('paint')
def ambulance(sc, x, y, a):
    with sc.push(T(x, y, 0) @ Rz(a)):
        for dx in (-7, 7):
            sc.box(dx - 2, -5.4, 0, dx + 2, 5.4, 4, (34, 34, 36))
        sc.box(-12, -5, 2, 6, 5, 14, PAINT['white'])
        sc.box(6, -5, 2, 12, 5, 9, PAINT['white'])
        sc.decal_y(5, -8, -2, 5, 11, PAINT['red'])
        sc.decal_y(5, -12, 6, 3.4, 4.6, PAINT['red'])
        sc.decal_x(12, -4, 4, 5, 8.6, WORN['glass'])

@made('paint')
def helicopter(sc, x, y, a, c=(110, 116, 104)):
    with sc.push(T(x, y, 0) @ Rz(a)):
        for d in (-6, 6):
            sc.box(-12, d - 0.8, 0, 12, d + 0.8, 1.6, (60, 62, 64))
        sc.sphere(4, 0, 9, 8, c, n=10, rings=6, z_scale=0.85)
        sc.box(-26, -1.4, 9, -2, 1.4, 12, c)
        sc.box(-28, -0.8, 10, -23, 0.8, 19, c)
        sc.sphere(8.6, 0, 9.5, 5, WORN['glass'], n=9, rings=5)
        sc.box(3, -0.8, 15, 5, 0.8, 18, (60, 62, 64))
        for w in (0.5, 2.07, 3.64, 5.21):
            sc.beam((4, 0, 18.4), (4 + math.cos(w) * 25, math.sin(w) * 25, 18.2), 2, 0.7, (70, 72, 74))

@made('panel', 12, 30)
def plane(sc, x, y, a, c=(160, 160, 154), broken=False, k=1.0):
    with sc.push(T(x, y, 0) @ Rz(a) @ S(k)):
        with sc.push(T(0, 0, 13) @ Ry(90)):
            sc.prism(0, 0, -34, 30, 6.4, c, n=12)
            sc.prism(0, 0, 30, 42, 6.4, c, n=12, r_top=2.2)
            sc.prism(0, 0, -56, -34, 2, c, n=12, r_top=6.4)
        sc.box(-3, -48, 14, 11, 48 if not broken else 14, 16, shade(c, 0.95))
        sc.box(-55, -16, 15, -47, 16, 16.4, shade(c, 0.95))
        sc.solid([[(-57, -0.9, 15), (-44, -0.9, 15), (-52, -0.9, 34), (-58, -0.9, 34)],
            [(-57, 0.9, 15), (-44, 0.9, 15), (-52, 0.9, 34), (-58, 0.9, 34)], [(-44, -0.9, 15), (-44, 0.9, 15), (-52, 0.9, 34), (-52, -0.9, 34)]],
                [(150, 84, 66)] * 3)
        for d in (-24, 24):
            if broken and d > 0:
                continue
            with sc.push(T(9, d, 13) @ Ry(90)):
                sc.prism(0, 0, -8, 7, 3.6, shade(c, 0.8), n=10)
            sc.beam((17, d - 8, 13), (17, d + 8, 13), 1, 2, (60, 60, 62))
        for q in (-6, 26):
            sc.box(q - 1, -1, 0, q + 1, 1, 9, (56, 56, 58))

@made('paint')
def digger(sc, x, y, a):
    c = PAINT['yellow']
    with sc.push(T(x, y, 0) @ Rz(a)):
        sc.box(-9, -8, 0, 9, -4, 5, (50, 50, 50))
        sc.box(-9, 4, 0, 9, 8, 5, (50, 50, 50))
        sc.box(-9, -6, 5, 7, 6, 13, c)
        sc.box(0, -5, 13, 6, 1, 20, WORN['glass'], top=c)
        sc.beam((6, 3, 11), (22, 3, 26), 3, 3, c)
        sc.beam((22, 3, 26), (32, 3, 9), 2.6, 2.6, c)
        sc.box(29, -1, 3, 36, 7, 9, (74, 74, 74))

@made('paint')
def tractor(sc, x, y, a):
    with sc.push(T(x, y, 0) @ Rz(a)):
        for d in (-6, 6):
            with sc.push(T(-6, d, 6) @ Rx(90)):
                sc.prism(0, 0, -1.6, 1.6, 6, (40, 40, 42), n=12)
            with sc.push(T(8, d, 3.4) @ Rx(90)):
                sc.prism(0, 0, -1.4, 1.4, 3.4, (40, 40, 42), n=10)
        sc.box(-9, -3.6, 5, 12, 3.6, 11, (142, 70, 58))
        sc.box(-9, -4, 11, -1, 4, 20, WORN['glass'], top=(142, 70, 58))

def roof_cross(sc, x, y, z, q=9):
    sc.decal_z(z, [(x - q, y - q / 3), (x + q, y - q / 3), (x + q, y + q / 3), (x - q, y + q / 3)], PAINT['red'])
    sc.decal_z(z + 0.1, [(x - q / 3, y - q), (x + q / 3, y - q), (x + q / 3, y + q), (x - q / 3, y + q)], PAINT['red'])

def farm(sc):
    rnd = random.Random(1)
    c = (138, 76, 62)
    sc.box(26, 26, 0, 126, 92, 34, c)
    sc.gable(22, 22, 130, 96, 34, 32, (92, 90, 90), c, ridge='x')
    sc.decal_x(126, 44, 74, 0, 28, (96, 54, 46))
    for i2 in range(4):
        sc.decal_y(92, 40 + i2 * 22, 50 + i2 * 22, 12, 24, DARK)
    for i, (x, y) in enumerate(((152, 40), (178, 40), (165, 64))):
        sc.prism(x, y, 0, 62 - i * 8, 12, PAINT['sheet'], n=16)
        sc.dome(x, y, 62 - i * 8, 12, shade(PAINT['sheet'], 1.08), n=16, rings=4)
    sc.box(206, 30, 0, 250, 70, 24, PAINT['light'])
    sc.gable(203, 27, 253, 73, 24, 19, (112, 78, 66), PAINT['light'], ridge='y')
    windows(sc, 'x', 250, 32, 68, 3, 24, 3, 1, rnd, whole=0.9)
    tractor(sc, 120, 124, 20)
    truck(sc, 206, 104, 100)
    for i in range(3):
        sc.prism(38 + i * 17, 118, 0, 9, 8, (176, 152, 96), n=12)
    for i in (0, 1, 3):
        car(sc, t(1.875 + i * 0.25), t(2.575), 90 + i * 5 % 11 - 5, CAR_COLORS[i])
    fence(sc, 14, 14, 258, 258, (0.7, 0.9), h=11, c=(110, 88, 68))

def timber_port(sc):
    rnd = random.Random(2)
    for x in (30, 78, 126):
        for y in (30, 92):
            sc.box(x, y, 0, x + 4, y + 4, 34, WORN['wood'])
    sc.gable(22, 22, 138, 104, 34, 26, (96, 88, 82), WORN['wood'], ridge='x')
    sc.box(44, 44, 0, 116, 82, 11, (110, 92, 72))
    for gx, gy, n in ((30, 128, 5), (30, 178, 4), (150, 30, 4)):
        for j in range(3):
            for i in range(n - j):
                with sc.push(T(gx, gy + 6 + i * 9.4 + j * 4.7, 5 + j * 8) @ Ry(90)):
                    sc.prism(0, 0, 0, 78, 4.8, vary(rnd, P['bark'], 0.1), n=8, top=(186, 152, 108), bottom=(186, 152, 108))
    c = PAINT['yellow']
    for x in (140, 236):
        for y in (120, 206):
            sc.beam((x, y, 0), (x, y, 66), 4, 4, c)
    for x in (140, 236):
        sc.beam((x, 116, 68), (x, 210, 68), 5, 5, c)
    sc.beam((136, 160, 74), (240, 160, 74), 7, 7, c)
    sc.box(180, 154, 60, 194, 166, 71, (90, 90, 90))
    sc.beam((187, 160, 60), (187, 160, 30), 0.9, 0.9, (50, 50, 52))
    for i2 in range(3):
        sc.box(168, 154 + i2 * 4.4, 22, 208, 158 + i2 * 4.4, 26, P['bark'])
    truck(sc, 188, 236, 4, (112, 84, 66), 'logs')
    fence(sc, 14, 14, 258, 258, (0.7, 0.92))

def steel_works(sc):
    rnd = random.Random(3)
    c = (112, 88, 78)
    sc.box(24, 24, 0, 128, 96, 40, PAINT['sheet'], top=PAINT['roof'])
    ribs(sc, 'x', 128, 26, 94, 2, 39, PAINT['sheet'], 5, 0.88)
    ribs(sc, 'y', 96, 26, 126, 2, 39, PAINT['sheet'], 5, 0.88)
    sc.decal_y(96, 60, 88, 0, 26, DARK)
    sc.box(40, 40, 40, 112, 80, 50, shade(PAINT['sheet'], 0.9))
    x, y = (178, 60)
    sc.prism(x, y, 0, 30, 25, c, n=16, r_top=21)
    sc.prism(x, y, 30, 78, 21, shade(c, 0.95), n=16, r_top=14)
    for z in (22, 42, 60):
        sc.prism(x, y, z, z + 3, 23 - z / 11, shade(c, 0.74), n=16)
    sc.prism(x, y, 78, 92, 9, PAINT['rust'], n=12)
    sc.beam((x, y, 90), (128, 60, 46), 6, 6, PAINT['rust'])
    sc.beam((x + 6, y, 88), (232, 60, 40), 5, 5, PAINT['rust'])
    for i in range(3):
        sc.prism(232, 40 + i * 24, 0, 52, 9, PAINT['sheet'], n=14)
    for i in range(3):
        sc.dome(232, 40 + i * 24, 52, 9, PAINT['sheet'], n=14, rings=4)
    for a, h in ((150, 128), (204, 112)):
        sc.prism(a, 20, 0, h, 7, (142, 134, 124), n=12, r_top=5)
        sc.prism(a, 20, h - 16, h - 8, 6, PAINT['red'], n=12)
    sc.cone(52, 214, 0, 32, 38, of((84, 78, 74), 'dirt'), n=12)
    sc.cone(88, 232, 0, 19, 22, of((94, 84, 76), 'dirt'), n=11)
    for yy in (140, 146):
        sc.box(14, yy, 0, 258, yy + 1.4, 1.6, (120, 122, 126))
    for q in range(18, 256, 9):
        sc.box(q, 138, 0, q + 3, 150, 0.9, (84, 70, 58))
    for i, q in enumerate((60, 94, 128)):
        sc.box(q, 137, 3, q + 28, 150, 9, (70, 70, 72))
        sc.box(q + 2, 138, 9, q + 26, 149, 13, (206, 120, 60) if i == 1 else (92, 84, 80), emissive=i == 1)
    digger(sc, 128, 214, 170)
    truck(sc, 204, 196, 85, PAINT['yellow'])
    fence(sc, 14, 14, 258, 258, (0.62, 0.82))

def field_hospital(sc):
    rnd = random.Random(4)
    block(sc, 26, 26, 150, 78, 56, PAINT['white'], 4, rnd)
    block(sc, 26, 78, 78, 132, 32, PAINT['white'], 2, rnd)
    roof_cross(sc, 88, 52, 58.7, 15)
    sc.box(150, 40, 0, 164, 66, 15, PAINT['white'], top=PAINT['red'])
    for i in range(3):
        field_tent(sc, 30, 150 + i * 34, 52, 27)
    for i in range(2):
        field_tent(sc, 98, 150 + i * 34, 44, 27, c=(150, 152, 128), cross=i == 0)
    sc.prism(214, 66, 0, 2, 38, (126, 126, 124), n=28, top=(112, 114, 116))
    sc.prism(214, 66, 2, 2.3, 31, PAINT['white'], n=28)
    sc.prism(214, 66, 2.3, 2.5, 28, (112, 114, 116), n=28)
    helicopter(sc, 214, 66, 215)
    ambulance(sc, 196, 140, 90)
    ambulance(sc, 220, 146, 84)
    ambulance(sc, 178, 116, 10)
    fence(sc, 14, 14, 258, 258, (0.58, 0.8))

def builders_yard(sc):
    rnd = random.Random(5)
    block(sc, 26, 26, 128, 88, 32, (142, 128, 104), 1, rnd)
    for i2 in range(4):
        sc.decal_y(88, 34 + i2 * 24, 52 + i2 * 24, 0, 24, (100, 92, 80))
    for x2, y2, h, r, c2 in ((44, 130, 25, 28, (150, 134, 104)), (94, 136, 21, 24, (124, 120, 114)), (46, 178, 19, 22, (138, 112, 88))):
        sc.cone(x2, y2, 0, h, r, of(c2, 'dirt'), n=12)
    digger(sc, 96, 184, -30)
    digger(sc, 196, 116, 120)
    truck(sc, 150, 206, 8, PAINT['yellow'])
    c = PAINT['yellow']
    x, y = (180, 48)
    for a in (-5, 5):
        for b in (-5, 5):
            sc.box(x + a - 1.4, y + b - 1.4, 0, x + a + 1.4, y + b + 1.4, 132, c)
    for z in range(0, 130, 13):
        sc.beam((x + 5, y - 5, z), (x + 5, y + 5, z + 13), 1.3, 1.3, c)
    for z in range(0, 130, 13):
        sc.beam((x - 5, y + 5, z), (x + 5, y + 5, z + 13), 1.3, 1.3, c)
    sc.beam((x - 40, y, 134), (x + 72, y, 134), 5, 5, c)
    sc.box(x - 44, y - 6, 124, x - 28, y + 6, 134, WORN['concrete'])
    sc.box(x - 3, y - 3, 132, x + 3, y + 3, 150, c)
    sc.beam((x, y, 149), (x + 66, y, 136), 1, 1, c)
    sc.beam((x, y, 149), (x - 36, y, 136), 1, 1, c)
    sc.beam((x + 52, y, 132), (x + 52, y, 72), 0.8, 0.8, (56, 56, 58))
    sc.box(x + 44, y - 7, 64, x + 60, y + 7, 72, WORN['concrete'])
    for j in range(2):
        for i in range(3 - j):
            with sc.push(T(214, 176 + i * 17 + j * 8.5, 8 + j * 14) @ Ry(90)):
                sc.prism(0, 0, 0, 34, 8, (150, 148, 142), n=14, top=(70, 70, 70))
    fence(sc, 14, 14, 258, 258, (0.46, 0.64))

def university(sc):
    rnd = random.Random(6)
    c = (164, 146, 120)
    block(sc, 28, 26, 196, 82, 44, c, 3, rnd)
    block(sc, 28, 82, 78, 176, 36, c, 2, rnd)
    sc.gable(24, 22, 200, 86, 46.6, 20, (102, 84, 76), c, ridge='x')
    sc.box(98, 44, 0, 130, 92, 78, shade(c, 1.05))
    for i in range(3):
        sc.decal_y(92, 104 + i * 10, 110 + i * 10, 34, 50, DARK)
    sc.prism(114, 68, 78, 112, 23, (96, 124, 112), n=4, r_top=2, rot=45)
    sc.decal_y(92, 107, 121, 58, 72, (206, 202, 190))
    sc.decal_y(92, 113.4, 114.6, 65, 71, (50, 50, 52), off=0.9)
    sc.box(100, 92, 0, 128, 104, 24, shade(c, 1.08))
    for i in range(4):
        sc.prism(103 + i * 7.4, 106, 0, 24, 2, (196, 188, 172), n=8)
    sc.gable(98, 90, 130, 109, 24, 8, (102, 84, 76), shade(c, 1.1), ridge='y')
    block(sc, 210, 34, 252, 100, 26, (138, 146, 148), 1, rnd)
    sc.prism(150, 162, 0, 5, 19, (156, 152, 142), n=22, top=(104, 126, 132))
    sc.prism(150, 162, 5, 16, 3, (156, 152, 142), n=10)
    for x, y, k in ((104, 136, 0.9), (196, 130, 1.0), (106, 196, 1.0), (196, 200, 0.9), (44, 206, 1.0), (236, 130, 0.8)):
        tree(sc, x, y, k)

def barracks(sc):
    rnd = random.Random(7)
    for i in range(3):
        block(sc, 26, 26 + i * 48, 128, 58 + i * 48, 25, (128, 130, 108), 2, rnd)
        sc.gable(23, 23 + i * 48, 131, 61 + i * 48, 27.6, 12, (88, 92, 80), (128, 130, 108), ridge='x')
    sc.box(208, 26, 0, 244, 62, 46, (134, 134, 122), top=PAINT['roof'])
    sc.box(204, 22, 46, 248, 66, 60, WORN['glass'], top=PAINT['roof'])
    sc.box(202, 20, 60, 250, 68, 64, (120, 122, 110))
    for i in range(3):
        tank(sc, 168 + i % 2 * 3, 40 + i * 30, 0)
    for i in range(2):
        tank(sc, 212, 104 + i * 28, 180)
    truck(sc, 60, 188, 6, PAINT['olive'])
    truck(sc, 60, 212, 2, PAINT['olive'])
    sandbags(sc, 238, 174, 246, 206, 0, 3)
    sandbags(sc, 238, 236, 246, 252, 0, 3)
    fence(sc, 14, 14, 258, 258, (0.74, 0.92))

def airfield(sc):
    rnd = random.Random(8)
    for i in range(2):
        sc.halfcyl(26, 92, 58 + i * 64, 0, 28, PAINT['sheet'], (74, 74, 74), n=14)
        for x in range(30, 92, 10):
            sc.halfcyl(x, x + 2, 58 + i * 64, 0, 28.7, shade(PAINT['sheet'], 0.85), n=14)
    control_tower(sc, 118, 30, 62)
    block(sc, 132, 26, 196, 56, 22, (152, 148, 136), 1, rnd)
    plane(sc, 142, 118, 200, (168, 166, 158))
    for i in range(2):
        round_tank(sc, 214 + i * 22, 36, 9, 22, (152, 152, 146))
    truck(sc, 224, 84, 90, (132, 126, 110))
    fence(sc, 14, 14, 258, 168, (0.6, 0.84))

def government(sc):
    with sc.push(T(t(1.42), t(1.42), 4) @ S(1.32)):
        capitol(sc)
    sc.box(26, 26, 0, 232, 232, 4, (166, 160, 148), top=(172, 167, 155))
    for x, y in ((250, 60), (60, 250)):
        sc.prism(x, y, 0, 5, 15, (158, 153, 142), n=20, top=(96, 116, 122))
        sc.prism(x, y, 5, 17, 2.6, (158, 153, 142), n=10)
    for x, y in ((250, 100), (250, 160), (100, 250), (160, 250)):
        sc.prism(x, y, 0, 26, 1.8, (108, 110, 112), n=8)
    for x, y in ((250, 100), (250, 160), (100, 250), (160, 250)):
        sc.sphere(x, y, 28, 3.6, (236, 220, 170), n=8, rings=4, emissive=True)

RUST = of((122, 88, 68), 'paint')
SOOT = of((66, 60, 56), 'concrete')
MOSS = tuple(of(c, 'leaf') for c in ((92, 108, 66), (82, 104, 62), (104, 116, 72)))

def broken_fence(sc, x0, y0, x1, y1, gap=None, h=15, c=(108, 98, 90), seed=1):
    """The fence of a ruin: posts lean or are missing."""
    rnd = random.Random(seed)

    def run(ax, ay, bx, by, front):
        L = math.hypot(bx - ax, by - ay)
        n = max(2, round(L / 17))
        gone = set()
        k = rnd.randrange(2, 5)
        while k < n:
            gone |= {k + j for j in range(rnd.randrange(1, 4))}
            k += rnd.randrange(5, 8)
        for i in range(n + 1):
            q = i / n
            X, Y = (ax + (bx - ax) * q, ay + (by - ay) * q)
            z = lambda v: front and gap and (gap[0] < v / n < gap[1])
            if z(i) or (i in gone and rnd.random() < 0.45):
                continue
            sc.box(X - 0.9, Y - 0.9, 0, X + 0.9, Y + 0.9, h * (rnd.uniform(0.25, 0.6) if i in gone else 1), c)
            if i < n and i not in gone and (i + 1 not in gone) and (not z(i + 1)):
                X2, Y2 = (ax + (bx - ax) * (i + 1) / n, ay + (by - ay) * (i + 1) / n)
                for v2 in (h * 0.35, h * 0.68, h - 0.6):
                    sc.beam((X, Y, v2), (X2, Y2, v2), 0.7, 0.7, c)
    run(x0, y0, x1, y0, False)
    run(x0, y0, x0, y1, False)
    run(x0, y1, x1, y1, False)
    run(x1, y0, x1, y1, True)

def bushes(sc, points, rnd, r=5):
    for x, y in points:
        for q in (0, 1):
            sc.sphere(x + rnd.uniform(-4, 4) * q, y + rnd.uniform(-4, 4) * q, 1, r * rnd.uniform(0.7, 1.25), vary(rnd, rnd.choice(MOSS), 0.1), n=7,
                rings=4, z_scale=0.75)

def rafters(sc, x0, x1, y0, y1, h, dh, n, missing=(), c=(74, 58, 50), ridge_beam=True):
    """Bare beams of a burnt roof, the ridge along x."""
    m = (y0 + y1) / 2
    for i, x in enumerate([x0 + (x1 - x0) * k / (n - 1) for k in range(n)]):
        if i not in missing:
            sc.beam((x, y1, h), (x, m, h + dh), 2, 2, c)
            sc.beam((x, y0, h), (x, m, h + dh), 2, 2, c)
    if ridge_beam:
        sc.beam((x0, m, h + dh), (x1, m, h + dh), 2, 2, c)

def fallen(sc, x, y, a, l, r, c, n=14, tilt=0):
    with sc.push(T(x, y, r) @ Rz(a) @ Ry(90 + tilt)):
        sc.prism(0, 0, -l / 2, l / 2, r, c, n=n, top=shade(c, 0.55), bottom=shade(c, 0.55))

@contextmanager
def rusty():
    """Vehicles inside this block have been standing in the rain for years."""
    before = dict(PAINT)
    PAINT.update(yellow=(128, 98, 70), sheet=(120, 110, 102), olive=(112, 88, 70), white=(142, 132, 120), red=(122, 74, 62))
    try:
        yield
    finally:
        PAINT.update(before)

def farm_ruin(sc):
    rnd = random.Random(1)
    c = (120, 76, 64)
    cells(sc, 26, 26, 126, 92, 6, 3, lambda i, j: 34 if i < 3 else (26, 17, 9)[i - 3] if j < 2 else (17, 9, 0)[i - 3], c, rnd, floor=17,
        with_windows=False, roof=SOOT)
    sc.gable(22, 22, 72, 96, 34, 32, (80, 76, 74), c, ridge='x')
    rafters(sc, 78, 100, 28, 90, 30, 34, 3)
    for i2 in range(2):
        sc.decal_y(92, 34 + i2 * 20, 43 + i2 * 20, 12, 24, DARK)
    rubble(sc, 92, 62, 130, 100, 14, rnd, 8, (c, (90, 74, 64), WORN['wood']))
    k = (128, 112, 100)
    sc.prism(152, 40, 0, 58, 12, k, n=16, top=(48, 44, 42))
    sc.prism(178, 40, 0, 27, 12, shade(k, 0.92), n=16, top=(48, 44, 42))
    fallen(sc, 186, 86, 24, 50, 11, k, 16)
    h = (150, 138, 120)
    sc.box(206, 30, 0, 250, 70, 22, h, top=(54, 50, 48))
    windows(sc, 'x', 250, 32, 68, 3, 22, 3, 1, rnd, whole=0)
    for x in (212, 232):
        sc.decal_y(70, x, x + 9, 5, 15, DARK)
    for y in (32, 44, 56, 68):
        sc.beam((250, y, 22), (228, y, 40), 1.8, 1.8, (74, 58, 50))
        sc.beam((206, y, 22), (228, y, 40), 1.8, 1.8, (74, 58, 50))
    with rusty():
        tractor(sc, 120, 146, 60)
    tree(sc, 62, 150, 1.0)
    tree(sc, 222, 120, 0.8)
    bushes(sc, [(30, 100), (60, 98), (150, 66), (206, 78), (100, 200), (44, 226), (190, 214), (240, 178)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.7, 0.9), h=11, c=(98, 80, 66), seed=4)

def timber_port_ruin(sc):
    rnd = random.Random(2)
    for x2 in (30, 78, 126):
        for y2 in (30, 92):
            sc.box(x2, y2, 0, x2 + 4, y2 + 4, 34 if x2 < 100 or y2 < 60 else 15, WORN['wood'])
    sc.gable(22, 22, 74, 104, 34, 26, (88, 82, 76), WORN['wood'], ridge='x')
    with sc.push(T(82, 24, 32) @ Ry(33)):
        sc.box(0, 0, -2, 58, 78, 1, (92, 84, 78))
        for i2 in range(4):
            sc.box(8 + i2 * 14, 0, -4, 10 + i2 * 14, 78, -2, WORN['wood'])
    st = lambda x, y, a, z=5, l=78: fallen(sc, x, y, a, l, 4.8, vary(rnd, (104, 82, 64), 0.1), 8)
    for j in range(2):
        for i in range(5 - j):
            with sc.push(T(30, 134 + i * 9.4 + j * 4.7, 5 + j * 8) @ Ry(90)):
                sc.prism(0, 0, 0, 78, 4.8, vary(rnd, (100, 84, 62), 0.1), n=8, top=(140, 120, 90), bottom=(140, 120, 90))
    for x3, y3, a2 in ((78, 206, 12), (96, 226, -20), (190, 60, 34), (206, 84, -8)):
        st(x3, y3, a2)
    c = (146, 116, 66)
    for y4 in (120, 206):
        sc.beam((140, y4, 0), (140, y4, 66), 4, 4, c)
    sc.beam((140, 116, 68), (140, 210, 68), 5, 5, c)
    sc.beam((141, 150, 68), (232, 172, 5), 7, 7, c)
    sc.beam((236, 120, 0), (236, 120, 24), 4, 4, c)
    sc.beam((236, 206, 2), (196, 226, 3), 4, 4, c)
    sc.box(226, 164, 0, 242, 178, 12, (90, 88, 86))
    for x4, y5, k in ((112, 128, 0.8), (176, 120, 1.0), (52, 236, 0.7), (236, 48, 0.9)):
        tree(sc, x4, y5, k)
    bushes(sc, [(40, 110), (100, 108), (150, 200), (120, 180), (200, 200), (60, 180), (180, 30)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.7, 0.92), seed=7)

def steel_works_ruin(sc):
    rnd = random.Random(3)
    b = (122, 108, 98)
    sc.box(24, 24, 0, 66, 96, 40, b, top=(82, 78, 76))
    ribs(sc, 'y', 96, 26, 64, 2, 39, b, 5, 0.86)
    for x2, y2, h in ((84, 24, 40), (84, 93, 40), (105, 24, 40), (105, 93, 30), (125, 24, 40), (125, 93, 18)):
        sc.box(x2, y2, 0, x2 + 3.4, y2 + 3.4, h, RUST)
    for x3 in (66, 84):
        sc.beam((x3 + 1.7, 25, 40), (x3 + 1.7, 95, 40), 2.6, 2.6, RUST)
    sc.beam((106.7, 25, 40), (106.7, 78, 40), 2.6, 2.6, RUST)
    for y3 in (25.7,):
        sc.beam((66, y3, 40), (125, y3, 40), 2.6, 2.6, RUST)
    sc.beam((66, 94.7, 40), (106, 94.7, 38), 2.6, 2.6, RUST)
    rubble(sc, 72, 34, 124, 90, 18, rnd, 9, (b, RUST, WORN['concrete']))
    c = (104, 80, 68)
    x, y = (178, 60)
    sc.prism(x, y, 0, 30, 25, c, n=16, r_top=21)
    sc.prism(x, y, 30, 66, 21, shade(c, 0.95), n=16, r_top=16, top=(40, 36, 34))
    for z in (22, 42):
        sc.prism(x, y, z, z + 3, 23 - z / 11, shade(c, 0.74), n=16)
    sc.beam((x - 14, y, 60), (138, 56, 14), 6, 6, RUST)
    sc.prism(232, 40, 0, 52, 9, b, n=14, top=(48, 44, 42))
    sc.prism(232, 64, 0, 24, 9, shade(b, 0.92), n=14, top=(48, 44, 42))
    fallen(sc, 224, 100, 64, 48, 8.6, b)
    k = (132, 122, 110)
    sc.prism(150, 20, 0, 62, 7, k, n=12, r_top=6, top=(46, 42, 40))
    sc.prism(204, 20, 0, 112, 7, k, n=12, r_top=5, top=(46, 42, 40))
    rubble(sc, 134, 30, 160, 44, 7, rnd, 7, ((126, 92, 80), k))
    sc.cone(52, 214, 0, 30, 38, (92, 88, 74), n=12)
    sc.cone(88, 232, 0, 18, 22, (98, 92, 76), n=11)
    for yy in (140, 146):
        sc.box(14, yy, 0, 172, yy + 1.4, 1.6, (112, 92, 78))
        sc.box(204, yy, 0, 258, yy + 1.4, 1.6, (112, 92, 78))
    for q in list(range(18, 176, 9)) + list(range(207, 256, 9)):
        sc.box(q, 138, 0, q + 3, 150, 0.9, (84, 70, 58))
    sc.box(60, 137, 3, 88, 150, 9, (70, 66, 64))
    sc.box(62, 138, 9, 86, 149, 13, RUST)
    with sc.push(T(120, 164, 0) @ Rz(38) @ Rx(-20)):
        sc.box(-14, -6, 2, 14, 7, 12, RUST)
    with rusty():
        digger(sc, 142, 214, 170)
    tree(sc, 40, 170, 0.8)
    bushes(sc, [(36, 200), (60, 224), (90, 226), (150, 90), (204, 74), (180, 146), (190, 150), (210, 210), (236, 226), (30, 104)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.62, 0.82), seed=5)

def field_hospital_ruin(sc):
    rnd = random.Random(4)
    w = (160, 154, 142)
    cells(sc, 26, 26, 150, 78, 8, 3, lambda i, j: 56 if i < 4 else 56 - (i - 3) * 14 + (0 if j else 14) if i < 7 else 14 * (2 - j), w, rnd)
    cells(sc, 26, 78, 78, 132, 4, 4, lambda i, j: 28 if j < 2 and i < 3 else 14 if j < 3 else (14, 0, 0, 0)[i], shade(w, 0.96), rnd)
    rubble(sc, 104, 80, 160, 104, 16, rnd, 9, (w, WORN['concrete']))
    rubble(sc, 40, 122, 84, 140, 8, rnd, 6, (w, WORN['concrete']))
    rebar(sc, 124, 50, 26, 5, rnd)
    z = (148, 144, 130)
    field_tent(sc, 30, 156, 48, 26, 17, z, False)
    for x in (32, 48, 64, 80):
        sc.beam((x, 196, 0), (x, 209, 18), 1.4, 1.4, (110, 104, 96))
        sc.beam((x, 222, 0), (x, 209, 18), 1.4, 1.4, (110, 104, 96))
    sc.beam((32, 209, 18), (80, 209, 18), 1.4, 1.4, (110, 104, 96))
    sc.box(100, 160, 0, 146, 186, 2.6, (128, 128, 106))
    sc.beam((104, 172, 2), (130, 176, 11), 1.4, 1.4, (110, 104, 96))
    sc.prism(214, 66, 0, 2, 38, (120, 118, 112), n=28, top=(104, 104, 102))
    sc.prism(214, 66, 2, 2.3, 31, (136, 132, 122), n=28)
    sc.prism(214, 66, 2.3, 2.5, 28, (104, 104, 102), n=28)
    with sc.push(T(214, 66, 1) @ Rx(-24)):
        helicopter(sc, 0, 0, 215, (96, 88, 78))
    with rusty():
        ambulance(sc, 196, 146, 70)
        ambulance(sc, 170, 214, 14)
    tree(sc, 176, 128, 0.9)
    tree(sc, 100, 226, 0.7)
    bushes(sc, [(30, 142), (90, 90), (150, 96), (184, 90), (240, 96), (222, 160), (140, 206), (226, 226)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.58, 0.8), seed=9)

def builders_yard_ruin(sc):
    rnd = random.Random(5)
    w = (130, 118, 98)
    cells(sc, 26, 26, 128, 88, 6, 3, lambda i, j: 32 if i < 3 else (32, 16, 16)[i - 3] if j < 2 else (16, 16, 0)[i - 3], w, rnd, floor=16)
    rubble(sc, 100, 66, 136, 100, 12, rnd, 8, (w, WORN['concrete']))
    for x2, y2, h, r, c2 in ((44, 130, 24, 28, (132, 122, 94)), (94, 136, 20, 24, (114, 112, 100)), (46, 178, 18, 22, (122, 104, 82))):
        sc.cone(x2, y2, 0, h, r, of(c2, 'dirt'), n=12)
    c = (146, 118, 72)
    x, y = (180, 48)
    for a in (-5, 5):
        for b in (-5, 5):
            sc.box(x + a - 1.4, y + b - 1.4, 0, x + a + 1.4, y + b + 1.4, 62 + (a > 0) * 7, c)
    for z in range(0, 52, 13):
        sc.beam((x + 5, y - 5, z), (x + 5, y + 5, z + 13), 1.3, 1.3, c)
    for z in range(0, 52, 13):
        sc.beam((x - 5, y + 5, z), (x + 5, y + 5, z + 13), 1.3, 1.3, c)
    with sc.push(T(196, 62, 10) @ Rz(62) @ Ry(3)):
        for a in (-5, 5):
            for b in (-5, 5):
                sc.box(0, a - 1.4, b - 1.4, 118, a + 1.4, b + 1.4, c)
        for q in range(0, 112, 13):
            sc.beam((q, 5, -5), (q + 13, 5, 5), 1.3, 1.3, c)
        for q in range(0, 112, 13):
            sc.beam((q, -5, 5), (q + 13, 5, 5), 1.3, 1.3, c)
    sc.box(150, 92, 0, 168, 106, 11, WORN['concrete'])
    with rusty():
        digger(sc, 100, 190, -30)
        truck(sc, 150, 224, 8, PAINT['yellow'])
    for a, b, q in ((206, 212, 20), (150, 176, 80), (226, 190, -14)):
        fallen(sc, a, b, q, 34, 8, (138, 134, 126))
    tree(sc, 66, 206, 0.9)
    tree(sc, 230, 110, 0.8)
    bushes(sc, [(44, 128), (40, 178), (92, 134), (134, 96), (188, 70), (120, 146), (204, 236), (80, 236), (170, 140)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.46, 0.64), seed=3)

def university_ruin(sc):
    rnd = random.Random(6)
    c = (142, 126, 106)
    d = (86, 74, 68)
    cells(sc, 28, 26, 98, 82, 5, 3, lambda i, j: 42, c, rnd, roof=SOOT)
    sc.gable(24, 22, 74, 86, 42, 20, d, c, ridge='x')
    rafters(sc, 80, 94, 26, 82, 42, 20, 2, ridge_beam=False)
    cells(sc, 130, 26, 196, 82, 5, 3, lambda i, j: (42, 28, 28, 14, 14)[i] - (14 if j == 2 and i in (2, 4) else 0), c, rnd, roof=SOOT)
    cells(sc, 28, 82, 78, 176, 3, 6, lambda i, j: 28 if j < 3 else (28, 14, 14)[i] if j < 5 else 0, shade(c, 0.97), rnd)
    sc.box(98, 44, 0, 130, 92, 60, shade(c, 1.04), top=(50, 46, 44))
    sc.box(98, 44, 60, 108, 54, 78, shade(c, 1.04))
    sc.box(98, 54, 60, 103, 80, 70, shade(c, 1.02))
    sc.box(108, 44, 60, 124, 49, 68, shade(c, 1.02))
    for i2 in range(3):
        sc.decal_y(92, 104 + i2 * 10, 110 + i2 * 10, 34, 50, DARK)
    sc.box(100, 92, 0, 128, 104, 5, shade(c, 1.0))
    for i3, h in enumerate((24, 11, 24, 6)):
        sc.prism(103 + i3 * 7.4, 106, 0, h, 2, (176, 168, 152), n=8)
    fallen(sc, 120, 122, 24, 20, 2.2, (176, 168, 152), 8)
    g = (112, 104, 96)
    for a, b in ((210, 34), (249, 34), (210, 97), (249, 97), (230, 34), (249, 66)):
        sc.box(a, b, 0, a + 3, b + 3, 26, g)
    for p, q in (((211, 35, 26), (251, 35, 26)), ((251, 35, 26), (251, 98, 26)), ((211, 35, 26), (211, 98, 26))):
        sc.beam(p, q, 2.4, 2.4, g)
    rubble(sc, 214, 44, 246, 94, 10, rnd, 6)
    sc.prism(150, 162, 0, 5, 19, (138, 134, 124), n=22, top=(88, 82, 72))
    sc.prism(150, 162, 5, 10, 3, (138, 134, 124), n=10)
    rubble(sc, 134, 84, 200, 104, 18, rnd, 9, (c, WORN['concrete'], d))
    rubble(sc, 40, 156, 86, 184, 10, rnd, 7, (c, WORN['concrete']))
    for x, y, k in ((104, 136, 1.15), (196, 130, 1.25), (106, 196, 1.2), (196, 200, 1.1), (56, 206, 1.2), (150, 226, 1.0), (230, 160, 1.0)):
        tree(sc, x, y, k)
    bushes(sc, [(88, 100), (150, 130), (172, 176), (128, 170), (76, 190), (220, 118), (240, 200), (90, 230)], rnd, 6)

def barracks_ruin(sc):
    rnd = random.Random(7)
    c = (116, 114, 96)
    sc.box(26, 26, 0, 128, 58, 25, c, top=SOOT)
    windows(sc, 'x', 128, 28, 56, 2, 25, 2, 2, rnd, whole=0)
    windows(sc, 'y', 58, 28, 126, 2, 25, 8, 2, rnd, whole=0)
    rafters(sc, 30, 124, 26, 58, 25, 13, 8, (4,))
    cells(sc, 26, 74, 128, 106, 7, 2, lambda i, j: 25 if i < 4 else (13, 13, 0)[i - 4], c, rnd, floor=12.5, roof=SOOT)
    sc.gable(23, 71, 84, 109, 25, 12, (80, 82, 72), c, ridge='x')
    cells(sc, 26, 122, 128, 154, 7, 2, lambda i, j: (13, 25, 13, 0, 0, 13, 0)[i] - (13 if j and i in (0, 5) else 0), c, rnd, floor=12.5, roof=SOOT)
    rubble(sc, 66, 118, 124, 158, 16, rnd, 8, (c, WORN['concrete']))
    rubble(sc, 104, 90, 132, 110, 8, rnd, 7, (c, WORN['concrete']))
    sc.box(208, 26, 0, 244, 62, 46, (126, 124, 112), top=(70, 68, 66))
    sc.box(208, 26, 46, 214, 62, 60, (126, 124, 112))
    sc.box(214, 26, 46, 232, 31, 56, (126, 124, 112))
    r = (110, 82, 66)
    tank(sc, 168, 42, 14, r)
    tank(sc, 214, 118, 150, shade(r, 0.9))
    sc.box(152, 96, 0, 184, 100, 6, (60, 54, 50))
    sc.box(152, 108, 0, 184, 112, 6, (60, 54, 50))
    sc.box(153, 98, 3, 183, 110, 9, r)
    sc.prism(190, 134, 0, 6, 7, r, n=10, r_top=5.6)
    with rusty():
        truck(sc, 62, 196, 14, PAINT['olive'])
    sc.beam((150, 164, 0), (150, 164, 34), 2.4, 2.4, (92, 92, 92))
    sc.beam((150, 164, 34), (176, 172, 4), 2, 2, (92, 92, 92))
    sandbags(sc, 238, 174, 246, 190, 0, 1)
    for a, b in ((226, 200), (232, 214), (222, 226)):
        sc.box(a, b, 0, a + 7, b + 4, 3.4, (150, 134, 100))
    tree(sc, 40, 232, 0.9)
    tree(sc, 178, 196, 0.8)
    bushes(sc, [(30, 66), (100, 66), (140, 128), (140, 40), (200, 72), (90, 172), (120, 210), (200, 240), (56, 170)], rnd)
    broken_fence(sc, 14, 14, 258, 258, (0.74, 0.92), seed=11)

def arch(sc, x, cy, r, c, start=0, to=180, n=12):
    p = [(x, cy + math.cos(math.radians(start + (to - start) * k / n)) * r,
        math.sin(math.radians(start + (to - start) * k / n)) * r) for k in range(n + 1)]
    for a, b in zip(p, p[1:]):
        sc.beam(a, b, 2, 2, c)

def airfield_ruin(sc):
    rnd = random.Random(8)
    b = (124, 114, 106)
    for x in range(28, 93, 13):
        arch(sc, x, 58, 28, RUST, to=180 if x < 80 else 116)
    for a in (40, 90, 140):
        sc.beam((28, 58 + math.cos(math.radians(a)) * 28, math.sin(math.radians(a)) * 28),
            (80, 58 + math.cos(math.radians(a)) * 28, math.sin(math.radians(a)) * 28), 1.6, 1.6, RUST)
    sc.halfcyl(26, 58, 122, 0, 28, b, (58, 54, 52), n=14)
    for x in (30, 40, 50):
        sc.halfcyl(x, x + 2, 122, 0, 28.7, shade(b, 0.85), n=14)
    for x in (70, 82):
        arch(sc, x, 122, 28, RUST, start=0 if x < 80 else 60)
    w = (138, 134, 124)
    sc.prism(118, 30, 0, 4, 12, GRAPHITE, n=16)
    sc.prism(118, 30, 4, 44, 8, w, n=16, r_top=7, top=(48, 44, 42))
    rebar(sc, 118, 30, 44, 5, rnd, 12)
    with sc.push(T(112, 84, 10) @ Rz(30) @ Rx(72)):
        sc.prism(0, 0, -7, 3, 12, (70, 78, 84), n=16, r_top=14)
        sc.prism(0, 0, 3, 6, 15, w, n=16)
    cells(sc, 132, 26, 196, 56, 5, 2, lambda i, j: (24, 24, 12, 12, 0)[i] if j == 0 else (24, 12, 12, 0, 0)[i], (138, 130, 116), rnd, floor=12,
        roof=SOOT)
    rubble(sc, 160, 40, 204, 66, 12, rnd, 7)
    plane(sc, 142, 118, 200, (136, 128, 118), broken=True)
    sc.prism(214, 36, 0, 22, 9, RUST, n=14, top=(46, 42, 40))
    fallen(sc, 234, 70, 70, 26, 9, RUST)
    bushes(sc, [(60, 92), (100, 60), (100, 140), (178, 140), (210, 60), (236, 110), (30, 156), (190, 90)], rnd)
    tree(sc, 212, 138, 0.8)
    broken_fence(sc, 14, 14, 258, 168, (0.6, 0.84), seed=6)

def government_ruin(sc):
    rnd = random.Random(9)
    K, P_, S_ = ((178, 172, 158), (98, 122, 110), (148, 142, 132))
    sc.box(26, 26, 0, 232, 232, 4, (144, 139, 128), top=(148, 144, 133))

    def fl(x0, y0, x1, y1, h, nx, ny):
        sc.box(x0, y0, 0, x1, y1, h, K, top=(70, 68, 66))
        sc.box(x0 - 2, y0 - 2, h, x1 + 2, y1 + 2, h + 4, shade(K, 1.04), top=(76, 74, 72))
        sc.box(x0 - 1, y0 - 1, 0, x1 + 1, y1 + 1, 5, S_)
        for z2 in (9, 22):
            [window(sc, 'y', y1, x0 + (i + 0.5) * (x1 - x0) / nx, z2, 5, 10, False, shade(K, 0.86)) for i in range(nx)] + [window(sc, 'x', x1,
                y0 + (i + 0.5) * (y1 - y0) / ny, z2, 5, 10, False, shade(K, 0.86)) for i in range(ny)]
    with sc.push(T(t(1.42), t(1.42), 4) @ S(1.32)):
        fl(-34, -58, 26, -18, 34, 5, 4)
        cells(sc, -58, -34, -18, 26, 4, 5, lambda i, j: (13, 26, 26, 34)[i] - (13 if j == 4 and i < 3 else 0), K, rnd, floor=13, roof=(70, 68, 66))
        sc.box(-32, -32, 0, 30, 30, 46, K, top=(88, 86, 84))
        sc.box(-34, -34, 46, 32, 32, 51, shade(K, 1.04), top=(92, 90, 88))
        sc.box(-33, -33, 0, 31, 31, 6, S_)
        for i in range(5):
            sc.box(30, -24 + i * 0.8, 0, 58 - i * 4, 24 - i * 0.8, 2 + i * 2, shade(K, 1.0 + i * 0.012), top=shade(K, 1.06))
        for a2 in (-14, 0, 14):
            window(sc, 'x', 30, a2, 12, 7, 24, False)
        for a3 in (-22, -9, 5, 19):
            window(sc, 'y', 30, a3, 12, 6.5, 26, False, shade(K, 0.86))
        for a4 in (-29, -15.5, 12, 27):
            sc.box(a4 - 1.8, 30, 6, a4 + 1.8, 33.2, 44, shade(K, 1.03))
        for i, h in enumerate((44, 44, 24, 44, 17, 44)):
            y = -20 + i * 8
            sc.box(37, y - 3.4, 10, 43, y + 3.4, 12, K)
            sc.prism(40, y, 12, h, 2.7, shade(K, 1.03), n=9)
        sc.box(28, -25, 44, 44, 8, 49, K)
        sc.gable(28, -26, 45, 0, 49, 13, (92, 90, 88), shade(K, 0.98), ridge='x')
        x, y, z, r = (-1, -1, 51, 25)
        sc.prism(x, y, z, z + 3, r + 3.5, K, n=18)
        for i2 in range(14):
            sc.prism(x + math.cos(2 * math.pi * i2 / 14) * r, y + math.sin(2 * math.pi * i2 / 14) * r, z + 3, z + 19 if i2 not in (2, 9) else z + 9,
                1.7, shade(K, 1.04), n=7)
        sc.prism(x, y, z + 3, z + 19, r - 3.5, shade(K, 0.7), n=18, top=(56, 54, 52))
        sc.prism(x, y, z + 19, z + 23, r + 2.5, K, n=18, top=(56, 54, 52))
        Z = z + 23
        pt = sc.new_part()
        kp = lambda a, p, R: (x + math.cos(a) * math.cos(p) * R, y + math.sin(a) * math.cos(p) * R, Z + math.sin(p) * R)
        for i in range(20):
            for j in range(6):
                a0, a1, p0, p1 = (2 * math.pi * i / 20, 2 * math.pi * (i + 1) / 20, math.pi / 2 * j / 6, math.pi / 2 * (j + 1) / 6)
                w = (math.degrees(a0) + 360) % 360
                if 110 < w < 330 and rnd.random() < 0.93 or (j == 0 and rnd.random() < 0.7):
                    sc.poly([kp(a0, p0, r * 0.98), kp(a1, p0, r * 0.98), kp(a1, p1, r * 0.98), kp(a0, p1, r * 0.98)],
                        shade(P_, rnd.uniform(0.86, 1.06)), two_sided=True, part=pt)
        for i3 in range(12):
            for j2 in range(7):
                sc.beam(kp(2 * math.pi * i3 / 12, math.pi / 2 * j2 / 7, r), kp(2 * math.pi * i3 / 12, math.pi / 2 * (j2 + 1) / 7, r), 1.5, 1.5,
                    (110, 96, 84))
        for p2 in (0.45, 0.95):
            for i4 in range(20):
                sc.beam(kp(2 * math.pi * i4 / 20, p2, r), kp(2 * math.pi * (i4 + 1) / 20, p2, r), 1.2, 1.2, (110, 96, 84))
        sc.prism(x, y, Z + r - 2, Z + r + 5, 4.6, K, n=10)
        rebar(sc, x, y, Z + r + 5, 3, rnd, 9)
    for a5, b in ((250, 60), (60, 250)):
        sc.prism(a5, b, 0, 5, 15, (140, 135, 124), n=20, top=(86, 82, 72))
        sc.prism(a5, b, 5, 10, 2.6, (140, 135, 124), n=10)
    for a6, b, h2 in ((250, 100, 26), (250, 160, 9), (100, 250, 26), (160, 250, 14)):
        sc.prism(a6, b, 0, h2, 1.8, (92, 92, 92), n=8)
    rubble(sc, 200, 108, 236, 200, 12, rnd, 8, (K, S_))
    rubble(sc, 40, 170, 90, 234, 14, rnd, 9, (K, S_, P_))
    bushes(sc, [(60, 236), (120, 236), (190, 226), (236, 210), (238, 90), (236, 130), (170, 214), (90, 200)], rnd)
    tree(sc, 210, 224, 0.9)
    tree(sc, 238, 40, 0.8)

# Name, scene while it is held, scene as a ruin and the top of the flag pole: the front corner of the yard unless there is a better place.
OUTPOSTS = [('farm', farm, farm_ruin, (252, 252, 70)), ('timber_port', timber_port, timber_port_ruin, (252, 252, 70)), ('steel_works', steel_works, steel_works_ruin, (252, 252, 70)),
    ('field_hospital', field_hospital, field_hospital_ruin, (252, 252, 70)), ('builders_yard', builders_yard, builders_yard_ruin, (252, 252, 70)),
    ('university', university, university_ruin, (252, 252, 70)), ('barracks', barracks, barracks_ruin, (150, 164, 84)), ('airfield', airfield, airfield_ruin, (252, 162, 70)),
    ('government', government, government_ruin, (t(1.42) - 1.3, t(1.42) - 1.3, 203))]

def yard(name, held):
    """The whole outpost on its 3 x 3 tiles."""
    _, intact, ruin, (x, y, z) = next(o for o in OUTPOSTS if o[0] == name)
    sc = Scene()
    sc.box(2, 2, 0, t(3) - 2, t(3) - 2, 0.5, (128, 124, 114), ground=True, casts=False)
    (intact if held else ruin)(sc)
    if held and name != 'government':
        pole(sc, x, y, 0, z)
    return sc

def cloth(f, n):
    """The flag alone, light enough to take on any color. Its pole ends at the origin."""
    sc = Scene()
    flag(sc, 0, 0, -1, 0, (236, 236, 236), f, n, 28, 16)
    return sc
