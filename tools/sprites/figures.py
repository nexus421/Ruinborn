"""
Bodies of people and zombies: round cones along a skeleton that melt into each other (raytracer/bodies.h), plus equipment of boxes and cylinders.
The poses are those of gait.py, angles in degrees. x = forward, y = left, one unit is about 5 cm.
"""
import math

import numpy as np

from iso3d import Rx, Ry, Rz, S, T, made, of, shade

STOUT, BRIGHT = 1.10, 1.24
HIP, THIGH, SHIN = 16.6, 8.1, 7.6
UPPER, LOWER = 6.0, 5.6
STEEL = of((58, 60, 64), "metal")
POLYMER = of((38, 39, 41), "rubber")
TEETH = of((206, 196, 168), "bone")
HOT = of((255, 122, 40), "ember")


def _at(M, p):
    return (M @ np.array([*p, 1.0]))[:3]


class Figure:
    """Collects cones and equipment first: only then it is known how high the figure has to stand so that its feet touch the ground."""

    def __init__(self, sc, seed):
        self.sc, self.seed = sc, seed
        self.fingers = 0                                    # curl of the fingers from 0.1 to 1, 0 = hands without any, as small as in the game
        self.cones, self.gear = [], []

    def cone(self, M, a, ra, b, rb, color, fold=0.0):
        self.cones.append((_at(M, a), ra, _at(M, b), rb, color, fold))

    def ball(self, M, a, r, color):
        self.cone(M, a, r, (a[0], a[1], a[2] + 0.02), r, color)

    def limb(self, M, a, b, ra, rm, rb, color, fold=0.0, at=0.38):
        """Muscle: thickest at [at] of its length."""
        a, b = np.array(a, float), np.array(b, float)
        m = a + (b - a) * at
        self.cone(M, a, ra, m, rm, color, fold)
        self.cone(M, m, rm, b, rb, color, fold)

    def add(self, M, fn):
        """fn(sc) draws equipment in the frame M."""
        self.gear.append((M, fn))

    def draw(self, melt=0.8, lift=True):
        """[lift]: the lowest point touches the ground. Without it the origin stays where it is."""
        # A little stouter and brighter than real, so that a figure of 60 pixels still stands out from the ground.
        self.cones = [(a, ra * STOUT, b, rb * STOUT, shade(c, BRIGHT), fold) for a, ra, b, rb, c, fold in self.cones]
        low = min(min(a[2] - ra, b[2] - rb) for a, ra, b, rb, _, _ in self.cones)
        up = T(0, 0, -low if lift else 0)
        with self.sc.push(up):
            self.sc.body(self.cones, melt, 0.42, self.seed)
            for M, fn in self.gear:
                with self.sc.push(M):
                    fn(self.sc)


def two_bones(a, target, l1, l2, pole):
    """Elbow or knee between [a] and [target], bent towards [pole]. Returns joint and end."""
    a, target, pole = (np.array(v, float) for v in (a, target, pole))
    d = target - a
    L = min(np.linalg.norm(d), (l1 + l2) * 0.985)
    u = d / max(np.linalg.norm(d), 1e-6)
    end = a + u * L
    x = (l1 * l1 - l2 * l2 + L * L) / (2 * L)
    h = math.sqrt(max(0.0, l1 * l1 - x * x))
    p = pole - u * (pole @ u)
    p /= max(np.linalg.norm(p), 1e-6)
    return a + u * x + p * h, end


def leg(f, M, side, ang, w, pants, boots, thick=1.0, torn=None, stiff=False, knee=None):
    """[ang]: of the hip, [knee]: how far it is bent, without it as much as somebody needs who stands like this."""
    y = side * 1.95 * w
    given = knee is not None
    if not given:
        knee = (4 if stiff else 7) + max(0.0, -ang) * (0.5 if stiff else 1.05)
    a, b = math.radians(ang), math.radians(ang - knee)
    k = (math.sin(a) * THIGH, y + side * 0.25, -math.cos(a) * THIGH)
    e = (k[0] + math.sin(b) * SHIN, y + side * 0.35, k[2] - math.cos(b) * SHIN)
    q = thick
    f.limb(M, (0, y, 0.2), k, 1.95 * q, 1.90 * q, 1.35 * q, pants, 0.22)
    shin = torn or pants
    f.limb(M, k, e, 1.32 * q, 1.42 * q, (0.82 if torn else 1.12) * q, shin, 0.0 if torn else 0.26, 0.3)
    if torn:
        f.cone(M, k, 1.4 * q, tuple(np.array(k) + (np.array(e) - np.array(k)) * 0.24), 1.55 * q, pants, 0.3)
    pitch = math.radians(max(-38.0, min(20.0, (ang - knee) * 0.6)) if given else max(-26.0, min(18.0, (ang - knee) * 0.55)))
    fx, fz = math.cos(pitch), math.sin(pitch)
    f.cone(M, (e[0], e[1], e[2]), 1.12 * q, (e[0] - 0.4, e[1], e[2] - 1.1), 1.15 * q, boots)
    f.cone(M, (e[0] - 0.5, e[1], e[2] - 1.35), 1.0 * q, (e[0] + 2.7 * fx, e[1] + side * 0.3, e[2] - 1.5 + 2.7 * fz), 0.78 * q, boots)


