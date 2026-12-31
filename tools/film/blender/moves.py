"""What people do: poses for a moment, made of the angles of tools/sprites/gait.py and of hands that hold on to something."""
import math
import sys
import types
from pathlib import Path

import numpy as np
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "sprites"))
sys.modules.setdefault("zombies", types.SimpleNamespace(LOOKS={"zombie": None}))     # gait.py only asks who is one, the pictures need more than Blender has
import gait  # noqa: E402

import people as P  # noqa: E402

STRIDE = {"undead": 0.86, "soldier": 1.12, "family": 1.15}                      # meters with two steps


def smooth(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def ease(t, a, b):
    return smooth((t - a) / (b - a))


def blend(a, b, k):
    """Between two poses of numbers."""
    out = {}
    for n in {**a, **b}:
        x, y = a.get(n), b.get(n)
        both = all(isinstance(v, (int, float)) and not isinstance(v, bool) for v in (x, y))
        out[n] = x + (y - x) * k if both else (y if y is not None and (k > 0.5 or x is None) else x if x is not None else y)
    return out


def aim(rig, d, pitch=0.0, kick=0.0, ready=1.0):
    """
    The rifle at the shoulder, both hands on it, on top of the legs and the back of [d]. [kick]: how far the shot drives it back. [ready]: 1 = aims, 0 = holds it
    low in front of his chest.
    """
    rig.pose(dict(d, hands=True, curl=18.0))
    a, c = rig.head("upperarm01.R"), rig.head("upperarm01.L")
    side = P.unit(np.array((c[0] - a[0], c[1] - a[1], 0.0)))                     # from his right shoulder to the left one
    ahead = np.array((side[1], -side[0], 0.0))
    ahead = P.unit(ahead * 0.35 + np.array((0, -1.0, 0)) * 0.65)
    side = np.array((-ahead[1], ahead[0], 0.0))
    p = math.radians(pitch * ready - 38 * (1 - ready))
    front = ahead * math.cos(p) + np.array((0, 0, math.sin(p)))
    up = np.cross(side, front) * -1 if np.cross(side, front)[2] < 0 else np.cross(side, front)
    butt = a + side * (0.052 + 0.03 * (1 - ready)) + ahead * (0.060 + 0.05 * (1 - ready)) + np.array((0, 0, 0.018 - 0.10 * (1 - ready))) - front * kick
    # The rifle's own axes: x to his left, -y along the barrel, z up. The stock ends at y = 0.268.
    m = np.eye(4)
    m[:3, 0], m[:3, 1], m[:3, 2] = side, -front, up
    m[:3, 3] = butt + front * 0.268 - up * 0.022
    rig.gun = m.tolist()
    at = lambda x, y, z: m[:3, 3] + side * x - front * y + up * z
    rig.hand("R", at(-0.018, 0.078, -0.040), (-0.45, 0.35, -1.0), front * 0.86 + up * 0.18 + side * 0.16, up, free=True)
    rig.hand("L", at(0.034, -0.215, -0.030), (0.45, 0.10, -1.0), front * 0.85 + up * 0.22 - side * 0.30, side, free=True)
    rig.curl("R", 52), rig.curl("L", 46)
    rig.turn("neck02", (0, 1, 0), -7 * ready), rig.turn("head", (0, 1, 0), -9 * ready), rig.turn("head", (1, 0, 0), 7 * ready)


def walk(kind, t, pace, seed=0.0):
    """Angles of somebody who walks with [pace] meters per second."""
    k = {"undead": "zombie", "soldier": "soldier", "family": "settler"}[kind]
    d = dict(gait.pose(k, "walk", (t * pace / STRIDE[kind] + seed) % 1))
    for n in ("weapon", "tool", "flash"):
        d.pop(n, None)
    return d


def run(t, phase, pace):
    """Angles of a soldier who hurries: with the pace the steps become longer, not only quicker."""
    d = dict(gait.pose("soldier", "walk", phase % 1))
    for n in ("weapon", "tool", "flash"):
        d.pop(n, None)
    wide = 0.62 + 0.36 * pace
    for n in ("legL", "legR"):
        d[n] = d.get(n, 0.0) * wide
    for n in ("kneeL", "kneeR"):
        if n in d:
            d[n] = 8 + (d[n] - 8) * (0.8 + 0.22 * pace)
    del t
    return d


def undead_walk(rig, t, pace=0.55, seed=0.0, look=0.0, reach=0.0):
    """Drags himself along, see `undead_pose`."""
    rig.pose(undead_pose(t, pace, seed, look, reach))


def undead_pose(t, pace=0.55, seed=0.0, look=0.0, reach=0.0):
    """Drags himself along. [reach]: 0 = arms hang half raised, 1 = stretched out after somebody."""
    d = walk("undead", t, pace, seed)
    s = math.sin(2 * math.pi * (t * 0.45 + seed))
    d.update(armL=d["armL"] * 0.45 + 42 * reach + 5 * s, armR=d["armR"] * 0.35 + 48 * reach - 6 * s, armL_bend=34 - 16 * reach, armR_bend=40 - 20 * reach, armL_side=12, armR_side=14, curl=38, head_yaw=look, head_roll=9 - 6 * s, head_pitch=-4)
    return d


def undead_fall(rig, t, before, seconds=0.95):
    """Hit from the front: he flies back and stays on his back. [before]: his pose at the moment of the hit, he comes out of it within a fifth of a second."""
    d = dict(gait.pose("zombie", "die", min(1.0, t / seconds)))
    for n in ("weapon", "tool", "flash"):
        d.pop(n, None)
    d.update(curl=30)
    for s in "LR":                                                            # what the one pose says and the other leaves open
        for n, v in ((f"arm{s}_side", 8.0), (f"arm{s}_bend", 24.0), (f"knee{s}", 7.0), (f"arm{s}", 8.0)):
            d.setdefault(n, v), before.setdefault(n, v)
    for n in ("fall", "lean", "roll", "twist", "head_yaw", "head_pitch", "head_roll", "curl"):
        d.setdefault(n, 0.0), before.setdefault(n, 0.0)
    k = ease(t, seconds * 0.55, seconds + 0.30)                              # then the arms sink to the ground beside him
    down = dict(armL=-7.0, armR=-7.0, armL_side=58.0, armR_side=36.0, armL_bend=9.0, armR_bend=16.0, curl=34.0)
    rig.pose(blend(blend(before, d, ease(t, 0.0, 0.22)), down | {n: v for n, v in d.items() if n not in down}, k) if k > 0 else blend(before, d, ease(t, 0.0, 0.22)))


# ---------------------------------------------------------------- The family
SHELTER = {
    "father": dict(legL=78, kneeL=88, legR=-8, kneeR=82, lean=19, head_yaw=28, head_pitch=-6, curl=14),
    "mother": dict(legL=96, kneeL=128, legR=92, kneeR=126, lean=32, head_yaw=14, head_pitch=4, head_roll=10, curl=24),
    "daughter": dict(legL=100, kneeL=129, legR=100, kneeR=129, lean=23, head_yaw=16, head_pitch=-11, curl=30),
    "son": dict(legL=104, kneeL=129, legR=104, kneeR=129, lean=23, head_yaw=10, head_pitch=-11, curl=30),
}


def shelter(who):
    """Beside the wreck: the father shields the others, the mother holds the boy, the girl hides behind his arm. At 0.9 s the light comes, all of them look to it."""
    def pose(rig, t):
        d = dict(SHELTER[who])
        n = sum(map(ord, who))
        breath, light, calm = math.sin(t * 5.2 + n), ease(t, 0.75 + 0.03 * (n % 5), 1.25 + 0.03 * (n % 5)), ease(t, 3.0, 3.8)
        d["lean"] += 0.7 * breath - 3.0 * light
        d["head_yaw"] += (9 if who != "mother" else 26) * light + 2.0 * math.sin(t * 1.9 + n)
        d["head_pitch"] += -4 * light + 1.2 * math.sin(t * 2.7 + n) - (6 if who == "mother" else 0) * light
        rig.pose(dict(d, hands=True))
        T = rig.turn
        X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)
        if who == "father":                                                          # one arm in front of the children, the other behind
            T("upperarm01.L", Y, 4 + 1.0 * breath), T("upperarm01.L", Z, -6), T("lowerarm01.L", Z, -14), T("upperarm01.R", Y, -10), T("upperarm01.R", Z, -26), T("lowerarm01.R", Z, 16)
        elif who == "mother":
            T("upperarm01.L", Y, 52), T("upperarm01.R", Y, -52), T("upperarm01.L", X, -44 - 0.6 * breath), T("upperarm01.R", X, -44 - 0.6 * breath), T("lowerarm01.L", Z, -74), T("lowerarm01.R", Z, 74)
        else:                                                                          # arms folded before the belly, one above the other
            T("upperarm01.L", Y, 46), T("upperarm01.R", Y, -46), T("upperarm01.L", X, -26 - 0.8 * breath), T("upperarm01.R", X, -14 - 0.8 * breath)
            T("lowerarm01.L", X, -58), T("lowerarm01.R", X, -40), T("lowerarm01.L", Z, -66), T("lowerarm01.R", Z, 62)
        for s in "LR":
            rig.curl(s, d["curl"])
        del calm
    return pose


