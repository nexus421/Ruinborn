"""
One frame of the film: collects what stands and moves in it and hands it to the renderer (film.cpp). Models, materials and units are those of
tools/sprites: x and y on the ground, z up, one unit is 5 cm.
"""
import hashlib
import math
import os
import struct
import subprocess
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
sys.path.insert(0, str(HERE.parent / "sprites"))
sys.dont_write_bytecode = True

import iso3d                                                       # noqa: E402

iso3d.MAT["clear"] = 60                                            # CLEAR in film.cpp: a window one can look through

BUILD = Path(os.environ.get("FILM_BUILD", HERE.parent / "build" / "film"))
FPS = 24
COARSE = 1.0                                                       # larger = figures of fewer triangles, for previews


def build():
    """Compiles the renderer if its sources are newer. Returns the program."""
    program = BUILD / "film"
    sources = [HERE / "film.cpp", *(HERE.parent / "sprites" / "raytracer").glob("*")]
    if not program.exists() or any(s.stat().st_mtime > program.stat().st_mtime for s in sources):
        BUILD.mkdir(parents=True, exist_ok=True)
        subprocess.run([os.environ.get("CXX", "g++"), "-O3", "-march=native", "-fopenmp", "-fno-math-errno", "-fno-trapping-math", "-o", str(program), str(HERE / "film.cpp")], check=True)
    return program


class Part:
    """Something that moves as a whole. [M]: from its own space into the world now, [M2]: at the end of the exposure. Its pictures stick to it."""

    def __init__(self, scene, M=None, M2=None, detail=1.0):
        self.scene, self.detail = scene, detail
        self.M = np.eye(4) if M is None else M
        self.M2 = self.M if M2 is None else M2

    def pack(self):
        s = self.scene
        kept = getattr(s, "packed", None)
        detail = self.detail * COARSE
        if kept is None or kept[0] != detail:
            tris = np.concatenate([np.array(s.tris, np.float32).reshape(-1, 32), *getattr(s, "blocks", ())]).astype(np.float32)
            things = np.concatenate([np.array(s.things, np.float32).reshape(-1, 18), *s.many]).astype(np.float32)
            data = [struct.pack("<i", len(tris)), tris.tobytes(), struct.pack("<i", len(things)), things.tobytes(), struct.pack("<i", len(s.bodies))]
            for melt, cell, seed, k, rows in s.bodies:
                data += [struct.pack("<4fi", melt, cell * detail, seed, k, len(rows)), np.array(rows, np.float32).tobytes()]
            kept = s.packed = (detail, b"".join(data))
        return np.r_[self.M[:3].ravel(), self.M2[:3].ravel()].astype(np.float32).tobytes() + kept[1]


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


class Camera:
    """[eye] looks at [at]. [roll] and [fov] (from top to bottom) in degrees. [lens]: radius of the opening, [focus]: sharp distance, without it that of [at]."""

    def __init__(self, eye, at, fov=34.0, roll=0.0, lens=0.0, focus=None):
        self.eye, self.at, self.fov, self.roll, self.lens = np.array(eye, float), np.array(at, float), fov, roll, lens
        self.focus = float(np.linalg.norm(self.at - self.eye)) if focus is None else focus

    def row(self):
        return (*self.eye, *self.at, self.roll, self.fov)


class Air:
    """Light and haze of a scene. Colors are linear, 1 = a white floor in the sun of the game."""

    def __init__(self, sun=(0.3, 0.7, 1.1), light=(0, 0, 0), zenith=(0.1, 0.13, 0.2), horizon=(0.4, 0.3, 0.25), glow=(0.5, 0.25, 0.1), ground=(0.06, 0.055, 0.05), thick=0.0011, high=70.0, start=60.0,
                 clouds=0.6, exposure=1.0, bloom=0.5, vignette=0.35, fade=1.0):
        self.sky = (*sun, *light, *zenith, *horizon, *glow, *ground, thick, high, start, clouds)
        self.finish = (exposure, bloom, vignette, fade)


