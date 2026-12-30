"""World map (E-72): resource fields in three sizes and nests."""
import math, random
from iso3d import Rx, Rz, Scene, T, mix, of, shade
from models import P, plate, t
import stages as L
from scrapyard import scrapyard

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
            # The block in front of whoever gathers here, with a piece of wood that he splits (`FieldWork` in the app).
            sc.prism(t(0.81), t(0.83), 2, 8.5, 6.2, P['bark'], n=10, top=P['log_end'])
            sc.prism(t(0.81), t(0.83), 8.5, 14.5, 3.6, P['bark'], n=8, top=P['log_end'])
            for x, y, a in ((0.95, 0.80, 20), (0.92, 0.92, 75)):
                with sc.push(T(t(x), t(y), 3.6) @ Rz(a) @ Rx(90)):
                    sc.prism(0, 0, -4, 4, 2.3, P['bark'], n=6, top=P['log_end'], bottom=P['log_end'])
        if kind == 'steel':
            scrapyard(sc, s)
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

BUILDINGS = [(f'field_{k}', 1, [1, 4, 8], 1, 1.0, field(k)) for k in ('food', 'wood', 'steel')]
BUILDINGS += [('nest', 2, [1], 4, 0.3, nest)]
