"""
Zombies of the map from the second stage on (E-123) and the map boss (E-124). They are built from the same boxes as the people in models.py and
use their poses.
"""
import math

from iso3d import T, S, Rz, Rx, Ry, fwd, shade

BONE = (222, 212, 186)
BLOOD = (140, 44, 38)
METAL = (120, 124, 130)
METAL_DK = (74, 78, 86)

# Looks: size, colors, width of the body and what the figure has. The weakest stage is the "zombie" of models.py.
LOOKS = {
    "biter": dict(scale=1.14, skin=(126, 156, 98), shirt=(134, 60, 50), pants=(58, 54, 60), eye=(255, 196, 40), wide=1.08, feat=("jaw", "gore", "ribs")),
    "armored": dict(scale=1.28, skin=(116, 140, 104), shirt=(74, 84, 66), pants=(66, 72, 56), eye=(255, 90, 30), wide=1.18, feat=("helmet", "vest", "pads")),
    "basher": dict(scale=1.50, skin=(170, 160, 132), shirt=(92, 62, 50), pants=(58, 50, 48), eye=(255, 60, 30), wide=1.42, feat=("belly", "jaw", "club", "chain")),
    "mutant": dict(scale=1.74, skin=(168, 92, 88), shirt=(96, 50, 56), pants=(50, 44, 52), eye=(255, 226, 70), wide=1.45, feat=("spikes", "bigarm", "jaw", "claws", "gore")),
    "nightmare": dict(scale=2.00, skin=(66, 60, 76), shirt=(48, 42, 56), pants=(38, 34, 44), eye=(255, 70, 30), wide=1.55, feat=("spikes", "horns", "cracks", "claws", "jaw", "bigarm")),
    "boss": dict(scale=4.1, skin=(94, 104, 74), shirt=(72, 58, 52), pants=(48, 42, 42), eye=(255, 210, 60), wide=1.75,
                 feat=("spikes", "horns", "cracks", "claws", "jaw", "bigarm", "belly", "plates", "chain", "crown")),
}
GLOW = (255, 120, 30)


