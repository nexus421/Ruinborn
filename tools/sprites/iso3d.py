"""
Scenes of the sprites and the way to the path tracer.

Idea: every object is built from simple 3D primitives (boxes, prisms, roofs ...). They get a material, round edges and round cylinders here, and
raytracer/tracer.cpp lights them with a sun and a sky through a true 2:1 dimetric camera (raised 30 degrees, rotated 45 degrees). This way all
buildings, units and directions automatically fit each other and the 128x64 tile grid.

Coordinates (3D, "pixel length"):
  x  -> to the bottom right on screen   (world +x, direction "se")
  y  -> to the bottom left on screen    (world +y, direction "sw")
  z  -> up
A tile edge is TILE = 64*sqrt(2) long -> diamond of 128x64 pixels.
"""
import colorsys
import functools
import hashlib
import math
import os
import random
import struct
import subprocess
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage

SS = 4                                  # supersampling factor of 2D drawings
K = 1                                   # pixels per unit of the image being rendered, for 2D overlays
TILE = 64 * math.sqrt(2)                # 3D length of a tile edge
C45 = math.sqrt(0.5)
COS30 = math.sqrt(3) / 2
VIEW = np.array([C45 * COS30, C45 * COS30, 0.5])       # direction to the camera
SAMPLES = int(os.environ.get("SPP", "64"))             # rays per pixel

# Order of `enum Mat` in raytracer/plants.h
MATERIALS = ("plaster concrete masonry wood metal paint sheet tiles roofing window glow cloth skin dead rubber dirt leaf bark logend rock sand "
             "solar panel flesh bone water grass glass hole door fur flame camo rags ember gloss polish paper apple globe tarmac pavement cracked").split()
MAT = {m: i for i, m in enumerate(MATERIALS)}
# Order of KINDS in raytracer/plants.h
MESHES = {m: i for i, m in enumerate(("tree", "ball", "bush", "fir", "dead", "grass", "crop", "rock", "bag", "rubble", "flame"))}


# ---------------------------------------------------------------- Transformations
def T(x=0.0, y=0.0, z=0.0):
    m = np.eye(4)
    m[:3, 3] = (x, y, z)
    return m


def S(sx, sy=None, sz=None):
    sy = sx if sy is None else sy
    sz = sx if sz is None else sz
    return np.diag([sx, sy, sz, 1.0])


def Rz(deg):
    """Yaw: +deg rotates +x towards +y."""
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = np.eye(4)
    m[:2, :2] = [[c, -s], [s, c]]
    return m


def Ry(deg):
    """Pitch: +deg tilts the z axis towards +x (forward)."""
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = np.eye(4)
    m[0, 0], m[0, 2], m[2, 0], m[2, 2] = c, s, -s, c
    return m


def Rx(deg):
    """Roll: +deg tilts the z axis towards -y."""
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    m = np.eye(4)
    m[1, 1], m[1, 2], m[2, 1], m[2, 2] = c, -s, s, c
    return m


def fwd(deg):
    """Swings a downward hanging limb forward (+x) by deg."""
    return Ry(-deg)


def project(P, ox, oy):
    """3D points (N,3) -> screen (1x pixels, y down)."""
    sx = ox + (P[:, 0] - P[:, 1]) * C45
    sy = oy + (P[:, 0] + P[:, 1]) * C45 * 0.5 - P[:, 2] * COS30
    return sx, sy


# ---------------------------------------------------------------- Colors with a material
class Col(tuple):
    """Color that knows what it is made of. [par] = up to three numbers for the material, e.g. length and height of a stone."""

    def __new__(cls, rgb, mat=None, *par):
        c = super().__new__(cls, tuple(int(v) for v in rgb[:3]))
        c.mat, c.par = mat, par
        return c


def of(c, mat, *par):
    """The color [c] made of [mat]."""
    return Col(c, mat, *par)


def _like(c, rgb):
    return Col(rgb, c.mat, *c.par) if isinstance(c, Col) else rgb


def shade(rgb, k):
    return _like(rgb, tuple(max(0, min(255, int(round(c * k)))) for c in rgb))


def mix(a, b, t):
    return _like(a, tuple(int(round(a[i] * (1 - t) + b[i] * t)) for i in range(3)))


class made:
    """`with made("paint"):` or `@made("paint")`: what plain colors are made of in this block, e.g. everything of a car."""
    now = []

    def __init__(self, mat, *par):
        self.what = mat, par

    def __enter__(self):
        made.now.append(self.what)

    def __exit__(self, *_):
        made.now.pop()

    def __call__(self, fn):
        @functools.wraps(fn)
        def inner(*a, **k):
            with self:
                return fn(*a, **k)
        return inner


class live:
    """`with live("flag", "smoke"):` inside this block such things are not drawn but noted in `Scene.marks`. The app draws and moves them."""
    now = ()

    def __init__(self, *kinds):
        self.kinds = kinds

    def __enter__(self):
        self.before, live.now = live.now, self.kinds

    def __exit__(self, *_):
        live.now = self.before


def material(c):
    """What a color without a material most likely is."""
    if isinstance(c, Col) and c.mat:
        return c.mat, c.par
    r, g, b = c[:3]
    h, s, v = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
    if made.now:
        return ("rubber", ()) if v < 0.22 else made.now[-1]
    if s < 0.13:
        return ("panel" if v > 0.80 else "concrete" if v > 0.36 else "metal"), ()
    if v < 0.24:
        return "rubber", ()
    if 0.45 < h < 0.75:
        return "paint", ()
    if 0.17 < h <= 0.45:
        return "paint", ()
    if s > 0.72 and v > 0.7:
        return "paint", ()
    if h < 0.045 or h > 0.93:
        return "paint", ()
    if s > 0.28 and v < 0.76:
        return "wood", ()
    return "plaster", ()


def linear(c):
    """sRGB 0..255 to linear, slightly less colorful: paint outside is never as pure as on a screen."""
    v = np.asarray(c[:3], float) / 255
    v = np.where(v <= 0.04045, v / 12.92, ((v + 0.055) / 1.055) ** 2.4)
    gray = float(v @ (0.2126, 0.7152, 0.0722))
    return gray + (v - gray) * 0.84


P_FIRE = Col((255, 150, 60), "flame")


