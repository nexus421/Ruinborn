"""
Growing buildings (E-72): every building changes its look in steps. Same primitives as models.py.
`BUILDINGS` lists name, footprint, first level of each step, frames, seconds per frame and the scene function.
"""
import math
import iso3d
from iso3d import Rx, Ry, Rz, S, Scene, T, shade
from models import P, barrel, crate, flag, plate, sandbags, t
import models as M
import random

GOLD = (226, 176, 70)
NIGHT = (70, 74, 88)
STEEL = (112, 122, 136)
BRICK = (150, 92, 72)
LIT = P['window_lit']

def tent(sc, x0, y0, x1, y1, h, c, ridge='x'):
    sc.gable(t(x0), t(y0), t(x1), t(y1), 3, h, c, shade(c, 0.82), ridge=ridge)
    ym, xm = ((y0 + y1) / 2, (x0 + x1) / 2)
    if ridge == 'x':
        sc.poly([(t(x1) + 0.6, t(ym - 0.09), 3), (t(x1) + 0.6, t(ym + 0.09), 3), (t(x1) + 0.6, t(ym), 3 + h * 0.72)], (40, 36, 34), inside=(t(x0), t(ym), 5), casts=False)
    else:
        sc.poly([(t(xm - 0.09), t(y1) + 0.6, 3), (t(xm + 0.09), t(y1) + 0.6, 3), (t(xm), t(y1) + 0.6, 3 + h * 0.72)], (40, 36, 34), inside=(t(xm), t(y0), 5), casts=False)

def house(sc, x0, y0, x1, y1, z0, z1, wall, roof, top=6, over=0.05, n=3, lit=False, rows=1, trim=None):
    sc.box(t(x0), t(y0), z0, t(x1), t(y1), z1, wall)
    sc.box(t(x0 - over), t(y0 - over), z1, t(x1 + over), t(y1 + over), z1 + top, trim or roof, top=roof)
    rh = (z1 - z0) / rows
    for r in range(rows):
        z = z0 + rh * r + rh * 0.42
        for i in range(n):
            f = (i + 0.5) / n
            c = LIT if lit or (i + r) % 3 == 1 else P['window']
            y, x = (t(y0 + (y1 - y0) * f), t(x0 + (x1 - x0) * f))
            sc.decal_x(t(x1), y - 5, y + 5, z, z + min(12, rh * 0.4), c, emissive=c == LIT)
            sc.decal_y(t(y1), x - 5, x + 5, z, z + min(12, rh * 0.4), c, emissive=c == LIT)

def hut(sc, x0, y0, x1, y1, h, r, wall, roof, ridge='x', door=True):
    sc.box(t(x0), t(y0), 3, t(x1), t(y1), 3 + h, wall)
    sc.gable(t(x0 - 0.05), t(y0 - 0.05), t(x1 + 0.05), t(y1 + 0.05), 3 + h, r, roof, wall, ridge=ridge)
    ym, xm = ((y0 + y1) / 2, (x0 + x1) / 2)
    if door:
        sc.decal_x(t(x1), t(ym) - 6, t(ym) + 6, 3, 3 + h * 0.72, P['door'])
    sc.decal_y(t(y1), t(xm) - 6, t(xm) + 6, 3 + h * 0.4, 3 + h * 0.75, LIT, emissive=True)

def mast(sc, x, y, z0, z1, lamp=True):
    sc.box(t(x) - 1, t(y) - 1, z0, t(x) + 1, t(y) + 1, z1, P['metal_dk'])
    for k, w in ((0.7, 8), (0.86, 5)):
        z = z0 + (z1 - z0) * k
        sc.box(t(x) - w, t(y) - 0.8, z, t(x) + w, t(y) + 0.8, z + 2, P['metal_dk'])
    if lamp:
        sc.sphere(t(x), t(y), z1 + 1.5, 2.2, P['red'], n=6, rings=3, emissive=True)

def rows(sc, x0, y0, x1, y1, n):
    sc.box(t(x0), t(y0), 3, t(x1), t(y1), 5, P['soil'], ground=True, casts=False)
    st = (y1 - y0) / n
    for i in range(n):
        y = y0 + st * (i + 0.22)
        sc.box(t(x0 + 0.05), t(y), 5, t(x1 - 0.05), t(y + st * 0.52), 11, P['crop'], top=P['crop_lt'])

def green(sc, x0, y0, x1, y1, r, lit=False):
    """Greenhouse: glass tunnel with frames and plants shining through."""
    g = (150, 206, 190) if not lit else (196, 232, 178)
    cy = (y0 + y1) / 2
    sc.box(t(x0), t(y0), 3, t(x1), t(y1), 9, P['concrete_lt'])
    sc.halfcyl(t(x0), t(x1), t(cy), 9, t(y1 - y0) / 2 - 1, g, end_color=shade(g, 0.9), n=10)
    n = max(3, int((x1 - x0) * 5))
    for i in range(n + 1):
        x = t(x0 + (x1 - x0) * i / n)
        for k in range(10):
            a, b = (math.pi * k / 10, math.pi * (k + 1) / 10)
            q = t(y1 - y0) / 2 - 0.4
            sc.beam((x, t(cy) + q * math.cos(a), 9 + q * math.sin(a)), (x, t(cy) + q * math.cos(b), 9 + q * math.sin(b)), 1.6, 1.6, P['white'])
    for i in range(n):
        x = t(x0 + (x1 - x0) * (i + 0.5) / n)
        sc.box(x - 5, t(y1) - 0.2, 9, x + 5, t(y1) + 1.2, 15, P['crop'], top=P['crop_lt'])
    sc.decal_x(t(x1), t(cy) - 6, t(cy) + 6, 9, 24, P['metal_lt'])

def silo(sc, x, y, h, r=13):
    sc.prism(t(x), t(y), 3, h, r, P['metal_lt'], n=12)
    sc.prism(t(x), t(y), h * 0.35, h * 0.35 + 3, r + 0.4, P['metal'], n=12)
    sc.prism(t(x), t(y), h * 0.7, h * 0.7 + 3, r + 0.4, P['metal'], n=12)
    sc.cone(t(x), t(y), h, h + 11, r + 1, P['roof_red'], n=12)

def fire(sc, x, y):
    for i in range(7):
        a = i / 7 * 2 * math.pi
        sc.sphere(t(x) + 9 * math.cos(a), t(y) + 9 * math.sin(a), 4, 3, P['rock'], n=6, rings=3)
    sc.cone(t(x), t(y), 3, 20, 5, P['orange'], n=6, emissive=True)
    sc.cone(t(x) + 1, t(y) + 1, 3, 13, 4, P['yellow'], n=6, emissive=True)

