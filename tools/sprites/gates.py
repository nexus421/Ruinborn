"""
The leaves of the gates. Inside the base the gate is closed and opens for own people. The client turns, slides or lifts one flat picture per kind
(`GateDoor.kt`), so it moves without steps. A leaf stands along x from its hinge at 0 to the middle of the gate, its front is at y = 0.

`GATES`: name -> (movement, half the opening, how far the hinge lies behind the middle of the wall, height), in units.
"""
import math
import random

from iso3d import Scene, T, Rz, of, shade
from models import P

PANEL = of((222, 224, 222), "panel", 30, 26)
GRAPHITE = of((74, 78, 84), "paint")
LIGHT = (206, 236, 246)
IRON = of((70, 68, 66), "metal")

GATES = {
    # stages of the standard base, see BaseStageData.gate
    "scrap": ("swing", 97, 0, 58), "concrete": ("swing", 97, 0, 58), "fort6": ("swing", 97, 0, 58), "fort7": ("swing", 97, 0, 58), "fort8": ("swing", 97, 0, 58),
    # fortresses. Their gate is one picture that is drawn over the leaves, so those stand at the back of the pillars and begin a little behind them.
    "tin": ("swing", 115, 20, 56), "castle": ("lift", 121, 26, 66), "citadel": ("swing", 116, 27, 72), "mine": ("swing", 122, 21, 48), "power_plant": ("swing", 116, 27, 50),
    "rocket_base": ("slide", 124, 24, 54), "research_center": ("slide", 138, 25, 48), "fusion_fortress": ("slide", 124, 31, 66),
}


def frame(sc, L, H, c, w=5.0, d=3.4, z0=2.0):
    """Four beams around the leaf."""
    sc.box(0, -d, z0, w, 0.5, H, c)
    sc.box(L - w, -d, z0, L, 0.5, H, c)
    sc.box(w, -d, z0, L - w, 0.4, z0 + w, c)
    sc.box(w, -d, H - w, L - w, 0.4, H, c)


def stripes(sc, x0, x1, z, h, a=(196, 158, 62), b=(48, 48, 50), y=0.6, n=8):
    for i in range(n):
        u = (x1 - x0) / n
        sc.decal_y(0, x0 + i * u, x0 + (i + 1) * u, z, z + h, of(a if i % 2 == 0 else b, "paint"), off=y)


def rivets(sc, xs, zs, c):
    for x in xs:
        for z in zs:
            sc.box(x - 0.7, 0.3, z - 0.7, x + 0.7, 1.2, z + 0.7, c)


def scrap(sc, L, H, rnd):
    """Planks and corrugated sheet on a frame of old beams."""
    x = 3.0
    while x < L - 4:
        w = min(rnd.uniform(7, 10), L - 3 - x)
        tin = rnd.random() < 0.34
        c = of(rnd.choice(((128, 74, 52), (96, 104, 104), (110, 92, 74))), "sheet", 2.6) if tin else of(shade((124, 96, 70), rnd.uniform(0.82, 1.12)), "wood", -1)
        sc.box(x, -2.4, 2 + rnd.uniform(0, 2), x + w - 0.5, 0, H - rnd.uniform(0, 4), c)
        x += w
    beam = of((104, 78, 56), "wood", -1)
    for z in (12, H - 13):
        sc.box(1, 0, z, L - 1, 2.2, z + 5, beam)
    sc.beam((5, 1.8, 14), (L - 5, 1.8, H - 10), 4.4, 1.8, beam)
    sc.box(0, -3, 0, 4, 1.5, H + 1, beam)
    rivets(sc, (8, 30, 52, 74, L - 8), (14.5, H - 10.5), IRON)
    for z in (15, H - 11):
        sc.box(0, 1.6, z - 1, 22, 2.8, z + 2, IRON)


def plates(sc, L, H, c, trim, rnd, band=True):
    """Steel plates with ribs in a frame, a narrow window to look out."""
    sc.box(2, -2.6, 2, L - 1, 0, H - 1, c)
    frame(sc, L, H, shade(c, 0.78))
    for x in (L * 0.34, L * 0.67):
        sc.box(x - 1.6, -1, 5, x + 1.6, 1.5, H - 4, shade(c, 0.84))
    sc.box(4, 0, H * 0.52, L - 4, 1.2, H * 0.52 + 2.6, shade(c, 0.84))
    rivets(sc, [8 + i * (L - 16) / 9 for i in range(10)], (H * 0.52 + 6.5, 13.5), shade(c, 0.9))
    sc.decal_y(0, L * 0.40, L * 0.60, H * 0.70, H * 0.70 + 6, of((36, 38, 42), "hole", 2), off=0.6)
    if band:
        stripes(sc, 5, L - 5, 6, 5.5, trim)
    sc.box(L - 9, 0.4, H * 0.36, L - 6.5, 3, H * 0.36 + 9, IRON)


def tin(sc, L, H, rnd):
    n = 5
    for i in range(n):
        c = rnd.choice(((140, 82, 54), (92, 110, 122), (116, 116, 92), (136, 104, 74)))
        lift = rnd.uniform(0, 2.5)
        sc.box(3 + i * (L - 5) / n, -1.8 - 0.4 * (i % 2), 2 + lift, 3 + (i + 1) * (L - 5) / n + 1.4, 0.4 * (i % 2), H - 2 + lift * 0.4, of(c, "sheet", 3.0))
    steel = of((92, 84, 76), "paint")
    frame(sc, L, H, steel, 4.2)
    sc.beam((5, 1.2, 7), (L - 5, 1.2, H - 7), 3.6, 1.4, steel)
    rivets(sc, [6 + i * (L - 12) / 6 for i in range(7)], (4.6, H - 4.4), IRON)


