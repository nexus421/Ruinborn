"""
Models of all placeholder sprites (buildings, units, decoration, icons) plus 2D tiles and effects.
Each function builds a scene or an image for ONE frame.
"""
import math
import random
import zlib

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage

import effects
import figures
import gait
import iso3d
import zombies
from iso3d import (Col, SS, TILE, Rx, Ry, Rz, S, Scene, T, fwd, live, made, mix, of, project, shade, ss_canvas, ss_finish)

# ---------------------------------------------------------------- Palette
P = {k: Col(rgb, mat, *par) for k, (rgb, mat, *par) in dict(
    concrete=((168, 163, 152), "concrete"), concrete_dk=((136, 132, 123), "concrete"), concrete_lt=((190, 186, 178), "concrete"),
    dirt=((144, 120, 88), "dirt"), dirt_grass=((122, 120, 80), "dirt"), soil=((98, 76, 56), "dirt"),
    wall=((198, 184, 156), "plaster"), wall2=((182, 168, 142), "plaster"), roof_dk=((88, 90, 96), "tiles"), roof_red=((150, 78, 58), "tiles", 4, 4, 1),
    barn=((146, 66, 50), "wood"), barn_door=((104, 48, 38), "door"), white=((222, 220, 212), "panel"), white_wall=((214, 211, 202), "plaster"),
    wood=((150, 112, 76), "wood"), wood_dk=((106, 78, 54), "wood"), wood_lt=((188, 152, 106), "wood"), log_end=((206, 170, 120), "logend"),
    metal=((132, 138, 145), "metal"), metal_dk=((84, 88, 95), "metal"), metal_lt=((188, 192, 195), "metal"), steel_wall=((124, 134, 146), "sheet", 3.4),
    olive=((104, 112, 70), "paint"), olive_dk=((80, 88, 54), "paint"), sand=((188, 170, 130), "sand"), sand_dk=((164, 146, 108), "sand"),
    window=((62, 86, 108), "window"), window_lit=((255, 206, 122), "window"), cyan=((120, 208, 218), "glass"), door=((96, 76, 60), "door"),
    blue=((52, 98, 158), "paint"), red=((172, 52, 44), "paint"), yellow=((208, 164, 56), "paint"), black=((44, 44, 47), "rubber"),
    orange=((206, 114, 46), "paint"), crop=((98, 138, 54), "leaf"), crop_lt=((128, 160, 66), "leaf"), glass=((144, 178, 196), "glass", 7),
    rust=((138, 86, 58), "paint"), pine=((78, 106, 68), "leaf"), leaf=((112, 142, 68), "leaf"), bush=((106, 134, 68), "leaf"),
    rock=((132, 129, 122), "rock"), bark=((100, 78, 60), "bark"), skin=((206, 160, 126), "skin"), zskin=((134, 150, 112), "dead"),
    bskin=((160, 164, 140), "dead"),
).items()}
B = TILE


def t(v):
    """Tile units -> 3D length."""
    return v * B


def plate(sc, N, color):
    sc.box(t(0.05), t(0.05), 0, t(N - 0.05), t(N - 0.05), 3, color, ground=True, casts=False)


FLAG_LENGTH = 28.0       # of the cloth the app draws, see outposts.cloth


def flag(sc, x, y, z0, z_top, color, frame, frames, length=24.0, height=14.0, segs=16):
    sc.prism(x, y, z0, z_top + 3, 1.1, (108, 108, 112))
    sc.sphere(x, y, z_top + 4, 1.7, (196, 164, 84))
    if "flag" in live.now:
        return sc.mark("flag", (x, y, z_top), length / FLAG_LENGTH, color)
    phase = 2 * math.pi * frame / max(frames, 1)
    cloth = of(color, "cloth")

    def at(u, v):
        """Point of the cloth, u along it, v from the top edge down."""
        wave = math.sin(phase - u * 5.2 + v * 0.7) * 3.4 * u ** 0.8
        return x + wave, y - 1.0 - u * length * (1 - 0.05 * u), z_top - u * u * 3.2 - v * height + math.sin(phase - u * 5.2 + 0.8) * 0.7 * u
    rows = 5
    for i in range(segs):
        for j in range(rows):
            q = [at(i / segs, j / rows), at((i + 1) / segs, j / rows), at((i + 1) / segs, (j + 1) / rows), at(i / segs, (j + 1) / rows)]
            nn = []
            for u, v in ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)):
                p, a, b = (np.array(at(*c)) for c in ((u / segs, v / rows), (u / segs + 0.01, v / rows), (u / segs, v / rows + 0.01)))
                n = np.cross(a - p, b - p)
                nn.append(sc.M[:3, :3] @ (n / np.linalg.norm(n)))
            sc.quad2(q, cloth, normals=nn, seed=0.3)


