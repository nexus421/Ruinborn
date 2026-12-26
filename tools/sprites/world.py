"""World map (E-72): resource fields in three sizes, nests, outposts behind barricades and city ruins."""
import math, random
from iso3d import Rx, Scene, T, mix, shade
from models import P, plate, t
import stages as L

def field(kind):
    """Three richness steps instead of always the same picture."""

    def b(s, f=0, n=1):
        sc = Scene()
        plate(sc, 1, P['dirt'])
        r = random.Random(s * 3 + len(kind))
        if kind == 'food':
            k = 2 + s
            L.rows(sc, 0.08, 0.1, 0.92, 0.1 + 0.2 * k if k < 5 else 0.92, k)
            if s > 1:
                sc.prism(t(0.8), t(0.95), 3, 17, 9, P['sand'], n=10, r_top=3)
            if s > 2:
                L.hut(sc, -0.02, 0.55, 0.3, 0.95, 15, 9, P['barn'], P['roof_dk'], door=False)
        if kind == 'wood':
            for i in range(1 + s * 2):
                x, y, h = (r.uniform(0.08, 0.8), r.uniform(0.05, 0.42), r.uniform(0.8, 1.25))
                sc.prism(t(x), t(y), 3, 13, 2.6, P['bark'], n=6)
                sc.cone(t(x), t(y), 9, 9 + 24 * h, 11 * h, P['pine'], n=8)
                sc.cone(t(x), t(y), 9 + 14 * h, 9 + 38 * h, 8 * h, shade(P['pine'], 1.12), n=8)
            with sc.push(T(0, t(0.6), 0) @ Rx(-90)):
                for i, (x, h) in enumerate(((0.3, 9), (0.44, 9), (0.58, 9), (0.37, 19), (0.51, 19), (0.44, 28))[:1 + s * 2 - (s == 3)]):
                    sc.prism(t(x), -h, 0, 36, 5.6, P['bark'], n=8, top=P['log_end'], bottom=P['log_end'])
        if kind == 'steel':
            for i in range(3 + s * 2):
                x, y, a = (r.uniform(0.05, 0.75), r.uniform(0.05, 0.7), r.uniform(0.12, 0.26))
                sc.box(t(x), t(y), 3, t(x + a), t(y + a * 0.9), 3 + r.uniform(6, 11 + s * 6), r.choice([P['rust'], P['metal'], (110, 88, 74), P['metal_dk']]))
            for i in range(s):
                x = r.uniform(0.1, 0.7)
                sc.beam((t(x), t(r.uniform(0.1, 0.8)), 8), (t(x + r.uniform(0.1, 0.3)), t(r.uniform(0.1, 0.8)), 22 + s * 5), 3, 3, P['steel_wall'])
            if s > 2:
                sc.box(t(0.05), t(0.75), 3, t(0.09), t(0.79), 58, P['yellow'])
                sc.beam((t(0.07), t(0.77), 56), (t(0.6), t(0.6), 56), 3.5, 3.5, P['yellow'])
                sc.box(t(0.55), t(0.58), 36, t(0.62), t(0.64), 56, P['metal_dk'])
        return sc
    return b

def nest(s, f=0, n=4):
    sc = Scene()
    plate(sc, 2, (96, 84, 70))
    flesh, dark = ((124, 88, 84), (84, 56, 58))
    sc.sphere(t(1), t(1), 6, 44, flesh, n=14, rings=7, z_scale=0.85)
    sc.sphere(t(0.55), t(1.25), 4, 25, dark, n=12, rings=6, z_scale=0.85)
    sc.sphere(t(1.4), t(0.6), 4, 22, dark, n=12, rings=6, z_scale=0.85)
    sc.sphere(t(1.4), t(1.35), 2, 15, flesh, n=10, rings=5, z_scale=0.8)
    g = mix((150, 40, 30), (255, 96, 60), 0.5 + 0.5 * math.sin(2 * math.pi * f / n))
    for x, y, z, q in ((1.3, 1.3, 27, 6), (1.05, 1.42, 20, 5), (1.42, 1.0, 20, 5), (0.72, 1.42, 13, 4), (1.62, 0.72, 13, 4), (1.1, 1.05, 43, 5)):
        sc.sphere(t(x), t(y), z, q, g, n=8, rings=4, emissive=True)
    for i in range(9):
        a = i / 9 * 2 * math.pi
        x, y = (1 + 0.85 * math.cos(a), 1 + 0.85 * math.sin(a))
        sc.beam((t(x), t(y), 2), (t(x) - 16 * math.cos(a), t(y) - 16 * math.sin(a), 30), 3, 3, (206, 196, 178))
    return sc