def farm(s, f=0, n=1):
    sc = Scene()
    plate(sc, 2, P['dirt_grass'])
    if s == 1:
        hut(sc, 0.35, 0.5, 0.85, 1.0, 20, 11, P['wood'], P['wood_dk'])
        rows(sc, 1.05, 0.55, 1.7, 1.15, 3)
        crate(sc, t(0.5), t(1.2), 3, t(0.68), t(1.38), 13)
        barrel(sc, t(0.85), t(1.3), r=5, h=13, color=P['rust'], band=P['metal_dk'])
    if s == 2:
        hut(sc, 0.25, 0.3, 0.85, 1.05, 27, 16, P['barn'], P['wood_dk'], 'y')
        rows(sc, 1.0, 0.3, 1.8, 1.45, 5)
        crate(sc, t(0.4), t(1.3), 3, t(0.6), t(1.5), 14)
        crate(sc, t(0.65), t(1.35), 3, t(0.8), t(1.5), 11)
    if s == 3:
        return M.building_farm(f, n)
    if s == 4:
        hut(sc, 0.15, 0.15, 0.8, 0.95, 34, 20, P['barn'], P['roof_dk'], 'y')
        silo(sc, 0.35, 1.22, 58)
        silo(sc, 0.35, 1.62, 50, 11)
        rows(sc, 0.98, 0.12, 1.88, 0.98, 4)
        green(sc, 0.8, 1.15, 1.88, 1.75, 0)
    if s == 5:
        hut(sc, 0.12, 0.12, 0.72, 0.8, 34, 18, P['barn'], P['roof_dk'], 'y')
        silo(sc, 0.3, 1.1, 62)
        silo(sc, 0.3, 1.55, 62)
        green(sc, 0.85, 0.15, 1.88, 0.7, 0)
        green(sc, 0.72, 0.8, 1.88, 1.3, 0)
        green(sc, 0.72, 1.4, 1.88, 1.9, 0)
    if s == 6:
        green(sc, 0.8, 0.12, 1.9, 0.72, 0, True)
        green(sc, 0.8, 0.85, 1.9, 1.35, 0, True)
        green(sc, 0.8, 1.45, 1.9, 1.92, 0, True)
        house(sc, 0.12, 0.12, 0.68, 0.9, 3, 62, P['white_wall'], P['roof_dk'], rows=2, n=2, lit=True)
        for y in (1.15, 1.6):
            sc.prism(t(0.38), t(y), 3, 40, 17, P['glass'], n=14, top=P['cyan'])
            sc.prism(t(0.38), t(y), 18, 22, 17.4, P['white'], n=14)
    if s == 7:
        for i, z in enumerate((3, 33, 63, 93)):
            a = 0.55 + i * 0.05
            b = 1.6 - i * 0.05
            sc.box(t(a), t(a), z, t(b), t(b), z + 24, (170, 226, 176), emissive=False)
            sc.box(t(a - 0.06), t(a - 0.06), z + 24, t(b + 0.06), t(b + 0.06), z + 30, P['white'], top=P['crop'])
            for k in range(5):
                q = t(a + (b - a) * (k + 0.5) / 5)
                sc.decal_x(t(b), q - 1, q + 1, z, z + 24, P['white'])
                sc.decal_y(t(b), q - 1, q + 1, z, z + 24, P['white'])
                sc.box(q - 5, t(b) + 1, z + 24, q + 5, t(b + 0.05), z + 33, P['crop_lt'])
                sc.box(t(b) + 1, q - 5, z + 24, t(b + 0.05), q + 5, z + 33, P['crop'])
        sc.dome(t(1.08), t(1.08), 123, 34, (190, 236, 214), n=14)
        rows(sc, 1.72, 0.1, 1.93, 1.9, 9)
        silo(sc, 0.25, 0.3, 60)
        silo(sc, 0.25, 1.75, 60)
    return sc

def barracks(s, f=0, n=1):
    sc = Scene()
    plate(sc, 2, P['concrete'])
    O, OD = (P['olive'], P['olive_dk'])
    if s == 1:
        tent(sc, 0.3, 0.35, 0.95, 0.85, 30, O)
        tent(sc, 0.3, 1.1, 0.95, 1.6, 30, (150, 134, 96))
        fire(sc, 1.35, 1.05)
        flag(sc, t(1.6), t(0.5), 3, 58, P['blue'], f, n, length=18, height=11)
        crate(sc, t(1.35), t(1.5), 3, t(1.55), t(1.7), 14)
    if s == 2:
        hut(sc, 0.25, 0.3, 1.15, 0.95, 26, 14, P['wood'], P['wood_dk'])
        tent(sc, 0.3, 1.2, 1.0, 1.75, 30, O)
        sandbags(sc, t(1.6), t(0.4), t(1.72), t(1.3))
        flag(sc, t(1.5), t(1.6), 3, 62, P['blue'], f, n, length=20, height=12)
        barrel(sc, t(1.3), t(1.2), r=5, h=14)
    if s == 3:
        sc.halfcyl(t(0.3), t(1.35), t(0.75), 3, t(0.42), O, end_color=OD, n=10)
        sc.decal_x(t(1.35), t(0.63), t(0.87), 3, 24, P['door'])
        tent(sc, 0.35, 1.35, 1.0, 1.85, 28, O)
        sandbags(sc, t(1.65), t(0.3), t(1.77), t(1.2))
        flag(sc, t(1.6), t(1.6), 3, 64, P['blue'], f, n, length=20, height=12)
        crate(sc, t(1.15), t(1.45), 3, t(1.35), t(1.65), 14)
    if s == 4:
        return M.building_barracks(f, n)
    if s == 5:
        for y in (0.52, 1.42):
            sc.halfcyl(t(0.2), t(1.5), t(y), 3, t(0.4), O, end_color=OD, n=10)
            sc.decal_x(t(1.5), t(y - 0.13), t(y + 0.13), 3, 26, P['door'])
            sc.decal_x(t(1.5), t(y - 0.3), t(y - 0.2), 14, 22, LIT, emissive=True)
        sandbags(sc, t(1.75), t(0.2), t(1.87), t(0.8))
        sandbags(sc, t(1.75), t(1.15), t(1.87), t(1.75))
        mast(sc, 0.3, 0.97, 3, 92)
        flag(sc, t(1.75), t(1.0), 3, 66, P['blue'], f, n, length=20, height=12)
    if s == 6:
        house(sc, 0.2, 0.2, 1.2, 1.75, 3, 66, (150, 152, 128), P['roof_dk'], rows=2, n=4)
        sc.halfcyl(t(1.2), t(1.75), t(0.65), 3, t(0.36), O, end_color=OD, n=10)
        sc.decal_x(t(1.75), t(0.45), t(0.85), 3, 26, P['metal_dk'])
        mast(sc, 0.45, 0.5, 72, 128)
        sandbags(sc, t(1.55), t(1.3), t(1.67), t(1.85))
        sc.box(t(1.3), t(1.35), 3, t(1.5), t(1.7), 13, OD, top=O)
        flag(sc, t(1.75), t(1.25), 3, 66, P['blue'], f, n, length=20, height=12)
    if s == 7:
        house(sc, 0.15, 0.15, 1.15, 1.2, 3, 86, (128, 134, 122), P['roof_dk'], rows=3, n=4, trim=P['red'])
        house(sc, 0.15, 1.2, 1.15, 1.85, 3, 50, (128, 134, 122), P['roof_dk'], rows=2, n=3)
        house(sc, 1.35, 0.2, 1.8, 0.65, 3, 98, (112, 118, 110), P['roof_dk'], rows=3, n=1, lit=True)
        sc.box(t(1.2), t(1.0), 3, t(1.85), t(1.7), 26, P['concrete_dk'], top=P['concrete'])
        sc.decal_x(t(1.85), t(1.1), t(1.6), 13, 19, (30, 32, 38))
        mast(sc, 0.4, 0.4, 92, 148)
        flag(sc, t(1.6), t(0.4), 104, 146, P['red'], f, n, length=22, height=13)
    if s == 8:
        house(sc, 0.2, 0.2, 1.5, 1.5, 3, 60, NIGHT, (52, 52, 62), rows=2, n=5, lit=True, trim=GOLD)
        house(sc, 0.4, 0.4, 1.3, 1.3, 66, 112, NIGHT, (52, 52, 62), rows=2, n=3, lit=True, trim=GOLD)
        sc.dome(t(0.85), t(0.85), 118, 22, GOLD, n=12)
        mast(sc, 0.85, 0.85, 138, 172)
        for x, y in ((1.7, 0.3), (0.3, 1.7), (1.7, 1.7)):
            house(sc, x - 0.16, y - 0.16, x + 0.16, y + 0.16, 3, 62, NIGHT, (52, 52, 62), rows=1, n=1, lit=True, trim=GOLD)
        flag(sc, t(1.7), t(1.7), 68, 110, GOLD, f, n, length=22, height=13)
    return sc