def arm(f, M, shoulder, elbow, hand, r, sleeve, skin, bare=0.0, fold=0.2, glove=None, claws=0.0, bone=TEETH):
    """[bare]: how much of the forearm the sleeve leaves free."""
    f.limb(M, shoulder, elbow, 1.45 * r, 1.42 * r, 1.0 * r, sleeve, fold)
    e, h = np.array(elbow, float), np.array(hand, float)
    m = e + (h - e) * (1 - bare)
    f.limb(M, e, m if bare < 1 else h, 1.02 * r, 1.08 * r, 0.80 * r, sleeve if bare < 1 else skin, fold if bare < 1 else 0, 0.3)
    if 0 < bare < 1:
        f.cone(M, m, 0.78 * r, h, 0.62 * r, skin)
    u = (h - e) / max(np.linalg.norm(h - e), 1e-6)
    side = np.cross(u, (0, 0, 1.0) if abs(u[2]) < 0.9 else (1.0, 0, 0))
    side /= np.linalg.norm(side)
    palm = h + u * 0.9 * r
    if f.fingers and not claws:
        f.add(M, lambda s: hand_of(s, h, u, side, r, glove or skin, f.fingers))
        return palm
    f.cone(M, h, 0.68 * r, palm, 0.82 * r, glove or skin)
    if claws:
        for i in (-1, 0, 1):
            tip = palm + (u * 1.9 + side * i * 0.85 + np.array((0, 0, -0.7))) * r
            f.cone(M, palm + side * i * 0.5 * r, 0.34 * r, tip, 0.24 * r, skin)
            f.cone(M, tip, 0.24 * r, tip + (u * 0.9 + np.array((0, 0, -0.9))) * claws, 0.05, bone)
    else:
        f.cone(M, palm, 0.62 * r, palm + (u * 1.1 + np.array((0, 0, -0.35))) * r, 0.42 * r, glove or skin)
    return palm


def hand_of(sc, wrist, u, side, r, color, curl):
    """A hand with fingers for the film. [u]: where the arm points to, [side]: across the back of the hand, [curl]: how far it is closed."""
    color = shade(color, BRIGHT)
    down = np.cross(side, u)
    down = down if down[2] < 0 else -down
    rows = []

    def cone(a, ra, b, rb):
        rows.append((tuple(a), ra * r, tuple(b), rb * r, color, 0.0))
    cone(wrist - u * 0.2 * r, 0.66, wrist + u * 0.45 * r, 0.62)
    for i in range(4):
        base = wrist + (u * 1.05 + side * (i - 1.5) * 0.44) * r
        cone(wrist + (u * 0.35 + side * (i - 1.5) * 0.26) * r, 0.44, base, 0.33)
        a, p = 0.0, base
        for length, thick in ((0.62, 0.29), (0.50, 0.26), (0.40, 0.21)):
            a += curl * 1.35
            q = p + (u * math.cos(a) + down * math.sin(a)) * length * r * (1.0 if i in (1, 2) else 0.86)
            cone(p, thick + 0.03, q, thick)
            p = q
    t = -side if (-side)[2] > side[2] else side
    a = wrist + (u * 0.35 + t * 0.45 + down * 0.15) * r
    b = a + (u * 0.55 + t * 0.40 + down * 0.30 * curl) * r
    cone(a, 0.36, b, 0.29)
    cone(b, 0.29, b + (u * 0.50 + t * 0.05 + down * 0.35 * curl) * r, 0.22)
    sc.body(rows, 0.13, 0.10, 0.4)


def collar(sc, color):
    """Collar of the people in the film. Covers the rough edge between cloth and skin."""
    color = shade(color, BRIGHT * 0.94)
    n = 18
    ring = [(0.10 + 1.40 * math.cos(a), 1.50 * math.sin(a), 12.52 - 0.40 * math.cos(a)) for a in (math.tau * i / n for i in range(n))]
    sc.body([(ring[i], 0.46, ring[(i + 1) % n], 0.46, color, 0.0) for i in range(n)], 0.15, 0.10, 0.4)


def swing(shoulder, ang, side_ang, side, l1, l2, bend):
    """Elbow and hand of an arm that hangs at an angle: 0 = down, 90 = forward, 180 = up."""
    a, s = math.radians(ang), math.radians(side_ang)
    d = np.array((math.sin(a), side * math.sin(s) * math.cos(a * 0.5), -math.cos(a) * math.cos(s)))
    d /= np.linalg.norm(d)
    b = math.radians(ang + bend)
    g = np.array((math.sin(b), side * math.sin(s) * 0.4, -math.cos(b)))
    g /= np.linalg.norm(g)
    e = np.array(shoulder, float) + d * l1
    return e, e + g * l2


# ---------------------------------------------------------------- People
# Tools for two hands: length of the handle behind and in front of the middle of the grip.
TOOLS = {"hoe": (5.0, 21.5), "axe": (3.5, 12.0)}