def sandbags(sc, x0, y0, x1, y1, z0=3, rows=2, along="y"):
    """Row of sandbags."""
    h = 4.4
    L = (y1 - y0) if along == "y" else (x1 - x0)
    w = (x1 - x0) if along == "y" else (y1 - y0)
    n = max(1, int(L // 9))
    for r in range(rows):
        off = 4.5 if r % 2 else 0.0
        for i in range(n - (1 if r % 2 else 0)):
            a = (y0 if along == "y" else x0) + off + (i + 0.5) * (L / n)
            c = P["sand"] if (i + r) % 2 == 0 else P["sand_dk"]
            x, y = ((x0 + x1) / 2, a) if along == "y" else (a, (y0 + y1) / 2)
            sandbag(sc, x, y, z0 + r * h, 90 if along == "y" else 0, L / n * 1.1, max(5.0, w * 0.92), h * 1.25, c)


def sandbag(sc, x, y, z, turn, length, width, height, color=None):
    sc._thing("bag", sc.M @ T(x + sc.rnd.uniform(-.3, .3), y + sc.rnd.uniform(-.3, .3), z + height * 0.46) @ Rz(turn + sc.rnd.uniform(-5, 5)) @ S(length, width, height), color or P["sand"])


def furnace(sc, x, y0, y1, z0, z1, off=0.5):
    """An opening on the right side behind which steel is melted: dark at the edge, brightest at the bottom."""
    for i, (side, top, c) in enumerate(((0, 0, (92, 36, 18)), (0.10, 0.14, (150, 58, 22)), (0.22, 0.34, (206, 94, 32)), (0.34, 0.58, (244, 150, 62)))):
        w, h = y1 - y0, z1 - z0
        sc.decal_x(x, y0 + w * side, y1 - w * side, z0, z1 - h * top, of(c, 'paint'), off=off + i * 0.15, emissive=True)


def barrel(sc, x, y, z0=3, r=6, h=17, color=None, band=None):
    """Oil drum with two rolled rings."""
    color = of(color or P["black"], "paint")
    rings = [(0, r)]
    for z in (0.02, 0.34, 0.66, 0.97):
        rings += [(z - 0.018, r), (z, r * 1.06), (z + 0.018, r)]
    rings = [(x, y, z0 + max(0, q) * h, a) for q, a in rings] + [(x, y, z0 + h, r * 0.97)]
    body = [color] * (len(rings) - 1)
    if band:
        body[6] = of(band, "paint")
    sc._lathe(rings, body, (color, None))
    sc.prism(x, y, z0 + h * 0.90, z0 + h * 0.955, r * 0.94, shade(color, 0.85))
    sc.prism(x + r * 0.5, y, z0 + h * 0.95, z0 + h * 0.985, r * 0.16, (120, 120, 118))


def crate(sc, x0, y0, z0, x1, y1, z1):
    """Wooden box: boards in a frame."""
    e, w = 0.8, max(1.5, min(x1 - x0, y1 - y0, z1 - z0) * 0.15)
    wood, dark = P["wood"], shade(P["wood"], 0.86)
    sc.box(x0 + e, y0 + e, z0, x1 - e, y1 - e, z1 - e, of(wood, "wood", 3.0), top=of(P["wood_lt"], "wood", 3.0))
    for z in (z0, z1 - w):
        sc.box(x0, y0, z, x1, y0 + w, z + w, dark)
        sc.box(x0, y1 - w, z, x1, y1, z + w, dark)
        sc.box(x0, y0 + w, z, x0 + w, y1 - w, z + w, dark)
        sc.box(x1 - w, y0 + w, z, x1, y1 - w, z + w, dark)
    for x in (x0, x1 - w):
        for y in (y0, y1 - w):
            sc.box(x, y, z0 + w, x + w, y + w, z1 - w, dark)
    sc.beam((x1 - w / 2, y0 + w, z0 + w), (x1 - w / 2, y1 - w, z1 - w), w * 0.8, w * 0.8, dark)
    sc.beam((x0 + w, y1 - w / 2, z0 + w), (x1 - w, y1 - w / 2, z1 - w), w * 0.8, w * 0.8, dark)


# ================================================================ BUILDINGS
def building_hq(frame, frames):
    sc = Scene()
    plate(sc, 3, P["concrete"])
    sc.box(t(.45), t(.45), 3, t(2.55), t(2.55), 68, P["wall"])
    sc.box(t(.40), t(.40), 68, t(2.60), t(2.60), 74, P["roof_dk"])
    sc.box(t(1.0), t(1.0), 74, t(2.0), t(2.0), 116, P["wall2"])
    sc.box(t(.95), t(.95), 116, t(2.05), t(2.05), 121, P["roof_dk"])
    for yc in (0.8, 1.25, 1.75, 2.2):
        sc.decal_x(t(2.55), t(yc) - 8, t(yc) + 8, 42, 56, P["window"])
        sc.decal_y(t(2.55), t(yc) - 8, t(yc) + 8, 42, 56, P["window"])
        sc.decal_y(t(2.55), t(yc) - 8, t(yc) + 8, 16, 30, P["window"])
    for yc in (0.8, 2.2):
        sc.decal_x(t(2.55), t(yc) - 8, t(yc) + 8, 16, 30, P["window"])
    sc.decal_x(t(2.55), t(1.30), t(1.70), 3, 32, P["door"])
    sc.decal_x(t(2.55), t(1.24), t(1.76), 35, 40, P["blue"])
    for c in (1.3, 1.7):
        sc.decal_x(t(2.0), t(c) - 7, t(c) + 7, 88, 104, P["window_lit"])
        sc.decal_y(t(2.0), t(c) - 7, t(c) + 7, 88, 104, P["window_lit"])
    ax, ay = t(1.2), t(1.2)
    sc.box(ax - 1, ay - 1, 121, ax + 1, ay + 1, 178, P["metal_dk"])
    sc.box(ax - 8, ay - 1, 164, ax + 8, ay + 1, 166, P["metal_dk"])
    sc.box(ax - 5, ay - 1, 172, ax + 5, ay + 1, 174, P["metal_dk"])
    sc.box(ax - 1.5, ay - 1.5, 178, ax + 1.5, ay + 1.5, 181, P["red"], emissive=True)
    flag(sc, t(1.9), t(1.12), 121, 176, P["blue"], frame, frames, length=30, height=17)
    sandbags(sc, t(2.66), t(0.95), t(2.78), t(1.25), rows=2, along="y")
    sandbags(sc, t(2.66), t(1.75), t(2.78), t(2.05), rows=2, along="y")
    return sc


def building_farm(frame, frames):
    sc = Scene()
    plate(sc, 2, P["dirt_grass"])
    sc.box(t(1.0), t(.15), 3, t(1.88), t(1.85), 5, P["soil"], ground=True, casts=False)
    for i in range(7):
        y = t(.22) + i * t(.235)
        sc.box(t(1.05), y, 5, t(1.83), y + t(.12), 11, P["crop"], top=P["crop_lt"])
    sc.box(t(.2), t(.25), 3, t(.9), t(1.35), 38, P["barn"])
    sc.gable(t(.14), t(.19), t(.96), t(1.41), 38, 24, P["roof_dk"], P["barn"], ridge="y")
    sc.decal_x(t(.9), t(.56), t(1.04), 3, 31, P["white"])
    sc.decal_x(t(.9), t(.6), t(1.0), 3, 28, P["barn_door"], off=1.0)
    sc.decal_y(t(1.35), t(.45), t(.65), 20, 30, P["white"])
    sc.decal_y(t(1.35), t(.47), t(.63), 21.5, 28.5, P["window"], off=1.0)
    sc.prism(t(.5), t(1.65), 3, 62, 14, P["metal_lt"], n=12)
    sc.prism(t(.5), t(1.65), 22, 25, 14.4, P["metal"], n=12)
    sc.prism(t(.5), t(1.65), 42, 45, 14.4, P["metal"], n=12)
    sc.cone(t(.5), t(1.65), 62, 74, 15, P["roof_red"], n=12)
    crate(sc, t(.95), t(1.45), 3, t(1.12), t(1.62), 14)
    return sc


def building_steel_mill(frame, frames):
    sc = Scene()
    plate(sc, 2, P["concrete"])
    x0, y0, x1, y1 = t(.2), t(.2), t(1.55), t(1.45)
    sc.box(x0, y0, 3, x1, y1, 44, P["steel_wall"])
    tw = (x1 - x0) / 3
    for i in range(3):
        xa, xb = x0 + i * tw, x0 + (i + 1) * tw
        f = [[(xa, y0, 44), (xa, y1, 44), (xb, y1, 62), (xb, y0, 62)],
             [(xb, y0, 44), (xb, y1, 44), (xb, y1, 62), (xb, y0, 62)],
             [(xa, y0, 44), (xb, y0, 44), (xb, y0, 62)],
             [(xa, y1, 44), (xb, y1, 44), (xb, y1, 62)],
             [(xa, y0, 44), (xb, y0, 44), (xb, y1, 44), (xa, y1, 44)]]
        sc.solid(f, [P["roof_dk"], P["glass"], P["steel_wall"], P["steel_wall"], P["roof_dk"]])
    sc.decal_x(x1, t(.55), t(1.05), 3, 32, P["metal_dk"])
    furnace(sc, x1, t(.62), t(.98), 3, 13, off=1.0)
    sc.decal_y(y1, t(.3), t(1.45), 24, 32, P["window"])
    cx, cy = t(.45), t(1.72)
    for i, z in enumerate(range(3, 111, 27)):
        sc.prism(cx, cy, z, z + 27, 9, P["red"] if i % 2 == 0 else P["white"], n=12)
    sc.prism(cx, cy, 111, 116, 10, P["metal_dk"], n=12)
    for k in range(3):
        z = 3 + k * 5
        sc.box(t(1.65), t(.3), z, t(1.9), t(1.2), z + 4, P["metal"], top=P["metal_lt"])

    sc.mark("smoke", (cx, cy, 116), 1.0, (120, 118, 116))
    return sc


def building_sawmill(frame, frames):
    sc = Scene()
    plate(sc, 2, P["dirt"])
    for (x, y) in ((.3, .3), (1.2, .3), (1.2, 1.6), (.3, 1.6), (1.2, .95)):
        sc.box(t(x) - 2, t(y) - 2, 3, t(x) + 2, t(y) + 2, 34, P["wood_dk"])
    sc.gable(t(.22), t(.22), t(1.28), t(1.68), 34, 16, P["wood"], P["wood_dk"], ridge="y")
    sc.box(t(.55), t(.7), 3, t(.95), t(1.2), 15, P["wood_dk"], top=P["wood"])
    with sc.push(T(t(.75), t(.95), 15) @ Rx(90)):
        sc.prism(0, 0, -0.8, 0.8, 9, P["metal_lt"], n=12)
    with sc.push(T(0, t(.3), 0) @ Rx(-90)):
        for x, h in ((1.45, 10), (1.6, 10), (1.75, 10), (1.525, 22), (1.675, 22)):
            sc.prism(t(x), -h, 0, t(1.0), 7, P["bark"], n=8, top=P["log_end"], bottom=P["log_end"])
    sc.box(t(1.3), t(1.45), 3, t(1.85), t(1.8), 9, P["wood_lt"])
    sc.box(t(1.33), t(1.48), 9, t(1.82), t(1.77), 14, P["wood_lt"], top=shade(P["wood_lt"], 1.05))
    return sc


def building_barracks(frame, frames):
    sc = Scene()
    plate(sc, 2, P["concrete"])
    x1 = t(1.7)
    sc.halfcyl(t(.25), x1, t(1.0), 3, t(.55), P["olive"], end_color=P["olive_dk"], n=10)
    sc.decal_x(x1, t(.86), t(1.14), 3, 28, P["door"])
    sc.decal_x(x1, t(.58), t(.72), 16, 26, P["window"])
    sc.decal_x(x1, t(1.28), t(1.42), 16, 26, P["window"])
    cy, cz = t(1.0), 38.0
    star = []
    for i in range(10):
        r = 7.0 if i % 2 == 0 else 2.9
        a = math.pi / 2 + i * math.pi / 5
        star.append((x1 + 0.6, cy - r * math.cos(a), cz + r * math.sin(a)))
    sc.poly(star, P["white"], inside=(x1 - 1, cy, cz), casts=False)
    sandbags(sc, t(1.84), t(.18), t(1.95), t(.72), rows=2, along="y")
    sc.box(t(1.78), t(1.35), 3, t(1.92), t(1.6), 12, P["olive_dk"], top=P["olive"])
    flag(sc, t(1.86), t(1.8), 3, 66, P["blue"], 0, 1, length=20, height=12)
    return sc


def building_warehouse(frame, frames):
    sc = Scene()
    plate(sc, 2, P["concrete"])
    wall = (150, 128, 98)
    sc.box(t(.2), t(.3), 3, t(1.55), t(1.75), 40, wall)
    sc.gable(t(.15), t(.25), t(1.6), t(1.8), 40, 20, P["metal"], wall, ridge="x")
    sc.decal_x(t(1.55), t(.65), t(1.35), 3, 34, P["metal"])
    for k in range(5):
        sc.decal_x(t(1.55), t(.65), t(1.35), 6 + 6 * k, 7.5 + 6 * k, P["metal_dk"], off=1.0)
    for xc in (.5, .9, 1.3):
        sc.decal_y(t(1.75), t(xc) - 6, t(xc) + 6, 26, 32, P["window"])
    crate(sc, t(1.66), t(.2), 3, t(1.86), t(.42), 18)
    crate(sc, t(1.68), t(.46), 3, t(1.85), t(.62), 14)
    crate(sc, t(1.7), t(.24), 18, t(1.84), t(.38), 29)
    barrel(sc, t(1.75), t(1.6))
    barrel(sc, t(1.62), t(1.8))
    return sc


def building_hospital(frame, frames):
    sc = Scene()
    plate(sc, 2, P["concrete_lt"])
    sc.box(t(.25), t(.3), 3, t(1.55), t(1.7), 46, P["white_wall"])
    sc.box(t(.22), t(.27), 46, t(1.58), t(1.73), 50, (172, 174, 178))
    cx, cy, a, b = t(.9), t(1.0), 17.0, 6.0
    cross = [(cx - b, cy - a), (cx + b, cy - a), (cx + b, cy - b), (cx + a, cy - b), (cx + a, cy + b), (cx + b, cy + b),
             (cx + b, cy + a), (cx - b, cy + a), (cx - b, cy + b), (cx - a, cy + b), (cx - a, cy - b), (cx - b, cy - b)]
    sc.decal_z(50, cross, P["red"])
    for yc in (.5, .72, 1.28, 1.5):
        sc.decal_x(t(1.55), t(yc) - 6, t(yc) + 6, 30, 40, P["window"])
        sc.decal_x(t(1.55), t(yc) - 6, t(yc) + 6, 10, 20, P["window"])
    sc.decal_x(t(1.55), t(.88), t(1.12), 3, 24, P["glass"])
    sc.box(t(1.55), t(.8), 26, t(1.78), t(1.2), 29, P["red"], top=P["white"])
    for yy in (.84, 1.16):
        sc.box(t(1.74), t(yy) - 1, 3, t(1.76) + 1, t(yy) + 1, 26, P["metal_lt"])
    for xc in (.45, .7, 1.1, 1.35):
        sc.decal_y(t(1.7), t(xc) - 6, t(xc) + 6, 30, 40, P["window"])
        sc.decal_y(t(1.7), t(xc) - 6, t(xc) + 6, 10, 20, P["window"])
    sc.decal_y(t(1.7), t(.9) - 7, t(.9) + 7, 22, 26, P["red"])
    sc.decal_y(t(1.7), t(.9) - 2, t(.9) + 2, 17, 31, P["red"])
    return sc


def building_lab(frame, frames):
    sc = Scene()
    plate(sc, 2, P["concrete"])
    wall = (178, 190, 200)
    sc.box(t(.2), t(.3), 3, t(1.05), t(1.75), 36, wall)
    sc.box(t(.17), t(.27), 36, t(1.08), t(1.78), 39, P["roof_dk"])
    sc.decal_x(t(1.05), t(.4), t(1.65), 18, 26, P["cyan"], emissive=True)
    sc.decal_y(t(1.75), t(.5), t(.72), 3, 24, P["door"])
    sc.decal_y(t(1.75), t(.8), t(.98), 14, 24, P["cyan"], emissive=True)
    dx, dy = t(1.45), t(.85)
    sc.prism(dx, dy, 3, 22, t(.4), wall, n=16)
    sc.dome(dx, dy, 22, t(.4), P["white"], n=16, rings=5)
    sc.prism(dx, dy, 22, 25, t(.4) + 0.4, P["metal"], n=16)
    sc.beam((t(.6), t(.8), 39), (t(.6), t(.8), 50), 2.5, 2.5, P["metal_dk"])
    with sc.push(T(t(.6), t(.8), 52) @ Rz(45) @ Ry(-40)):
        sc.prism(0, 0, -1.5, 1.5, 12, P["white"], n=12, top=P["metal_lt"])
        sc.beam((0, 0, 1.5), (0, 0, 10), 1.2, 1.2, P["metal_dk"])
    sc.beam((t(.35), t(1.55), 39), (t(.35), t(1.55), 78), 2, 2, P["metal_dk"])
    sc.box(t(.35) - 1.8, t(1.55) - 1.8, 78, t(.35) + 1.8, t(1.55) + 1.8, 81, P["red"], emissive=True)
    return sc


def building_watchtower(frame, frames):
    sc = Scene()
    plate(sc, 1, P["dirt"])
    lo, hi = (.2, .8), (.3, .7)
    corners = [(lo[0], lo[0], hi[0], hi[0]), (lo[1], lo[0], hi[1], hi[0]),
               (lo[1], lo[1], hi[1], hi[1]), (lo[0], lo[1], hi[0], hi[1])]
    for x, y, xh, yh in corners:
        sc.beam((t(x), t(y), 3), (t(xh), t(yh), 72), 4, 4, P["wood_dk"])
    sc.beam((t(.78), t(.22), 8), (t(.72), t(.72), 60), 2.2, 2.2, P["wood"])
    sc.beam((t(.78), t(.78), 8), (t(.72), t(.28), 60), 2.2, 2.2, P["wood"])
    sc.beam((t(.22), t(.78), 8), (t(.72), t(.72), 60), 2.2, 2.2, P["wood"])
    sc.beam((t(.78), t(.78), 8), (t(.28), t(.72), 60), 2.2, 2.2, P["wood"])
    sc.box(t(.16), t(.16), 72, t(.84), t(.84), 77, P["wood"], top=P["wood_lt"])
    sandbags(sc, t(.18), t(.18), t(.82), t(.27), z0=77, rows=2, along="x")
    sandbags(sc, t(.18), t(.73), t(.82), t(.82), z0=77, rows=2, along="x")
    sandbags(sc, t(.18), t(.27), t(.27), t(.73), z0=77, rows=2, along="y")
    sandbags(sc, t(.73), t(.27), t(.82), t(.73), z0=77, rows=2, along="y")
    for x, y in ((.22, .22), (.78, .22), (.78, .78), (.22, .78)):
        sc.box(t(x) - 1.3, t(y) - 1.3, 77, t(x) + 1.3, t(y) + 1.3, 100, P["wood_dk"])
    sc.cone(t(.5), t(.5), 100, 116, t(.36) * math.sqrt(2) + 3, P["olive_dk"], n=4, rot=45)
    sc.box(t(.7), t(.7), 87, t(.78), t(.78), 93, P["window_lit"], emissive=True)
    return sc


def construction(N):
    def build(frame, frames):
        sc = Scene()
        plate(sc, N, P["dirt"])
        sc.box(t(.2), t(.2), 3, t(N - .2), t(N - .2), 8, P["concrete_dk"], top=P["concrete"])
        wh = 14 + 6 * N
        sc.box(t(.3), t(.3), 8, t(N - .3), t(.42), 8 + wh, P["concrete"])
        sc.box(t(.3), t(.42), 8, t(.42), t(N - .3), 8 + wh, P["concrete"])
        H = 30 + 16 * N
        steps = [.25 + i * (N - .5) / N for i in range(N + 1)]
        xe, ye = t(N - .25), t(N - .25)
        for s in steps:
            sc.box(xe - 1.2, t(s) - 1.2, 8, xe + 1.2, t(s) + 1.2, H, P["metal"])
            sc.box(t(s) - 1.2, ye - 1.2, 8, t(s) + 1.2, ye + 1.2, H, P["metal"])
        for z in (H * .5, H - 2):
            sc.box(xe - 1, t(.25), z, xe + 1, t(N - .25), z + 2, P["metal"])
            sc.box(t(.25), ye - 1, z, t(N - .25), ye + 1, z + 2, P["metal"])
        z = H * .5 + 2
        sc.box(xe - 7, t(.3), z, xe + 1, t(N - .3), z + 1.5, P["wood_lt"])
        sc.box(t(.3), ye - 7, z, t(N - .3), ye + 1, z + 1.5, P["wood_lt"])
        if N >= 2:
            mx, my = t(.6), t(.6)
            top = H + 34 + 14 * N
            sc.box(mx - 2.5, my - 2.5, 8, mx + 2.5, my + 2.5, top, P["yellow"])
            sc.box(mx - 22, my - 2, top, mx + t(N * .55), my + 2, top + 4, P["yellow"])
            sc.box(mx - 24, my - 4, top - 6, mx - 14, my + 4, top, P["concrete_dk"])
            sc.box(mx - 3, my - 3, top + 4, mx + 3, my + 3, top + 10, P["metal_dk"])
            hx = mx + t(N * .42)
            sc.beam((hx, my, top), (hx, my, top - 30), 0.8, 0.8, P["black"])
            sc.box(hx - 6, my - 6, top - 38, hx + 6, my + 6, top - 30, P["wood"], top=P["wood_lt"])
        for i in range(4):
            c = P["yellow"] if i % 2 == 0 else P["black"]
            sc.box(t(N - .12) - 2, t(.2 + i * .12), 3, t(N - .12) + 2, t(.2 + (i + 1) * .12), 10, c)
        crate(sc, t(N * .5), t(N - .15) - 10, 3, t(N * .5) + 12, t(N - .15), 12)
        sc.prism(t(N * .5) + 22, t(N - .2), 3, 10, 6, P["sand"], n=8, r_top=3)
        return sc
    return build



# ================================================================ UNITS
# Soldier-like figures (helmet/cap, rifle, normal eyes). Added for Ruinborn: shooters and heroes.
SOLDIER_KINDS = {"soldier", "shooter", "hero_rhea", "hero_viktor", "hero_kaya", "hero_brock", "hero_nova",
                 "hero_hermes", "hero_zeus"}
HUMAN_KINDS = SOLDIER_KINDS | {"worker", "settler", "settler_b"}

HUMAN_COLORS = {
    "soldier": dict(pants=(112, 108, 78), boots=(70, 56, 42), shirt=(122, 118, 86), belt=(78, 66, 48),
                    skin=P["skin"], sleeve=(122, 118, 86), hat=(108, 106, 76), hat_top=(108, 106, 76)),
    # Shooters: dark blue-gray with a red beret
    "shooter": dict(pants=(72, 78, 90), boots=(46, 44, 46), shirt=(88, 97, 112), belt=(58, 52, 46),
                    skin=P["skin"], sleeve=(88, 97, 112), hat=(132, 48, 42), hat_top=(132, 48, 42)),
    # Heroes: one signature color each
    "hero_rhea": dict(pants=(74, 86, 48), boots=(58, 48, 38), shirt=(84, 108, 80), belt=(66, 56, 40),
                      skin=(214, 172, 140), sleeve=(84, 108, 80), hat=(134, 66, 46), hat_top=(134, 66, 46)),
    "hero_viktor": dict(pants=(50, 50, 56), boots=(36, 34, 34), shirt=(88, 60, 50), belt=(40, 36, 34),
                        skin=P["skin"], sleeve=(88, 60, 50), hat=(40, 40, 44), hat_top=(58, 58, 62)),
    "hero_kaya": dict(pants=(70, 98, 132), boots=(70, 54, 40), shirt=(78, 124, 130), belt=(70, 98, 132),
                      skin=(190, 144, 110), sleeve=(78, 124, 130), hat=(186, 150, 70), hat_top=(186, 150, 70)),
    "hero_brock": dict(pants=(92, 80, 60), boots=(58, 48, 38), shirt=(158, 104, 62), belt=(66, 56, 40),
                       skin=(176, 134, 102), sleeve=(158, 104, 62), hat=(104, 118, 64), hat_top=(118, 132, 72)),
    "hero_nova": dict(pants=(52, 58, 92), boots=(40, 40, 50), shirt=(82, 102, 146), belt=(40, 44, 70),
                      skin=(214, 176, 146), sleeve=(82, 102, 146), hat=(210, 214, 226), hat_top=(230, 232, 240)),
    "hero_hermes": dict(pants=(214, 208, 194), boots=(214, 164, 62), shirt=(236, 232, 220), belt=(214, 164, 62),
                        skin=(226, 180, 142), sleeve=(226, 180, 142), hat=(214, 164, 62), hat_top=(238, 194, 92)),
    "hero_zeus": dict(pants=(206, 200, 214), boots=(150, 112, 50), shirt=(222, 218, 210), belt=(100, 82, 134),
                      skin=(200, 156, 126), sleeve=(222, 218, 210), hat=(238, 190, 70), hat_top=(255, 222, 120)),
    # People of the base
    "settler": dict(pants=(96, 70, 50), boots=(58, 48, 38), shirt=(92, 124, 150), belt=(66, 56, 40),
                    skin=P["skin"], sleeve=(92, 124, 150), hat=None),
    "settler_b": dict(pants=(78, 82, 70), boots=(58, 48, 38), shirt=(150, 92, 82), belt=(60, 48, 40),
                      skin=(196, 150, 112), sleeve=(150, 92, 82), hat=None),
    "worker": dict(pants=(70, 98, 132), boots=(70, 54, 40), shirt=(210, 120, 56), belt=(70, 98, 132),
                   skin=P["skin"], sleeve=(70, 98, 132), hat=P["yellow"], hat_top=(246, 208, 80)),
}


def humanoid(sc, kind, pose):
    if kind == "brute":
        figures.zombie(sc, kind, zombies.LOOKS[kind], pose)
    else:
        figures.person(sc, kind, pose, HUMAN_COLORS[kind], kind in SOLDIER_KINDS)


def pose_default(kind):
    """How a hero stands in its portrait. Everybody else moves, see gait.py."""
    if kind in SOLDIER_KINDS:
        return dict(armL=38, armR=34, armL_side=-12, armR_side=-4, weapon="carry")
    if kind.startswith("settler"):
        return dict(armL=8, armR=10)
    return dict(armL=10, armR=12, tool="hammer")


@made("paint")
def jeep(sc, yaw, frame, action, frames, wreck_colors=False, deco=False, crew=0.0):
    """Open military off-road car with a machine gun. As a wreck rusty and without a wheel. [crew]: size of the people in it, 0 = parked."""
    wreck = action == "wreck"
    body = of((112, 72, 52), "paint") if deco else of((70, 58, 50), "paint") if wreck_colors else of((108, 110, 76), "paint")
    dark = shade(body, 0.72)
    black = of((42, 42, 44), "rubber")
    seat = of((74, 66, 54), "cloth")
    bob = 0.35 * (frame % 2) if action == "drive" else 0.0
    turn = 72.0 / frames * frame if action == "drive" else 0.0                                 # five bolts, so that is one step of the wheel
    root = Rz(yaw)
    if wreck:
        root = root @ Rx(6) @ T(0, 0, -1.5)
    with sc.push(root):
        for wx in (-10.5, 10.5):
            for side in (1, -1):
                if wreck and wx > 0 and side < 0:
                    continue
                if not wreck or side > 0:
                    sc.wheel(wx, side * 8.2, 5.2, 3.8, (126, 126, 112) if not wreck else (84, 66, 54))
                    with sc.push(T(wx, side * 10.1, 5.2) @ Ry(turn)):                       # bolts show that it turns
                        for k in range(5):
                            a = 2 * math.pi * k / 5
                            sc.box(1.7 * math.cos(a) - 0.35, -0.2, 1.7 * math.sin(a) - 0.35, 1.7 * math.cos(a) + 0.35, 0.25, 1.7 * math.sin(a) + 0.35, (62, 62, 60))
        with sc.push(T(0, 0, bob)):
            sc.box(-16, -6.0, 4.2, 16, 6.0, 7.4, black)
            sc.box(-16, -7.6, 7.0, 7.0, 7.6, 10.2, body)                                     # floor
            for s in (-1, 1):
                sc.box(-16, s * 7.6 - 0.6, 10, -3.2, s * 7.6 + 0.6, 15.0, body)              # sides, open at the seats
                sc.box(-3.4, s * 7.6 - 0.6, 10, 4.6, s * 7.6 + 0.6, 12.0, body)
                for x0, x1 in ((-16.2, -4.8), (4.8, 16.6)):                                  # mudguards
                    sc.box(x0, s * 8.9 - 2.0, 11.2, x1, s * 8.9 + 2.0, 12.2, body)
                    sc.box(x1 - 1.0, s * 8.9 - 2.0, 8.4, x1, s * 8.9 + 2.0, 11.4, body)
            sc.box(-16.2, -7.6, 9, -15.2, 7.6, 15.0, body)
            sc.hull([(5.2, 8.0), (5.0, 15.4), (15.6, 14.3), (17.0, 13.2), (17.2, 8.0)], lambda z: 6.3, body)   # bonnet
            sc.box(5.8, -0.5, 15.2, 15.2, 0.5, 15.7, dark)
            for y in range(-3, 4):                                                           # radiator
                sc.box(17.1, y * 0.95 - 0.24, 8.8, 17.5, y * 0.95 + 0.24, 12.8, black)
            sc.box(17.2, -7.8, 5.6, 18.6, 7.8, 7.4, dark)
            for y in (-3.6, 3.6):
                sc.box(-4.6, y - 2.4, 10, 0.4, y + 2.4, 12.4, seat)
                sc.box(-5.6, y - 2.4, 11.5, -4.2, y + 2.4, 17.4, seat)
            sc.box(-14.8, -6.6, 10, -8.4, 6.6, 12.2, seat)
            for y, c in ((-4.9, (96, 92, 70)), (4.4, (104, 88, 64))) if crew else ((-4.2, (96, 92, 70)), (3.2, (104, 88, 64))):
                sc.box(-14.6, y - 2.2, 12.2, -10.6, y + 2.4, 15.2, of(c, "cloth"))
            if not wreck:
                with sc.push(T(5.0, 0, 15.2) @ Ry(-14)):                                     # windscreen
                    for y in (-7.0, 0.0, 7.0):
                        sc.box(-0.4, y - 0.4, 0, 0.4, y + 0.4, 8.2, dark)
                    sc.box(-0.4, -7.2, 7.6, 0.4, 7.2, 8.4, dark)
                    sc.quad2([(0, -6.7, 0.4), (0, 6.7, 0.4), (0, 6.7, 7.6), (0, -6.7, 7.6)], of((120, 142, 150), "glass"))
                steel = of((62, 64, 62), "metal")
                for y in (-7.0, 7.0):
                    sc.beam((-8.6, y, 14), (-8.6, y, 25.4), 1.1, 1.1, steel)
                    sc.beam((-8.6, y, 25.4), (-15.4, y, 15), 1.0, 1.0, steel)
                sc.beam((-8.6, -7.0, 25.4), (-8.6, 7.0, 25.4), 1.1, 1.1, steel)
                with sc.push(T(2.4, 3.6, 15.4) @ Ry(-60)):
                    sc.prism(0, 0, -0.25, 0.25, 2.1, black)
            if not (wreck or deco):
                gun = of((52, 54, 58), "metal")
                sc.beam((-8.6, 0, 25), (-8.6, 0, 27.4), 1.2, 1.2, gun)
                with sc.push(T(3.4 if crew else 0, 0, 0)):                                   # the gunner needs room behind it
                    sc.box(-13.4, -0.9, 27.0, -5.0, 0.9, 29.2, gun)
                    with sc.push(T(-5.2, 0, 28.2) @ Ry(90)):
                        sc.prism(0, 0, 0, 13, 0.55, gun)
                        sc.prism(0, 0, 0, 5.5, 0.95, gun)
                    sc.box(-10.8, 0.9, 25.6, -7.4, 3.2, 28.2, of((92, 92, 62), "paint"))
                for y in (-5.2, 5.2):
                    with sc.push(T(17.1, y, 11.2) @ Ry(90)):
                        sc.prism(0, 0, 0, 0.6, 1.35, (255, 240, 196), emissive=True)
                sc.beam((-15.5, -6.5, 14), (-16.8, -6.8, 34), 0.35, 0.35, black)
            with sc.push(T(-17.0, 1.5, 11.6) @ Rz(90)):
                sc.wheel(0, 0, 4.6, 3.0)
            sc.box(-17.6, -6.4, 9.4, -16.0, -3.4, 14.2, of((92, 94, 64), "paint"))            # jerrycan
            if crew:
                p = frame / frames
                for x, y, z, pose in ((-2.7, 3.6, 14.1, gait.sit("soldier", p, True)), (-2.7, -3.6, 14.1, gait.sit("soldier", p + 0.4, False)),
                                      (-13.0, 0.0, 10.2, dict(armL=74, armR=74, armL_side=-10, armR_side=-10, lean=6, legL=6, legR=-6))):
                    with sc.push(T(x, y, z) @ S(crew)):
                        humanoid(sc, "soldier", pose)
            if wreck and not deco:
                for x, y, z in ((8, 1, 14.6), (-5, -4, 13)):
                    sc.flame(x, y, z, 9 if x > 0 else 6)


JEEP = 1.5
# Zombies on the map: they stand and look around, turn, fight and fall. The largest ones need fewer pixels per unit, see SHARPNESS.
HORDE = [("idle", 4, 0.42, True, 4), ("turn", 1, 1.0, False, 16), ("attack", 4, 0.16, True, 4), ("die", 4, 0.15, False, 4)]
UNITS = [
    # name, kind, scale, actions: (action, pictures, duration, loop, headings)
    ("soldier", "soldier", 1.0, [("idle", 4, 0.6, True, 4), ("walk", 8, 0.1, True, 16), ("attack", 3, 0.09, True, 16), ("die", 5, 0.13, False, 4)]),
    ("worker", "worker", 1.0, [("idle", 4, 0.6, True, 4), ("walk", 8, 0.1, True, 16), ("work", 6, 0.11, True, 4), ("hoe", 6, 0.2, True, 4), ("chop", 6, 0.13, True, 4)]),
    ("settler", "settler", 1.0, [("idle", 4, 0.7, True, 4), ("walk", 8, 0.1, True, 16)]),
    ("settler_b", "settler_b", 1.0, [("idle", 4, 0.7, True, 4), ("walk", 8, 0.1, True, 16)]),
    ("zombie", "zombie", 1.0, [("idle", 4, 0.42, True, 4), ("turn", 1, 1.0, False, 16), ("walk", 8, 0.16, True, 16), ("attack", 4, 0.16, True, 4), ("die", 5, 0.13, False, 8)]),
    ("brute", "brute", zombies.LOOKS["brute"]["scale"], HORDE),
    *[(name, name, zombies.LOOKS[name]["scale"], HORDE) for name in ("biter", "armored", "basher", "mutant", "nightmare")],
    ("jeep", "jeep", JEEP, [("idle", 1, 1.0, False, 4), ("drive", 2, 0.06, True, 16)]),
    ("shooter", "shooter", 1.0, [("idle", 4, 0.6, True, 4), ("attack", 3, 0.09, True, 4)]),
    ("crow", "crow", 1.0, [("fly", effects.WINGS, 0.1, True, 8), ("sit", 1, 1.0, False, 8)]),
]
# Pixels per unit where 2 would be too much for one page of the atlas.
SHARPNESS = {"basher": 1.65, "mutant": 1.65, "nightmare": 1.65}
# What the atlas `world` holds as well, for the saver mode and for a map seen from far away: (action, pictures), four headings each.
SIMPLE = {"soldier": [("walk", 4)], "worker": [("walk", 4), ("work", 4), ("hoe", 4), ("chop", 4)], **{n: [("idle", 2)] for n in ("zombie", "brute", "biter", "armored", "basher", "mutant", "nightmare")}}
# Work on a field is always seen from the same side (`FieldWork` in the app), the page has no room for the others.
ONE_SIDE = {"hoe": "sw", "chop": "sw"}


def unit_scene(kind, scale, action, frame, frames, yaw):
    if kind == "crow":
        return effects.crow(yaw, effects.wings(frame) if action == "fly" else None)
    sc = Scene()
    with sc.push(S(scale)):
        if kind == "jeep":
            jeep(sc, yaw, frame, action, frames, crew=1 / JEEP if action == "drive" else 0.0)
            return sc
        body = "zombie" if kind == "boss" else kind
        p = 0.0 if action == "turn" else 0.25 + 0.5 * frame if (action, frames) == ("idle", 2) else gait.phases(action, frames)[frame]
        pose = dict(gait.pose(body, "idle" if action == "turn" else action, p), yaw=yaw)
        (zombies.figure if kind in zombies.LOOKS else humanoid)(sc, kind, pose)
    return sc


# ================================================================ DECORATION (anchor = center on the ground)
def deco_scene(name):
    sc = Scene()
    if name == "pine":
        sc.thing("fir", 0, 0, 0, 51, P["pine"])
    elif name == "tree":
        sc.thing("tree", 0, 0, 0, 33, P["leaf"], height=43)
    elif name == "dead_tree":
        sc.thing("dead", 0, 0, 0, 25, P["bark"], height=40)
        for i in range(3):
            sc.thing("grass", 3 * math.cos(i * 2.2), 3 * math.sin(i * 2.2), 0, 3, (112, 108, 70), height=4)
    elif name == "rock":
        sc.thing("rock", 0, 0, 1.5, 10.5, P["rock"], height=9)
        sc.thing("rock", 9, 6, 0.8, 5.5, P["rock"], height=5)
        sc.thing("rock", -6, 9, 0.4, 3, P["rock"], height=3)
        for x, y in ((11, -2), (3, 12), (-9, 3)):
            sc.thing("grass", x, y, 0, 3.2, (108, 114, 68), height=4.5)
    elif name == "bush":
        sc.thing("bush", 0, 0, 0, 9.5, P["bush"], height=10)
        sc.thing("bush", 8, 5, 0, 6, P["bush"], height=6.5)
    elif name == "trophy":
        zombies.skull(sc)
    elif name == "wreck":
        with sc.push(Rz(-20)):
            jeep(sc, 0, 0, "wreck", 1, deco=True)
        for x, y in ((15, 12), (-14, 13), (20, -6)):
            sc.thing("grass", x, y, 0, 3.6, (108, 112, 68), height=5)
    return sc


DECOS = ["pine", "tree", "dead_tree", "rock", "bush", "wreck", "trophy"]


# ================================================================ TILES (2D, 128x64)
TW, TH = 128, 64


def _diamond(inset=0.0):
    s = SS
    return [((TW / 2) * s, inset * s), ((TW - inset * 2) * s, (TH / 2) * s),
            ((TW / 2) * s, (TH - inset) * s), (inset * 2 * s, (TH / 2) * s)]


def _clip_to_diamond(im):
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).polygon(_diamond(), fill=255)
    a = im.getchannel("A")
    from PIL import ImageChops
    im.putalpha(ImageChops.multiply(a, mask))
    return im


def _speckle(dr, rnd, n, colors, rmin=0.6, rmax=1.6):
    for _ in range(n):
        x, y = rnd.uniform(0, TW), rnd.uniform(0, TH)
        r = rnd.uniform(rmin, rmax)
        c = rnd.choice(colors)
        dr.ellipse([(x - r) * SS, (y - r * 0.6) * SS, (x + r) * SS, (y + r * 0.6) * SS], fill=c)


def tile_image(name, variant=0):
    im, dr = ss_canvas(TW, TH)
    rnd = random.Random(zlib.crc32(f"{name}:{variant}".encode()))   # deterministic (no hash()!)
    if name in ("grass", "dirt", "concrete", "road_x", "road_y"):
        base = {"grass": [(104, 150, 72), (98, 144, 68), (110, 154, 76)][variant % 3],
                "dirt": (150, 122, 86), "concrete": (158, 156, 150), "road_x": (86, 88, 94), "road_y": (86, 88, 94)}[name]
        dr.polygon(_diamond(), fill=base + (255,))
        if name == "grass":
            _speckle(dr, rnd, 70, [shade(base, 0.86) + (255,), shade(base, 1.12) + (255,)])
            for _ in range(8 + variant * 3):
                x, y = rnd.uniform(20, 108), rnd.uniform(10, 54)
                c = shade(base, 0.72) + (255,)
                dr.line([((x - 2) * SS, (y - 2) * SS), (x * SS, y * SS), ((x + 2) * SS, (y - 2.5) * SS)], fill=c, width=SS)
            if variant == 2:
                for _ in range(4):
                    x, y = rnd.uniform(34, 94), rnd.uniform(18, 46)
                    col = rnd.choice([(240, 226, 110), (236, 236, 236), (220, 120, 150)])
                    dr.ellipse([(x - 1.2) * SS, (y - 1) * SS, (x + 1.2) * SS, (y + 1) * SS], fill=col + (255,))
        elif name == "dirt":
            _speckle(dr, rnd, 60, [shade(base, 0.85) + (255,), shade(base, 1.1) + (255,)])
            _speckle(dr, rnd, 10, [(120, 112, 104, 255), (170, 164, 150, 255)], 1.2, 2.2)
        elif name == "concrete":
            _speckle(dr, rnd, 50, [shade(base, 0.92) + (255,), shade(base, 1.05) + (255,)], 0.5, 1.2)
            seam = shade(base, 0.8) + (255,)
            dr.line([(32 * SS, 16 * SS), (96 * SS, 48 * SS)], fill=seam, width=SS)
            dr.line([(96 * SS, 16 * SS), (32 * SS, 48 * SS)], fill=seam, width=SS)
            x, y = rnd.uniform(40, 80), rnd.uniform(20, 40)
            dr.line([(x * SS, y * SS), ((x + 6) * SS, (y + 2) * SS), ((x + 9) * SS, (y + 1) * SS)], fill=seam, width=SS)
        else:
            _speckle(dr, rnd, 40, [shade(base, 0.9) + (255,), shade(base, 1.08) + (255,)], 0.5, 1.1)
            if name == "road_x":
                a, b = (32, 16), (96, 48)
            else:
                a, b = (96, 16), (32, 48)
            for k in range(3):
                t0, t1 = (k + 0.2) / 3, (k + 0.65) / 3
                p0 = (a[0] + (b[0] - a[0]) * t0, a[1] + (b[1] - a[1]) * t0)
                p1 = (a[0] + (b[0] - a[0]) * t1, a[1] + (b[1] - a[1]) * t1)
                dr.line([(p0[0] * SS, p0[1] * SS), (p1[0] * SS, p1[1] * SS)], fill=(236, 214, 120, 255), width=2 * SS)
        # slight edge highlight top left / darkening bottom right -> tiles stay readable
        dr.line([_diamond()[3], _diamond()[0]], fill=(255, 255, 255, 34), width=SS)
        dr.line([_diamond()[1], _diamond()[2]], fill=(0, 0, 0, 34), width=SS)
    else:
        fill, line, width = {
            "grid": (None, (255, 255, 255, 110), 1),
            "valid": ((80, 220, 90, 80), (80, 230, 100, 230), 2),
            "invalid": ((230, 60, 50, 90), (240, 70, 60, 230), 2),
            "select": ((255, 220, 60, 40), (255, 220, 60, 255), 2),
        }[name]
        d = _diamond(inset=1.0)
        if fill:
            dr.polygon(d, fill=fill)
        dr.line(d + [d[0]], fill=line, width=width * SS, joint="curve")
    return ss_finish(_clip_to_diamond(im))


TILES = [("select", 1), ("valid", 1)]


# ================================================================ EFFECTS
def _clouds(shape, seed, cells=((26, 0.5), (13, 0.28), (6, 0.15), (3, 0.07)), shift=0.0):
    """Smooth noise between 0 and 1 that rises with [shift]."""
    h, w = shape
    out = np.zeros(shape)
    for i, (c, k) in enumerate(cells):
        rnd = np.random.default_rng(seed + i)
        d = int(shift * (1 + 0.35 * i))
        g = ndimage.zoom(rnd.random(((h + 160) // c + 4, w // c + 4)), c, order=3)
        out += k * g[d:d + h, :w]
    return np.clip(out, 0, 1)


def explosion_frames():
    """A ball of fire that turns into smoke. Computed, not drawn: density and heat from noise, lit from the front left like everything else."""
    W, H, gx, gy, k = 96, 96, 48, 72, 2                                   # (gx, gy) = ground point, k = pixels per unit
    yy, xx = np.mgrid[0:H * k, 0:W * k] / k
    specs = [(9, 64, 1.0, 0.0), (18, 57, 1.0, 0.25), (24, 50, 0.8, 0.6), (27, 44, 0.45, 0.9), (29, 38, 0.18, 0.85), (30, 33, 0.05, 0.55)]
    frames = []
    for i, (r, cy, heat, smoke) in enumerate(specs):
        n = _clouds(xx.shape, 11, shift=i * 9)
        fine = _clouds(xx.shape, 31, ((9, 0.6), (4, 0.4)), shift=i * 14)
        d = np.hypot((xx - gx) * 1.02, (yy - cy) * (1.0 if i < 3 else 1.12)) / r
        dens = np.clip((1.12 - d + (n - 0.5) * 1.25) * 2.6, 0, 1)
        core = np.clip((1.0 - d * 1.05 + (fine - 0.5) * 1.1) * 1.7, 0, 1) * heat
        gradient = np.gradient(ndimage.gaussian_filter(dens * n, 3))
        light = np.clip(0.62 + (gradient[1] * 0.7 - gradient[0] * 0.7) * 13, 0.25, 1.15)
        gray = np.array([98, 90, 84]) * (0.55 + 0.75 * n)[..., None] * light[..., None]
        t1 = np.clip(core * 1.5, 0, 1)[..., None]
        fire = np.array([150, 34, 8]) * (1 - t1) + np.array([255, 150, 42]) * t1
        t2 = np.clip(core * 2.2 - 1.05, 0, 1)[..., None]
        fire = fire * (1 - t2) + np.array([255, 240, 190]) * t2
        f = np.clip(core * 2.4, 0, 1)
        a = np.clip(dens * max(smoke, heat * 0.55), 0, 1)
        a = np.maximum(a, f)
        rgb = gray * (1 - f[..., None]) + fire * f[..., None]
        glow = np.exp(-(d / 1.15) ** 2 * 1.6) * heat * 0.55
        rest = np.clip(1 - a, 0, 1) * glow
        alpha = a + rest
        rgb = (rgb * a[..., None] + np.array([255, 178, 90]) * rest[..., None]) / np.maximum(alpha, 1e-6)[..., None]
        if i:                                                             # scorched ground
            s = np.clip(1.15 - np.hypot((xx - gx) / 25, (yy - gy) / 10) + (fine - 0.5) * 0.7, 0, 1) * min(0.55, 0.2 + 0.1 * i)
            under = s * (1 - alpha)
            total = alpha + under
            rgb = (rgb * alpha[..., None] + np.array([24, 20, 17]) * under[..., None]) / np.maximum(total, 1e-6)[..., None]
            alpha = total
        rnd = random.Random(5)
        im = Image.fromarray(np.dstack([np.clip(rgb, 0, 255), np.clip(alpha, 0, 1) * 255]).astype(np.uint8), "RGBA")
        if 1 <= i <= 4:                                                   # splinters
            dr = ImageDraw.Draw(im)
            for _ in range(16):
                q, v = rnd.uniform(-math.pi * 0.95, -math.pi * 0.05), rnd.uniform(0.75, 1.5)
                t = i * 0.8
                x, y = gx + math.cos(q) * v * 13 * t, 66 + math.sin(q) * v * 16 * t + 3.2 * t * t
                s = rnd.uniform(0.5, 1.2)
                if y < gy:
                    dr.ellipse([(x - s) * k, (y - s) * k, (x + s) * k, (y + s) * k], fill=(255, 190, 90, 255) if i < 3 and rnd.random() < 0.6 else (44, 36, 30, 255))
        frames.append(im.resize((W, H), Image.LANCZOS))
    return frames, W, H, gx, H - gy


FX = [("explosion", 0.07, False)]


# ================================================================ RUINBORN ADDITIONS
# Sprites added for Ruinborn in the style of the base set: wall, vehicle factory, shooting range, rally point,
# alliance center, map objects (nest, resource fields), shooters and icons for items, UI and heroes.

def building_factory(frame, frames):
    """Vehicle factory: workshop hall with sawtooth roof, large gate and a jeep in front."""
    sc = Scene()
    plate(sc, 2, P["concrete"])
    wall = P["steel_wall"]
    sc.box(t(.15), t(.2), 3, t(1.45), t(1.8), 44, wall)
    for k in range(4):
        y0 = t(.2 + k * .4)
        sc.gable(t(.12), y0, t(1.48), y0 + t(.4), 44, 14, P["metal"], wall, ridge="x")
        sc.decal_y(y0 + t(.2), t(.3), t(1.3), 50, 55, P["glass"], off=1.0)
    sc.decal_x(t(1.45), t(.5), t(1.3), 3, 36, P["metal_dk"])
    for k in range(6):
        sc.decal_x(t(1.45), t(.5), t(1.3), 6 + 5 * k, 7.2 + 5 * k, P["metal"], off=1.0)
    sc.box(t(1.46), t(.45), 36, t(1.52), t(1.35), 40, P["yellow"])
    with sc.push(T(t(1.72), t(1.45), 3) @ S(0.62)):
        jeep(sc, 0, 0, "idle", 1)
    barrel(sc, t(1.75), t(.3))
    crate(sc, t(1.6), t(.55), 3, t(1.85), t(.8), 14)
    return sc


def building_rally_point(frame, frames):
    """Rally point: parade ground with flagpole, tents and crates. Animated flag."""
    sc = Scene()
    plate(sc, 2, P["concrete"])
    sc.box(t(.55), t(.55), 3, t(1.45), t(1.45), 5, P["sand_dk"], ground=True, casts=False)
    for k in range(4):
        a = t(.55 + k * .22)
        sc.box(a, t(.55), 5, a + 2, t(1.45), 5.4, P["white"], ground=True, casts=False)
    # Tents
    for (x0, y0) in ((.15, .15), (.15, 1.2)):
        sc.gable(t(x0), t(y0), t(x0 + .55), t(y0 + .6), 3, 26, P["olive"], P["olive_dk"], ridge="x")
    sc.gable(t(1.2), t(.15), t(1.8), t(.7), 3, 26, P["olive"], P["olive_dk"], ridge="y")
    crate(sc, t(1.5), t(1.45), 3, t(1.75), t(1.7), 14)
    crate(sc, t(1.55), t(1.5), 14, t(1.7), t(1.65), 24)
    flag(sc, t(1.0), t(1.0), 5, 92, P["red"], frame, frames, length=30, height=18)
    return sc


def building_alliance_center(frame, frames):
    """Alliance center: radio station with dome, antenna mast and blue alliance flags."""
    sc = Scene()
    plate(sc, 2, P["concrete_lt"])
    wall = (196, 186, 160)
    sc.box(t(.25), t(.25), 3, t(1.5), t(1.75), 44, wall)
    sc.box(t(.22), t(.22), 44, t(1.53), t(1.78), 48, P["roof_dk"])
    for yc in (.55, .95, 1.35):
        sc.decal_x(t(1.5), t(yc) - 7, t(yc) + 7, 24, 36, P["window"])
    sc.decal_x(t(1.5), t(.8), t(1.1), 3, 22, P["door"])
    sc.decal_x(t(1.5), t(.7), t(1.2), 38, 42, P["blue"], emissive=True)
    sc.prism(t(.8), t(1.2), 48, 54, t(.3), wall, n=14)
    sc.dome(t(.8), t(1.2), 54, t(.3), P["metal_lt"], n=14, rings=4)
    ax, ay = t(.55), t(.5)
    sc.beam((ax, ay, 48), (ax, ay, 118), 2.2, 2.2, P["metal_dk"])
    for z in (70, 88, 104):
        sc.beam((ax - 8, ay, z), (ax + 8, ay, z), 1.2, 1.2, P["metal_dk"])
    sc.box(ax - 1.8, ay - 1.8, 118, ax + 1.8, ay + 1.8, 121, P["red"], emissive=True)
    flag(sc, t(1.75), t(.3), 3, 60, P["blue"], frame, frames, length=20, height=12)
    flag(sc, t(1.75), t(1.7), 3, 60, P["blue"], (frame + 1) % max(frames, 1), frames, length=20, height=12)
    return sc