def keep(sc, h, r, wall, roof, trim, z=30, gate=True):
    """Ring wall with corner towers around the headquarters."""
    a, b = (0.22, 2.78)
    for x0, y0, x1, y1 in ((a, a - 0.1, b, a + 0.1), (a - 0.1, a, a + 0.1, b)):
        sc.box(t(x0), t(y0), 3, t(x1), t(y1), z, wall, top=shade(wall, 1.18))
    sc.box(t(a), t(b - 0.1), 3, t(b), t(b + 0.1), z, wall, top=shade(wall, 1.18))
    sc.box(t(b - 0.1), t(a), 3, t(b + 0.1), t(1.18), z, wall, top=shade(wall, 1.18))
    sc.box(t(b - 0.1), t(1.82), 3, t(b + 0.1), t(b), z, wall, top=shade(wall, 1.18))
    for x, y in ((a, a), (b, a), (a, b), (b, b)):
        house(sc, x - r, y - r, x + r, y + r, 3, h, wall, roof, n=1, lit=True, rows=1, trim=trim)

def hq(s, f=0, n=4):
    sc = Scene()
    plate(sc, 3, P['concrete'])
    if s == 1:
        tent(sc, 0.7, 0.8, 2.1, 1.9, 56, P['olive'])
        tent(sc, 0.8, 2.1, 1.5, 2.6, 32, (150, 134, 96))
        mast(sc, 0.6, 0.6, 3, 96)
        fire(sc, 2.4, 2.2)
        crate(sc, t(2.2), t(0.6), 3, t(2.45), t(0.85), 18)
        crate(sc, t(2.45), t(0.9), 3, t(2.63), t(1.08), 13)
        flag(sc, t(2.45), t(1.5), 3, 76, P['blue'], f, n, length=26, height=15)
        sandbags(sc, t(2.6), t(1.6), t(2.72), t(2.0))
    if s == 2:
        hut(sc, 0.6, 0.7, 2.0, 2.0, 42, 28, P['wood'], P['wood_dk'])
        hut(sc, 1.9, 0.55, 2.5, 1.2, 28, 15, P['wood_dk'], P['rust'], 'y', door=False)
        tent(sc, 0.8, 2.2, 1.5, 2.7, 32, P['olive'])
        mast(sc, 0.5, 0.5, 3, 112)
        flag(sc, t(2.4), t(1.7), 3, 84, P['blue'], f, n, length=28, height=16)
        sandbags(sc, t(2.6), t(1.3), t(2.72), t(2.2))
        barrel(sc, t(2.2), t(2.4))
        crate(sc, t(1.8), t(2.3), 3, t(2.0), t(2.5), 15)
    if s == 3:
        house(sc, 0.5, 0.5, 2.4, 2.2, 3, 50, P['wall'], P['roof_dk'], n=5)
        sc.decal_x(t(2.4), t(1.15), t(1.55), 3, 30, P['door'])
        house(sc, 0.7, 0.7, 1.4, 1.5, 56, 84, P['wall2'], P['roof_dk'], n=2, lit=True)
        mast(sc, 0.9, 0.9, 90, 142)
        flag(sc, t(2.0), t(0.9), 56, 112, P['blue'], f, n, length=28, height=16)
        sandbags(sc, t(2.6), t(0.8), t(2.72), t(1.1))
        sandbags(sc, t(2.6), t(1.6), t(2.72), t(1.9))
        tent(sc, 0.8, 2.35, 1.4, 2.8, 26, P['olive'])
    if s == 4:
        return M.building_hq(f, n)
    if s == 5:
        house(sc, 0.3, 0.3, 1.9, 2.7, 3, 68, P['wall'], P['roof_dk'], n=6, rows=2)
        house(sc, 1.9, 0.3, 2.7, 1.5, 3, 50, P['wall2'], P['roof_dk'], n=3)
        house(sc, 0.6, 0.6, 1.6, 1.7, 74, 128, P['wall2'], P['roof_dk'], n=3, rows=2, lit=True)
        mast(sc, 0.8, 0.8, 134, 186)
        sc.dome(t(1.1), t(2.25), 74, 20, P['white'], n=14)
        flag(sc, t(2.4), t(0.7), 56, 116, P['blue'], f, n, length=30, height=17)
        sc.decal_x(t(1.9), t(1.85), t(2.25), 3, 32, P['door'])
        sandbags(sc, t(2.4), t(1.8), t(2.52), t(2.6))
    if s == 6:
        c = (170, 164, 150)
        keep(sc, 70, 0.26, c, P['roof_dk'], None)
        house(sc, 0.65, 0.65, 2.3, 2.3, 3, 76, P['wall'], P['roof_dk'], n=4, rows=2)
        house(sc, 0.95, 0.95, 1.95, 1.95, 82, 128, P['wall2'], P['roof_dk'], n=3, lit=True)
        flag(sc, t(1.45), t(1.3), 134, 186, P['blue'], f, n, length=30, height=17)
        for x, y in ((2.78, 0.22), (0.22, 2.78)):
            flag(sc, t(x), t(y), 76, 108, P['blue'], f, n, length=20, height=12)
    if s == 7:
        keep(sc, 96, 0.28, STEEL, P['roof_dk'], P['red'], 36)
        house(sc, 0.62, 0.62, 2.3, 2.3, 3, 92, STEEL, P['roof_dk'], n=5, rows=3, trim=P['red'])
        house(sc, 0.9, 0.9, 2.0, 2.0, 98, 158, STEEL, P['roof_dk'], n=3, rows=2, lit=True, trim=P['red'])
        sc.box(t(1.4) - 3, t(1.4) - 3, 164, t(1.4) + 3, t(1.4) + 3, 186, P['metal_dk'])
        with sc.push(T(t(1.4), t(1.4), 186) @ Rz(30 + 38 * math.sin(2 * math.pi * f / max(n, 1))) @ Ry(50)):
            sc.prism(0, 0, 0, 7, 6, P['white'], n=14, r_top=24, top=P['metal_lt'])
    if s == 8:
        keep(sc, 84, 0.28, NIGHT, (52, 52, 62), GOLD, 36)
        for a, b, z0, z1, k in ((0.6, 2.4, 3, 66, 5), (0.85, 2.15, 72, 128, 4), (1.1, 1.9, 134, 192, 3)):
            house(sc, a, a, b, b, z0, z1, NIGHT, (52, 52, 62), n=k, rows=2, lit=True, trim=GOLD)
        sc.dome(t(1.5), t(1.5), 198, 32, GOLD, n=16, rings=5)
        sc.box(t(1.5) - 1.4, t(1.5) - 1.4, 228, t(1.5) + 1.4, t(1.5) + 1.4, 262, P['metal_lt'])
        sc.sphere(t(1.5), t(1.5), 266, 5 + [0, 1, 2, 1][f % 4], (255, 240, 180), n=10, rings=5, emissive=True)
        for x, y in ((2.78, 0.22), (0.22, 2.78), (2.78, 2.78)):
            flag(sc, t(x), t(y), 90, 124, GOLD, f, n, length=20, height=12)
    return sc