FEAR = {
    "father": dict(eyebrows_inner_up=0.65, eye_opened_up=0.40, mouth_open=0.14, mouth_retraction=0.45, nose_dilatation=0.45, neck_platysma=0.5),
    "mother": dict(eyebrows_inner_up=0.90, eye_opened_up=0.45, mouth_open=0.12, mouth_retraction=0.30, nose_dilatation=0.25),
    "daughter": dict(eyebrows_inner_up=0.85, eye_opened_up=0.55, mouth_open=0.08, mouth_depression=0.35),
    "son": dict(eyebrows_inner_up=0.90, eye_opened_up=0.30, mouth_open=0.10, mouth_depression=0.55),
}
RELIEF = {
    "father": dict(eyebrows_inner_up=0.45, mouth_open=0.10, mouth_corner_puller=0.30, eye_slit=0.12),
    "mother": dict(eyebrows_inner_up=0.60, mouth_open=0.08, mouth_corner_puller=0.35, eye_slit=0.18),
    "daughter": dict(eyebrows_inner_up=0.40, mouth_corner_puller=0.45, mouth_open=0.06),
    "son": dict(eyebrows_inner_up=0.40, mouth_corner_puller=0.40, mouth_open=0.05),
}
JOY = {
    "father": dict(mouth_corner_puller=0.75, eye_slit=0.22, mouth_open=0.05),
    "mother": dict(mouth_corner_puller=0.90, eye_slit=0.28, mouth_open=0.14, mouth_part_later=0.2),
    "daughter": dict(mouth_corner_puller=0.95, eye_slit=0.20, mouth_open=0.18, mouth_part_later=0.25),
    "son": dict(mouth_corner_puller=0.90, eye_slit=0.20, mouth_open=0.12),
}
SHOCK = {
    "father": dict(eyebrows_up=0.75, eye_opened_up=0.90, mouth_open=0.30, nose_dilatation=0.4),
    "mother": dict(eyebrows_up=0.85, eyebrows_inner_up=0.4, eye_opened_up=1.0, mouth_open=0.45),
    "daughter": dict(eyebrows_up=0.80, eyebrows_inner_up=0.5, eye_opened_up=0.9, mouth_open=0.42),
    "son": dict(eyebrows_up=0.70, eyebrows_inner_up=0.7, eye_opened_up=0.8, mouth_open=0.35),
}