def portcullis(sc, L, H, rnd):
    """Iron bars with points below. It hangs in front of nothing: one sees through it."""
    n = 11
    step = L / n
    for i in range(n):
        x = (i + 0.5) * step
        sc.box(x - 1.5, -1.5, 5, x + 1.5, 1.5, H, IRON)
        with sc.push(T(x, 0, 5)):
            sc.prism(0, 0, -5, 0, 0.2, IRON, n=4, r_top=2.1, rot=45)
    for k in range(5):
        z = 11 + k * (H - 14) / 4.4
        sc.box(0, 0.6, z - 1.3, L, 2.4, z + 1.3, shade(IRON, 1.08))
        rivets(sc, [(i + 0.5) * step for i in range(n)], (z,), shade(IRON, 1.3))


def oak(sc, L, H, rnd):
    """Heavy boards with iron bands."""
    n = 10
    for i in range(n):
        sc.box(2 + i * (L - 3) / n, -3, 1.5, 2 + (i + 1) * (L - 3) / n - 0.5, 0, H, of(shade((108, 80, 56), rnd.uniform(0.86, 1.10)), "wood", -1))
    for z in (12, H * 0.5, H - 13):
        sc.box(0, 0, z - 2.6, L - 5, 1.5, z + 2.6, IRON)
        rivets(sc, [5 + i * (L - 14) / 8 for i in range(9)], (z,), shade(IRON, 1.35))
    sc.box(0, -3.5, 0, 3, 1.8, H + 1, IRON)
    with sc.push(T(L - 12, 1.6, H * 0.42)):
        for i in range(10):
            a, b = 2 * math.pi * i / 10, 2 * math.pi * (i + 1) / 10
            sc.beam((3.6 * math.cos(a), 0.6, 3.6 * math.sin(a)), (3.6 * math.cos(b), 0.6, 3.6 * math.sin(b)), 1.1, 1.1, IRON)


def grate(sc, L, H, rnd):
    """Red steel with sheet below and bars above, as in a mine."""
    red = of((132, 60, 48), "paint")
    frame(sc, L, H, red, 5.4, 3.6)
    sc.box(5, -1.6, 5, L - 5, 0, H * 0.46, of((112, 84, 70), "sheet", 3.4))
    sc.box(4, -2, H * 0.46, L - 4, 0.8, H * 0.46 + 3.6, red)
    for i in range(13):
        x = 8 + i * (L - 16) / 12
        sc.box(x - 0.9, -1.4, H * 0.46 + 3, x + 0.9, 0.2, H - 4, shade(red, 0.9))
    sc.beam((6, 0.9, 7), (L - 6, 0.9, H * 0.46 - 1), 2.8, 1.4, red)
    stripes(sc, 6, L - 6, H * 0.46 + 0.6, 2.6, y=1.0)


def slider(sc, L, H, c, rnd, heavy=False):
    """White or armored panel with a line of light, slides into the pillar."""
    sc.box(0, -3, 1, L, 0, H, c)
    sc.box(0, -3.4, 0, L, 0.8, 6, GRAPHITE)
    sc.box(0, -3.4, H - 4, L, 0.8, H + 0.5, GRAPHITE)
    sc.box(L - 3.2, -3.2, 6, L, 1.0, H - 4, GRAPHITE)
    for i in range(1, 4):
        x = i * L / 4
        sc.box(x - 0.5, -1, 6, x + 0.5, 0.35, H - 4, shade(c, 0.72))
    z = H * 0.56
    sc.box(3, -0.5, z, L - 6, 0.7, z + (3.4 if heavy else 2.2), LIGHT, emissive=True)
    if heavy:
        for i in range(4):
            x = (i + 0.5) * L / 4
            sc.box(x - 9, 0, 11, x + 9, 1.4, z - 5, shade(c, 0.92))
            sc.box(x - 9, 0, z + 9, x + 9, 1.4, H - 8, shade(c, 0.92))
    else:
        for i in range(4):
            sc.decal_y(0, i * L / 4 + 5, (i + 1) * L / 4 - 5, z + 7, H - 9, of((86, 122, 146), "glass"), off=0.5)


def leaf(name):
    """Scene with one leaf, its hinge at the origin."""
    _, L, _, H = GATES[name]
    sc = Scene()
    rnd = random.Random(len(name) * 7 + L)
    sc.rnd.seed(L * 31 + H)
    steel = of((112, 118, 112), "paint")
    {"scrap": lambda: scrap(sc, L, H, rnd), "concrete": lambda: plates(sc, L, H, steel, (196, 158, 62), rnd),
     "fort6": lambda: plates(sc, L, H, of((126, 116, 98), "paint"), (196, 158, 62), rnd), "fort7": lambda: plates(sc, L, H, of((94, 106, 122), "paint"), (150, 60, 52), rnd),
     "fort8": lambda: plates(sc, L, H, of((66, 68, 78), "paint"), (176, 140, 66), rnd), "tin": lambda: tin(sc, L, H, rnd), "castle": lambda: portcullis(sc, L, H, rnd),
     "citadel": lambda: oak(sc, L, H, rnd), "mine": lambda: grate(sc, L, H, rnd), "power_plant": lambda: plates(sc, L, H, of((128, 130, 126), "paint"), (196, 158, 62), rnd),
     "rocket_base": lambda: slider(sc, L, H, PANEL, rnd), "research_center": lambda: slider(sc, L, H, PANEL, rnd),
     "fusion_fortress": lambda: slider(sc, L, H, of((176, 180, 180), "panel", 28, 24), rnd, heavy=True)}[name]()
    return sc
