"""Where the film takes place: the road through the forest, and the base of the game with its wall, gate, towers and houses."""
import functools
import json
import math
import random
import zlib

import numpy as np

from frame import ROOT, merge                                      # first: it knows where the models are
import car
from iso3d import MESHES, Rx, Ry, Rz, S, Scene, T, TILE, furnish, linear, live, made, of, shade

import base_shapes
import gates
import models
import stages

SOIL, MEADOW, TAR, LINE = of((86, 78, 58), "dirt"), of((88, 92, 56), "dirt"), of((70, 70, 73), "tarmac"), of((188, 184, 168), "paint")


def scatter(sc, kind, x, y, z, size, height, color, rnd, turn=True, variants=1000):
    """Many plants or stones at once, all arguments are arrays."""
    n = len(x)
    a = rnd.uniform(0, 2 * math.pi, n) if turn else np.zeros(n)
    c, s, o = np.cos(a), np.sin(a), np.zeros(n)
    rows = np.c_[np.full(n, MESHES[kind]), rnd.integers(0, variants, n), c * size, -s * size, o, s * size, c * size, o, o, o, height, x, y, z, color, rnd.random(n)]
    sc.many.append(rows)


def tones(base, n, rnd, spread=0.18):
    return np.array(linear(base))[None] * rnd.uniform(1 - spread, 1 + spread, (n, 1))