def blink(t, seed, every=2.9):
    """How far the lids are closed."""
    k = (t + seed * 1.37) % every
    return max(0.0, 1 - abs(k - 0.10) / 0.085) if k < 0.22 else 0.0


def feeling(who, *steps):
    """[steps]: (seconds, expression), it glides from one to the next within 0.4 s."""
    def face(t):
        d = dict(steps[0][1])
        for at, e in steps[1:]:
            d = blend({k: 0.0 for k in e} | d, {k: 0.0 for k in d} | e, ease(t, at, at + 0.42))
        c = blink(t, sum(map(ord, who)) % 7)
        if c > 0:
            d["eye_closure"] = c
            d["eye_opened_up"] = d.get("eye_opened_up", 0) * (1 - c)
        return d
    return face


# ---------------------------------------------------------------- In the car
def seated(who, seat, wheel=None):
    """
    Sits in a car. [wheel]: point of the steering wheel's middle as the driver sees it from his hips: (to his left, back, up), then his hands are on it.
    The pose takes (t, lean, roll, yaw, nod): what the drive and the crash do to him.
    """
    child = who in ("daughter", "son")

    def pose(rig, t, lean=0.0, roll=0.0, yaw=0.0, nod=0.0, turn=0.0, loose=0.0):
        s = sum(map(ord, who))
        breath = math.sin(t * 2.2 + s)
        back = 7.0 if child else -9.0
        d = dict(legL=96 if child else 101, legR=94 if child else 99, kneeL=56 if child else 37, kneeR=53 if child else 34, legL_side=5, legR_side=5, lean=back + lean + 0.5 * breath, roll=roll + 0.8 * math.sin(t * 5.3 + s), head_yaw=yaw, head_pitch=nod - 0.45 * back,
                 head_roll=2 * math.sin(t * 1.3 + s) - 0.4 * roll, hands=True)
        rig.pose(d)
        p = rig.pelvis
        size = (rig.j["neck01"][2] - p[2]) / 0.52
        if wheel is not None:
            c = p + np.array(wheel)
            for k, n in (("L", 1), ("R", -1)):
                a = math.radians(turn)
                x, z = n * 0.180, 0.055
                q = c + np.array((x * math.cos(a) - z * math.sin(a), 0.075 - 0.40 * (x * math.sin(a) + z * math.cos(a)) + 0.0, x * math.sin(a) + z * math.cos(a) + 0.0))
                rig.hand(k, q, (n * 0.8, 0.25, -1.0), (-n * 0.25, -0.95, 0.12), (-n * 0.35, 0.0, 1.0))
                rig.curl(k, 62)
        else:
            for k, n in (("L", 1), ("R", -1)):
                rest = p + np.array((n * 0.095, -0.30, 0.115)) * size + np.array((0, 0, 0.010 * math.sin(t * 17 + s)))
                q = rest + np.array((n * 0.10, -0.12, 0.22)) * size * loose                                  # in the crash the arms fly up
                rig.hand(k, q, (n * 1.0, 0.45, -0.4), (-n * 0.45, -0.85, -0.10), (-n * 0.75, 0.55, 0.35))
                rig.curl(k, 26)
    del seat
    return pose