def factory(s, f=0, n=1):
    """Vehicle factory, one look per troop tier."""
    if s == 1:
        return early('factory')(1, f, n)
    if s == 4:
        return M.building_factory(f, n)
    if s == 6:
        return late('factory')(1, f, n)
    sc = Scene()
    plate(sc, 2, P['concrete'])
    if s == 2:
        hut(sc, 0.2, 0.25, 1.15, 0.95, 34, 14, (120, 126, 130), P['rust'])
        sc.decal_x(t(1.15), t(0.35), t(0.85), 3, 28, P['metal_dk'])
        hut(sc, 0.2, 1.1, 0.9, 1.7, 24, 11, P['wood'], P['rust'])
        with sc.push(T(t(1.45), t(1.35), 3) @ S(0.62)):
            M.jeep(sc, 0, 0, 'idle', 1)
        barrel(sc, t(1.5), t(0.4))
        barrel(sc, t(1.65), t(0.5))
        crate(sc, t(1.4), t(0.65), 3, t(1.6), t(0.85), 14)
    if s == 3:
        sc.box(t(0.15), t(0.2), 3, t(1.3), t(1.45), 40, P['steel_wall'])
        for y in (0.2, 0.825):
            sc.gable(t(0.11), t(y), t(1.34), t(y + 0.625), 40, 14, P['rust'], P['steel_wall'], ridge='x')
        sc.decal_x(t(1.3), t(0.45), t(1.15), 3, 33, P['metal_dk'])
        sc.box(t(1.31), t(0.4), 33, t(1.36), t(1.2), 37, P['yellow'])
        with sc.push(T(t(1.62), t(1.2), 3) @ S(0.62)):
            M.jeep(sc, 0, 0, 'idle', 1)
        barrel(sc, t(0.35), t(1.68))
        barrel(sc, t(0.52), t(1.72))
        crate(sc, t(0.8), t(1.58), 3, t(1.04), t(1.82), 16)
    if s == 5:
        for y in (0.12, 1.0):
            sc.box(t(0.12), t(y), 3, t(1.4), t(y + 0.8), 48, P['steel_wall'])
            for k in range(2):
                sc.gable(t(0.08), t(y + k * 0.4), t(1.44), t(y + k * 0.4 + 0.4), 48, 14, P['metal'], P['steel_wall'], ridge='x')
            sc.decal_x(t(1.4), t(y + 0.12), t(y + 0.68), 3, 38, P['metal_dk'])
            sc.box(t(1.41), t(y + 0.1), 38, t(1.46), t(y + 0.7), 42, P['yellow'])
        with sc.push(T(t(1.7), t(0.55), 3) @ S(0.62)):
            M.jeep(sc, 0, 0, 'idle', 1)
        mast(sc, 0.3, 0.95, 48, 104)
        crate(sc, t(1.62), t(1.3), 3, t(1.86), t(1.54), 16)
        barrel(sc, t(1.7), t(1.7))
    if s == 7:
        sc.box(t(0.1), t(0.1), 3, t(1.35), t(1.9), 66, STEEL)
        sc.box(t(0.06), t(0.06), 66, t(1.39), t(1.94), 72, P['red'], top=P['roof_dk'])
        for i in range(4):
            y = 0.22 + i * 0.42
            sc.box(t(0.3), t(y), 72, t(1.15), t(y + 0.2), 82, P['glass'])
        for y in (0.25, 0.82, 1.39):
            sc.decal_x(t(1.35), t(y), t(y + 0.38), 3, 44, P['metal_dk'])
            sc.decal_x(t(1.35), t(y), t(y + 0.38), 44, 48, P['yellow'])
        house(sc, 1.45, 0.12, 1.85, 0.52, 3, 84, STEEL, P['roof_dk'], n=1, rows=3, lit=True, trim=P['red'])
        with sc.push(T(t(1.65), t(1.02), 3) @ S(0.66)):
            M.jeep(sc, 0, 0, 'idle', 1)
        with sc.push(T(t(1.65), t(1.58), 3) @ S(0.66)):
            M.jeep(sc, 0, 0, 'idle', 1)
        mast(sc, 0.25, 0.25, 72, 132)
    if s == 8:
        house(sc, 0.1, 0.1, 1.4, 1.9, 3, 74, NIGHT, (52, 52, 62), n=6, rows=2, lit=True, trim=GOLD)
        for i in range(3):
            y = 0.25 + i * 0.52
            sc.box(t(0.3), t(y), 80, t(1.2), t(y + 0.3), 92, (52, 52, 62), top=P['glass'])
        for y in (0.42, 1.12):
            sc.decal_x(t(1.4), t(y), t(y + 0.46), 3, 46, P['metal_dk'], off=1)
            sc.decal_x(t(1.4), t(y), t(y + 0.46), 46, 50, GOLD, off=1)
        house(sc, 0.2, 0.2, 0.7, 0.7, 92, 136, NIGHT, (52, 52, 62), n=2, rows=1, lit=True, trim=GOLD)
        mast(sc, 0.45, 0.45, 142, 178)
        for y in (0.65, 1.35):
            with sc.push(T(t(1.68), t(y), 3) @ S(0.7)):
                M.jeep(sc, 0, 0, 'idle', 1)
    return sc

def targets(sc, xs, y, h=26, c=None):
    """Row of targets on posts, facing the front."""
    for x in xs:
        sc.box(t(x) - 1.5, t(y) - 1, 3, t(x) + 1.5, t(y) + 1, h, c or P['metal_dk'])
        sc.box(t(x) - 9, t(y), h - 8, t(x) + 9, t(y) + 3, h + 12, P['white'])
        sc.decal_y(t(y) + 3, t(x) - 5, t(x) + 5, h - 4, h + 8, P['red'])
        sc.decal_y(t(y) + 3, t(x) - 2, t(x) + 2, h, h + 4, P['white'], off=1)