def rifle(sc, p0, p1, long=False, wood=False):
    """Assault or marksman rifle from the butt p0 to the muzzle p1."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    L = np.linalg.norm(p1 - p0)
    u = (p1 - p0) / L
    ref = np.array([0, 0, 1.0]) if abs(u[2]) < 0.95 else np.array([1.0, 0, 0])
    s = np.cross(ref, u)
    s /= np.linalg.norm(s)
    m = np.eye(4)
    m[:3, 0], m[:3, 1], m[:3, 2], m[:3, 3] = u, s, np.cross(u, s), p0
    furniture = of((92, 66, 44), "wood") if wood else POLYMER
    with sc.push(m):
        sc.box(0, -0.45, -1.2, L * 0.22, 0.45, 0.45, furniture)
        sc.box(L * 0.20, -0.5, -0.65, L * 0.52, 0.5, 0.75, STEEL)
        sc.box(L * 0.24, -0.35, -2.1, L * 0.30, 0.35, -0.5, furniture)
        sc.box(L * 0.40, -0.35, -2.9, L * 0.47, 0.35, -0.5, POLYMER)
        sc.box(L * 0.52, -0.5, -0.5, L * 0.76, 0.5, 0.5, furniture)
        with sc.push(T(L * 0.7, 0, 0.1) @ Ry(90)):
            sc.prism(0, 0, 0, L * 0.3, 0.27, STEEL)
        if long:
            with sc.push(T(L * 0.30, 0, 1.45) @ Ry(90)):
                sc.prism(0, 0, 0, L * 0.2, 0.55, POLYMER)
        else:
            sc.box(L * 0.33, -0.3, 0.7, L * 0.42, 0.3, 1.35, POLYMER)


def person(sc, kind, pose, c, soldier):
    """[c]: colors of models.HUMAN_COLORS."""
    g = pose.get
    f = Figure(sc, sum(map(ord, kind)) * 0.37)
    f.fingers = g("fingers", 0)
    root = Rz(g("yaw", 0))
    fall = g("fall", 0)
    if fall:
        root = root @ Ry(fall)
    sit = g("sit", False)
    hips = root @ T(0, 0, 0 if sit else HIP)
    cloth = lambda k: of(c[k], "camo" if kind == "soldier" else "cloth")
    skin, boots = of(c["skin"], "skin"), of(c["boots"], "rubber")
    pants, shirt, sleeve = cloth("pants"), cloth("shirt"), cloth("sleeve")
    robe = kind == "hero_zeus"
    for side, key in ((1, "L"), (-1, "R")):
        leg(f, hips, side, g("leg" + key, 0), 1.0, pants, boots, knee=g("knee" + key))
    M = hips @ Ry(g("lean", 0) + (3 if soldier else 1)) @ Rx(g("roll", 0)) @ Rz(g("twist", 0))
    f.cone(M, (-0.1, -1.1, 0.4), 2.25, (-0.1, 1.1, 0.4), 2.25, pants, 0.1)
    f.cone(M, (0, 0, 1.6), 2.35, (0.1, 0, 5.2), 2.45, shirt, 0.25)
    f.cone(M, (0.15, -1.75, 8.2), 2.65, (0.15, 1.75, 8.2), 2.65, shirt, 0.2)
    f.cone(M, (0, -3.0, 10.9), 1.55, (0, 3.0, 10.9), 1.55, shirt, 0.12)
    f.cone(M, (0, 0, 11.6), 1.15, (0.35, 0, 14.0), 1.05, skin)
    H = M @ T(0.4, 0, 13.6) @ Rz(g("head_yaw", 0) - g("twist", 0)) @ Rx(g("head_roll", 0)) @ Ry(g("head_pitch", 0))
    if g("head"):                                       # the film has heads of its own, see tools/film/face.py
        f.add(H, g("head"))
        f.add(M, lambda s: collar(s, shirt))
    else:
        f.cone(H, (0.45, 0, 1.1), 1.42, (0.1, 0, 2.7), 1.98, skin)
        f.cone(H, (1.75, 0, 1.6), 0.36, (1.55, 0, 2.5), 0.22, skin)
        for s in (-1, 1):
            f.ball(H, (1.72, s * 0.68, 2.55), 0.22, of((34, 28, 26), "rubber"))
            f.ball(H, (0.0, s * 1.9, 2.1), 0.42, skin)
    hair = {"settler": (74, 54, 38), "settler_b": (46, 36, 30), "hero_rhea": (124, 58, 36), "hero_kaya": (44, 34, 30), "hero_nova": (176, 150, 104),
            "hero_hermes": (170, 128, 70)}.get(kind, (58, 46, 38))
    hair = of(hair, "fur")
    if kind in ("settler", "settler_b", "hero_rhea", "hero_kaya", "hero_nova"):
        f.cone(H, (-0.55, 0, 2.6), 2.02, (0.05, 0, 3.3), 1.75, hair)
        if kind != "settler":
            f.cone(H, (-1.2, 0, 2.2), 1.6, (-1.5, 0, -1.4), 0.9, hair)
    weapon = g("weapon")
    # ---- Arms
    sh = {1: (0, 4.05, 10.7), -1: (0, -4.05, 10.7)}
    if weapon == "carry":
        p0, p1 = np.array((3.4, -4.6, 3.6)), np.array((4.5, 4.4, 13.2))
        hand = {-1: p0 + (p1 - p0) * 0.28 + (0.1, 0, -0.4), 1: p0 + (p1 - p0) * 0.62 + (0.2, 0, -0.5)}
        pole = {-1: (-1, -1.2, -0.6), 1: (-0.4, 1.3, -1.0)}
    elif weapon == "aim":
        p0, p1 = np.array((1.6, -2.3, 11.3)), np.array((21.5, -2.0, 11.9))
        hand = {-1: (6.6, -2.4, 9.9), 1: (11.6, -1.7, 10.9)}
        pole = {-1: (0, -1.4, -1), 1: (0, 0.9, -1.2)}
    elif g("tool") in TOOLS:                             # both hands on the handle
        a, b, back, front = math.radians(g("grip")), math.radians(g("pole")), *TOOLS[g("tool")]
        d = np.array((math.sin(b), 0, -math.cos(b)))
        q = np.array((1.6, -0.6, 10.2)) + np.array((math.sin(a), 0, -math.cos(a))) * 7.0
        p0, p1 = q - d * back, q + d * front
        hand = {-1: q - d * 2.4 + (0, -0.7, 0), 1: q + d * 2.4 + (0, 0.7, 0)}
        pole = {-1: (-0.6, -1.2, -0.8), 1: (-0.6, 1.2, -0.8)}
    else:
        hand = None
    bare = 0.35 if kind in ("settler", "settler_b") else 0.0
    glove = of((62, 56, 46), "rubber") if soldier or kind == "worker" else None
    palms = {}
    for side, key in ((1, "armL"), (-1, "armR")):
        if hand is not None:
            e, h = two_bones(sh[side], hand[side], UPPER, LOWER, pole[side])
        else:
            a = g(key, 0)
            e, h = swing(sh[side], a, g(key + "_side", 8), side, UPPER, LOWER, g(key + "_bend", 24 + max(0, 60 - abs(a - 60)) * 0.5))
        palms[side] = arm(f, M, sh[side], e, h, 1.0, sleeve, skin, bare, glove=glove)
    # ---- Equipment
    if soldier and not robe and kind != "hero_hermes":
        vest = of(shade(c["shirt"], 0.66), "cloth")
        f.cone(M, (0.25, -1.6, 4.6), 2.62, (0.25, 1.6, 4.6), 2.62, vest)
        f.cone(M, (0.35, -1.65, 8.3), 2.86, (0.35, 1.65, 8.3), 2.86, vest)

        def pouches(s):
            for y in (-2.9, -1.0, 0.9):
                s.box(2.6, y, 3.0, 3.75, y + 1.6, 5.7, shade(vest, 0.86))
            s.box(-0.9, 3.9, -0.6, 1.0, 4.9, 2.4, shade(vest, 0.8))
            s.box(-2.9, -3.2, 1.6, 2.9, 3.2, 2.5, of(c["belt"], "rubber"))
        f.add(M, pouches)
        pack = of(shade(c["pants"], 0.9), "cloth")
        f.cone(M, (-3.6, -1.3, 4.2), 1.75, (-3.6, 1.3, 4.2), 1.75, pack, 0.2)
        f.cone(M, (-3.7, -1.2, 8.4), 1.7, (-3.7, 1.2, 8.4), 1.7, pack, 0.2)
        roll = of((112, 104, 78), "cloth")
        f.cone(M, (-3.6, -2.9, 10.9), 0.95, (-3.6, 2.9, 10.9), 0.95, roll, 0.1)
    if kind in ("soldier", "hero_brock", "hero_nova"):
        hat = of(c["hat"], "paint" if kind == "hero_nova" else "cloth")
        f.cone(H, (-0.25, 0, 3.0), 2.42, (0.0, 0, 3.45), 2.22, hat)
        f.cone(H, (-1.5, -1.3, 2.5), 0.95, (-1.5, 1.3, 2.5), 0.95, hat)

        def goggles(s):
            s.box(1.75, -1.5, 3.5, 2.45, 1.5, 4.5, of((44, 48, 50), "glass"))
        f.add(H, goggles)
    elif kind in ("shooter", "hero_kaya", "hero_viktor", "hero_rhea"):
        hat = of(c["hat"], "cloth")
        if kind == "hero_viktor":                       # broad hat
            f.cone(H, (-0.2, 0, 3.7), 1.9, (-0.1, 0, 5.0), 1.6, hat)
            f.add(H, lambda s: s.prism(0, 0, 3.55, 3.95, 3.7, hat, n=20))
        else:                                           # beret or cap
            f.cone(H, (-0.35, 0, 3.55), 2.02, (0.1, 0.5 if kind == "shooter" else 0, 4.05), 1.75, hat)
            if kind != "shooter":
                f.cone(H, (1.3, -0.7, 3.5), 0.5, (3.2, 0, 3.1), 0.35, hat)
                f.cone(H, (1.3, 0.7, 3.5), 0.5, (3.2, 0, 3.1), 0.35, hat)
        if kind == "shooter":
            f.cone(M, (0.6, -0.9, 11.9), 1.35, (0.6, 0.9, 11.9), 1.35, of((70, 66, 58), "cloth"), 0.2)
    elif kind == "worker":
        hard = of(c["hat"], "paint")
        f.cone(H, (-0.15, 0, 3.1), 2.3, (0.0, 0, 3.7), 2.05, hard)
        f.add(H, lambda s: (s.box(-2.2, -2.2, 3.0, 3.1, 2.2, 3.35, hard), s.box(-1.6, -0.35, 5.2, 1.8, 0.35, 5.95, hard)))
        stripe = of((206, 204, 184), "cloth")
        for z, r in ((4.0, 2.72), (7.0, 2.9)):
            f.cone(M, (0.15, -1.5, z), r, (0.15, 1.5, z + 0.4), r, stripe if z == 4.0 else shirt)
        f.add(M, lambda s: s.box(-2.8, -3.1, 0.6, 2.9, 3.1, 1.6, of((86, 62, 44), "rubber")))
    if kind == "settler":
        pack = of((104, 88, 62), "cloth")
        f.cone(M, (-3.2, -0.9, 5.0), 1.7, (-3.2, 0.9, 8.0), 1.7, pack, 0.25)
        f.cone(M, (0.5, -1.0, 11.8), 1.25, (0.5, 1.0, 11.8), 1.25, of((132, 104, 74), "cloth"), 0.2)
    if kind == "settler_b":
        f.cone(M, (0.1, -1.4, -0.6), 2.7, (0.1, 1.4, -0.6), 2.7, shirt, 0.3)
    if robe or kind == "hero_hermes":
        f.cone(M, (0.1, -1.0, -5.0), 3.1, (0.1, 1.0, 0.5), 2.7, shirt, 0.35)
        f.cone(M, (0.1, 1.0, -5.0), 3.1, (0.1, -1.0, 0.5), 2.7, shirt, 0.35)
        sash = of(c["belt"], "cloth" if robe else "metal")
        f.cone(M, (2.2, -2.0, 1.8), 1.0, (1.8, 2.6, 10.4), 1.0, sash, 0.2)
        f.cone(M, (-1.8, -2.0, 1.8), 1.0, (-1.8, 2.6, 10.4), 1.0, sash, 0.2)
    gold = of(c.get("hat") or (0, 0, 0), "metal")
    if kind == "hero_hermes":
        f.cone(H, (-0.2, 0, 3.2), 2.3, (0.0, 0, 3.7), 2.1, gold)

        def wings(s):
            for q in (-1, 1):
                for i, z in enumerate((3.2, 4.4, 5.6)):
                    s.beam((0.6 - i * 0.5, q * 2.3, z), (-3.0 - i * 0.9, q * 3.4, z + 1.9), 0.4, 1.3, of((226, 222, 208), "plaster"))
        f.add(H, wings)
    if robe:
        white = of((214, 210, 200), "fur")
        f.cone(H, (1.0, 0, 0.7), 1.25, (1.7, 0, -2.2), 0.7, white)
        f.cone(H, (-0.6, 0, 2.6), 2.05, (-1.2, 0, 0.0), 1.5, white)

        def crown(s):
            s.prism(0, 0, 3.9, 4.6, 2.15, gold, n=24)
            for i in range(9):
                a = 2 * math.pi * i / 9
                s.cone(2.0 * math.cos(a), 2.0 * math.sin(a), 4.5, 6.4, 0.45, gold)
        f.add(H, crown)
    if weapon in ("carry", "aim"):
        long = kind in ("shooter", "hero_viktor")
        f.add(M, lambda s: rifle(s, p0, p1, long, wood=long))
        if g("flash"):
            f.add(M @ T(*p1) @ Ry(90), lambda s: (s.flame(0, 0, 0, 9, 2, 3.0), s.flame(0, 0, 0, 5, 5, 4.6)))
    if g("tool") in TOOLS:
        n = np.array((d[2], 0, -d[0]))                   # across the handle, to where it cuts
        n = n if n[0] * d[2] - n[2] * d[0] > 0 else -n

        def tool(s):
            s.beam(p0, p1, 0.75, 0.75, of((150, 112, 76), "wood"))
            if g("tool") == "hoe":
                s.beam(p1 - d * 0.3, p1 - n * 3.2 + d * 0.4, 0.7, 2.9, STEEL)
            else:
                s.beam(p1 - d * 1.5 + n * 1.2, p1 - d * 1.5 - n * 3.0, 1.0, 2.6, STEEL)
        f.add(M, tool)
    if g("tool") == "hammer":
        p = palms[-1]
        d = np.array((0.85, 0, 0.55)) if g("armR", 0) < 60 else np.array((0.75, 0, 0.7))

        def hammer(s):
            q = p + d * 7.2
            s.beam(p - d * 1.5, q, 0.6, 0.6, of((150, 112, 76), "wood"))
            s.beam(q + (0.9, 0, -1.4), q + (-0.9, 0, 1.4), 1.5, 1.7, STEEL)
        f.add(M, hammer)
    f.draw(0.7, lift=not sit)
    if weapon == "dropped":
        with sc.push(Rz(g("yaw", 0))):                         # beside the body, which falls on its back
            with sc.push(T(-20, -9, 0.9) @ Rz(16) @ Rx(82)):
                rifle(sc, (0, 0, 0), (18, 0, 0), kind == "shooter", kind == "shooter")


# ---------------------------------------------------------------- Zombies
def zombie(sc, name, c, pose):
    """[c]: one entry of zombies.LOOKS."""
    g, feat, w = pose.get, c["feat"], c["wide"]
    f = Figure(sc, sum(map(ord, name)) * 0.61)
    has = lambda *k: any(x in feat for x in k)
    skin = of(c["skin"], "flesh" if name == "mutant" else "dead")
    shirt, pants = of(c["shirt"], "rags"), of(c["pants"], "rags")
    bone, plate = of((206, 194, 164), "bone"), of((92, 96, 102), "metal")
    q = 1 + (w - 1) * 0.55                                            # thickness of the limbs
    root = Rz(g("yaw", 0)) @ Ry(g("fall", 0))
    hips = root @ T(0, 0, HIP)
    feet = skin if has("claws") else of((46, 40, 37), "rubber")
    leg(f, hips, 1, g("legL", 6), w, pants, feet, q, None, True, g("kneeL"))
    leg(f, hips, -1, g("legR", -5), w, pants, skin if not has("vest") else feet, q, None if has("vest") else skin, True, g("kneeR"))
    M = hips @ Ry(g("lean", 9) + 7) @ Rx(g("roll", 0)) @ Rz(g("twist", 0))
    bare = has("cracks", "spikes")
    top = skin if bare else shirt
    fold = 0.0 if bare else 0.38
    f.cone(M, (-0.1, -1.1 * w, 0.2), 2.2 * q, (-0.1, 1.1 * w, 0.2), 2.2 * q, pants, 0.25)
    f.cone(M, (0, 0, 1.4), 2.15 * q, (-0.3, 0, 5.0), 2.3 * q, top, fold)
    f.cone(M, (0.1, -1.7 * w, 8.0), 2.55 * q, (0.1, 1.7 * w, 8.0), 2.55 * q, top, fold)
    f.cone(M, (0.2, -2.9 * w, 10.7), 1.55 * q, (0.2, 2.9 * w, 10.7), 1.55 * q, top, fold * 0.6)
    if bare:                                                         # chest and back muscles
        for s in (-1, 1):
            f.cone(M, (1.7 * q, s * 1.5 * w, 9.0), 1.55 * q, (1.2 * q, s * 3.0 * w, 9.9), 1.1 * q, skin)
            f.cone(M, (-1.5 * q, s * 1.4 * w, 10.4), 1.5 * q, (-0.6, s * 0.8, 13.0), 1.0 * q, skin)
            f.cone(M, (1.5 * q, s * 0.95 * w, 5.8), 0.95 * q, (1.35 * q, s * 0.9 * w, 2.4), 0.85 * q, skin)
        f.cone(M, (0, -1.6 * w, 0.8), 2.35 * q, (0, 1.6 * w, 0.8), 2.35 * q, shirt, 0.5)           # what is left of the clothes
        f.cone(M, (-0.6, 2.4 * w, 3.0), 1.7 * q, (-0.4, 3.3 * w, 10.6), 1.4 * q, shirt, 0.5)
    if has("belly"):
        f.cone(M, (1.5 * q, 0, 2.9), 3.5 * q, (1.1 * q, 0, 5.6), 3.1 * q, skin)
    if has("ribs"):
        f.cone(M, (1.75, 1.1, 5.4), 1.35, (1.75, 1.1, 8.6), 1.45, of((84, 24, 22), "flesh"))
        for z in (4.9, 6.3, 7.7, 9.1):
            f.cone(M, (2.55, 0.0, z), 0.24, (2.65, 1.3, z - 0.35), 0.28, bone)
            f.cone(M, (2.65, 1.3, z - 0.35), 0.28, (1.5, 2.6, z - 0.2), 0.24, bone)
    # ---- Head, pushed forward
    k = 1.0 if w < 1.3 else 1.16
    f.cone(M, (0.4, 0, 11.4), 1.25 * q, (1.7, 0, 13.4), 1.05 * q, skin)
    H = M @ T(1.9, 0, 13.0) @ Rz(g("head_yaw", 0)) @ Rx(g("head_roll", 12)) @ Ry(g("head_pitch", 0) - 9) @ S(k)
    f.cones.append((_at(H, (0.1, 0, 2.6)), 1.92 * k, _at(H, (0.35, 0, 1.5)), 1.45 * k, skin, 0.0))

    def head(a, ra, b, rb, col):
        f.cones.append((_at(H, a), ra * k, _at(H, b), rb * k, col, 0.0))
    dark, eye = of((26, 10, 10), "flesh"), c["eye"]
    drop = -0.75 if has("jaw") else -0.25
    head((1.55, 0, 0.75), 0.80, (1.45, 0, 0.15 + drop * 0.4), 0.85, dark)                             # open mouth
    head((0.2, -0.8, 0.5), 0.62, (1.95, -0.3, drop - 0.1), 0.50, skin)
    head((0.2, 0.8, 0.5), 0.62, (1.95, 0.3, drop - 0.1), 0.50, skin)
    head((1.85, 0, 1.75), 0.30, (1.6, 0, 2.3), 0.2, skin)
    for s in (-1, 1):
        head((1.62, s * 0.72, 2.35), 0.48, (1.7, s * 0.72, 2.36), 0.48, dark)
        head((1.55, s * 0.35, 3.05), 0.36, (1.35, s * 1.25, 2.95), 0.34, skin)                         # brow

    def face(sc_):
        for s in (-1, 1):
            sc_._ball(2.14, s * 0.72, 2.40, 0.31, eye, 0.0, 1.0, True)
        n = 5 if has("jaw") else 4
        for i in range(n):
            y = -0.95 + 1.9 * i / (n - 1)
            sc_.cone(2.15 - abs(y) * 0.35, y, drop + 0.25, drop + (1.15 if has("jaw") else 0.8), 0.17, TEETH)
            with sc_.push(T(2.1 - abs(y) * 0.35, y, 1.35) @ Ry(180)):
                sc_.cone(0, 0, 0, 0.8 if has("jaw") else 0.55, 0.16, TEETH)
    f.add(H, face)
    if not has("helmet", "horns"):
        hair = of((52, 44, 38), "fur")
        head((-0.9, 0.5, 3.0), 1.45, (-0.3, -0.4, 3.75), 1.0, hair)
        head((-1.5, 0.2, 2.2), 0.9, (-1.7, 0.6, 0.6), 0.5, hair)
    if has("helmet"):
        hel = of((74, 80, 66), "paint")
        head((-0.3, 0, 3.0), 2.45, (0.0, 0, 3.5), 2.25, hel)
        f.add(H, lambda s: s.box(-0.4, -2.62, 1.4, 0.4, 2.62, 3.0, of((52, 50, 46), "rubber")))
    if has("horns"):
        def horns(s_):
            for s in (-1, 1):
                pts = [np.array(p) for p in ((0.4, s * 1.4, 3.6), (0.7, s * 2.9, 4.9), (1.5, s * 3.5, 6.6), (2.8, s * 3.1, 8.0))]
                for i, (a, b) in enumerate(zip(pts, pts[1:])):
                    d = b - a
                    L = np.linalg.norm(d)
                    m = np.eye(4)
                    u = d / L
                    x = np.cross(u, (0.3, 0.5, 0.8))
                    x /= np.linalg.norm(x)
                    m[:3, 0], m[:3, 1], m[:3, 2], m[:3, 3] = x, np.cross(u, x), u, a
                    with s_.push(m):
                        s_.prism(0, 0, -0.1, L, (0.85, 0.66, 0.42)[i], shade(bone, 0.8), r_top=(0.66, 0.42, 0.05)[i])
        f.add(H, horns)
        head((-0.2, -1.0, 3.7), 1.1, (-0.2, 1.0, 3.7), 1.1, shade(skin, 0.75))
    if has("crown"):
        def crown(s):
            for i in range(9):
                a = 2 * math.pi * i / 9
                s.cone(1.9 * math.cos(a) - 0.1, 1.9 * math.sin(a), 3.6, 6.0, 0.42, plate)
            s.prism(-0.1, 0, 3.4, 4.1, 2.05, plate, n=24)
        f.add(H, crown)
    # ---- Arms
    for side, key in ((1, "armL"), (-1, "armR")):
        big = has("bigarm") and side == -1
        r = (1.85 if big else 1.0) * (0.92 + (w - 1) * 0.55)
        l = 1.22 if big else 1.0 + (w - 1) * 0.22
        s0 = np.array((0.3, side * (3.75 * w + (0.7 if big else 0)), 10.6))
        ang = g(key, 70) * (0.66 if big else 1)
        e, h = swing(s0, ang - 10, g(key + "_side", 9), side, UPPER * l, LOWER * l * 1.05, g(key + "_bend", 26 if ang < 120 else 14))
        cover = top if not big else skin
        palm = arm(f, M, s0, e, h, r, cover, skin, 1.0 if side == -1 or bare else 0.45, fold if cover is shirt else 0.0,
                   claws=(1.0 + (0.7 if big else 0)) * (1.35 if has("claws") else 0.35), bone=bone)
        if big:
            f.ball(M, s0 + (0, -0.4, 0.5), 2.0 * r * 0.95, skin)
        if has("cracks"):
            glow_lines(f, M, [s0 + (e - s0) * 0.3 + (1.25 * r, 0, 0.6), (s0 + e) / 2 + (1.32 * r, 0.3, 0.2), e + (0.8 * r, -0.2, 0.9), (e + h) / 2 + (0.35 * r, 0, 0.95 * r)], 0.26)
        if has("club") and side == -1:
            def club(s, p=palm):
                a, b = p + (-1.6, 0, -0.4), p + (12.5, 0, 3.4)
                s.beam(a, b, 1.3, 1.3, of((112, 82, 56), "wood"))
                s.beam(a + (b - a) * 0.62, b + (1.2, 0, 0.35), 3.0, 3.0, of((104, 76, 52), "wood"))
                for i in range(7):
                    q0 = a + (b - a) * (0.7 + 0.05 * i)
                    t = i * 2.3
                    d = np.array((0.2, math.cos(t), math.sin(t)))
                    s.beam(q0, q0 + d * 2.9, 0.28, 0.28, plate)
            f.add(M, club)
    # ---- Armor and growths
    if has("vest"):
        vest = of((62, 68, 56), "cloth")
        f.cone(M, (0.2, -1.6 * w, 4.4), 2.75 * q, (0.2, 1.6 * w, 4.4), 2.75 * q, vest)
        f.cone(M, (0.3, -1.6 * w, 8.4), 2.95 * q, (0.3, 1.6 * w, 8.4), 2.95 * q, vest)

        def pouches(s):
            for y in (-3.4, -1.1, 1.2):
                s.box(2.9 * q, y, 2.8, 2.9 * q + 1.1, y + 1.9, 5.8, of((92, 86, 64), "cloth"))
        f.add(M, pouches)
    if has("pads", "plates"):
        def pads(s_):
            for s in (-1, 1):
                with s_.push(T(0.3, s * 4.3 * w, 11.6) @ Rx(-s * 24)):
                    s_._ball(0, 0, -0.6, 2.7 * q, plate, 0.5, 1.0, False)
        f.add(M, pads)
    if has("plates"):
        def breast(s_):
            for i, y in enumerate((-2.3, 0.25)):
                with s_.push(T(2.9 * q, y * w, 7.6 + 0.4 * i) @ Ry(-8) @ Rx(4 - 8 * i)):
                    s_.box(-0.4, 0, 0, 0.45, 2.1 * w, 3.4, plate)
                    for y2 in (0.4, 1.7 * w):
                        s_.box(0.4, y2 - 0.22, 2.5, 0.75, y2 + 0.22, 2.95, (170, 168, 160))
        f.add(M, breast)
    if has("chain"):
        def chain(s_):
            n = 17
            for i in range(n):
                t = i / (n - 1)
                y = (-3.6 + 7.0 * t) * w
                z = 11.4 - 9.0 * t
                x = (2.7 + 1.0 * math.sin(math.pi * t)) * q + (2.0 * math.sin(math.pi * min(1, t * 1.05)) if has("belly") else 0)
                with s_.push(T(x, y, z) @ Rx(50) @ Ry(90 if i % 2 else 0)):
                    s_.box(-0.28, -0.62, -0.42, 0.28, 0.62, 0.42, plate)
        f.add(M, chain)
    if has("spikes"):
        def spikes(s_):
            for i, z in enumerate((2.5, 5.2, 8.0, 10.8)):
                with s_.push(T(-2.1 * q, 0, z) @ Ry(-66 + i * 5)):
                    s_.cone(0, 0, 0, 4.4 + i * 1.3, 0.95 + 0.15 * i, bone)
                if i:
                    for s in (-1, 1):
                        with s_.push(T(-1.6 * q, s * 2.3 * w, z - 0.6) @ Rz(-s * 24) @ Ry(-60)):
                            s_.cone(0, 0, 0, 3.4 + i, 0.8, bone)
            for s in (-1, 1):
                with s_.push(T(0, s * 4.0 * w, 11.6) @ Rx(-s * 22)):
                    s_.cone(0, 0, 0, 5.2, 1.0, bone)
        f.add(M, spikes)
    if has("cracks"):
        x = 3.05 * q
        glow_lines(f, M, [(x - 0.3, -2.9 * w, 10.6), (x + 0.10, -1.4 * w, 8.8), (x - 0.15, -1.9 * w, 7.4), (x - 0.25, 0.4 * w, 5.9), (x - 0.7, -0.2 * w, 4.2), (x - 0.8, 1.6 * w, 2.4)], 0.27)
        glow_lines(f, M, [(x + 0.10, -1.4 * w, 8.8), (x + 0.15, 0.9 * w, 9.4), (x - 0.3, 2.4 * w, 10.8)], 0.21)
        if has("belly"):
            f.add(M, lambda s: s._ball(4.10 * q, 0, 4.2, 1.35 * q, HOT, 0.0, 1.2, True))
            f.cone(M, (4.0 * q, -1.3 * q, 4.4), 0.7 * q, (4.0 * q, 0, 6.0), 0.6 * q, shade(skin, 0.45))
            f.cone(M, (4.0 * q, 1.3 * q, 4.4), 0.7 * q, (4.0 * q, 0, 6.0), 0.6 * q, shade(skin, 0.45))
            f.cone(M, (4.0 * q, -1.3 * q, 4.4), 0.7 * q, (4.0 * q, 0, 2.6), 0.6 * q, shade(skin, 0.45))
            f.cone(M, (4.0 * q, 1.3 * q, 4.4), 0.7 * q, (4.0 * q, 0, 2.6), 0.6 * q, shade(skin, 0.45))
    f.draw(0.75 * q)


def glow_lines(f, M, pts, r):
    """A glowing crack along [pts]."""
    def draw(s):
        for a, b in zip(pts, pts[1:]):
            s.beam(a, b, r * 2, r * 2, HOT, emissive=True)
    f.add(M, draw)
