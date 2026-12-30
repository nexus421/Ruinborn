"""
Heads that can be looked at from close up: eyes with lids, brows and a mouth that show what somebody feels. x = forward, y = left, z = up, the origin is
the top of the neck. All sizes in units of 5 cm, slightly larger than life like all figures of the game.
"""
import functools
import math
import random

import numpy as np

from frame import merge, mix
from iso3d import Rz, S, Scene, T, of, shade

# How somebody feels: eyes open (1 = normal), brows up (-1 to 1) and their inner ends up (fear), mouth open, wide and at its corners up (-1 to 1).
MOODS = {
    "calm": dict(eyes=0.95, brow=0.0, fear=0.0, open=0.0, wide=0.0, smile=0.15),
    "happy": dict(eyes=0.80, brow=0.25, fear=0.0, open=0.18, wide=0.45, smile=0.95),
    "alarm": dict(eyes=1.35, brow=0.7, fear=0.35, open=0.30, wide=-0.2, smile=-0.25),
    "horror": dict(eyes=1.75, brow=1.0, fear=0.8, open=1.0, wide=-0.1, smile=-0.45),
    "crying": dict(eyes=0.45, brow=0.1, fear=1.0, open=0.45, wide=0.35, smile=-0.9),
    "hurt": dict(eyes=0.25, brow=-0.6, fear=0.7, open=0.22, wide=0.4, smile=-0.5),
    "relief": dict(eyes=0.75, brow=0.35, fear=0.55, open=0.10, wide=0.2, smile=0.55),
    "grim": dict(eyes=0.72, brow=-0.75, fear=-0.3, open=0.0, wide=0.1, smile=-0.2),
    "shout": dict(eyes=1.0, brow=-0.5, fear=-0.2, open=0.85, wide=0.25, smile=-0.1),
}


def mood(a, b=None, k=0.0):
    """A mood, or the way from one to the other."""
    return MOODS[a] if b is None else {n: MOODS[a][n] * (1 - k) + MOODS[b][n] * k for n in MOODS[a]}


# skin, hair, color of the eyes, style of the hair, shape
PEOPLE = {
    "father": dict(skin=(196, 146, 116), hair=(66, 48, 36), iris=(84, 108, 96), style="short", beard=True),
    "mother": dict(skin=(212, 164, 136), hair=(122, 66, 36), iris=(74, 104, 128), style="long", lashes=True, lips=(176, 84, 80), slim=True),
    "daughter": dict(skin=(216, 168, 140), hair=(134, 80, 44), iris=(78, 110, 134), style="tails", child=True, lashes=True),
    "son": dict(skin=(208, 158, 128), hair=(92, 62, 40), iris=(92, 92, 62), style="mop", child=True),
    "soldier_a": dict(skin=(178, 130, 100), hair=(46, 38, 32), iris=(82, 72, 54), style="helmet"),
    "soldier_b": dict(skin=(142, 100, 76), hair=(32, 28, 26), iris=(64, 48, 36), style="helmet"),
    "soldier_c": dict(skin=(202, 154, 124), hair=(96, 74, 50), iris=(80, 102, 122), style="helmet", lashes=True),
}


def _tube(points, radii, color):
    return [(tuple(a), ra, tuple(b), rb, color, 0.0) for a, b, ra, rb in zip(points, points[1:], radii, radii[1:])]


def head(who, feel, gaze=(0.0, 0.0), blink=0.0, detail=1.0):
    """Returns a function that draws the head into a scene. [gaze]: where the eyes look, to the left and up in degrees."""
    p = PEOPLE[who]
    child = p.get("child", False)
    size = S(0.94, 0.98, 0.83) if child else S(1.06)                                     # the face of a child is short and wide

    def draw(sc):
        with sc.push(size):
            _head(sc, p, feel, gaze, blink, child, detail)
    return draw