def shooting_range(s, f=0, n=1):
    """Shooting range, one look per troop tier."""
    if s == 1:
        return early('range')(1, f, n)
    if s == 4:
        return M.building_range(f, n)
    if s == 6:
        return late('range')(1, f, n)
    sc = Scene()
    plate(sc, 2, P['dirt'] if s < 5 else P['concrete'])
    if s == 2:
        targets(sc, (0.35, 0.8, 1.25), 0.3, 20, P['wood_dk'])
        for x, y in ((0.3, 1.3), (1.3, 1.3), (0.3, 1.75), (1.3, 1.75)):
            sc.box(t(x) - 2, t(y) - 2, 3, t(x) + 2, t(y) + 2, 30, P['wood_dk'])
        sc.gable(t(0.24), t(1.24), t(1.36), t(1.81), 30, 10, P['olive'], P['wood_dk'], ridge='x')
        sandbags(sc, t(0.3), t(1.1), t(1.3), t(1.2), along='x')
        crate(sc, t(1.5), t(1.4), 3, t(1.7), t(1.6), 14)
    if s == 3:
        targets(sc, (0.35, 0.8, 1.25), 0.25, 24, P['wood_dk'])
        hut(sc, 0.2, 1.3, 1.4, 1.8, 26, 11, P['wood'], P['olive'])
        sandbags(sc, t(0.2), t(1.1), t(1.4), t(1.22), along='x')
        sc.box(t(1.6), t(0.2), 3, t(1.68), t(1.8), 18, P['wood_dk'], top=P['wood'])
        barrel(sc, t(1.85), t(0.4), r=5, h=14)
        crate(sc, t(1.75), t(1.4), 3, t(1.92), t(1.57), 13)
    if s == 5:
        targets(sc, (0.35, 0.8, 1.25), 0.25)
        house(sc, 0.15, 1.3, 1.45, 1.8, 3, 36, P['olive'], P['roof_dk'], n=4)
        sandbags(sc, t(0.2), t(1.1), t(1.4), t(1.22), along='x')
        for x, y in ((1.58, 1.0), (1.88, 1.0), (1.58, 1.3), (1.88, 1.3)):
            sc.box(t(x) - 1.6, t(y) - 1.6, 3, t(x) + 1.6, t(y) + 1.6, 50, P['wood_dk'])
        sc.box(t(1.53), t(0.95), 50, t(1.93), t(1.35), 54, P['wood'])
        sc.gable(t(1.5), t(0.92), t(1.96), t(1.38), 72, 9, P['olive'], P['wood_dk'], ridge='x')
        for x, y in ((1.56, 0.98), (1.9, 0.98), (1.56, 1.32), (1.9, 1.32)):
            sc.box(t(x) - 1, t(y) - 1, 54, t(x) + 1, t(y) + 1, 72, P['wood_dk'])
    if s == 7:
        targets(sc, (0.3, 0.66, 1.02, 1.38), 0.22, 30)
        house(sc, 0.12, 1.2, 1.4, 1.85, 3, 62, STEEL, P['roof_dk'], n=5, rows=2, trim=P['red'])
        house(sc, 1.5, 0.8, 1.88, 1.2, 3, 104, STEEL, P['roof_dk'], n=1, rows=3, lit=True, trim=P['red'])
        mast(sc, 1.69, 1.0, 110, 148)
        sandbags(sc, t(0.2), t(1.04), t(1.36), t(1.14), along='x')
        flag(sc, t(1.7), t(1.65), 3, 66, P['red'], f, n, length=20, height=12)
    if s == 8:
        targets(sc, (0.3, 0.66, 1.02, 1.38), 0.22, 32)
        house(sc, 0.12, 1.12, 1.4, 1.88, 3, 58, NIGHT, (52, 52, 62), n=5, rows=2, lit=True, trim=GOLD)
        house(sc, 0.35, 1.26, 1.15, 1.74, 64, 92, NIGHT, (52, 52, 62), n=3, lit=True, trim=GOLD)
        house(sc, 1.5, 0.75, 1.88, 1.15, 3, 124, NIGHT, (52, 52, 62), n=1, rows=4, lit=True, trim=GOLD)
        sc.dome(t(1.69), t(0.95), 130, 15, GOLD, n=12)
        flag(sc, t(1.7), t(1.65), 3, 70, GOLD, f, n, length=22, height=13)
    return sc

def three(kind, today):
    """Early look, the middle one from models.py and the late look."""

    def b(s, f=0, n=1):
        return today(f, n) if s == 2 else (early(kind) if s == 1 else late(kind))(1, f, n)
    return b

def scaffold(N, h):
    """Scaffold in front of a building that is being upgraded. Only poles and planks, the building shows through."""

    def b(s, f=0, n=1):
        sc = Scene()
        plate(sc, N, P['concrete'])
        a, e = 0.16, N - 0.1
        k = N * 2
        for i in range(k + 1):
            q = a + (e - a) * i / k
            sc.box(t(q) - 1.2, t(e) - 1.2, 3, t(q) + 1.2, t(e) + 1.2, h, P['yellow'])
            sc.box(t(e) - 1.2, t(q) - 1.2, 3, t(e) + 1.2, t(q) + 1.2, h, P['yellow'])
        for z in range(24, h, 24):
            sc.box(t(a), t(e) - 5, z, t(e), t(e) + 2, z + 2.4, P['wood_lt'])
            sc.box(t(e) - 5, t(a), z, t(e) + 2, t(e), z + 2.4, P['wood_lt'])
        for i in range(k):
            q0, q1 = (a + (e - a) * i / k, a + (e - a) * (i + 1) / k)
            z = 3 + 24 * (i % 2)
            sc.beam((t(q0), t(e) + 1.4, z), (t(q1), t(e) + 1.4, z + 22), 1.2, 1.2, P['metal'])
            sc.beam((t(e) + 1.4, t(q0), z), (t(e) + 1.4, t(q1), z + 22), 1.2, 1.2, P['metal'])
        return sc
    return b

def early(kind):

    def b(s, f=0, n=1):
        sc = Scene()
        plate(sc, 2, P['dirt'])
        W, WD = (P['wood'], P['wood_dk'])
        if kind == 'sawmill':
            for x, y in ((0.4, 0.5), (1.05, 0.5), (1.05, 1.15), (0.4, 1.15)):
                sc.box(t(x) - 2, t(y) - 2, 3, t(x) + 2, t(y) + 2, 24, WD)
            sc.gable(t(0.32), t(0.42), t(1.13), t(1.23), 24, 12, (120, 128, 84), WD, ridge='y')
            sc.box(t(0.6), t(0.7), 3, t(0.9), t(1.0), 12, WD, top=W)
            with sc.push(T(0, t(0.6), 0) @ Rx(-90)):
                for x, h in ((1.35, 10), (1.5, 10), (1.425, 21)):
                    sc.prism(t(x), -h, 0, t(0.7), 6, P['bark'], n=8, top=P['log_end'], bottom=P['log_end'])
        if kind == 'steel_mill':
            hut(sc, 0.35, 0.4, 1.1, 1.1, 26, 12, (128, 116, 104), P['rust'])
            sc.prism(t(0.5), t(1.45), 3, 34, 15, BRICK, n=10, r_top=9)
            sc.prism(t(0.5), t(1.45), 34, 62, 6, BRICK, n=10)
            sc.decal_x(t(0.5) + 13, t(1.38), t(1.52), 4, 15, P['orange'], emissive=True)
            for k in range(2):
                sc.box(t(1.3), t(1.1), 3 + k * 5, t(1.6), t(1.6), 7 + k * 5, P['metal'], top=P['metal_lt'])
            sc.box(t(1.35), t(0.5), 3, t(1.65), t(0.8), 12, P['rust'])
            smoke_plume(sc, t(0.5), t(1.45), 64, f, n, 0.7)
        if kind == 'warehouse':
            hut(sc, 0.4, 0.45, 1.2, 1.2, 28, 16, W, WD)
            crate(sc, t(1.35), t(0.5), 3, t(1.58), t(0.73), 17)
            crate(sc, t(1.38), t(0.8), 3, t(1.55), t(0.97), 13)
            crate(sc, t(1.4), t(0.55), 17, t(1.55), t(0.7), 28)
            barrel(sc, t(1.5), t(1.2))
            crate(sc, t(0.6), t(1.4), 3, t(0.85), t(1.65), 16)
            tent(sc, 1.0, 1.4, 1.5, 1.8, 20, (150, 134, 96))
        if kind == 'hospital':
            for y in (0.35, 1.05):
                tent(sc, 0.35, y, 1.35, y + 0.58, 34, P['white'])
                q = t(y + 0.43)
                sc.beam((t(0.85) - 7, q, 21), (t(0.85) + 7, q, 21), 4.5, 4.5, P['red'])
                sc.beam((t(0.85), q - 5, 27), (t(0.85), q + 5, 16), 4.5, 4.5, P['red'])
            crate(sc, t(1.5), t(0.5), 3, t(1.68), t(0.68), 13)
            flag(sc, t(1.6), t(1.6), 3, 56, P['white'], f, n, length=18, height=12)
        if kind == 'lab':
            hut(sc, 0.4, 0.4, 1.2, 1.15, 27, 13, (170, 176, 180), P['roof_dk'])
            sc.dome(t(0.8), t(1.55), 3, 16, P['white'], n=12)
            mast(sc, 1.45, 0.5, 3, 70)
            sc.box(t(1.35), t(1.0), 3, t(1.6), t(1.3), 14, P['wood'])
            sc.prism(t(1.47), t(1.15), 14, 24, 3, P['cyan'], n=8, emissive=True)
        if kind == 'factory':
            hut(sc, 0.3, 0.35, 1.2, 1.25, 34, 14, (120, 126, 130), P['rust'])
            sc.decal_x(t(1.2), t(0.55), t(1.05), 3, 28, P['metal_dk'])
            barrel(sc, t(0.5), t(1.5))
            barrel(sc, t(0.7), t(1.6))
            crate(sc, t(1.4), t(1.4), 3, t(1.62), t(1.62), 15)
            sc.box(t(1.45), t(0.55), 3, t(1.75), t(1.0), 10, P['rust'])
        if kind == 'range':
            for x in (0.45, 0.8, 1.15):
                sc.box(t(x) - 1, t(0.35) - 1, 3, t(x) + 1, t(0.35) + 1, 18, WD)
                sc.box(t(x) - 7, t(0.35), 14, t(x) + 7, t(0.35) + 2, 28, W)
                sc.decal_y(t(0.35) + 2, t(x) - 3, t(x) + 3, 18, 24, P['red'])
            sandbags(sc, t(0.3), t(1.3), t(1.4), t(1.42), along='x')
            crate(sc, t(1.5), t(1.3), 3, t(1.68), t(1.48), 13)
        return sc
    return b

