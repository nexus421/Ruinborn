"""
Soft and moving things that are computed or tiny: puffs of smoke, fire, stains, crows and the rotor of a wind turbine. Smoke and fire are white or in
their own colors and get their place, size and density from the client (Puffs.kt).
"""
import math

import numpy as np
from PIL import Image
from scipy import ndimage

from iso3d import Ry, Rx, Rz, S, Scene, T, of

PUFFS, FIRES, STAINS, WINGS, ROTORS = 4, 10, 3, 4, 12


def _noise(rng, h, w, cell):
    """Smooth noise from 0 to 1. The lower edge fits to the upper one and the right one to the left one."""
    rows, cols = max(2, round(h / cell)), max(2, round(w / cell))
    y, x = np.mgrid[0:h, 0:w]
    return np.clip(ndimage.map_coordinates(rng.random((rows, cols)), [y * rows / h, x * cols / w], order=3, mode="grid-wrap"), 0, 1)


def _fbm(rng, h, w, cells):
    total = sum(k for _, k in cells)
    return sum(_noise(rng, h, w, c) * k for c, k in cells) / total


def puff(i, size=72):
    """A white ball of smoke, a little brighter where the sun comes from."""
    rng = np.random.default_rng(40 + i)
    y, x = np.mgrid[0:size, 0:size]
    c = (size - 1) / 2
    n = _fbm(rng, size, size, ((22, 0.5), (11, 0.32), (5, 0.18)))
    d = np.hypot((x - c) / c, (y - c) / c) + (n - 0.5) * 0.95
    a = np.clip((0.86 - d) / 0.62, 0, 1)
    a = a * a * (3 - 2 * a)
    a *= np.clip((1 - np.hypot((x - c) / c, (y - c) / c)) / 0.16, 0, 1)            # never up to the edge of the picture
    lit = 0.80 + 0.26 * (n - 0.5) + 0.13 * ((c - x) / c * 0.55 + (c - y) / c * 0.8)
    g = np.clip(lit, 0.45, 1) * 255
    return Image.fromarray(np.dstack([g, g, g, a * 235]).round().astype(np.uint8), "RGBA")


TONGUES = ((-0.74, 0.34, 0.13), (-0.38, 0.66, 0.16), (0.02, 1.0, 0.17), (0.34, 0.76, 0.15), (0.70, 0.42, 0.12))      # place, height and breadth


def fire(frame, w=84, h=124, sparks=420):
    """One moment of a fire: hot gas rises in a few tongues, gets thinner and cools down. After the last picture it starts again without a seam."""
    rng = np.random.default_rng(23)
    y, x = np.mgrid[0:h, 0:w].astype(float)
    heat = np.zeros((h, w))
    foot, high = h - 13, h - 22
    now = frame / FIRES
    for i in range(sparks):
        place, tall, broad = TONGUES[i % len(TONGUES)]
        x0, phase, size, wild = np.clip(rng.normal(0, 1), -2, 2), rng.random(), rng.random(), rng.random()
        t = (now + phase) % 1
        tall *= 0.62 + 0.38 * wild
        # The whole tongue leans to and fro, its tip more than its foot.
        lean = 7 * t * math.sin(2 * math.pi * (now + place)) + 3.5 * t * math.sin(2 * math.pi * (2 * now + 3 * place) + 5 * t)
        cx = w / 2 + (place * (1 - 0.42 * t) + x0 * broad * (1 - 0.8 * t)) * w * 0.40 + lean
        cy = foot - high * tall * t ** 0.92 + 3 * abs(place) * -1
        r = (6.6 - 4.6 * t) * (0.7 + 0.6 * size)
        d2 = ((x - cx) / r) ** 2 + ((y - cy) / (r * 1.9)) ** 2
        heat += np.exp(-d2 * 1.6) * (1 - t) ** 0.8 * min(1.0, t / 0.16) * 0.19
    # Streaks that run upwards break up the bright middle.
    H = 200
    run = _fbm(rng, H, w, ((11, 0.6), (5, 0.4)))
    streaks = run[((y * 0.55 + H * now) % H).astype(int), x.astype(int)]
    heat = 1 - np.exp(-heat * (0.35 + 1.5 * np.clip(streaks, 0.1, 0.9)))
    # Thin gas is nearly clear: only the dense parts shine, the edge has no outline.
    a = np.clip((heat - 0.05) / 0.62, 0, 1) ** 1.1
    k = np.clip((heat - 0.08) / 0.92, 0, 1) ** 1.9
    ramp = np.array([(186, 62, 16), (226, 92, 20), (246, 128, 30), (254, 172, 58), (255, 214, 118)], float)
    at = k * (len(ramp) - 1)
    lo = np.clip(at.astype(int), 0, len(ramp) - 2)
    f = (at - lo)[..., None]
    rgb = ramp[lo] * (1 - f) + ramp[lo + 1] * f
    a *= np.clip((h - 1 - y) / 9, 0, 1) * np.clip(np.minimum(x, w - 1 - x) / 4, 0, 1) * np.clip(y / 4, 0, 1)
    return Image.fromarray(np.dstack([rgb, a * 250]).round().astype(np.uint8), "RGBA")