@functools.lru_cache(None)
def road(x0=-600, x1=7600, tree=(4392.0, -150.0)):
    """A country road through dead forest along x. [tree]: the one the car runs into, nothing else stands near it."""
    sc, rnd = Scene(), np.random.default_rng(4)
    for i in range(int((x1 - x0) / 400)):
        a = x0 + 400 * i
        for y0, y1 in ((-2600, -900), (-900, -320), (-320, -61), (61, 320), (320, 900), (900, 2600)):
            sc.box(a, y0, -5, a + 400, y1, -1.0 if abs(y0 + y1) < 500 else -2.5, MEADOW if abs(y0 + y1) < 500 else SOIL, sharp=True)
        sc.box(a, -61, -5, a + 400, 61, 0, TAR, sharp=True)
        for s in (-1, 1):
            sc.box(a, s * 54.4, 0, a + 400, s * 56.4, 0.07, LINE, sharp=True)
    for a, b in ((x1, 60000), (-50000, x0)):                           # land up to the horizon, otherwise the sky shows below it
        sc.box(a, -30000, -6, b, 30000, -2.5, SOIL, sharp=True)
    for x in range(int(x0), int(x1), 120):
        sc.box(x, -1.2, 0, x + 60, 1.2, 0.07, LINE, sharp=True)
    # Posts with a reflector on both sides, a line of wooden poles on the left.
    for x in range(int(x0) + 100, int(x1), 620):
        for s in (-1, 1):
            if abs(x - tree[0]) < 260 and s < 0:
                continue
            with sc.push(T(x, s * 76, -1) @ Rx(s * (x % 7 - 3))):
                sc.box(-1.2, -0.8, 0, 1.2, 0.8, 20, of((196, 194, 184), "plaster"))
                sc.box(-1.25, -0.85, 13.5, 1.25, 0.85, 17.5, of((36, 36, 38), "rubber"))
                sc.box(-1.4, -0.4, 14.4, 1.4, 0.4, 16.6, (255, 190, 110) if s > 0 else (230, 230, 220), emissive=False)
    poles = list(range(int(x0) + 300, int(x1), 900))
    wood = of((86, 72, 58), "bark")
    for x in poles:
        sc.prism(x, 165, -2, 158, 3.0, wood, r_top=2.2)
        sc.beam((x, 146, 146), (x, 184, 146), 2.6, 3.0, wood)
    for a, b in zip(poles, poles[1:]):
        for y in (149, 181):
            pts = [(a + (b - a) * k / 8, y, 148 - 26 * math.sin(math.pi * k / 8)) for k in range(9)]
            for p, q in zip(pts, pts[1:]):
                sc.beam(p, q, 0.5, 0.5, of((30, 30, 32), "rubber"))
    # Grass on the verge, thinner further away.
    n = 30000
    x, y = rnd.uniform(x0, x1, n), rnd.choice((-1, 1), n) * (63 + np.abs(rnd.normal(0, 95, n)))
    h = rnd.uniform(5, 13, n) * np.clip((np.abs(y) - 50) / 40, 0.35, 1)
    dry = rnd.random(n) < 0.55
    color = np.where(dry[:, None], tones((140, 122, 74), n, rnd), tones((94, 104, 58), n, rnd))
    scatter(sc, "grass", x, y, np.full(n, -1.2), rnd.uniform(5, 9, n), h, color, rnd)
    # The forest begins behind it. Every third tree is dead.
    trees = []
    while len(trees) < 1500:
        p = rnd.uniform(x0, x1), rnd.choice((-1, 1)) * (124 + rnd.gamma(1.6, 190))
        # Free sight for the cameras of the accident and of the rescue.
        if tree[0] - 60 < p[0] < tree[0] + 330 and tree[1] - 110 < p[1] < 0 or tree[0] - 40 < p[0] < tree[0] + 420 and 0 < p[1] < 330:
            continue
        if abs(p[1]) > 1500 or math.dist(p, tree) < 95 or 128 < p[1] < 202 and any(abs(p[0] - q) < 40 for q in poles) or any(math.dist(p, q) < 34 for q in trees[-60:]):
            continue
        trees.append(p)
    trees = np.array(trees)
    dead = rnd.random(len(trees)) < 0.34
    for kind, use, low, high, tone in (("fir", ~dead, 190, 330, (60, 82, 52)), ("dead", dead, 130, 230, (92, 78, 64))):
        t = trees[use]
        size = rnd.uniform(low, high, len(t))
        scatter(sc, kind, t[:, 0], t[:, 1], np.full(len(t), -2.0), size, size * rnd.uniform(0.9, 1.15, len(t)), tones(tone, len(t), rnd), rnd)
    m = 260
    near = rnd.uniform(x0, x1, m), rnd.choice((-1, 1), m) * rnd.uniform(74, 210, m)
    free = np.hypot(near[0] - tree[0], near[1] - tree[1]) > 80
    size = rnd.uniform(2.5, 9, m)[free]
    scatter(sc, "rock", near[0][free], near[1][free], np.full(free.sum(), -1.5), size, size * 0.8, tones((112, 108, 100), free.sum(), rnd), rnd)
    bush = rnd.uniform(x0, x1, 380), rnd.choice((-1, 1), 380) * rnd.uniform(96, 260, 380)
    free = np.hypot(bush[0] - tree[0], bush[1] - tree[1]) > 95
    size = rnd.uniform(9, 22, 380)[free]
    scatter(sc, "bush", bush[0][free], bush[1][free], np.full(free.sum(), -1.5), size, size * 0.95, tones((82, 88, 52), free.sum(), rnd), rnd)
    # The tree of the accident: an old, thick trunk.
    bark = of((78, 64, 52), "bark")
    sc.prism(*tree, -3, 34, 12.0, bark, r_top=9.4)
    sc.prism(*tree, 34, 210, 9.4, bark, r_top=5.0)
    for i in range(9):
        a = i * 2.4
        with sc.push(T(tree[0], tree[1], 70 + i * 15) @ Rz(math.degrees(a)) @ Ry(58)):
            sc.prism(0, 0, 0, 74 - i * 4, 3.4 - i * 0.2, bark, r_top=0.8)
            sc.prism(0, 0, 40, 78, 1.3, bark, r_top=0.4)
    for i in range(6):
        a = i * 1.05
        sc.beam((tree[0] + 8 * math.cos(a), tree[1] + 8 * math.sin(a), 3), (tree[0] + 25 * math.cos(a), tree[1] + 25 * math.sin(a), -3), 4.0, 4.0, bark)
    # Cars that did not get any further.
    rust = of((106, 74, 58), "paint")
    for x, y, turn, tone in ((4990, 92, 24, rust), (5300, -96, 196, of((92, 96, 92), "paint")), (5560, 88, 38, rust)):
        wreck = car.body(lights=False, paint=tone, roof=False, broken=0.35)
        merge(sc, wreck, T(x, y, -1.2) @ Rz(turn))
        for hub in car.hubs(12):
            merge(sc, car.wheel(), T(x, y, -1.2) @ Rz(turn) @ hub)
    return sc


# ---------------------------------------------------------------- The base
STAGE = 6
GATE = 11.5 * TILE, 20.0 * TILE
LOOKS = {"HQ": "hq", "LAGER": "warehouse", "LABOR": "lab", "LAZARETT": "hospital", "SCHIESSSTAND": "range", "KASERNE": "barracks", "FABRIK": "factory", "SAMMELPUNKT": "rally_point", "ALLIANZ": "alliance_center",
         "FARM": "farm", "SAWMILL": "sawmill", "STEEL_MILL": "steel_mill"}