def _head(sc, p, m, gaze, blink, child, detail):
    skin = of(p["skin"], "skin")
    drop = m["open"] * 0.34
    round_ = 0.10 if child else 0.0
    slim = 0.86 if p.get("slim") else 0.93 if child else 1.0
    q = []

    def cone(a, ra, b, rb):
        q.append((a, ra, b, rb, skin, 0.0))

    def ball(a, r):
        cone(a, r, (a[0], a[1], a[2] + 0.01), r)
    cone((-0.55, 0, 3.05), 1.62, (0.28, 0, 3.08), 1.50)                                  # skull and forehead
    cone((1.00, -0.42, 3.22), 0.80, (1.00, 0.42, 3.22), 0.80)
    cone((0.98, 0, 2.15), 0.80, (1.02, 0, 1.12 - drop * 0.4), 0.70)                      # middle of the face
    cone((0.15, 0, 1.75), 1.18 * slim, (0.35, 0, 0.98 - drop * 0.5), 0.82 * slim)
    for s in (-1, 1):
        ball((1.08 - round_, s * 0.70, 1.78), 0.40 + round_ * 1.4)                        # cheeks, a smile pushes them up
        ball((1.14, s * 0.64, 1.62 + 0.18 * max(0, m["smile"])), 0.35 + round_ + 0.07 * max(0, m["smile"]))
        cone((-0.10, s * 1.02 * slim, 1.45), 0.42, (0.92, s * 0.52 * slim, 0.50 - drop), 0.40 + round_ * 0.5)
        cone((1.60, s * 0.20, 2.88), 0.17, (1.34, s * 0.96, 2.82), 0.19)                  # above the eyes
        cone((-0.12, s * 1.60, 2.72), 0.17, (-0.20, s * 1.62, 1.98), 0.12)                # ears
        ball((-0.22, s * 1.72, 2.60), 0.13)
    cone((1.20, -0.17 * slim, 0.36 - drop + round_), 0.36 * slim, (1.20, 0.17 * slim, 0.36 - drop + round_), 0.36 * slim)   # chin
    nose = 0.80 if child else 1.0
    cone((1.66, 0, 2.52), 0.15 * nose, (1.66 + 0.42 * nose, 0, 1.76), 0.18 * nose)
    ball((1.68 + 0.44 * nose, 0, 1.68), 0.20 * nose)
    for s in (-1, 1):
        ball((1.80 + 0.12 * nose, s * 0.19 * nose, 1.61), 0.13 * nose)
    cone((-0.35, 0, 0.9), 0.95, (-0.5, 0, -1.7), 0.98)                                   # neck
    sc.body(q, 0.20, 0.055 * detail, 0.3)
    _eyes(sc, p, m, gaze, blink, skin, 1.24 if child else 1.12 if p.get("lashes") else 1.04, detail)
    _mouth(sc, p, m, skin, detail)
    _hair(sc, p, child, drop, detail)