# ---------------------------------------------------------------- Scene
class Scene:
    def __init__(self):
        self.tris = []       # rows of 32 numbers, see tracer.cpp
        self.things = []     # placed meshes, rows of 18 numbers
        self.many = []       # the same as `things`, as arrays for tens of thousands at once
        self.bodies = []     # figures, see bodies.h
        self.stack = [np.eye(4)]
        self._part = 0
        self.plate = None    # ground plate: x0, y0, x1, y1, z of its top
        self.overlays = []   # 2D draw functions (draw, to_px) for smoke
        self.furnished = False
        self.roofs = []      # flat roofs: x0, y0, x1, y1, z, part
        self.rnd = random.Random(7)
        self.shift = 0       # moves dirt and stains, so that pieces of one wall do not all look the same
        self.sills = True    # windows with a sill and a lintel
        self.marks = []      # what the app draws itself: (kind, point, size, color), see [live]

    def mark(self, kind, p, size, color=(255, 255, 255)):
        self.marks.append((kind, tuple(self.xf([p])[0]), size * self.size, tuple(color[:3])))

    # ---- Transform stack
    @property
    def M(self):
        return self.stack[-1]

    def push(self, m):
        scene = self

        class _Ctx:
            def __enter__(self_inner):
                scene.stack.append(scene.M @ m)
                return scene

            def __exit__(self_inner, *a):
                scene.stack.pop()
        return _Ctx()

    def xf(self, pts):
        P = np.asarray(pts, dtype=float)
        P = np.c_[P, np.ones(len(P))] @ self.M.T
        return P[:, :3]

    def new_part(self):
        self._part += 1
        return self._part

    @property
    def size(self):
        """How much the current transform enlarges."""
        return abs(np.linalg.det(self.M[:3, :3])) ** (1 / 3)

    # ---- Triangles
    def _tri(self, P, N, UV, lin, mat, seed, par):
        p = (list(par) + [0, 0, 0])[:3]
        self.tris.append((*P[0], *P[1], *P[2], *N[0], *N[1], *N[2], *UV[0], *UV[1], *UV[2], *lin, MAT[mat], seed, *p))

    @staticmethod
    def _normal(P):
        n = np.zeros(3)
        for i in range(len(P)):                       # Newell normal
            a, b = P[i], P[(i + 1) % len(P)]
            n += [(a[1] - b[1]) * (a[2] + b[2]), (a[2] - b[2]) * (a[0] + b[0]), (a[0] - b[0]) * (a[1] + b[1])]
        ln = np.linalg.norm(n)
        return None if ln < 1e-9 else n / ln

    @staticmethod
    def _axes(P, n, mat):
        """Directions of the texture on a surface: u level, v upwards. Wood follows the longest edge."""
        if abs(n[2]) > 0.985 or mat in ("wood", "bark"):
            e = np.roll(P, -1, axis=0) - P
            u = e[np.argmax((e * e).sum(axis=1))]
            u = u - n * (u @ n)
            u = u / max(np.linalg.norm(u), 1e-9)
        else:
            u = np.array([-n[1], n[0], 0.0])
            u /= np.linalg.norm(u)
        return u, np.cross(n, u)

    def _add(self, P, color, inside=None, part=None, two_sided=False, emissive=False, ground=False, casts=True, normals=None, uv=None, seed=None,
             boards=False):
        """P: already transformed points of a flat polygon. inside: a point inside the body (the normal points away from it)."""
        n = self._normal(P)
        if n is None:
            return
        if inside is not None and np.dot(n, P.mean(axis=0) - inside) < 0:
            n = -n
        mat, par = material(color)
        if emissive and mat != "ember":
            mat, par = "glow", ()
        if mat == "tiles" and abs(n[2]) > 0.93:
            mat, par = "roofing", ()
        if mat == "grass" and n[2] > 0.9:
            self._turf(P, color)
            mat, color = "dirt", (104, 96, 66)
        if mat in ("leaf", "grass"):
            mat = "dirt"
        if uv is None:
            u, v = self._axes(P, n, mat)
            if mat == "wood":
                a, b = P @ u, P @ v
                if boards and abs(n[2]) < 0.6:          # walls of standing boards
                    u, v = np.array([0, 0, 1.0]) - n * n[2], np.cross(n, [0, 0, 1.0])
                    u /= np.linalg.norm(u)
                    v /= max(np.linalg.norm(v), 1e-9)
                elif not par and min(np.ptp(a), np.ptp(b)) < 7.5:
                    par = (-1,)                         # a single beam
            uv = np.c_[P @ u, P @ v]
        seed = self.rnd.random() if seed is None else seed
        N = [n] * len(P) if normals is None else normals
        lin = linear(color)
        if len(P) <= 4:
            for i in range(1, len(P) - 1):
                self._tri((P[0], P[i], P[i + 1]), (N[0], N[i], N[i + 1]), (uv[0], uv[i], uv[i + 1]), lin, mat, seed, par)
        else:                                           # from the middle, also works for stars
            c, cu = P.mean(axis=0), np.mean(uv, axis=0)
            for i in range(len(P)):
                j = (i + 1) % len(P)
                self._tri((c, P[i], P[j]), (n, N[i], N[j]), (cu, uv[i], uv[j]), lin, mat, seed, par)

    def _turf(self, P, color):
        """Blades of grass on a level surface."""
        lo, hi = P.min(axis=0), P.max(axis=0)
        n = int((hi[0] - lo[0]) * (hi[1] - lo[1]) / 14)
        for _ in range(n):
            x, y = self.rnd.uniform(lo[0], hi[0]), self.rnd.uniform(lo[1], hi[1])
            if _inside(P, x, y):
                self._thing("grass", T(x, y, P[:, 2].mean()) @ Rz(self.rnd.uniform(0, 360)) @ S(4.2, 4.2, self.rnd.uniform(2.2, 4.0)), color)

    def _thing(self, kind, M, color, seed=None, variant=None):
        seed = self.rnd.random() if seed is None else seed
        self.things.append((MESHES[kind], self.rnd.randrange(1000) if variant is None else variant, *M[0, :3], *M[1, :3], *M[2, :3], *M[:3, 3], *linear(color), seed))

    def thing(self, kind, x, y, z, size, color, height=None, turn=None):
        """A tree, bush, stone ... with a radius or height of [size] units."""
        turn = self.rnd.uniform(0, 360) if turn is None else turn
        self._thing(kind, self.M @ T(x, y, z) @ Rz(turn) @ (S(size) if height is None else S(size, size, height)), color)

    def flame(self, x, y, z, height, frame=0, width=None):
        w = (width or height * 0.62)
        self._thing("flame", self.M @ T(x, y, z) @ Rz(frame * 67) @ S(w, w, height), P_FIRE, variant=frame)

    def body(self, prims, melt=1.0, cell=0.4, seed=0.0):
        """A figure of round cones ((a), ra, (b), rb, color, fold) in local coordinates."""
        k = self.size
        rows = []
        for a, ra, b, rb, color, fold in prims:
            A, B = self.xf([a, b])
            rows.append((*A, ra * k, *B, rb * k, *linear(color), MAT[material(color)[0]], fold * k))
        self.bodies.append((melt * k, cell, seed, k, rows))

    def poly(self, pts, color, inside=None, **kw):
        P = self.xf(pts)
        ins = self.xf([inside])[0] if inside is not None else None
        self._add(P, color, ins, **kw)

    def quad2(self, pts, color, **kw):
        """Two-sided surface (flag, sign ...)."""
        self.poly(pts, color, two_sided=True, **kw)

    # ---- Convex bodies from point lists
    def solid(self, faces_pts, colors, part=None, **kw):
        part = part or self.new_part()
        allp = self.xf([p for f in faces_pts for p in f])
        c = allp.mean(axis=0)
        for fp, col in zip(faces_pts, colors):
            self._add(self.xf(fp), col, c, part=part, **kw)
        return part

    def box(self, x0, y0, z0, x1, y1, z1, color, top=None, side=None, part=None, ground=False, casts=True, emissive=False, sharp=False, **kw):
        """Box with slightly round edges. color = side walls, top = lid (default: color). sharp: for pieces that continue in the next picture."""
        x0, x1, y0, y1, z0, z1 = min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1), min(z0, z1), max(z0, z1)
        part = part or self.new_part()
        if ground and part == 1:
            P = self.xf([(x0, y0, z1), (x1, y1, z1)])
            self.plate = (*P.min(axis=0)[:2], *P.max(axis=0)[:2], P[0, 2])
            return part
        mat = material(color)[0]
        if mat == "leaf":
            return self._crops(x0, y0, z0, x1, y1, z1, color)
        top = top or color
        if mat == "masonry" and material(top)[0] == "masonry":
            top = of(top, "concrete")
        side = side or color
        d = np.array([x1 - x0, y1 - y0, z1 - z0])
        if d.min() <= 0:
            return part
        k = self.size
        r = 0.0 if d.min() * k < 1.2 or ground or emissive or sharp else min(0.55 / k, 0.2 * d.min())
        lo, hi = np.array([x0, y0, z0], float), np.array([x1, y1, z1], float)
        A = np.linalg.inv(self.M[:3, :3]).T
        opts = dict(emissive=emissive, boards=d.min() * k > 13 and d[2] * k > 12, seed=self.rnd.random())
        center = self.xf([(lo + hi) / 2])[0]
        if material(top)[0] in ("tiles", "roofing") and not ground and not emissive and abs(self.M[2, 0]) + abs(self.M[2, 1]) < 1e-6:
            P = self.xf([(x0, y0, z1), (x1, y1, z1)])
            self.roofs.append((*P.min(axis=0)[:2], *P.max(axis=0)[:2], P[0, 2], top))

        def corner(sx, sy, sz, axis):
            """Corner of the face across [axis], drawn in by the radius along the other two."""
            s = np.array([sx, sy, sz])
            p = np.where(s > 0, hi, lo)
            q = p - s * r
            q[axis] = p[axis]
            return q

        def n_of(axis, s):
            v = A[:, axis] * s
            return v / np.linalg.norm(v)
        for axis in range(3):
            a, b = [i for i in range(3) if i != axis]
            for s in (-1, 1):
                pts = []
                for u, v in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                    q = [0, 0, 0]
                    q[axis], q[a], q[b] = s, u, v
                    pts.append(corner(*q, axis))
                c = (top if s > 0 else color) if axis == 2 else side if axis == 1 else color
                self._add(self.xf(pts), c, center, **opts)
        if r > 0:
            lin_c = shade(color, 1.12)
            for axis in range(3):                              # 12 edges
                a, b = [i for i in range(3) if i != axis]
                for su in (-1, 1):
                    for sv in (-1, 1):
                        pts, nn = [], []
                        for t, face in ((-1, a), (1, a), (1, b), (-1, b)):
                            q = [0, 0, 0]
                            q[axis], q[a], q[b] = t, su, sv
                            pts.append(corner(*q, face))
                            nn.append(n_of(face, q[face]))
                        self._add(self.xf(pts), lin_c, center, normals=nn, **opts)
            for sx in (-1, 1):                                 # 8 corners
                for sy in (-1, 1):
                    for sz in (-1, 1):
                        s = (sx, sy, sz)
                        self._add(self.xf([corner(*s, i) for i in range(3)]), lin_c, center, normals=[n_of(i, s[i]) for i in range(3)], **opts)
        return part

    def _crops(self, x0, y0, z0, x1, y1, z1, color):
        """Plants in a row instead of a green box."""
        along, across = (x1 - x0, y1 - y0) if x1 - x0 >= y1 - y0 else (y1 - y0, x1 - x0)
        size = max(3.0, min(across * 0.62, (z1 - z0) * 1.1))
        n = max(1, round(along / (size * 0.85)))
        for i in range(n):
            f = (i + 0.5) / n
            x, y = (x0 + along * f, (y0 + y1) / 2) if x1 - x0 >= y1 - y0 else ((x0 + x1) / 2, y0 + along * f)
            self.thing("crop", x + self.rnd.uniform(-0.5, 0.5), y + self.rnd.uniform(-0.5, 0.5), z0, size * self.rnd.uniform(0.85, 1.15), color)
        return self.new_part()

    def beam(self, p0, p1, w, h, color, **kw):
        """Beam between two points (local coordinates), cross section w x h."""
        p0, p1 = np.array(p0, float), np.array(p1, float)
        d = p1 - p0
        L = np.linalg.norm(d)
        u = d / L
        ref = np.array([0, 0, 1.0]) if abs(u[2]) < 0.9 else np.array([1.0, 0, 0])
        a = np.cross(u, ref)
        a /= np.linalg.norm(a)
        b = np.cross(u, a)
        m = np.eye(4)
        m[:3, 0], m[:3, 1], m[:3, 2], m[:3, 3] = u, a, b, p0
        if material(color)[0] in ("metal", "bark", "bone") and max(w, h) < 3.2 * min(w, h):      # bars, pipes and branches are round
            with self.push(m @ Ry(90) @ S(1, h / w, 1)):
                return self.prism(0, 0, 0, L, w / 2, color, n=10, **kw)
        with self.push(m):
            return self.box(0, -w / 2, -h / 2, L, w / 2, h / 2, color, **kw)

    def _lathe(self, rings, colors, caps, emissive=False, flat=False, n=None, rot=0.0):
        """Surface of revolution around z. rings = (x, y, z, r) from bottom to top, colors = one per ring gap, caps = colors of bottom and top."""
        big = max(r for _, _, _, r in rings)
        m = n if flat else max(12, min(64, int(big * self.size * 1.6) + 10))
        ang = [math.radians(rot) + 2 * math.pi * i / m for i in range(m + 1)]
        A = np.linalg.inv(self.M[:3, :3]).T
        seed = self.rnd.random()
        pts = [self.xf([(x + r * math.cos(a), y + r * math.sin(a), z) for a in ang]) for x, y, z, r in rings]
        k = self.size
        length = 0.0
        for j in range(len(rings) - 1):
            (_, _, z0, r0), (_, _, z1, r1) = rings[j], rings[j + 1]
            sl = math.hypot(z1 - z0, r1 - r0)
            if sl < 1e-9:
                continue
            nr, nz = (z1 - z0) / sl, (r0 - r1) / sl
            N = np.array([(math.cos(a) * nr, math.sin(a) * nr, nz) for a in ang]) @ A.T
            N /= np.linalg.norm(N, axis=1)[:, None]
            mat, par = ("glow", ()) if emissive else material(colors[j])
            if mat == "leaf":
                mat = "paint"
            lin = linear(colors[j])
            R = max(r0, r1) * k
            for i in range(m):
                q = [pts[j][i], pts[j][i + 1], pts[j + 1][i + 1], pts[j + 1][i]]
                ua, ub = ang[i] * R, ang[i + 1] * R
                uv = [(ua, length), (ub, length), (ub, length + sl * k), (ua, length + sl * k)]
                if mat in ("wood", "bark"):
                    uv = [(b, a) for a, b in uv]
                    par = par or (-1,)
                nn = [N[i], N[i + 1], N[i + 1], N[i]]
                if flat:
                    mid = N[i] + N[i + 1]
                    nn = [mid / np.linalg.norm(mid)] * 4
                if r0 > 1e-6:
                    self._tri((q[0], q[1], q[2]), (nn[0], nn[1], nn[2]), (uv[0], uv[1], uv[2]), lin, mat, seed, par)
                if r1 > 1e-6:
                    self._tri((q[0], q[2], q[3]), (nn[0], nn[2], nn[3]), (uv[0], uv[2], uv[3]), lin, mat, seed, par)
            length += sl * k
        for ring, c, s in ((0, caps[0], -1), (-1, caps[1], 1)):
            x, y, z, r = rings[ring]
            if r > 1e-6 and c is not None:
                mat, par = ("glow", ()) if emissive else material(c)
                mat = {"tiles": "roofing", "leaf": "dirt", "masonry": "concrete"}.get(mat, mat)
                P = pts[ring][:-1]
                c0 = P.mean(axis=0)
                nn = A[:, 2] * s
                nn = nn / np.linalg.norm(nn)
                e1 = P[0] - c0
                e1 /= np.linalg.norm(e1)
                e2 = np.cross(nn, e1)
                lin = linear(c)
                uv = [((p - c0) @ e1, (p - c0) @ e2) for p in P]
                for i in range(m):
                    j = (i + 1) % m
                    self._tri((c0, P[i], P[j]), (nn, nn, nn), ((0, 0), uv[i], uv[j]), lin, mat, seed, par)
                if mat == "grass" and s > 0 and nn[2] > 0.9:
                    self._turf(P, c)

    def prism(self, cx, cy, z0, z1, r, color, n=10, top=None, bottom=None, r_top=None, rot=0.0, emissive=False, flat=None, **kw):
        """Vertical cylinder or truncated cone (r_top). Up to 5 sides, or with flat, the sides stay visible."""
        rt = r if r_top is None else r_top
        if rt < 0.02 and not isinstance(color, Col) and z1 - z0 < r * 1.25 and material(color)[0] in ("concrete", "metal", "wood", "plaster", "panel"):
            color = of(color, "dirt")                             # a heap
        flat = n <= 5 if flat is None else flat
        mat = material(color)[0]
        if mat == "leaf" and rt < 0.02:                         # a cone of needles
            self._thing("fir", self.M @ T(cx, cy, z0 - (z1 - z0) * 0.12) @ Rz(self.rnd.uniform(0, 360)) @ S(r / 0.27, r / 0.27, (z1 - z0) * 1.12), color)
            return self.new_part()
        if mat == "tiles" and rt < 0.02 and flat:
            color = of(color, "tiles")
        rings = [(cx, cy, z0, r), (cx, cy, z1, rt)]
        b = min(0.5 / self.size, r * 0.2, abs(z1 - z0) * 0.2)
        if not flat and not emissive and rt > b * 2 and b * self.size > 0.18:                                # round edge at the top
            rings[1:] = [(cx, cy, z1 - b, rt + (r - rt) * b / abs(z1 - z0)), (cx, cy, z1, rt - b)]
        self._lathe(rings, [color, shade(color, 1.1)], (bottom or color, (top or color) if rt > 0.02 else None), emissive, flat, n, rot)
        return self.new_part()

    def cone(self, cx, cy, z0, z1, r, color, n=10, rot=0.0, **kw):
        return self.prism(cx, cy, z0, z1, r, color, n=n, r_top=0.0, rot=rot, bottom=of(color, "wood") if material(color)[0] == "tiles" else None, **kw)

    def sphere(self, cx, cy, cz, r, color, n=10, rings=5, z_scale=1.0, emissive=False, **kw):
        mat = material(color)[0]
        if mat == "leaf" and not emissive:
            self._thing("ball", self.M @ T(cx, cy, cz) @ Rz(self.rnd.uniform(0, 360)) @ S(r, r, r * z_scale), color)
            return self.new_part()
        if mat == "rock":
            self._thing("rock", self.M @ T(cx, cy, cz) @ Rz(self.rnd.uniform(0, 360)) @ S(r, r, r * z_scale), color)
            return self.new_part()
        self._ball(cx, cy, cz, r, color, 0.0, z_scale, emissive)
        return self.new_part()

    def dome(self, cx, cy, z0, r, color, n=12, rings=4, emissive=False, **kw):
        self._ball(cx, cy, z0, r, color, 0.5, 1.0, emissive)
        return self.new_part()

    def _ball(self, cx, cy, cz, r, color, start, z_scale, emissive):
        k = self.size
        m = max(12, min(56, int(r * k * 1.6) + 10))
        rows = max(6, m // 2)
        A = np.linalg.inv(self.M[:3, :3]).T
        P, N = [], []
        for i in range(rows + 1):
            th = math.pi * (1 - (start + (1 - start) * i / rows)) if start == 0 else math.pi / 2 * (1 - i / rows)
            ring = [(math.sin(th) * math.cos(2 * math.pi * j / m), math.sin(th) * math.sin(2 * math.pi * j / m), math.cos(th)) for j in range(m + 1)]
            P.append(self.xf([(cx + r * x, cy + r * y, cz + r * z_scale * z) for x, y, z in ring]))
            nn = np.array([(x, y, z / z_scale) for x, y, z in ring]) @ A.T
            N.append(nn / np.linalg.norm(nn, axis=1)[:, None])
        mat, par = ("glow", ()) if emissive and material(color)[0] != "ember" else material(color)
        mat = "panel" if mat in ("plaster", "concrete") else mat
        lin, seed, R = linear(color), self.rnd.random(), r * k
        for i in range(rows):
            for j in range(m):
                q = [(i, j), (i, j + 1), (i + 1, j + 1), (i + 1, j)]
                pp = [P[a][b] for a, b in q]
                nn = [N[a][b] for a, b in q]
                uv = [(2 * math.pi * b / m * R, a / rows * R * math.pi * (1 - start)) for a, b in q]
                if np.linalg.norm(pp[0] - pp[1]) > 1e-6:
                    self._tri((pp[0], pp[1], pp[2]), (nn[0], nn[1], nn[2]), (uv[0], uv[1], uv[2]), lin, mat, seed, par)
                if np.linalg.norm(pp[2] - pp[3]) > 1e-6:
                    self._tri((pp[0], pp[2], pp[3]), (nn[0], nn[2], nn[3]), (uv[0], uv[2], uv[3]), lin, mat, seed, par)

    def gable(self, x0, y0, x1, y1, z0, h, color, gable_color=None, ridge="x", **kw):
        """Gable roof with a real thickness. ridge = direction of the ridge ('x' or 'y')."""
        gc = gable_color or color
        mat = material(color)[0]
        if not isinstance(color, Col) and not made.now:           # roofs without a material are tiled
            color, mat = of(color, "tiles", 4, 4, 1), "tiles"
        if mat == "paint" and color[1] >= color[0] and color[1] > color[2] * 1.2:      # olive roofs are tarpaulins
            color, mat = of(color, "cloth", 13), "cloth"
            gc = of(gc, "cloth") if material(gc)[0] == "paint" else gc
        color = {"metal": of(color, "sheet", 3.4), "concrete": of(color, "tiles"), "rubber": of(color, "tiles")}.get(mat, color)
        k = self.size
        th = 0.0 if mat == "cloth" else min(1.5 / k, h * 0.12)
        if ridge == "x":
            m = (y0 + y1) / 2
            P = lambda a, s, z: (a, m + s, z)
            a0, a1, w = x0, x1, (y1 - y0) / 2
        else:
            m = (x0 + x1) / 2
            P = lambda a, s, z: (m + s, a, z)
            a0, a1, w = y0, y1, (x1 - x0) / 2
        inner = [[P(a, -w, z0), P(a, w, z0), P(a, 0, z0 + h - th)] for a in (a0 + th, a1 - th)]
        self.solid([*inner, [P(a0, -w, z0), P(a1, -w, z0), P(a1, w, z0), P(a0, w, z0)]], [gc, gc, gc], boards=True, **kw)
        c = self.xf([P((a0 + a1) / 2, 0, z0 + h * 0.3)])[0]
        for s in (-1, 1):
            n = 1 if mat != "cloth" else 6
            for i in range(n):
                q0, q1 = i / n, (i + 1) / n
                sag = lambda q: -math.sin(math.pi * q) * h * 0.05 if mat == "cloth" else 0
                pts = [P(a0, s * w * (1 - q0), z0 + h * q0 + sag(q0)), P(a1, s * w * (1 - q0), z0 + h * q0 + sag(q0)),
                       P(a1, s * w * (1 - q1), z0 + h * q1 + sag(q1)), P(a0, s * w * (1 - q1), z0 + h * q1 + sag(q1))]
                self._add(self.xf(pts), color, c, seed=0.37 + 0.2 * s, **kw)
            if th:                                             # edge of the roof
                under = shade(of(gc, "wood"), 0.8)
                e = [P(a0, s * w, z0), P(a1, s * w, z0), P(a1, s * (w - th * 0.3), z0 - th), P(a0, s * (w - th * 0.3), z0 - th)]
                self._add(self.xf(e), under, c)
                for a in (a0, a1):
                    self._add(self.xf([P(a, s * w, z0), P(a, 0, z0 + h), P(a, 0, z0 + h - th * 1.6), P(a, s * (w - th * 0.6), z0 - th)]), under, c)
        if th:
            self.beam(P(a0, 0, z0 + h), P(a1, 0, z0 + h), 1.6 / k, 1.2 / k, shade(of(color, "metal" if mat == "metal" else "plaster"), 0.8))
        return self.new_part()

    def hull(self, profile, width, color, glass=()):
        """A car body: the side view [profile] as points (x, z), width(z) = half its width at a height. glass: numbers of the faces between two points that are windows."""
        n = len(profile)
        cx, cz = np.mean([p[0] for p in profile]), np.mean([p[1] for p in profile])
        ins = self.xf([(cx, 0, cz)])[0]
        seed = self.rnd.random()
        for i in range(n):
            (xa, za), (xb, zb) = profile[i], profile[(i + 1) % n]
            wa, wb = width(za), width(zb)
            self._add(self.xf([(xa, -wa, za), (xb, -wb, zb), (xb, wb, zb), (xa, wa, za)]), color, ins, seed=seed)
            if i in glass:
                q = lambda x, z, w: (x + (x - cx) * 0.015, w * 0.84, z + 0.12)
                f, g = 0.12, 0.88
                pa, pb = (xa + (xb - xa) * f, za + (zb - za) * f), (xa + (xb - xa) * g, za + (zb - za) * g)
                w0, w1 = width(pa[1]) * 0.88, width(pb[1]) * 0.88
                d = np.array([zb - za, 0, xa - xb], float)
                d = d / np.linalg.norm(d) * 0.25
                d = d if d @ np.array([pa[0] - cx, 0, pa[1] - cz]) > 0 else -d
                self._add(self.xf([(pa[0] + d[0], -w0, pa[1] + d[2]), (pb[0] + d[0], -w1, pb[1] + d[2]), (pb[0] + d[0], w1, pb[1] + d[2]), (pa[0] + d[0], w0, pa[1] + d[2])]),
                          of((70, 84, 94), "glass"), ins)
        for s in (-1, 1):
            for i in range(1, n - 1):
                self._add(self.xf([(x, s * width(z), z) for x, z in (profile[0], profile[i], profile[i + 1])]), color, ins, seed=seed)
        return self.new_part()

    def wheel(self, x, y, r, w, hub=(150, 150, 146)):
        """A wheel whose axle runs along y."""
        with self.push(T(x, y - w / 2, r) @ Rx(-90)):
            self._lathe([(0, 0, 0, r * 0.86), (0, 0, w * 0.18, r), (0, 0, w * 0.82, r), (0, 0, w, r * 0.86)], [of((38, 38, 40), "rubber")] * 3, (of((38, 38, 40), "rubber"),) * 2)
            for z in (-0.12, w + 0.02):
                self.prism(0, 0, z, z + 0.12, r * 0.55, of(hub, "metal"))

    def halfcyl(self, x0, x1, cy, z0, r, color, end_color=None, n=10, **kw):
        """Half cylinder (corrugated iron hall) along x."""
        ec = end_color or color
        mat, par = material(color)
        if mat in ("metal", "paint", "concrete"):
            mat, par = "sheet", (3.2, 24)
        m = max(16, min(48, int(r * self.size)))
        A = np.linalg.inv(self.M[:3, :3]).T
        lin, seed, k = linear(color), self.rnd.random(), self.size
        for i in range(m):
            q = []
            for x, a in ((x0, i), (x1, i), (x1, i + 1), (x0, i + 1)):
                t = math.pi * a / m
                nn = A @ np.array([0, math.cos(t), math.sin(t)])
                q.append((self.xf([(x, cy + r * math.cos(t), z0 + r * math.sin(t))])[0], nn / np.linalg.norm(nn), (x * k, t * r * k)))
            for a, b, c in ((0, 1, 2), (0, 2, 3)):
                self._tri((q[a][0], q[b][0], q[c][0]), (q[a][1], q[b][1], q[c][1]), (q[a][2], q[b][2], q[c][2]), lin, mat, seed, par)
        arc = [(cy + r * math.cos(math.pi * i / m), z0 + r * math.sin(math.pi * i / m)) for i in range(m + 1)]
        c = self.xf([((x0 + x1) / 2, cy, z0 + r * 0.3)])[0]
        for x in (x0, x1):
            self._add(self.xf([(x, y, z) for y, z in arc]), ec, c)
        return self.new_part()

    # ---- Decals (windows, doors) on flat walls
    def _decal(self, pts, color, inside, w, h, emissive=False, **kw):
        """[pts]: lower left, lower right, upper right, upper left, seen from outside. Windows, doors and holes are set back into the wall."""
        mat, par = material(color)
        k = self.size
        w, h = w * k, h * k
        lit = emissive and mat == "window" or mat == "window" and color[0] > 200
        if mat in ("window", "hole", "door") and min(w, h) >= 1.8:
            depth = min({"window": 2.0, "hole": 6.0, "door": 1.6}[mat], min(w, h) * 0.5) if not par else par[0]
            uv = np.array([(0, 0), (w, 0), (w, h), (0, h)], float)
            P = self.xf(pts)
            ins = self.xf([inside])[0]
            n = self._normal(P)
            if np.dot(n, P.mean(axis=0) - ins) < 0:
                n = -n
            lin, seed = linear(color), self.rnd.random()
            m = "glow" if lit else mat
            for a, b, c in ((0, 1, 2), (0, 2, 3)):
                self._tri((P[a], P[b], P[c]), (n, n, n), (uv[a], uv[b], uv[c]), lin, m, seed, (w, h, depth))
            if mat == "window" and w > 3.5 and h > 4 and abs(n[2]) < 0.1 and self.sills:
                u = (P[1] - P[0]) / w
                m4 = np.eye(4)
                m4[:3, 0], m4[:3, 1], m4[:3, 2], m4[:3, 3] = u, n, (0, 0, 1), P[0]
                self.stack.append(m4)
                if np.linalg.det(m4[:3, :3]) < 0:
                    m4[:3, 0], m4[:3, 3] = -u, P[1]
                stone = shade(of((176, 168, 152), "concrete"), 0.85 + 0.2 * seed)
                self.box(-0.7, -0.6, -0.95, w + 0.7, 1.15, 0.05, stone)
                self.box(-0.4, -0.6, h - 0.05, w + 0.4, 0.45, h + 0.9, shade(stone, 0.94))
                self.stack.pop()
            return
        if mat in ("hole", "door", "window"):
            color = of(color, "rubber" if mat == "hole" else "paint")
        self.poly(pts, color, inside=inside, emissive=emissive, **kw)

    def decal_x(self, x, y0, y1, z0, z1, color, off=0.5, **kw):
        """Rectangle on a wall at x (visible from +x)."""
        kw.pop("casts", None)
        self._decal([(x + off, y0, z0), (x + off, y1, z0), (x + off, y1, z1), (x + off, y0, z1)], color, (x - 1, (y0 + y1) / 2, (z0 + z1) / 2),
                    abs(y1 - y0), abs(z1 - z0), **kw)

    def decal_y(self, y, x0, x1, z0, z1, color, off=0.5, **kw):
        """Rectangle on a wall at y (visible from +y)."""
        kw.pop("casts", None)
        self._decal([(x0, y + off, z0), (x1, y + off, z0), (x1, y + off, z1), (x0, y + off, z1)], color, ((x0 + x1) / 2, y - 1, (z0 + z1) / 2),
                    abs(x1 - x0), abs(z1 - z0), **kw)

    def decal_z(self, z, pts_xy, color, off=0.4, **kw):
        """Polygon on a roof surface at height z (visible from above)."""
        c = np.mean(pts_xy, axis=0)
        self.poly([(x, y, z + off) for x, y in pts_xy], color, inside=(c[0], c[1], z - 1), casts=False, **kw)

    def overlay(self, fn):
        """fn(draw, to_px) draws 2D on top of the image. to_px((x,y,z)) -> supersample pixel."""
        self.overlays.append((fn, self.M.copy()))


def furnish(sc):
    """Low walls and small machines on flat roofs, only where nothing else stands. The same roof always gets the same things."""
    if not sc.roofs or sc.furnished:
        return
    sc.furnished = True
    V = np.array(sc.tris, float)[:, :9].reshape(-1, 3, 3)
    lo, hi = V.min(axis=1), V.max(axis=1)
    if sc.things:
        t = np.array(sc.things, float)
        r = np.abs(t[:, 2:11]).max(axis=1)
        c = t[:, 11:14]
        lo, hi = np.r_[lo, c - r[:, None]], np.r_[hi, c + r[:, None]]

    def free(x0, y0, x1, y1, z, h):
        return not ((hi[:, 0] > x0) & (lo[:, 0] < x1) & (hi[:, 1] > y0) & (lo[:, 1] < y1) & (hi[:, 2] > z + 0.6) & (lo[:, 2] < z + h)).any()
    metal, light = of((150, 153, 154), "metal"), of((178, 176, 168), "panel", 40, 40)
    placed = []
    for x0, y0, x1, y1, z, top in list(sc.roofs):
        w, d = x1 - x0, y1 - y0
        if min(w, d) < 26:
            continue
        rnd = random.Random(int(x0 * 7 + y0 * 13 + z * 3 + w * 5 + d))
        rim = shade(top, 0.9)
        for a in ((x0, y0, x1, y0 + 2.2), (x0, y1 - 2.2, x1, y1), (x0, y0 + 2.2, x0 + 2.2, y1 - 2.2), (x1 - 2.2, y0 + 2.2, x1, y1 - 2.2)):
            if free(*a, z, 5):
                sc.box(a[0], a[1], z, a[2], a[3], z + 2.4, rim, top=of(shade(top, 1.25), "concrete"))
        for _ in range(min(9, 1 + int(w * d / 1500)) * 4):
            kind = rnd.choice(("fan", "fan", "pipe", "pipe", "hatch", "light", "duct"))
            a, b = {"fan": (7, 7), "pipe": (2.4, 2.4), "hatch": (6, 5), "light": (12, 7), "duct": (18, 3.4)}[kind]
            if rnd.random() < 0.5:
                a, b = b, a
            if w - a < 12 or d - b < 12:
                continue
            x, y = rnd.uniform(x0 + 4, x1 - 4 - a), rnd.uniform(y0 + 4, y1 - 4 - b)
            if not free(x - 2, y - 2, x + a + 2, y + b + 2, z, 12) or any(x < q[2] + 3 and x + a > q[0] - 3 and y < q[3] + 3 and y + b > q[1] - 3 and abs(z - q[4]) < 2 for q in placed):
                continue
            placed.append((x, y, x + a, y + b, z))
            if kind == "fan":
                sc.box(x, y, z + 0.6, x + a, y + b, z + 5.4, light)
                sc.prism(x + a / 2, y + b / 2, z + 5.4, z + 6.2, a * 0.36, (70, 72, 74), top=(44, 45, 47))
                sc.prism(x + a / 2, y + b / 2, z + 6.0, z + 6.6, a * 0.10, metal)
            elif kind == "pipe":
                sc.prism(x + 1.2, y + 1.2, z, z + rnd.uniform(4, 8), 0.95, metal)
                sc.prism(x + 1.2, y + 1.2, z + 7.4, z + 8.2, 1.7, metal)
            elif kind == "hatch":
                sc.box(x, y, z, x + a, y + b, z + 2.6, shade(metal, 0.8))
            elif kind == "light":
                sc.box(x, y, z, x + a, y + b, z + 1.8, metal, top=of((120, 146, 160), "glass", 4))
            else:
                sc.box(x, y, z + 1.0, x + a, y + b, z + 4.2, metal)
            if len(placed) > 14:
                break


def _inside(P, x, y):
    r, j = False, len(P) - 1
    for i in range(len(P)):
        if (P[i][1] > y) != (P[j][1] > y) and x < (P[j][0] - P[i][0]) * (y - P[i][1]) / (P[j][1] - P[i][1]) + P[i][0]:
            r = not r
        j = i
    return r


# ---------------------------------------------------------------- Path tracer
_HERE = Path(__file__).resolve().parent
TRACER = _HERE.parent / "build" / "tracer"


def build_tracer():
    """Compiles the path tracer if its sources are newer."""
    src = sorted((_HERE / "raytracer").glob("*"))
    if TRACER.exists() and all(TRACER.stat().st_mtime > s.stat().st_mtime for s in src):
        return
    TRACER.parent.mkdir(parents=True, exist_ok=True)
    tmp = TRACER.with_name(f"tracer-{os.getpid()}")
    subprocess.run(["g++", "-O3", "-march=native", "-fopenmp", "-fno-math-errno", "-fno-trapping-math", "-o", str(tmp), str(_HERE / "raytracer" / "tracer.cpp")],
                   check=True)
    tmp.replace(TRACER)


def render(scene, W, H, ox, oy, ground_shadow=True, under=False, catch=False, px=1, threads=1, samples=None):
    """
    Renders the scene to a W x H image (1x). (ox, oy) = image position of the 3D origin.
    px: pixels per unit. With px = 2 the image has twice the size and more detail.
    catch: the square ground plate only catches the shadow. under: a figure on open ground, its shadow falls on z = 0.
    Returns: PIL RGBA image.
    """
    global K
    K = px
    build_tracer()
    furnish(scene)
    w, h = round(W * px), round(H * px)
    shadow = ground_shadow and bool(catch or under)
    plate = scene.plate if catch and scene.plate else (-150, -150, 150, 150, 0)
    tris = np.array(scene.tris, np.float32).reshape(-1, 32)
    things = np.concatenate([np.array(scene.things, np.float32).reshape(-1, 18), *scene.many]).astype(np.float32)
    data = [struct.pack("<2i3f2i6f", w, h, ox, oy, px, samples or SAMPLES, int(shadow), *plate, scene.shift), struct.pack("<i", len(tris)), tris.tobytes(),
            struct.pack("<i", len(things)), things.tobytes(), struct.pack("<i", len(scene.bodies))]
    for melt, cell, seed, k, rows in scene.bodies:
        data += [struct.pack("<4fi", melt, cell / px * 1.4, seed, k, len(rows)), np.array(rows, np.float32).tobytes()]
    img = _trace(b"".join(data), w, h, threads)
    return _smoke(img, scene, ox, oy, px) if scene.overlays else img


CACHE = TRACER.parent / "sprite-cache"


def _trace(data, w, h, threads):
    """Runs the path tracer. A scene that has not changed is taken from the cache (tools/build, may be deleted any time)."""
    code = b"".join(s.read_bytes() for s in sorted((_HERE / "raytracer").glob("*")))
    kept = CACHE / f"{hashlib.sha1(code + data).hexdigest()}.png"
    if kept.exists():
        return Image.open(kept).convert("RGBA")
    out = subprocess.run([str(TRACER)], input=data, stdout=subprocess.PIPE, check=True, env={**os.environ, "OMP_NUM_THREADS": str(threads)}).stdout
    img = Image.frombuffer("RGBA", (w, h), out, "raw", "RGBA", 0, 1).copy()
    CACHE.mkdir(parents=True, exist_ok=True)
    tmp = kept.with_name(f"{os.getpid()}-{kept.name}")
    img.save(tmp, compress_level=1)
    tmp.replace(kept)
    return img


def _smoke(img, scene, ox, oy, px):
    """Smoke is drawn as discs and then blown apart: softened and torn by noise."""
    w, h = img.size
    layer = Image.new("RGBA", (w * SS, h * SS), (0, 0, 0, 0))
    dr = ImageDraw.Draw(layer, "RGBA")

    def to_px_factory(M):
        def to_px(p):
            P = (np.array([[*p, 1.0]]) @ M.T)[:, :3]
            sx, sy = project(P, ox, oy)
            return float(sx[0] * SS * px), float(sy[0] * SS * px)
        return to_px
    for fn, M in scene.overlays:
        fn(dr, to_px_factory(M))
    s = np.asarray(layer.resize((w, h), Image.BOX), np.float32)
    a = ndimage.gaussian_filter(s[..., 3] / 255, 1.5 * px)
    rnd = np.random.default_rng(5)
    noise = sum(ndimage.zoom(rnd.random((h // c + 3, w // c + 3)), c, order=3)[:h, :w] * k for c, k in ((int(9 * px), 0.55), (int(4 * px), 0.3), (int(2 * px), 0.15)))
    a = np.clip(a * (0.55 + 0.9 * np.clip((noise - 0.30) / 0.45, 0, 1)), 0, 0.88)
    gray = np.clip(0.80 + 0.35 * (noise - 0.5) + np.gradient(ndimage.gaussian_filter(a, px * 2), axis=1) * 3.0, 0.45, 1.05)
    base = np.array([s[..., k][s[..., 3] > 8].mean() if (s[..., 3] > 8).any() else 200 for k in range(3)])
    fg = np.dstack([np.clip(base[None, None] * gray[..., None], 0, 255), a * 255])
    out = _over(fg.astype(np.float32), np.asarray(img, np.float32))
    return Image.fromarray(np.clip(np.round(out), 0, 255).astype(np.uint8), "RGBA")


def _over(fg, bg):
    """Porter-Duff 'over' for straight (not premultiplied) RGBA float arrays 0..255."""
    fa, ba = fg[..., 3:4] / 255.0, bg[..., 3:4] / 255.0
    oa = fa + ba * (1 - fa)
    rgb = np.where(oa > 0, (fg[..., :3] * fa + bg[..., :3] * ba * (1 - fa)) / np.maximum(oa, 1e-6), 0)
    return np.concatenate([rgb, oa * 255], axis=-1)


def _downsample(img):
    """SSxSS block mean with premultiplied alpha (no dark edges)."""
    Hs, Ws, _ = img.shape
    H, W = Hs // SS, Ws // SS
    a = img[..., 3:4] / 255.0
    prem = img[..., :3] * a
    prem = prem.reshape(H, SS, W, SS, 3).mean(axis=(1, 3))
    am = a.reshape(H, SS, W, SS, 1).mean(axis=(1, 3))
    rgb = np.where(am > 0, prem / np.maximum(am, 1e-6), 0)
    return np.concatenate([rgb, am * 255], axis=-1)


# ---------------------------------------------------------------- 2D helpers
def ss_canvas(W, H):
    im = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 0))
    return im, ImageDraw.Draw(im)


def ss_finish(im):
    arr = np.asarray(im, np.float32)
    out = _downsample(arr)
    return Image.fromarray(np.clip(np.round(out), 0, 255).astype(np.uint8), "RGBA")


def alpha_bbox(images):
    """Common bounding box (x0, y0, x1, y1) of all images (visible pixels only)."""
    box = None
    for im in images:
        b = im.getchannel("A").point(lambda v: 255 if v > 3 else 0).getbbox()
        if b is None:
            continue
        box = b if box is None else (min(box[0], b[0]), min(box[1], b[1]), max(box[2], b[2]), max(box[3], b[3]))
    return box