def smoke_plume(sc, cx, cy, z, frame, frames, k=1.0):

    def smoke(draw, to_px):
        SS = iso3d.SS * iso3d.K
        sx, sy = to_px((cx, cy, z))
        for i in range(3):
            p = (i + frame / max(frames, 1)) / 3.0
            r = (5 + p * 11) * SS * k
            x, y = (sx + p * 16 * SS * k, sy - p * 60 * SS * k)
            a = int(200 * (1 - p) ** 1.3)
            g = int(150 + 70 * p)
            draw.ellipse([x - r, y - r, x + r, y + r], fill=(g, g, g + 6, a))
    sc.overlay(smoke)

def late(kind):

    def b(s, f=0, n=1):
        sc = Scene()
        plate(sc, 2, P['concrete'])
        if kind == 'sawmill':
            sc.box(t(0.15), t(0.2), 3, t(1.15), t(1.8), 42, (170, 132, 92))
            sc.gable(t(0.1), t(0.15), t(1.2), t(1.85), 42, 18, P['roof_dk'], (170, 132, 92), ridge='y')
            sc.decal_x(t(1.15), t(0.5), t(1.1), 3, 32, P['metal_dk'])
            sc.decal_x(t(1.15), t(1.3), t(1.6), 18, 30, LIT, emissive=True)
            for y in (0.15, 1.1):
                with sc.push(T(0, t(y), 0) @ Rx(-90)):
                    for x, h in ((1.4, 10), (1.55, 10), (1.7, 10), (1.475, 22), (1.625, 22), (1.55, 34)):
                        sc.prism(t(x), -h, 0, t(0.75), 7, P['bark'], n=8, top=P['log_end'], bottom=P['log_end'])
            sc.beam((t(1.2), t(1.0), 58), (t(1.85), t(1.0), 58), 4, 4, P['yellow'])
            sc.box(t(1.83), t(0.97), 3, t(1.88), t(1.03), 62, P['yellow'])
        if kind == 'steel_mill':
            c = STEEL
            sc.box(t(0.15), t(0.15), 3, t(1.3), t(1.85), 58, c)
            sc.box(t(0.1), t(0.1), 58, t(1.35), t(1.9), 64, P['roof_dk'])
            for i in range(4):
                y = 0.25 + i * 0.42
                sc.box(t(0.4), t(y), 64, t(1.1), t(y + 0.18), 74, P['glass'], emissive=False)
            sc.decal_x(t(1.3), t(0.4), t(1.0), 3, 40, P['metal_dk'])
            sc.decal_x(t(1.3), t(0.48), t(0.92), 3, 22, P['orange'], off=1, emissive=True)
            for y in (1.2, 1.65):
                for i, z in enumerate(range(3, 138, 27)):
                    sc.prism(t(1.6), t(y), z, z + 27, 9, P['red'] if i % 2 == 0 else P['white'], n=12)
            for k in range(4):
                sc.box(t(1.5), t(0.25), 3 + k * 5, t(1.85), t(0.85), 7 + k * 5, P['metal'], top=P['metal_lt'])
            smoke_plume(sc, t(1.6), t(1.2), 140, f, n)
            smoke_plume(sc, t(1.6), t(1.65), 140, f + 0.5, n)
        if kind == 'warehouse':
            for y in (0.12, 1.02):
                sc.box(t(0.12), t(y), 3, t(1.45), t(y + 0.8), 50, (134, 128, 116))
                sc.gable(t(0.08), t(y - 0.04), t(1.5), t(y + 0.84), 50, 18, STEEL, (134, 128, 116), ridge='x')
                sc.decal_x(t(1.45), t(y + 0.15), t(y + 0.65), 3, 38, P['metal'])
                sc.decal_x(t(1.45), t(y + 0.15), t(y + 0.65), 38, 42, P['yellow'])
            for i, (x, y) in enumerate(((1.62, 0.25), (1.62, 0.6), (1.65, 1.2), (1.62, 1.6))):
                crate(sc, t(x), t(y), 3, t(x + 0.24), t(y + 0.24), 18)
                i % 2 == 0 and crate(sc, t(x + 0.03), t(y + 0.03), 18, t(x + 0.2), t(y + 0.2), 31)
        if kind == 'hospital':
            house(sc, 0.15, 0.15, 1.75, 1.2, 3, 92, P['white_wall'], (170, 172, 176), n=5, rows=3)
            house(sc, 0.15, 1.2, 1.1, 1.85, 3, 48, P['white_wall'], (170, 172, 176), n=3)
            q = 98
            sc.decal_z(q, [(t(0.85), t(0.35)), (t(1.0), t(0.35)), (t(1.0), t(1.0)), (t(0.85), t(1.0))], P['red'])
            sc.decal_z(q, [(t(0.6), t(0.6)), (t(1.25), t(0.6)), (t(1.25), t(0.75)), (t(0.6), t(0.75))], P['red'])
            sc.decal_x(t(1.75), t(0.5), t(0.85), 3, 26, P['glass'])
            sc.prism(t(1.5), t(1.6), 3, 6, 24, P['concrete_dk'], n=20)
            sc.decal_z(6, [(t(1.44), t(1.45)), (t(1.56), t(1.45)), (t(1.56), t(1.75)), (t(1.44), t(1.75))], P['white'])
        if kind == 'lab':
            house(sc, 0.15, 0.15, 1.15, 1.85, 3, 74, (200, 208, 214), P['roof_dk'], n=4, rows=2, trim=P['cyan'])
            sc.prism(t(1.5), t(0.55), 3, 60, 26, (200, 208, 214), n=16)
            sc.dome(t(1.5), t(0.55), 60, 26, P['white'], n=16)
            sc.dome(t(1.5), t(1.45), 3, 30, (150, 220, 226), n=16)
            sc.box(t(0.6) - 2, t(0.6) - 2, 80, t(0.6) + 2, t(0.6) + 2, 100, P['metal_dk'])
            with sc.push(T(t(0.6), t(0.6), 100) @ Rz(20) @ Ry(45)):
                sc.prism(0, 0, 0, 6, 5, P['white'], n=14, r_top=20, top=P['metal_lt'])
        if kind == 'factory':
            sc.box(t(0.12), t(0.12), 3, t(1.5), t(1.5), 54, STEEL)
            for i in range(4):
                a = 0.12 + i * 0.345
                sc.gable(t(a), t(0.08), t(a + 0.345), t(1.54), 54, 15, P['roof_dk'] if i % 2 else P['metal'], STEEL, ridge='y')
            for y in (0.3, 0.9):
                sc.decal_x(t(1.5), t(y), t(y + 0.45), 3, 38, P['metal_dk'])
                sc.decal_x(t(1.5), t(y), t(y + 0.45), 38, 42, P['yellow'])
            sc.box(t(1.7), t(0.3), 3, t(1.74), t(0.34), 74, P['yellow'])
            sc.box(t(1.7), t(1.4), 3, t(1.74), t(1.44), 74, P['yellow'])
            sc.box(t(1.69), t(0.28), 74, t(1.75), t(1.46), 80, P['yellow'])
            sc.box(t(0.4), t(1.62), 3, t(1.4), t(1.88), 10, P['concrete_dk'])
            barrel(sc, t(0.25), t(1.75))
            sc.box(t(1.71), t(0.8), 48, t(1.73), t(0.82), 74, P['metal_dk'])
            sc.box(t(1.62), t(0.7), 34, t(1.84), t(0.92), 48, P['olive'])
        if kind == 'range':
            for x in (0.35, 0.75, 1.15):
                sc.box(t(x) - 1.5, t(0.25) - 1, 3, t(x) + 1.5, t(0.25) + 1, 26, P['metal_dk'])
                sc.box(t(x) - 9, t(0.25), 18, t(x) + 9, t(0.25) + 3, 38, P['white'])
                sc.decal_y(t(0.25) + 3, t(x) - 5, t(x) + 5, 22, 34, P['red'])
                sc.decal_y(t(0.25) + 3, t(x) - 2, t(x) + 2, 26, 30, P['white'], off=1)
            house(sc, 0.15, 1.25, 1.5, 1.8, 3, 40, (128, 134, 122), P['roof_dk'], n=5)
            house(sc, 1.5, 0.9, 1.85, 1.3, 3, 80, (128, 134, 122), P['roof_dk'], n=1, rows=2, lit=True)
            sandbags(sc, t(0.2), t(1.08), t(1.4), t(1.2), along='x')
        return sc
    return b