def stain(i, w=112, h=60):
    """A dark puddle on the ground with a few drops around it."""
    rng = np.random.default_rng(70 + i)
    y, x = np.mgrid[0:h, 0:w]
    u, v = (x - w / 2) / (w / 2), (y - h / 2) / (h / 2)
    n = _fbm(rng, h, w, ((20, 0.5), (10, 0.3), (5, 0.2)))
    d = np.hypot(u * 1.35, v * 1.35) + (n - 0.5) * 0.9
    a = np.clip((0.72 - d) / 0.20, 0, 1)
    for _ in range(26):                                                               # small drops, most of them close to it
        r, t, s = 0.42 + 0.48 * rng.random() ** 1.6, rng.uniform(0, 6.28), 0.012 + 0.035 * rng.random() ** 2.5
        along, across = (u - math.cos(t) * r) * math.cos(t) + (v - math.sin(t) * r) * math.sin(t), (v - math.sin(t) * r) * math.cos(t) - (u - math.cos(t) * r) * math.sin(t)
        a = np.maximum(a, np.clip((s - np.hypot(along * 0.55, across)) / 0.02, 0, 1) * 0.8)
    a *= np.clip((1 - np.hypot(u, v)) / 0.08, 0, 1)
    shade = 0.72 + 0.5 * n + 0.10 * np.clip((d - 0.45) / 0.3, 0, 1)
    rgb = np.array((58, 15, 12), float)[None, None] * shade[..., None]
    return Image.fromarray(np.dstack([np.clip(rgb, 0, 255), a * 205]).round().astype(np.uint8), "RGBA")


FEATHERS = of((34, 34, 40), "cloth")
BEAK = of((26, 25, 26), "polish")


def crow(yaw, wing=None):
    """A crow in the air, [wing] = angle of its wings, or sitting on the ground without one."""
    sc = Scene()
    with sc.push(Rz(yaw) @ S(1.05)):
        flying = wing is not None
        M = T(0, 0, 0) if flying else T(0, 0, 4.6) @ Ry(-24)
        with sc.push(M):
            body = [((-4.2, 0, 0), 0.9, (2.6, 0, 0.5), 1.75), ((2.6, 0, 0.5), 1.6, (5.0, 0, 1.7), 1.25), ((-4.0, 0, 0), 0.7, (-6.0, 0, 0), 0.5)]
            if not flying:                                   # the wings lie on the back
                body += [((1.6, s * 1.4, 0.9), 0.8, (-6.6, s * 0.9, 0.5), 0.5) for s in (-1, 1)]
            sc.body([(a, ra, b, rb, FEATHERS, 0.0) for a, ra, b, rb in body], 0.7, 0.30, 0.4)
            sc.poly([(-4.2, -0.7, 0.2), (-9.0, -1.7, -0.1), (-9.4, 0, 0), (-9.0, 1.7, -0.1), (-4.2, 0.7, 0.2)], FEATHERS, two_sided=True)      # tail
            with sc.push(T(5.7, 0, 1.75) @ Ry(100)):
                sc.cone(0, 0, 0, 2.6, 0.5, BEAK)
            if flying:
                for s in (-1, 1):                            # an inner and an outer half that lags behind
                    a, b = math.radians(wing), math.radians(wing * 0.45 - 14)
                    p = [(2.2, s * 1.0, 0.7), (-2.6, s * 1.0, 0.7)]
                    y1, z1 = s * (1.0 + 5.4 * math.cos(a)), 0.7 + 5.4 * math.sin(a)
                    y2, z2 = y1 + s * 6.2 * math.cos(b), z1 + 6.2 * math.sin(b)
                    sc.poly([p[0], (2.9, y1, z1), (-2.6, y1, z1), p[1]], FEATHERS, two_sided=True)
                    sc.poly([(2.9, y1, z1), (0.6, y2, z2), (-2.4, y2 - s * 0.6, z2), (-2.6, y1, z1)], FEATHERS, two_sided=True)
        if not flying:
            for s in (-0.8, 0.8):
                sc.beam((0.2, s, 0), (0.4, s, 3.4), 0.35, 0.35, BEAK)
    return sc


def wings(i):
    """Angle of the wings in picture [i] of [WINGS]: up, half way down, down, half way up. In the second one they are spread out."""
    return (46, 8, -34, 2)[i]


def rotor(x, y, h, turn, k):
    """Only the blades of `parts.wind_turbine`, everything else of the place is another picture."""
    sc = Scene()
    c = of((206, 210, 212), "panel", 60, 60)
    sc.prism(x + 5 * k, y, h - 0.4 * k, h + 2.4 * k, 1.6 * k, c)
    for i in range(3):
        a = math.radians(turn + 120 * i)
        sc.beam((x + 5 * k, y, h + 1), (x + 5 * k, y + math.cos(a) * 26 * k, h + 1 + math.sin(a) * 26 * k), 1.0, 2.6 * k, c)
    return sc