# ---------------------------------------------------------------- After the fight, and home
def lowest(rig):
    """Height of the sole or the knee on the ground, as `Player.show` puts people down."""
    return min(rig.head(f"{b}.{s}")[2] - g for s in "LR" for b, g in (("foot", 0.085), ("toe1-1", 0.022), ("lowerleg01", 0.055)))


def local(rig, place, point):
    """A point of the scene as somebody at [place] = (x, y, height of the ground, turn) sees it in his own space."""
    a = math.radians(-place[3])
    x, y = point[0] - place[0], point[1] - place[1]
    return np.array((x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a), point[2] - place[2] + lowest(rig)))


def sling(rig, down=0.0):
    """The rifle hangs in front of the chest, its barrel points down to his left."""
    c = rig.head("spine02")
    front = P.unit(np.array((0.62, -0.10, -0.78 - down)))
    side = P.unit(np.array((0.35, -0.90, 0.30)))
    side = P.unit(side - front * (side @ front))
    up = np.cross(side, front) * -1
    m = np.eye(4)
    m[:3, 0], m[:3, 1], m[:3, 2] = side, -front, up
    m[:3, 3] = c + np.array((-0.05, -0.235, -0.02))
    rig.gun = m.tolist()
    return lambda x, y, z: m[:3, 3] + side * x - front * y + up * z