def _eyes(sc, p, m, gaze, blink, skin, big, detail):
    r = 0.31 * big
    opened = max(0.02, m["eyes"] * (1 - blink))
    lid, lash = shade(skin, 0.90), of((34, 27, 24), "rubber")
    brow = of(p["hair"], "fur")
    for s in (-1, 1):
        c = np.array((1.40, s * 0.60, 2.42))
        with sc.push(T(*c) @ Rz(s * 7)):
            sc._ball(0, 0, 0, r, of((226, 220, 212), "gloss"), 0.0, 1.0, False)
            a, b = math.radians(gaze[0]), math.radians(gaze[1])
            d = np.array((math.cos(a) * math.cos(b), math.sin(a) * math.cos(b), math.sin(b)))
            sc._ball(*(d * r * 0.66), r * 0.47, of(p["iris"], "gloss"), 0.0, 1.0, False)
            sc._ball(*(d * r * 0.93), r * 0.235, of((8, 7, 8), "gloss"), 0.0, 1.0, False)
            sc._ball(*(d * r * 1.10 + np.array((0.02, 0.075, 0.085)) * big), 0.026 * big, (255, 255, 255), 0.0, 1.0, True)

            def edge(top, more=0.0, out=1.0, n=9):
                """Points along a lid, from the inner to the outer corner."""
                pts = []
                for i in range(n):
                    u = i / (n - 1) * 2 - 1
                    az = math.radians(u * 66)
                    up = (42 * opened - 2) * (1 - u * u) + 4 * u if top else (-25 * min(1.25, max(0.6, opened)) - 5) * (1 - u * u) + 4 * u
                    el = math.radians(up + more * (1 - 0.35 * u * u))
                    k = r * 1.07 * out
                    pts.append((k * math.cos(el) * math.cos(az), s * k * math.cos(el) * math.sin(az), k * math.sin(el)))
                return pts
            rows = []
            for top in (True, False):
                folds = ((0, 1.0, 0.048), (15, 1.0, 0.07), (31, 0.97, 0.10), (50, 0.92, 0.13)) if top else ((0, 0.99, 0.040), (15, 0.95, 0.055), (32, 0.86, 0.07))
                for more, out, thick in folds:
                    rows += _tube(edge(top, more if top else -more, out), [thick * big] * 9, lid)
            sc.body(rows, 0.09, 0.040 * detail, 0.6)
            w = 0.034 if p.get("lashes") else 0.022
            sc.body(_tube(edge(True, -4, 1.12), [w * 0.6] + [w] * 6 + [w * 1.25, w * 0.7], lash), 0.02, 0.026 * detail, 0.1)
        up, tilt = m["brow"] * 0.17, m["fear"] * 0.15
        pts = [(1.86, s * 0.22, 2.96 + up + tilt), (1.84, s * 0.50, 3.06 + up + tilt * 0.4), (1.72, s * 0.80, 3.06 + up - tilt * 0.3), (1.47, s * 1.08, 2.94 + up * 0.8 - tilt * 0.7)]
        k = 0.8 if p.get("lashes") or p.get("child") else 1.05
        sc.body(_tube(pts, [0.085 * k, 0.10 * k, 0.085 * k, 0.045 * k], brow), 0.05, 0.035 * detail, 0.2)


def _mouth(sc, p, m, skin, detail):
    w = 0.46 + 0.12 * m["wide"] - 0.05 * m["open"]
    o, c = m["open"], m["smile"]
    lips = of(p.get("lips") or mix(p["skin"], (150, 66, 60), 0.42), "gloss" if p.get("lips") else "skin")
    z0 = 1.08
    upper, lower = [], []
    for i in range(9):
        u = i / 8 * 2 - 1
        corner = c * 0.17 * u * u * abs(u)
        x = 1.735 - 0.36 * u * u * (w / 0.46)
        upper.append((x + 0.015, u * w, z0 + o * 0.16 * (1 - u * u) + corner + 0.022 * math.cos(u * 9)))
        lower.append((x - 0.02 - o * 0.10, u * w, z0 - 0.085 - o * 0.60 * (1 - u ** 4) + corner))
    if o > 0.05:
        with sc.push(T(1.70 - o * 0.07, 0, z0 - 0.03 - o * 0.21) @ S(0.16, w * 0.93, 0.04 + o * 0.35)):
            sc._ball(0, 0, 0, 1.0, of((38, 13, 13), "rubber"), 0.0, 1.0, False)
        if o > 0.14:
            with sc.push(T(1.79 - o * 0.06, 0, z0 + o * 0.075 - 0.03 * max(0, c)) @ S(0.075, w * (0.62 + 0.18 * max(0, c)), 0.035 + o * 0.055 + 0.055 * max(0, c))):
                sc._ball(0, 0, 0, 1.0, of((222, 214, 198), "gloss"), 0.0, 1.0, False)
    thin = [0.040, 0.058, 0.066, 0.070, 0.066, 0.070, 0.066, 0.058, 0.040]
    sc.body(_tube(upper, thin, lips), 0.035, 0.032 * detail, 0.4)
    sc.body(_tube(lower, [t * 1.18 for t in thin], lips), 0.035, 0.032 * detail, 0.5)
    if p.get("beard"):
        hair = of(shade(p["hair"], 1.08), "fur")
        rows = []
        for s in (-1, 1):
            rows += _tube([(1.86, s * 0.05, z0 + 0.27 + o * 0.12), (1.76, s * 0.32, z0 + 0.20 + o * 0.10 + c * 0.03), (1.48, s * 0.56, z0 - 0.04 - o * 0.15 + c * 0.10)], [0.085, 0.095, 0.05], hair)
            drop = o * 0.34
            rows += _tube([(1.42, s * 0.55, z0 - 0.12 - o * 0.2), (1.28, s * 0.42, 0.50 - drop), (1.40, s * 0.12, 0.30 - drop)], [0.07, 0.16, 0.24], hair)
            rows += _tube([(1.30, s * 0.46, 0.46 - drop), (0.78, s * 0.94, 0.66 - drop * 0.7), (0.20, s * 1.36, 1.40), (0.12, s * 1.50, 2.35)], [0.17, 0.18, 0.16, 0.13], hair)
        sc.body(rows, 0.12, 0.05 * detail, 0.7)


