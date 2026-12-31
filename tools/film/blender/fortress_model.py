"""The fortress of the game with everything that stands in it and the land around it, made of the models of tools/sprites. export.py hands it to Blender."""
import functools
import json
import math
import sys
import zlib
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "tools/sprites"))
from iso3d import MESHES, S, Scene, T, TILE, furnish, linear, live, of, shade  # noqa: E402

import base_shapes  # noqa: E402
import gates  # noqa: E402
import stages  # noqa: E402

TAR, LINE = of((70, 70, 73), "tarmac"), of((188, 184, 168), "paint")
STAGE = 6


def merge(to, scene, M=None):
    """Puts a finished [scene] into another one. [M] may turn, move and mirror it."""
    M = to.M if M is None else to.M @ M
    R, k = M[:3, :3], abs(np.linalg.det(M[:3, :3])) ** (1 / 3)
    tris = np.concatenate([np.array(scene.tris, float).reshape(-1, 32), *getattr(scene, "blocks", ())]).astype(float)
    for i in range(3):
        tris[:, 3 * i:3 * i + 3] = tris[:, 3 * i:3 * i + 3] @ R.T + M[:3, 3]
        tris[:, 9 + 3 * i:12 + 3 * i] = tris[:, 9 + 3 * i:12 + 3 * i] @ R.T / k
    if not hasattr(to, "blocks"):
        to.blocks = []
    to.blocks.append(tris.astype(np.float32))
    things = np.concatenate([np.array(scene.things, float).reshape(-1, 18), *scene.many])
    if len(things):
        A = np.einsum("ij,njk->nik", R, things[:, 2:11].reshape(-1, 3, 3))
        things[:, 2:11], things[:, 11:14] = A.reshape(-1, 9), things[:, 11:14] @ R.T + M[:3, 3]
        to.many.append(things)
    for melt, cell, seed, size, rows in scene.bodies:
        moved = [(*(R @ np.array(r[0:3]) + M[:3, 3]), r[3] * k, *(R @ np.array(r[4:7]) + M[:3, 3]), r[7] * k, *r[8:12], r[12] * k) for r in rows]
        to.bodies.append((melt * k, cell, seed, size * k, moved))


def scatter(sc, kind, x, y, z, size, height, color, rnd, turn=True, variants=1000):
    """Many plants or stones at once, all arguments are arrays."""
    n = len(x)
    a = rnd.uniform(0, 2 * math.pi, n) if turn else np.zeros(n)
    c, s, o = np.cos(a), np.sin(a), np.zeros(n)
    rows = np.c_[np.full(n, MESHES[kind]), rnd.integers(0, variants, n), c * size, -s * size, o, s * size, c * size, o, o, o, height, x, y, z, color, rnd.random(n)]
    sc.many.append(rows)


def tones(base, n, rnd, spread=0.18):
    return np.array(linear(base))[None] * rnd.uniform(1 - spread, 1 + spread, (n, 1))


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