def together(who, F):
    """The soldier kneels before the children and holds out his hand, the girl takes it."""
    place = F.STAND[who]

    def pose(rig, t):
        s = sum(map(ord, who))
        breath = math.sin(t * 2.4 + s)
        at = lambda *p: local(rig, place, p)
        if who == "soldier_b":
            k = ease(t, 0.0, 0.75)
            rig.pose(dict(legL=86, kneeL=88, legR=-4, kneeR=86, lean=12 + 5 * k + 0.4 * breath, head_yaw=4, head_pitch=-6 + 3 * math.sin(t * 1.1), hands=True, curl=20))
            sling(rig)
            g = np.array(F.GRASP) + (-0.16 * (1 - k), -0.10 * (1 - k), -0.03 * (1 - k))
            goal = at(*(g + np.array((-0.045, -0.028, -0.030))))                                    # the palm is open and looks up, her hand lies in it
            to = at(*(g + np.array((0.4, 0.25, 0.03)))) - goal
            rig.hand("R", goal, (-0.5, 0.3, -1.0), to, (-0.85, 0.1, 0.40))
            rig.curl("R", 3 + 7 * ease(t, 1.15, 1.6))
            knee = rig.head("lowerleg01.L")
            rig.hand("L", knee + np.array((0.02, 0.05, 0.085)), (1.0, 0.4, 0.0), (-0.30, -0.80, -0.35), (-0.8, 0.3, 0.2))
        elif who == "daughter":
            k = ease(t, 0.45, 1.15)
            rig.pose(dict(legL=4, legR=-3 + 9 * k, kneeL=5, kneeR=9, lean=2 + 5 * k, roll=0.5 * breath, head_yaw=-6 - 8 * k, head_pitch=8 - 2 * k, hands=True, curl=20))
            hang = rig.head("upperarm01.R") + np.array((-0.05, -0.05, -0.40))
            goal = at(*(np.array(F.GRASP) + (0.040, 0.048, 0.040)))
            w = hang * (1 - k) + goal * k + np.array((0, -0.05, 0.03)) * math.sin(math.pi * k)
            to = P.unit(np.array((0.05, -0.25, -0.97)) * (1 - k) + (at(*(np.array(F.GRASP) + (-0.42, -0.36, -0.07))) - goal) * k)
            rig.hand("R", w, (-0.6, 0.5, -0.8), to, (0.85, -0.2, 0.30))
            rig.curl("R", 12 + 16 * ease(t, 1.15, 1.6))
            rig.hand("L", rig.head("spine03") + np.array((0.07, -0.150, -0.02)), (1.0, 0.35, -0.6), (-0.95, -0.15, 0.05), (0.05, -0.45, 0.9))
        elif who == "son":
            rig.pose(dict(legL=3, legR=-3, lean=1 + 0.4 * breath, head_yaw=-14, head_pitch=6 - 4 * ease(t, 0.8, 1.6), hands=True, curl=30))
            for q, n in (("L", 1), ("R", -1)):
                rig.hand(q, rig.head("spine03") + np.array((n * 0.045, -0.135, -0.03 + 0.01 * n)), (n, 0.35, -0.6), (-n * 0.95, -0.20, 0.10), (0.05 * n, -0.45, 0.9))
        elif who == "father":
            x, y, z, turn = F.STAND["son"]
            rig.pose(dict(legL=5, legR=-4, lean=10 + 0.4 * breath, head_yaw=-10 + 8 * ease(t, 1.6, 2.2), head_pitch=10 - 3 * ease(t, 0.8, 1.5), hands=True, curl=26))
            for q, n in (("L", 1), ("R", -1)):
                rig.hand(q, at(x + n * 0.135 + 0.02, y + 0.115, z + 1.015), (n, 0.5, -0.5), (-n * 0.15, -0.85, -0.50), (-n * 0.9, 0.15, 0.3))
        else:                                                                                    # the mother: one hand on her daughter, the other before her mouth
            x, y, z, turn = F.STAND["daughter"]
            k = ease(t, 1.5, 2.2)
            rig.pose(dict(legL=4, legR=-4, lean=8 + 0.5 * breath, head_yaw=8 + 10 * k, head_pitch=12 - 4 * k, head_roll=5 * k, hands=True, curl=24))
            rig.hand("L", at(x - 0.03, y + 0.125, z + 1.165), (0.9, 0.4, -0.6), (0.05, -0.85, -0.50), (-0.9, 0.1, 0.3))
            chin = rig.head("jaw") if "jaw" in rig.r.pose.bones else rig.head("head")
            high, low = chin + np.array((-0.035, -0.150, -0.075)), rig.head("spine01") + np.array((-0.02, -0.150, -0.09))
            rig.hand("R", high * (1 - k) + low * k, (-0.8, -0.1, -0.9), (0.55, 0.05, 0.75) if k < 0.5 else (0.75, 0.0, 0.45), (0.3, -0.75, 0.2))
    return pose