def _hair(sc, p, child, drop, detail):
    hair = of(p["hair"], "fur")
    q = []

    def cone(a, ra, b, rb):
        q.append((a, ra, b, rb, hair, 0.05))
    style = p["style"]
    if style == "helmet":
        return
    cone((-0.68, 0, 3.12), 1.66, (0.10, 0, 3.42), 1.50)
    cone((-0.95, 0, 2.6), 1.42, (-0.95, 0, 1.6), 1.0)
    for s in (-1, 1):
        cone((-0.35, s * 0.85, 2.95), 0.92, (0.45, s * 0.80, 3.62), 0.62)
    if style == "short":
        cone((0.55, -0.75, 3.92), 0.48, (0.85, 0.65, 4.05), 0.55)
        cone((1.05, -0.55, 3.86), 0.34, (1.15, 0.50, 3.98), 0.38)
    elif style == "mop":
        for i, y in enumerate((-0.85, -0.35, 0.2, 0.7)):
            cone((0.55, y, 4.0), 0.55, (1.42, y + 0.22, 3.42 + 0.06 * (i % 2)), 0.20)
        cone((-0.6, 0.2, 4.35), 0.6, (0.3, -0.3, 4.55), 0.45)
        for s in (-1, 1):
            cone((0.1, s * 1.35, 3.1), 0.42, (0.15, s * 1.48, 2.25), 0.22)
    elif style == "long":
        for s in (-1, 1):
            cone((0.72, s * 0.62, 3.86), 0.52, (0.92, s * 1.16, 3.05), 0.28)
            cone((0.92, s * 1.16, 3.05), 0.28, (0.52, s * 1.52, 1.75), 0.34)
            cone((0.52, s * 1.52, 1.75), 0.36, (0.25, s * 1.42, 0.15), 0.40)
            cone((0.25, s * 1.42, 0.15), 0.40, (0.40, s * 1.30, -1.25), 0.24)
        cone((-1.15, 0, 2.2), 1.30, (-1.45, 0, -0.6), 0.95)
        cone((-1.45, 0, -0.6), 0.95, (-1.35, 0, -1.9), 0.50)
    elif style == "tails":
        cone((0.62, -0.52, 3.96), 0.46, (1.18, 0.10, 3.70), 0.26)
        cone((0.62, 0.52, 3.96), 0.46, (1.12, 0.70, 3.42), 0.24)
        for s in (-1, 1):
            cone((0.55, s * 1.05, 3.35), 0.45, (0.25, s * 1.48, 2.55), 0.26)
            cone((-0.95, s * 1.55, 2.55), 0.40, (-1.25, s * 2.35, 1.55), 0.46)
            cone((-1.25, s * 2.35, 1.55), 0.46, (-1.20, s * 2.55, -0.35), 0.16)
    sc.body(q, 0.30, 0.07 * detail, 0.8)
    merge(sc, _locks(style, p["hair"]))
    if style == "tails":
        for s in (-1, 1):
            sc._ball(-1.02, s * 1.78, 2.35, 0.24, of((178, 60, 74), "gloss"), 0.0, 1.0, False)


@functools.lru_cache(None)
def _locks(style, color):
    sc = Scene()
    _strands(sc, style, of(color, "fur"))
    return sc