def data():
    layout = json.loads((ROOT / "assets/base_layout.json").read_text())
    return layout, json.loads((ROOT / f"assets/base/stage-{STAGE}.json").read_text())


def _house(name, level):
    _, n, steps, frames, _, fn = next(b for b in stages.BUILDINGS if b[0] == name)
    step = max(i for i, s in enumerate(steps) if s <= level) + 1
    with live("smoke", "fire", "rotor"):
        sc = fn(step, 0, frames)
    furnish(sc)
    return sc, n


def hills(sc, cx, cy):
    """Mountains on the horizon behind the base, and land without an end all around it."""
    rnd = np.random.default_rng(21)
    table = rnd.random((64, 64))

    def noise(u, v):
        a, b = math.floor(u), math.floor(v)
        f, g = u - a, v - b
        f, g = f * f * (3 - 2 * f), g * g * (3 - 2 * g)
        n = lambda i, j: table[i % 64, j % 64]
        return (n(a, b) * (1 - f) + n(a + 1, b) * f) * (1 - g) + (n(a, b + 1) * (1 - f) + n(a + 1, b + 1) * f) * g

    def height(x, y):
        r = math.hypot(x - cx, y - cy)
        up = min(1.0, max(0.0, (r - 4200) / 5200)) * min(1.0, max(0.0, (cy + 900 - y) / 2600))
        ridges = sum(k * (1 - abs(2 * noise(x / s + 9, y / s + 5) - 1)) ** 1.6 for s, k in ((4300, 1.0), (1900, 0.55), (820, 0.26), (380, 0.12)))
        return -8 + 1050 * up ** 1.3 * ridges
    angles, radii = np.linspace(0, 2 * math.pi, 241), [1500, 2300, 3200, 4200, *np.linspace(4800, 13500, 34)]
    grid = [[(cx + r * math.cos(a), cy + r * math.sin(a), height(cx + r * math.cos(a), cy + r * math.sin(a))) for a in angles] for r in radii]
    for ring, (inner, outer) in enumerate(zip(grid, grid[1:])):
        for k in range(len(angles) - 1):
            p = [inner[k], inner[k + 1], outer[k + 1], outer[k]]
            tone = shade(of((62, 72, 50) if p[0][2] < 260 else (74, 72, 64), "dirt"), 0.9 + 0.2 * noise(ring * 1.7, k * 0.9))
            for q in ((p[0], p[1], p[2]), (p[0], p[2], p[3])):
                sc.poly(q, tone, inside=(cx, cy, -90000), seed=0.5)