def outpost(kind):
    """Landmark building behind a barricade."""

    def b(s, f=0, n=1):
        src = {
            'food': lambda: L.farm(5), 'wood': lambda: L.late('sawmill')(1), 'steel': lambda: L.late('steel_mill')(1), 'heal': lambda: L.late('hospital')(1),
            'build': lambda: L.late('warehouse')(1), 'research': lambda: L.late('lab')(1), 'train': lambda: L.barracks(6),
        }.get(kind)
        sc = Scene()
        plate(sc, 2, P['concrete'])
        if src:
            sub = src()
            k = 0.74
            off = t(0.26)
            sc.new_part()
            for fc in sub.faces[6:]:
                fc.pts = fc.pts * k + [off, off, 0.8]
                fc.part += 1000
                sc.faces.append(fc)
        elif kind == 'march':
            sc.box(t(0.5), t(0.25), 3, t(0.8), t(1.75), 4, (70, 72, 78), ground=False)
            for i in range(5):
                sc.decal_z(4, [(t(0.63), t(0.35 + i * 0.28)), (t(0.67), t(0.35 + i * 0.28)), (t(0.67), t(0.5 + i * 0.28)), (t(0.63), t(0.5 + i * 0.28))], P['white'])
            sc.halfcyl(t(1.0), t(1.6), t(0.65), 3, t(0.3), P['metal'], end_color=P['metal_dk'], n=10)
            L.house(sc, 1.2, 1.2, 1.5, 1.5, 3, 78, (128, 134, 122), P['roof_dk'], n=1, rows=2, lit=True)
        else:
            L.house(sc, 0.35, 0.35, 1.65, 1.65, 3, 54, (196, 190, 176), (110, 106, 100), n=5)
            L.house(sc, 0.65, 0.65, 1.35, 1.35, 60, 90, (196, 190, 176), (110, 106, 100), n=3, lit=True)
            sc.dome(t(1), t(1), 96, 34, (96, 132, 122), n=16, rings=5)
            sc.box(t(1) - 1.3, t(1) - 1.3, 128, t(1) + 1.3, t(1) + 1.3, 152, P['metal_lt'])
            for i in range(5):
                q = 0.5 + i * 0.25
                sc.prism(t(1.78), t(q), 3, 50, 4, (214, 208, 194), n=8)
                sc.prism(t(q), t(1.78), 3, 50, 4, (214, 208, 194), n=8)
            sc.box(t(1.66), t(0.42), 50, t(1.86), t(1.58), 57, (196, 190, 176))
            sc.box(t(0.42), t(1.66), 50, t(1.58), t(1.86), 57, (196, 190, 176))
        r = random.Random(4)
        for i in range(12):
            q = 0.02 + i * 0.163
            h = r.uniform(12, 22)
            c = r.choice([P['rust'], P['wood_dk'], (104, 112, 120)])
            for x0, y0, x1, y1 in ((q, 1.95, q + 0.15, 1.99), (1.95, q, 1.99, q + 0.15)):
                if not 0.75 < q < 1.1:
                    sc.box(t(x0), t(y0), 3, t(x1), t(y1), 3 + h, c)
        return sc
    return b

OUTPOSTS = ('food', 'wood', 'steel', 'heal', 'build', 'research', 'train', 'march', 'capital')
BUILDINGS = [(f'field_{k}', 1, [1, 4, 8], 1, 1.0, field(k)) for k in ('food', 'wood', 'steel')]
BUILDINGS += [('nest', 2, [1], 4, 0.3, nest)]
BUILDINGS += [(f'outpost_{k}', 2, [1], 1, 1.0, outpost(k)) for k in OUTPOSTS]
BUILDINGS += [(f'ruin_{k}', 2, [1], 1, 1.0, L.ruin(k)) for k in range(4)]