def ring(sc, col, h, tower=None, trim=None, gap=True, logs=False):
    a, b, w = (0.12, 1.88, 0.07)
    if logs:
        for i in range(15):
            q = a + (b - a) * i / 14
            hh = h + i * 7 % 5 * 1.6
            for x, y in ((q, a), (a, q), (q, b), (b, q)):
                if gap and x == b and (0.8 < y < 1.2):
                    continue
                sc.prism(t(x), t(y), 3, 3 + hh, 5, col, n=6, r_top=3)
        return
    for x0, y0, x1, y1 in ((a, a - w, b, a + w), (a - w, a, a + w, b), (a, b - w, b, b + w), (b - w, a, b + w, 0.8), (b - w, 1.2, b + w, b)):
        sc.box(t(x0), t(y0), 3, t(x1), t(y1), 3 + h, col, top=shade(col, 1.18))
    if tower:
        for x, y in ((a, a), (b, a), (a, b), (b, b)):
            house(sc, x - 0.15, y - 0.15, x + 0.15, y + 0.15, 3, tower, col, P['roof_dk'], n=1, lit=True, trim=trim)

def mapbase(s, f=0, n=1):
    sc = Scene()
    plate(sc, 2, P['dirt'])
    if s == 1:
        ring(sc, P['wood'], 22, logs=True)
        tent(sc, 0.4, 0.45, 1.0, 0.95, 34, P['olive'])
        tent(sc, 0.4, 1.15, 0.95, 1.6, 28, (150, 134, 96))
        tent(sc, 1.15, 0.4, 1.6, 0.75, 24, (150, 134, 96))
        fire(sc, 1.35, 1.25)
        flag(sc, t(1.1), t(0.95), 3, 78, P['blue'], f, n, length=24, height=14)
    if s == 2:
        ring(sc, P['rust'], 26, tower=44)
        hut(sc, 0.4, 0.4, 1.15, 1.1, 36, 20, P['wood'], P['wood_dk'])
        tent(sc, 0.4, 1.25, 0.95, 1.65, 26, P['olive'])
        hut(sc, 1.3, 0.4, 1.65, 0.8, 22, 10, P['wood_dk'], P['rust'], door=False)
        fire(sc, 1.4, 1.4)
        flag(sc, t(1.25), t(1.15), 3, 88, P['blue'], f, n, length=24, height=14)
    if s == 3:
        ring(sc, P['wood_dk'], 30, tower=54)
        house(sc, 0.4, 0.4, 1.3, 1.2, 3, 42, P['wood'], P['rust'], n=3)
        hut(sc, 0.55, 0.5, 1.1, 1.0, 58, 14, P['wood_dk'], P['rust'], door=False)
        hut(sc, 0.45, 1.38, 0.95, 1.72, 20, 10, P['barn'], P['roof_dk'], door=False)
        hut(sc, 1.42, 0.4, 1.72, 0.85, 20, 10, P['wood'], P['rust'], 'y', door=False)
        flag(sc, t(1.42), t(1.2), 3, 96, P['blue'], f, n, length=26, height=15)
    if s == 4:
        ring(sc, (152, 148, 138), 30, tower=50)
        house(sc, 0.4, 0.4, 1.4, 1.3, 3, 52, P['wall'], P['roof_dk'], n=3)
        house(sc, 0.6, 0.6, 1.1, 1.05, 58, 88, P['wall2'], P['roof_dk'], n=2, lit=True)
        hut(sc, 0.5, 1.42, 0.95, 1.72, 18, 9, P['barn'], P['roof_dk'], door=False)
        flag(sc, t(1.2), t(0.6), 58, 116, P['blue'], f, n, length=26, height=15)
        mast(sc, 0.7, 0.7, 94, 130)
    if s == 5:
        ring(sc, (152, 148, 138), 34, tower=62)
        house(sc, 0.36, 0.36, 1.45, 1.5, 3, 62, P['wall'], P['roof_dk'], n=4, rows=2)
        house(sc, 0.55, 0.55, 1.15, 1.2, 68, 102, P['wall2'], P['roof_dk'], n=2, lit=True)
        house(sc, 1.5, 0.4, 1.76, 0.75, 3, 40, P['wall2'], P['roof_dk'], n=1)
        flag(sc, t(1.32), t(0.6), 68, 130, P['blue'], f, n, length=26, height=15)
        mast(sc, 0.7, 0.7, 108, 146)
    if s == 6:
        ring(sc, (170, 164, 150), 36, tower=74)
        house(sc, 0.38, 0.38, 1.55, 1.55, 3, 72, P['wall'], P['roof_dk'], n=4, rows=2)
        house(sc, 0.6, 0.6, 1.3, 1.3, 78, 118, P['wall2'], P['roof_dk'], n=2, lit=True)
        flag(sc, t(1.0), t(0.85), 124, 172, P['blue'], f, n, length=28, height=16)
    if s == 7:
        ring(sc, STEEL, 40, tower=92, trim=P['red'])
        house(sc, 0.38, 0.38, 1.55, 1.55, 3, 88, STEEL, P['roof_dk'], n=4, rows=3, trim=P['red'])
        house(sc, 0.58, 0.58, 1.34, 1.34, 94, 146, STEEL, P['roof_dk'], n=3, rows=2, lit=True, trim=P['red'])
        with sc.push(T(t(0.95), t(0.95), 164) @ Rz(30) @ Ry(50)):
            sc.prism(0, 0, 0, 7, 6, P['white'], n=14, r_top=20, top=P['metal_lt'])
        sc.box(t(0.95) - 3, t(0.95) - 3, 152, t(0.95) + 3, t(0.95) + 3, 166, P['metal_dk'])
    if s == 8:
        ring(sc, NIGHT, 40, tower=84, trim=GOLD)
        for a, b, z0, z1, k in ((0.36, 1.58, 3, 62, 4), (0.54, 1.4, 68, 120, 3), (0.7, 1.24, 126, 172, 2)):
            house(sc, a, a, b, b, z0, z1, NIGHT, (52, 52, 62), n=k, rows=2, lit=True, trim=GOLD)
        sc.dome(t(0.97), t(0.97), 178, 24, GOLD, n=14)
        sc.box(t(0.97) - 1.3, t(0.97) - 1.3, 200, t(0.97) + 1.3, t(0.97) + 1.3, 226, P['metal_lt'])
        sc.sphere(t(0.97), t(0.97), 229, 5, (255, 240, 180), n=10, rings=5, emissive=True)
    return sc