@functools.lru_cache(None)
def base():
    """The fortress of level 50 from the pictures of the login screen, this time in one piece and with the land around it."""
    sc, rnd = Scene(), np.random.default_rng(8)
    layout, stage = data()
    t = lambda v: v * TILE
    # Land, the road that leads to the gate, roads and concrete inside.
    for i in range(-3, 6):
        for j in range(-3, 8):
            sc.box(t(i * 5), t(j * 5), -6, t(i * 5 + 5), t(j * 5 + 5), -1.0, of((78, 82, 54), "dirt"), sharp=True)
    for j in range(20, 60):
        sc.box(t(11.5) - 60, t(j), -3, t(11.5) + 60, t(j + 1), 0, TAR, sharp=True)
        for s in (-1, 1):
            sc.box(t(11.5) + s * 53, t(j), 0, t(11.5) + s * 55, t(j + 1), 0.08, LINE, sharp=True)
        sc.box(t(11.5) - 1.2, t(j + 0.2), 0, t(11.5) + 1.2, t(j + 0.7), 0.08, LINE, sharp=True)
    for kind, x0, y0, x1, y1 in layout["zones"]:
        sc.box(t(x0), t(y0), -3, t(x1), t(y1), -0.3, {"slab": of((150, 146, 136), "pavement"), "field": of((92, 76, 54), "dirt")}.get(kind, of((126, 110, 82), "dirt")), sharp=True)
    for kind, points in layout["paths"]:
        wide = 1.1 if kind == "asphalt" else 0.7 if kind == "gravel" else 0.36
        for (ax, ay), (bx, by) in zip(points, points[1:]):
            if ay >= 20 and by >= 20:
                continue
            by = min(by, 20.0)
            ay = min(ay, 20.0)
            sc.beam((t(ax), t(ay), -0.9), (t(bx), t(by), -0.9), t(wide), 2.0, TAR if kind == "asphalt" else of((132, 124, 104), "dirt"))
            sc.prism(t(bx), t(by) if by < 20 else t(20), -1.9, 0.1, t(wide / 2), TAR if kind == "asphalt" else of((132, 124, 104), "dirt"), n=24)
    # Wall, towers, small things: the same list the app draws.
    shapes = base_shapes.shapes()
    for q in stage["sprites"]:
        region, x, y = q["region"], t(q["x"]), t(q["y"])
        if region == "house:home":
            house = stages.home([1, 20, 50][q["index"]] if False else q["index"] + 1, 0, 1)
            furnish(house)
            merge(sc, house, T(x - t(0.5), y - t(0.5), 0))
        elif region.startswith("deco:"):
            name = region[5:]
            if name in ("tree", "pine", "bush", "rock"):
                kind = {"pine": "fir"}.get(name, name)
                size = {"tree": 34, "fir": 74, "bush": 13, "rock": 12}[kind] * q["scale"] / 1.4
                color = {"tree": (92, 110, 60), "fir": (62, 88, 56), "bush": (90, 104, 58), "rock": (120, 116, 108)}[kind]
                sc.thing(kind, x, y, -1, size, color)
        elif f"{region}_{q['index']}" in shapes:
            with sc.push(T(x, y, 0)):
                shapes[f"{region}_{q['index']}"](sc)
    types = {"R1": "FARM", "R4": "FARM", "R6": "FARM", "R8": "FARM", "R2": "SAWMILL", "R5": "SAWMILL", "R9": "SAWMILL", "R3": "STEEL_MILL", "R7": "STEEL_MILL", "R10": "STEEL_MILL"}
    for p in layout["plots"]:
        name = LOOKS.get(types.get(p["plot"], p["plot"]))
        if name:
            house, n = _house(name, 50)
            merge(sc, house, T(t(p["x"] + p["size"] / 2 - n / 2), t(p["y"] + p["size"] / 2 - n / 2), 0))
    # Forest and hills around it, open land in front of the gate.
    n = 5200
    x, y = rnd.uniform(t(-16), t(38), n), rnd.uniform(t(-14), t(44), n)
    out = np.maximum.reduce([-x, x - t(19), -y, y - t(20)])
    keep = (out > 150) & ~((np.abs(x - t(11.5)) < 230 + np.maximum(0, y - t(20)) * 0.32) & (y > t(19)))
    x, y = x[keep][:2600], y[keep][:2600]
    dead = rnd.random(len(x)) < 0.3
    for kind, use, low, high, tone in (("fir", ~dead, 150, 290, (54, 76, 50)), ("dead", dead, 110, 190, (84, 72, 60))):
        m = int(use.sum())
        size = rnd.uniform(low, high, m)
        scatter(sc, kind, x[use], y[use], np.full(m, -2.0), size, size * rnd.uniform(0.9, 1.15, m), tones(tone, m, rnd), rnd)
    n = 16000
    x, y = rnd.uniform(t(2), t(21), n), t(20.4) + np.abs(rnd.normal(0, t(6), n))
    keep = np.abs(x - t(11.5)) > 66
    m = int(keep.sum())
    scatter(sc, "grass", x[keep], y[keep], np.full(m, -1.2), rnd.uniform(5, 9, m), rnd.uniform(4, 11, m), np.where((rnd.random(m) < 0.55)[:, None], tones((132, 118, 74), m, rnd), tones((88, 98, 56), m, rnd)), rnd)
    hills(sc, t(9.5), t(9))
    return sc


@functools.lru_cache(None)
def leaf(mirrored=False):
    """One wing of the gate around its hinge."""
    sc = Scene()
    merge(sc, gates.leaf(f"fort{STAGE}"), S(-1, 1, 1) if mirrored else None)
    return sc


def wings(open_):
    """Where the two wings are, [open_] from 0 to 1. They swing into the yard."""
    half = gates.GATES[f"fort{STAGE}"][1]
    a = 86 * open_
    return T(GATE[0] - half, GATE[1], 0) @ Rz(-a), T(GATE[0] + half, GATE[1], 0) @ Rz(a)