def figure(sc, name, pose):
    """Draws one figure into the scene, [pose] comes from `models.human_frames`."""
    c = LOOKS[name]
    g, f, w = pose.get, c["feat"], c["wide"]
    skin, shirt = c["skin"], c["shirt"]
    root = Rz(g("yaw", 0)) @ T(0, 0, g("bob", 0))
    hy = 5 * w; hx = 2.8 * (1 + (w - 1) * 0.9)
    with sc.push(root):
        for side, ang in ((+1, g("legL", 6)), (-1, g("legR", -5))):
            with sc.push(T(0, side * 2.6 * w, 14) @ fwd(ang)):
                lw = 2.0 * (1 + (w - 1) * 0.8)
                sc.box(-2.3, -lw, -11, 2.3, lw, 0, c["pants"])
                sc.box(-2.6, -lw - .3, -14, 3.6, lw + .3, -11, (46, 40, 38))
        with sc.push(T(0, 0, 14) @ Ry(g("lean", 9)) @ Rx(g("roll", 0))):
            sc.box(-hx, -hy, 0, hx, hy, 13, shirt)
            sc.box(-hx - .1, -hy - .1, 0, hx + .1, hy + .1, 2, shade(shirt, 0.7))
            if "belly" in f:
                sc.sphere(hx * 0.7, 0, 5.0, 5.6 * w * 0.72, skin, n=12, rings=7)
                sc.box(-hx - .3, -hy - .3, 1.0, hx + .3, hy + .3, 2.8, (60, 46, 38))
            elif "cracks" not in f:
                sc.decal_x(hx, -4, -1, 3, 7, (150, 60, 50))
            if "ribs" in f:
                sc.decal_x(hx, 0.6, 4.2, 4.2, 10.4, (96, 34, 32))
                for z in (5.0, 7.0, 9.0):
                    sc.decal_x(hx, 0.9, 3.9, z, z + 0.9, BONE, off=0.7)
            if "vest" in f:
                sc.box(-hx - 1, -hy + .4, 3, hx + 1, hy - .4, 12.6, (58, 66, 54), top=(76, 86, 70))
                for y in (-3.8, -0.9, 2.0):
                    sc.box(hx + 1, y, 4, hx + 2.1, y + 2.1, 7.4, (88, 82, 60))
            if "pads" in f or "plates" in f:
                for s in (-1, 1):
                    sc.box(-3.6, s * hy - 2.4, 11, 3.6, s * hy + 2.4, 14.6, METAL_DK, top=METAL)
            if "plates" in f:
                sc.box(hx, -hy * .72, 8.6, hx + 1.4, hy * .72, 13, METAL_DK, top=METAL)
                for y in (-hy * .5, 0, hy * .5):
                    sc.box(hx + 1.4, y - .5, 10.2, hx + 2.1, y + .5, 11.2, (176, 176, 170))
            if "chain" in f:
                n = 9
                for i in range(n):
                    t = i / (n - 1); y = -hy + 2 * hy * t; z = 12.2 - 9.5 * t
                    x = hx + 0.8 + (3.4 * math.sin(math.pi * t) if "belly" in f else 0)
                    sc.box(x - .5, y - .8, z - .9, x + .9, y + .8, z + .9, METAL if i % 2 else (90, 92, 98))
            if "spikes" in f:
                for i, (z, r) in enumerate(((3.5, 1.3), (7.5, 1.7), (11.5, 2.0))):
                    for y in ((-hy * .55, hy * .55) if i != 1 else (0, -hy * .85, hy * .85)):
                        with sc.push(T(-hx + .4, y, z) @ Ry(-62)):
                            sc.cone(0, 0, 0, 6.5 + i * 1.4, r, BONE, n=6)
                for s in (-1, 1):
                    with sc.push(T(0, s * hy * .82, 12.4) @ Rx(-s * 24)):
                        sc.cone(0, 0, 0, 7, 1.7, BONE, n=6)
            if "cracks" in f and "belly" in f:
                # A glowing core breaks through the belly.
                sc.sphere(hx * 0.7 + 3.0, 0, 5.4, 5.6 * w * 0.45, (74, 40, 30), n=9, rings=6)
                sc.sphere(hx * 0.7 + 4.4, 0, 5.8, 5.6 * w * 0.36, GLOW, n=9, rings=6, emissive=True)
                sc.sphere(hx * 0.7 + 5.8, 0, 6.2, 5.6 * w * 0.22, (255, 214, 110), n=9, rings=6, emissive=True)
            elif "cracks" in f:
                # A jagged crack from the shoulder to the hip with two branches.
                line = [(-3.9, 11.6), (-1.6, 9.0), (-2.4, 7.4), (0.6, 5.6), (-0.2, 4.0), (2.8, 2.4)]
                for pts in (line, [(-1.6, 9.0), (1.2, 9.8), (2.6, 11.6)], [(0.6, 5.6), (3.4, 6.6), (4.4, 8.6)]):
                    for (y1, z1), (y2, z2) in zip(pts, pts[1:]):
                        ln = math.hypot(y2 - y1, z2 - z1); ny, nz = -(z2 - z1) / ln * .42, (y2 - y1) / ln * .42
                        k = w * .8
                        sc.poly([(hx + .5, (y1 - ny) * k, z1 - nz), (hx + .5, (y2 - ny) * k, z2 - nz), (hx + .5, (y2 + ny) * k, z2 + nz), (hx + .5, (y1 + ny) * k, z1 + nz)],
                                GLOW, inside=(hx - 1, 0, 6), casts=False, emissive=True)
            hs = 1.0 if w < 1.3 else 1.12
            with sc.push(T(0.6 if w > 1.3 else 0, 0, 13.4) @ Rx(g("head_roll", 12)) @ Ry(g("head_pitch", 0)) @ S(hs)):
                sc.box(-3.2, -3.2, 0, 3.2, 3.2, 6.5, skin)
                for a, b in ((-2.4, -0.8), (0.8, 2.4)):
                    sc.decal_x(3.2, a, b, 3.4, 4.8, c["eye"], off=0.3, emissive=True)
                if "jaw" in f:
                    sc.decal_x(3.2, -2.5, 2.5, 0.5, 2.4, (54, 20, 22), off=0.3)
                    for y in (-2.2, -0.9, 0.4, 1.7):
                        sc.decal_x(3.2, y, y + .7, 1.4, 2.5, BONE, off=0.5)
                    sc.box(2.4, -2.9, -1.2, 4.2, 2.9, 0.5, shade(skin, 0.9))
                if "helmet" in f:
                    sc.box(-4, -4, 4.9, 4, 4, 8.6, (78, 88, 62), top=(96, 108, 76))
                    sc.box(-4.5, -4.5, 4.9, 4.6, 4.5, 5.7, (64, 72, 52))
                    sc.decal_x(4, 0.4, 2.8, 6.0, 7.8, (50, 40, 36), off=.3)
                elif "horns" in f:
                    for s in (-1, 1):
                        with sc.push(T(0, s * 2.6, 5.4) @ Rx(-s * 48) @ Ry(18)):
                            sc.cone(0, 0, 0, 7.5, 1.7, BONE, n=7)
                    sc.box(-3.3, -3.3, 5.6, 3.5, 3.3, 7.1, shade(skin, 0.75))
                elif c["scale"] < 1.05:
                    sc.box(-3.3, -3.3, 6.5, 2.0, 3.3, 7.4, (58, 50, 44))
                else:
                    sc.box(-3.3, -3.3, 6.4, 0.4, 1.0, 7.2, (48, 40, 38))
                if "crown" in f:
                    for u, v in ((3.2, -2.6), (3.2, 0), (3.2, 2.6), (0, 3.2), (0, -3.2)):
                        with sc.push(T(u, v, 6.8)):
                            sc.cone(0, 0, 0, 3.4, 0.9, METAL, n=5)
                if "gore" in f:
                    sc.decal_x(3.2, -1.4, 1.6, -0.2, 1.0, BLOOD, off=0.7)
            for side, ang, ab in ((+1, g("armL", 78), 4), (-1, g("armR", 66), 4)):
                big = "bigarm" in f and side == -1
                k = 1.75 if big else 1 + (w - 1) * .7
                L = 1.28 if big else 1.0 + (w - 1) * .25
                with sc.push(T(0, side * (hy + 1.6 * k), 12.5) @ fwd(ang * (.62 if big else 1)) @ Rx(side * ab)):
                    sl = skin if c["scale"] < 1.3 or big else shirt
                    sc.box(-1.6 * k, -1.6 * k, -6 * L, 1.6 * k, 1.6 * k, .8, sl)
                    sc.box(-1.5 * k, -1.5 * k, -12.5 * L, 1.5 * k, 1.5 * k, -6 * L, skin)
                    if big and "cracks" in f:
                        for z in (-4, -8, -11):
                            sc.decal_x(1.6 * k, -1.8, 1.6, z * L, z * L + 1.0, GLOW, off=.4, emissive=True)
                            sc.decal_y(-1.6 * k - 1.0, -1.8, 1.6, z * L, z * L + 1.0, GLOW, off=.4, emissive=True)
                    if "claws" in f:
                        for y in (-1.0, 0, 1.0):
                            with sc.push(T(0.4, y * k, -12.3 * L) @ Ry(180)):
                                sc.cone(0, 0, 0, 4.4 * max(1, k * .75), .7 * k, BONE, n=5)
                    if "club" in f and side == -1:
                        sc.beam((-2, 0, -11.8), (13, 0, -11.8), 2.2, 2.2, (110, 78, 50))
                        sc.box(8.5, -2.4, -14.2, 16, 2.4, -9.4, (128, 92, 60))
                        for x in (10, 13):
                            sc.beam((x, -3.8, -11.8), (x, 3.8, -11.8), .7, .7, (190, 190, 186))
                            sc.beam((x, 0, -15.8), (x, 0, -7.8), .7, .7, (190, 190, 186))