def ruin(k):
    """City ruins for the center of the world map."""

    def b(s, f=0, n=1):
        r = random.Random(k * 7 + 1)
        sc = Scene()
        plate(sc, 2, P['concrete'])
        col = [(122, 118, 112), (134, 112, 98), (106, 112, 118), (128, 122, 108)][k % 4]
        H = (150, 96, 200, 62)[k % 4]
        W = 1.55 if k % 4 != 2 else 1.2
        m = 5
        a = (2 - W) / 2
        st = W / m
        for i in range(m):
            for j in range(m):
                edge = i in (0, m - 1) or j in (0, m - 1)
                h = H * (1 - 0.55 * ((i * 0.6 + j * 0.4) / m)) * r.uniform(0.55, 1.1) if edge else H * 0.3 * r.uniform(0.3, 1)
                sc.box(t(a + i * st), t(a + j * st), 3, t(a + (i + 1) * st), t(a + (j + 1) * st), 3 + h, col, top=shade(col, 0.8), part=2)
                for z in range(14, int(h) - 8, 22):
                    if i == m - 1 and r.random() < 0.75:
                        sc.decal_x(t(a + (i + 1) * st), t(a + (j + 0.25) * st), t(a + (j + 0.75) * st), z, z + 12, (44, 46, 54))
                    if j == m - 1 and r.random() < 0.75:
                        sc.decal_y(t(a + (j + 1) * st), t(a + (i + 0.25) * st), t(a + (i + 0.75) * st), z, z + 12, (44, 46, 54))
        for _ in range(9):
            x, y, q = (r.uniform(0.05, 1.85), r.uniform(0.05, 1.85), r.uniform(0.05, 0.14))
            sc.box(t(x), t(y), 3, t(x + q), t(y + q), 3 + r.uniform(4, 13), shade(col, r.uniform(0.7, 1.05)))
        for _ in range(4):
            x, y = (r.uniform(a, a + W), r.uniform(a, a + W))
            sc.beam((t(x), t(y), H * 0.3), (t(x) + r.uniform(-6, 6), t(y) + r.uniform(-6, 6), H * 0.3 + 26), 1.5, 1.5, P['rust'])
        return sc
    return b

def home(s, f=0, n=1):
    sc = Scene()
    plate(sc, 1, P['concrete'])
    if s == 1:
        hut(sc, 0.12, 0.2, 0.88, 0.8, 22, 14, P['wood'], P['rust'])
    if s == 2:
        hut(sc, 0.1, 0.15, 0.9, 0.85, 34, 17, BRICK, P['roof_dk'])
        sc.box(t(0.25), t(0.3), 40, t(0.36), t(0.41), 62, shade(BRICK, 0.8))
    if s == 3:
        house(sc, 0.1, 0.1, 0.9, 0.9, 3, 74, (140, 138, 142), P['roof_dk'], n=2, rows=3)
    return sc

TROOP_STEPS = [1, 5, 9, 13, 17, 35, 60, 90]
STAGE_STEPS = [1, 5, 10, 20, 35, 50, 75, 100]
THREE_STEPS = [1, 10, 40]
BUILDINGS = [
    ('hq', 3, STAGE_STEPS, 4, 0.18, hq),
    ('farm', 2, [1, 4, 10, 20, 35, 60, 90], 1, 1.0, farm),
    ('barracks', 2, TROOP_STEPS, 1, 1.0, barracks),
    ('factory', 2, TROOP_STEPS, 1, 1.0, factory),
    ('range', 2, TROOP_STEPS, 1, 1.0, shooting_range),
    ('sawmill', 2, THREE_STEPS, 1, 1.0, three('sawmill', M.building_sawmill)),
    ('steel_mill', 2, THREE_STEPS, 4, 0.18, three('steel_mill', M.building_steel_mill)),
    ('warehouse', 2, THREE_STEPS, 1, 1.0, three('warehouse', M.building_warehouse)),
    ('hospital', 2, THREE_STEPS, 1, 1.0, three('hospital', M.building_hospital)),
    ('lab', 2, THREE_STEPS, 1, 1.0, three('lab', M.building_lab)),
    ('rally_point', 2, [1], 4, 0.18, lambda s, f=0, n=1: M.building_rally_point(f, n)),
    ('alliance_center', 2, [1], 4, 0.18, lambda s, f=0, n=1: M.building_alliance_center(f, n)),
    ('mapbase', 2, STAGE_STEPS, 1, 1.0, mapbase),
    ('home', 1, [1, 20, 50], 1, 1.0, home),
    ('scaffold', 2, [1], 1, 1.0, scaffold(2, 74)),
    ('scaffold_large', 3, [1], 1, 1.0, scaffold(3, 98)),
    ('construction', 2, [1], 1, 1.0, lambda s, f=0, n=1: M.construction(2)(f, n)),
    ('watchtower', 1, [1], 1, 1.0, lambda s, f=0, n=1: M.building_watchtower(f, n)),
]