def _strands(sc, style, hair):
    """Locks of hair as narrow bands that follow the head, so that it does not look like a cap."""
    rnd = random.Random(len(style) * 13)
    middle = np.array((-0.28, 0.0, 3.08))

    def over(az, down, lift=1.0):
        """Point above the skull: [az] around the head from the front, [down] from its top, both in degrees."""
        a, b = math.radians(az), math.radians(down)
        r = np.array((2.22 if abs(az) > 90 else 2.10, 1.80, 2.02)) * lift
        return middle + r * (math.sin(b) * math.cos(a), math.sin(b) * math.sin(a), math.cos(b))

    def band(pts, w, k):
        c = shade(hair, k)
        rows = []
        for i, a in enumerate(pts):
            t = pts[min(i + 1, len(pts) - 1)] - pts[max(0, i - 1)]
            n = a - np.array((middle[0], 0.0, min(a[2], middle[2])))
            n = n / max(np.linalg.norm(n), 1e-6)
            side = np.cross(t, n)
            side = side / max(np.linalg.norm(side), 1e-6) * w * (1 - 0.75 * (i / (len(pts) - 1)) ** 2)
            rows.append((a - side, a + side, n))
        for (a, b, n), (c1, d, m) in zip(rows, rows[1:]):
            P = sc.xf([a, b, d, c1])
            sc._add(P, c, None, normals=[sc.M[:3, :3] @ n, sc.M[:3, :3] @ n, sc.M[:3, :3] @ m, sc.M[:3, :3] @ m], seed=0.3)
    if style in ("short", "mop"):
        for _ in range(420 if style == "short" else 520):
            az, down = rnd.uniform(-180, 180), math.degrees(math.acos(rnd.uniform(0.02, 1.0)))
            front = max(0.0, math.cos(math.radians(az)))
            if down > 88 - 46 * front ** 0.7:
                continue
            turn, long = (rnd.gauss(26, 16), rnd.uniform(26, 44)) if style == "short" else (rnd.gauss(0, 46), rnd.uniform(26, 52))
            pts = [over(az + turn * k * (1 if az > 0 else -1), down + long * k * (0.65 if style == "short" else 1.0), 1.0 + 0.05 * math.sin(math.pi * k) + 0.02 * rnd.random()) for k in (0, 0.33, 0.66, 1)]
            band(pts, rnd.uniform(0.045, 0.085), rnd.uniform(0.70, 1.30))
    else:
        for _ in range(620):
            az = rnd.uniform(34, 180) * rnd.choice((-1, 1))
            s = 1 if az > 0 else -1
            pts = [over(az * (0.5 + 0.5 * k), 8 + (84 - 8) * k, 1.0 + 0.03 * rnd.random()) for k in (0, 0.2, 0.4, 0.6, 0.8, 1.0)]
            if style == "long":
                e = pts[-1]
                end = rnd.uniform(-1.9, -0.7) if abs(az) > 80 else rnd.uniform(-1.4, -0.4)
                wave = rnd.uniform(0, 6)
                for k in (0.25, 0.5, 0.75, 1.0):
                    pts.append(np.array((e[0] * (1 - 0.15 * k) + 0.07 * math.sin(4 * k + wave), e[1] * (1 - 0.10 * k) + 0.06 * math.sin(5 * k + wave), e[2] + (end - e[2]) * k)))
            else:
                # Drawn back to the tie.
                tie = np.array((-1.0, s * 1.72, 2.42))
                pts = [p * (1 - w) + tie * w for p, w in zip(pts, (0, 0.08, 0.25, 0.5, 0.78, 1.0))]
            band(pts, rnd.uniform(0.05, 0.10), rnd.uniform(0.68, 1.30))
        if style == "tails":
            for s in (-1, 1):
                for _ in range(70):
                    u, v = rnd.uniform(-1, 1), rnd.uniform(0, 6.28)
                    way = [np.array((-1.02, s * 1.80, 2.32)), np.array((-1.20, s * 2.25, 1.75)), np.array((-1.25, s * 2.50, 0.95)), np.array((-1.20, s * 2.58, -0.45 + 0.35 * u))]
                    fat = (0.18, 0.44, 0.42, 0.08)
                    band([q + f * np.array((math.cos(v), math.sin(v), 0.1 * u)) for q, f in zip(way, fat)], rnd.uniform(0.04, 0.08), rnd.uniform(0.70, 1.30))