def lamp(p, color, r=1.0):
    """A small bright ball. [color]: light at a distance of one unit."""
    return (*p, *color, 0, 0, -1, r, -1, -1.5)


def spot(p, to, color, inner=12.0, outer=26.0, r=1.0):
    d = np.array(to, float) - np.array(p, float)
    d /= np.linalg.norm(d)
    return (*p, *color, *d, r, math.cos(math.radians(inner)), math.cos(math.radians(outer)))


def render(parts, camera, camera2, air, lights=(), smoke=(), size=(720, 1440), samples=36, number=0, threads=None):
    """
    Returns the picture as an array of (height, width, 3) bytes. The first of the [parts] must be the world that stands still.
    [smoke]: balls of smoke or dust as (x, y, z, radius, thickness, color, seed).
    """
    W, H = size
    assert parts[0].M is parts[0].M2 and np.allclose(parts[0].M, np.eye(4))
    data = [struct.pack("<4i", W, H, samples, number), struct.pack("<8f", *camera.row()), struct.pack("<8f", *camera2.row()), struct.pack("<2f", camera.lens, camera.focus),
            struct.pack("<22f", *air.sky), struct.pack("<4f", *air.finish), struct.pack("<i", len(lights)), *(struct.pack("<12f", *q) for q in lights), struct.pack("<i", len(smoke)),
            *(struct.pack("<9f", *q[:5], *iso3d.linear(q[5]), q[6]) for q in smoke), struct.pack("<i", len(parts)),
            *(p.pack() for p in parts)]
    env = {**os.environ, **({"OMP_NUM_THREADS": str(threads)} if threads else {})}
    out = subprocess.run([str(build())], input=b"".join(data), stdout=subprocess.PIPE, check=True, env=env).stdout
    return np.frombuffer(out, np.uint8).reshape(H, W, 3)


# ---------------------------------------------------------------- Movement
def smooth(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def ease(t, a, b):
    """0 before [a], 1 after [b], soft in between."""
    return smooth((t - a) / (b - a))


def mix(a, b, k):
    return np.array(a, float) * (1 - k) + np.array(b, float) * k


def along(t, *keys):
    """Value at the moment [t] on a soft way through keys (time, value). A value may be a number or a point."""
    if t <= keys[0][0]:
        return np.array(keys[0][1], float)
    for i in range(len(keys) - 1):
        (t0, a), (t1, b) = keys[i], keys[i + 1]
        if t < t1:
            a, b = np.array(a, float), np.array(b, float)
            before = np.array(keys[i - 1][1], float) if i else a
            after = np.array(keys[i + 2][1], float) if i + 2 < len(keys) else b
            h0 = t1 - (keys[i - 1][0] if i else t0)
            h1 = (keys[i + 2][0] if i + 2 < len(keys) else t1) - t0
            m0, m1 = (b - before) / h0 * (t1 - t0) if i else 0 * a, (after - a) / h1 * (t1 - t0) if i + 2 < len(keys) else 0 * a
            k = (t - t0) / (t1 - t0)
            return (2 * k ** 3 - 3 * k * k + 1) * a + (k ** 3 - 2 * k * k + k) * m0 + (3 * k * k - 2 * k ** 3) * b + (k ** 3 - k * k) * m1
    return np.array(keys[-1][1], float)


def shake(t, strength, speed=1.0, seed=0.0):
    """Small unrest of a camera in a hand or on a road."""
    return strength * np.array([math.sin(t * 7.1 * speed + seed) + 0.6 * math.sin(t * 12.7 * speed + 1.3 + seed), math.sin(t * 8.3 * speed + 2 + seed) + 0.5 * math.sin(t * 15.1 * speed + seed),
                                math.sin(t * 6.3 * speed + 4 + seed) + 0.7 * math.sin(t * 13.9 * speed + 0.4 + seed)]) * 0.5


def digest(*what):
    return hashlib.sha1(repr(what).encode()).hexdigest()[:10]
