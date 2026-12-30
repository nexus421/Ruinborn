"""
Seamless pictures of real ground: meadow, dry grass, earth, gravel, asphalt and concrete, seen by the camera of the game with one pixel per unit.
They are saved relative to their mean color (128 = no change), `Surface` in the Kotlin tools lays them over the painted landscape.
"""
import math
import sys
from concurrent.futures import ThreadPoolExecutor

import numpy as np
from PIL import Image
from scipy import ndimage

from iso3d import MESHES, Scene, linear, of, render

W, H, SEAM = 1024, 512, 96


def _noise(shape, cell, seed):
    rnd = np.random.default_rng(seed)
    h, w = shape
    g = ndimage.zoom(rnd.random((h // cell + 4, w // cell + 4)), cell, order=3)
    return g[:h, :w]


def _scatter(sc, kind, n, size, color, height=None, seed=1, spread=0.25, clump=0.0, variants=1000):
    """[n] things on the visible part of the ground. clump: 0 = everywhere, 1 = only in patches."""
    rnd = np.random.default_rng(seed)
    w, h = W + SEAM + 60, H + SEAM + 60
    sx, sy = rnd.uniform(-w / 2, w / 2, n), rnd.uniform(-h / 2, h / 2, n)
    if clump:
        f = _noise((h + 8, w + 8), 60, seed + 5) * 0.65 + _noise((h + 8, w + 8), 22, seed + 6) * 0.35
        v = f[(sy + h / 2).astype(int), (sx + w / 2).astype(int)]
        keep = v + rnd.uniform(-0.08, 0.08, n) > 0.28 + 0.36 * clump
        sx, sy = sx[keep], sy[keep]
        n = len(sx)
    c = math.sqrt(0.5)
    x, y = sx * c + sy / c / 1.0, -sx * c + sy / c / 1.0          # screen -> ground: (x-y)c = sx, (x+y)c/2 = sy
    a, k = rnd.uniform(0, 2 * math.pi, n), size * rnd.uniform(1 - spread, 1 + spread, n)
    z = (height or size) * rnd.uniform(1 - spread, 1 + spread, n)
    o = np.zeros(n)
    lin = np.tile(linear(color), (n, 1)) * rnd.uniform(0.82, 1.18, (n, 1))
    sc.many.append(np.c_[np.full(n, MESHES[kind]), rnd.integers(0, variants, n), np.cos(a) * k, -np.sin(a) * k, o, np.sin(a) * k, np.cos(a) * k, o, o, o, z, x, y, o,
                         lin, rnd.random(n)])


def _floor(sc, color):
    r = 1500
    sc.poly([(-r, -r, 0), (r, -r, 0), (r, r, 0), (-r, r, 0)], color, inside=(0, 0, -5), seed=0.37)


def grass(sc):
    _floor(sc, of((92, 84, 56), "dirt"))
    _scatter(sc, "grass", 42_000, 6.4, (98, 114, 60), 3.6, 1, 0.35)
    _scatter(sc, "grass", 9_000, 6.0, (128, 126, 70), 4.4, 2, 0.35, clump=0.7)
    _scatter(sc, "crop", 3_000, 2.3, (86, 112, 54), 2.0, 3, 0.35, clump=0.6)
    _scatter(sc, "rock", 900, 0.9, (132, 128, 118), 0.8, 4, 0.5)


def dry(sc):
    _floor(sc, of((120, 102, 72), "dirt"))
    _scatter(sc, "grass", 22_000, 6.2, (134, 122, 76), 3.6, 11, 0.4, clump=0.12)
    _scatter(sc, "grass", 4_500, 6.0, (110, 112, 64), 3.4, 12, 0.4, clump=0.7)
    _scatter(sc, "rock", 5_000, 0.9, (134, 126, 112), 0.8, 13, 0.6)


def earth(sc):
    _floor(sc, of((136, 116, 86), "dirt"))
    _scatter(sc, "rock", 8_000, 0.65, (140, 128, 108), 0.55, 21, 0.6)
    _scatter(sc, "rock", 1_300, 1.7, (136, 128, 114), 1.3, 22, 0.6, clump=0.4)
    _scatter(sc, "grass", 2_600, 3.0, (122, 116, 72), 2.4, 23, 0.4, clump=0.75)


def gravel(sc):
    _floor(sc, of((132, 122, 102), "dirt"))
    _scatter(sc, "rock", 95_000, 1.35, (150, 142, 126), 1.0, 31, 0.5)
    _scatter(sc, "rock", 4_000, 2.3, (142, 136, 124), 1.6, 32, 0.4)


def asphalt(sc):
    _floor(sc, of((92, 92, 94), "tarmac"))
    _scatter(sc, "rock", 2_600, 0.7, (130, 126, 118), 0.5, 41, 0.6, clump=0.5)
    _scatter(sc, "grass", 500, 2.4, (112, 116, 70), 2.2, 42, 0.4, clump=0.9)


def concrete(sc):
    _floor(sc, of((158, 154, 145), "pavement"))
    _scatter(sc, "rock", 1_600, 0.7, (150, 144, 132), 0.5, 51, 0.6, clump=0.5)


def dead(sc):
    """Barren land: cracked earth with stones, splinters and a few dry blades."""
    _floor(sc, of((112, 98, 82), "cracked"))
    _scatter(sc, "rock", 11_000, 0.8, (120, 110, 98), 0.7, 61, 0.6)
    _scatter(sc, "rock", 2_600, 2.0, (118, 110, 102), 1.5, 62, 0.6, clump=0.4)
    _scatter(sc, "rubble", 700, 2.6, (124, 116, 106), 1.6, 63, 0.5, clump=0.5)
    _scatter(sc, "grass", 3_000, 4.0, (120, 106, 74), 3.2, 64, 0.4, clump=0.8)


ALL = dict(grass=grass, dry=dry, earth=earth, gravel=gravel, asphalt=asphalt, concrete=concrete, dead=dead)


def seamless(a):
    """The border is taken from the opposite side along a ragged line instead of being blended, so nothing gets blurred."""
    h, w = a.shape[:2]
    for axis, size in ((1, W), (0, H)):
        n = _noise(a.shape[:2], 14, 3 + axis) * 0.7 + _noise(a.shape[:2], 5, 8 + axis) * 0.3
        a, n = (a, n) if axis == 1 else (a.transpose(1, 0, 2), n.T)
        ramp = np.linspace(0, 1, SEAM)[None, :]
        k = np.clip((ramp + (n[:, :SEAM] - 0.5) * 1.1 - 0.5) * 9 + 0.5, 0, 1)
        k[:, 0], k[:, -1] = 0, 1
        k = k[..., None]
        out = a[:, :size].copy()
        out[:, :SEAM] = a[:, size:size + SEAM] * (1 - k) + a[:, :SEAM] * k
        a = out if axis == 1 else out.transpose(1, 0, 2)
    return a


def surface(name, samples=64, threads=16):
    sc = Scene()
    sc.many = []
    ALL[name](sc)
    w, h = W + SEAM, H + SEAM
    img = np.asarray(render(sc, w, h, w / 2, h / 2, px=1, samples=samples, threads=threads).convert("RGB"), np.float32)
    img = seamless(img)
    # Large light and dark areas would show the repetition.
    low = np.dstack([ndimage.gaussian_filter(img[..., k], 70, mode="wrap") for k in range(3)])
    rel = img / low
    return Image.fromarray(np.clip(rel * 128 + 0.5, 0, 255).astype(np.uint8)), img.mean(axis=(0, 1))


def write(folder, names=None, samples=64):
    folder.mkdir(parents=True, exist_ok=True)
    for name in names or ALL:
        im, mean = surface(name, samples)
        im.save(folder / f"{name}.png", optimize=True)
        print(f"ground/{name}  Mittel {mean.round()}", flush=True)