def skull(sc, pole=True):
    """Trophy beside the base of whoever beat the last boss: its skull with horns and crown on a pole. As an icon it has none."""
    if pole:
        sc.prism(0, 0, 0, 26, 1.8, (108, 76, 50), n=6)
        sc.box(-1.4, -9, 20, 1.4, 9, 22.4, (128, 92, 60))
    with sc.push(T(0, 0, 25) @ Rz(45) @ S(1.55)):
        sc.box(-4.2, -4.2, 2, 4.2, 4.2, 10, BONE)
        sc.box(1.0, -2.9, -0.6, 4.6, 2.9, 2, shade(BONE, 0.88))
        for a, b in ((-3.2, -0.9), (0.9, 3.2)):
            sc.decal_x(4.2, a, b, 4.4, 7.4, (40, 22, 20))
            sc.decal_x(4.2, a + 0.6, b - 0.6, 5.0, 6.6, GLOW, off=0.7, emissive=True)
        sc.decal_x(4.2, -0.6, 0.6, 2.9, 4.1, (60, 40, 34))
        for y in (-2.4, -1.1, 0.2, 1.5):
            sc.decal_x(4.6, y, y + 0.8, 0.2, 1.7, (70, 50, 42), off=0.3)
        for s in (-1, 1):
            with sc.push(T(0, s * 3.6, 8) @ Rx(-s * 52) @ Ry(12)):
                sc.cone(0, 0, 0, 10, 1.9, shade(BONE, 0.94), n=7)
        for u, v in ((3.2, -2.6), (3.2, 0), (3.2, 2.6), (0, 3.4), (0, -3.4)):
            with sc.push(T(u, v, 9.6)):
                sc.cone(0, 0, 0, 3.8, 1.0, METAL, n=5)