def homewards(who, F):
    """Walks to the gate. The parents hold the children by the hand."""
    x0 = F.GROUP[who][0]
    child = who in ("daughter", "son")
    beat = F.WALK_LOOP / F.FPS / (7 if child else 6)
    held = {"son": 0.26, "mother": -0.25, "daughter": -0.78}                                       # x of the hands between two of them
    grip = {"father": {"L": (held["son"], 0.735)}, "son": {"R": (held["son"], 0.735), "L": (held["mother"], 0.735)}, "mother": {"R": (held["mother"], 0.735), "L": (held["daughter"], 0.765)}, "daughter": {"R": (held["daughter"], 0.765)}}.get(who, {})

    def pose(rig, t):
        p = (t / beat + 0.17 * len(who)) % 1
        d = dict(gait.pose("settler", "walk", p))
        for n in ("weapon", "tool", "flash"):
            d.pop(n, None)
        look = {"father": 10, "mother": -12, "daughter": 26, "son": -16}.get(who, 0)
        d.update(head_yaw=look + 6 * math.sin(2 * math.pi * t * F.FPS / F.WALK_LOOP), head_pitch=2, curl=30)
        free = {k: d.get("arm" + k, 0.0) for k in "LR"}
        rig.pose(dict(d, hands=True))
        for s, n in (("L", 1), ("R", -1)):
            if s in grip:
                x, z = grip[s]
                sway = 0.045 * math.sin(2 * math.pi * t / (F.WALK_LOOP / F.FPS / 6) + 3 * x)
                goal = np.array((-(x - x0), -0.02 + sway, z + lowest(rig)))                          # they walk to +y, so left is right
                up = 0.055 if child else -0.0
                goal += np.array((-n * (0.004 if child else 0.008), 0.0, -0.020 + up if child else 0.075))
                to = np.array((n * 0.55, -0.10, -0.80)) if child else np.array((n * 0.12, -0.08, -1.0))
                rig.hand(s, goal, (n * 0.6, 0.9, -0.3), to, (0.0, -1.0, 0.2))
                rig.curl(s, 44)
            else:
                a = math.radians(free[s])
                goal = rig.head(f"upperarm01.{s}") + np.array((n * 0.09, -math.sin(a), -math.cos(a))) * np.array((1, 0.46, 0.46)) * (0.72 if child else 1.0)
                rig.hand(s, goal, (n * 0.4, 1.0, -0.4), (n * 0.05, -0.30, -1.0), (0.0, -1.0, 0.1))
                rig.curl(s, 28)
    return pose


def patrol(F, seed=0.0, look=0.0):
    """A soldier who walks along, his rifle low."""
    beat = F.WALK_LOOP / F.FPS / 6

    def pose(rig, t):
        d = dict(gait.pose("soldier", "walk", (t / beat + seed) % 1))
        for n in ("weapon", "tool", "flash"):
            d.pop(n, None)
        aim(rig, dict(d, lean=4 + d.get("lean", 0) * 0.3), ready=0.0)
        rig.turn("neck02", (0, 0, 1), 0.4 * look * math.sin(2 * math.pi * t * F.FPS / F.WALK_LOOP)), rig.turn("head", (0, 0, 1), 0.6 * look * math.sin(2 * math.pi * t * F.FPS / F.WALK_LOOP))
    return pose


def guard(seconds, look=24.0):
    """Stands, breathes, looks around."""
    def pose(rig, t):
        w = 2 * math.pi * t / seconds
        aim(rig, dict(legL=5, legR=-4, kneeL=6, kneeR=5, legL_side=5, legR_side=5, lean=2 + 0.6 * math.sin(2 * w)), ready=0.0)
        rig.turn("neck02", (0, 0, 1), 0.4 * look * math.sin(w)), rig.turn("head", (0, 0, 1), 0.6 * look * math.sin(w))
    return pose
