"""
The intro of Ruinborn, shot by shot: a family flees by car, drives into a horde, crashes, soldiers save it and bring it into the base.
Everything is computed from the time alone, so frames can be rendered in any order and on several computers. Times in seconds, places in units of 5 cm.
"""
import functools
import math

import numpy as np

from frame import FPS, Air, Camera, Part, along, ease, lamp, mix, shake, smooth, spot   # first: it knows where the models are
import car
import face
import family
import sets
from iso3d import Rx, Ry, Rz, S, Scene, T, of

import figures
import gait
import models
import zombies

SHUTTER = 0.5 / FPS
TREE = (4392.0, -150.0)
LANE = -27.0
WARM, COLD, FIRE = np.array((1.0, 0.80, 0.52)), np.array((0.80, 0.90, 1.0)), np.array((1.0, 0.62, 0.26))


# ---------------------------------------------------------------- Things that are built once and used often
@functools.lru_cache(None)
def _body(broken, lights, brake, doors):
    return car.body(broken=broken, lights=lights, brake=brake, doors=doors)


_wheel = functools.lru_cache(None)(car.wheel)


@functools.lru_cache(600)
def _person(who, pose, feel, gaze, blink, detail):
    sc = Scene()
    draw = family.soldier if who.startswith("soldier") else family.somebody
    draw(sc, who, dict(pose), dict(feel), gaze, blink, detail)
    return sc


@functools.lru_cache(900)
def _zombie(name, action, phase, yaw):
    sc = Scene()
    with sc.push(S(zombies.LOOKS[name]["scale"])):
        zombies.figure(sc, name, dict(gait.pose(name, action, phase), head_yaw=yaw) if action != "die" else gait.pose(name, action, phase))
    return sc


@functools.lru_cache(None)
def _jeep(crew):
    sc = Scene()
    with sc.push(S(1.5)):
        models.jeep(sc, 0, 0, "drive", 4, crew=0.94 if crew else 0.0)
    return sc


def moved(scene, way, t, detail=1.0):
    """[way](t) = where the scene is."""
    return Part(scene, way(t), way(t + SHUTTER), detail)


def person(who, way, t, pose, feel, gaze=(0, 0), blink=0.0, detail=0.62):
    q = tuple(sorted((k, round(v, 1) if isinstance(v, float) else v) for k, v in pose.items()))
    f = tuple(sorted((k, round(v, 2)) for k, v in feel.items()))
    return moved(_person(who, q, f, (round(gaze[0]), round(gaze[1])), round(blink, 1), detail), way, t)


def blinks(t, seed=0.0):
    """Everybody blinks every few seconds."""
    k = (t + seed) % 3.1
    return max(0.0, 1 - abs(k - 0.12) / 0.09)


def column(x, y, z, t, begin, color, rise=20.0, wide=5.0, grow=13.0, thick=1.2, wind=(5.0, 2.0), n=16, life=3.6, strength=1.0):
    """Steam or smoke that rises from a point since [begin]."""
    out = []
    for i in range(n):
        born = begin + ((t - begin) // (life / n) - i) * life / n
        age = t - born
        if born < begin or age > life or age <= 0:
            continue
        k, s = age / life, born * 7.7
        out.append((x + wind[0] * age + 2.6 * math.sin(s) * age, y + wind[1] * age + 2.6 * math.cos(s * 1.3) * age, z + rise * age * (1 - 0.25 * k), wide + grow * k ** 0.8, thick * strength * (1 - k) ** 1.4 * min(1, k * 9), color, s % 1))
    return out


# ---------------------------------------------------------------- The drive
def drive(t):
    """Where the car is during the first four shots."""
    if t < SKID:
        x = 500 + 335 * t
        x -= 60 * smooth((t - 9.2) / 1.6) * max(0, t - 9.2)
        y = LANE + 1.6 * math.sin(t * 1.1)
        dive = 1.4 * ease(t, 9.2, 9.8)
        return T(x, y, 0.10 * math.sin(t * 17)) @ Rz(0.5 * math.cos(t * 1.1)) @ Ry(0.18 * math.sin(t * 9.1) + dive) @ Rx(0.35 * math.sin(t * 5.3))
    k = t - SKID
    x0 = drive(SKID - 1e-4)[0, 3]
    way = along(k, (0, (0, 0, 0)), (0.45, (128, 13, 13)), (0.95, (252, -8, -24)), (1.45, (358, -48, -50)), (CRASH, (TREE[0] - x0 - 31.5, TREE[1] - LANE + 41.5, -53)), (CRASH + 0.10, (TREE[0] - x0 - 31.0, TREE[1] - LANE + 41.0, -56)),
                (CRASH + 0.42, (TREE[0] - x0 - 33.5, TREE[1] - LANE + 43.5, -47)), (CRASH + 0.75, (TREE[0] - x0 - 33.5, TREE[1] - LANE + 43.5, -46)))
    roll = along(k, (0, 0), (0.45, -6), (0.95, 9), (1.45, 7), (CRASH, 3), (CRASH + 0.16, -6), (CRASH + 0.5, 1.5), (CRASH + 0.8, 0))
    pitch = along(k, (0, 1.4), (1.2, 2.0), (CRASH, 1.0), (CRASH + 0.12, 9.0), (CRASH + 0.45, -1.5), (CRASH + 0.8, 1.2))
    z = along(k, (0, 0), (CRASH, -0.8), (CRASH + 0.12, 5.0), (CRASH + 0.45, -1.0), (CRASH + 0.8, -1.0))
    return T(x0 + way[0], LANE + way[1], z) @ Rz(way[2]) @ Ry(pitch) @ Rx(roll)


SKID, CRASH = 10.6, 1.92
WRECK = drive(SKID + CRASH + 2)


def the_car(t, brake=False, broken=0.0, lights=True):
    turn = 500 + 335 * min(t, SKID + 0.5)
    steer = 0.0 if t < SKID else float(along(t - SKID, (0, 0), (0.25, 24), (0.7, -28), (1.3, 22), (CRASH, 12), (CRASH + 0.3, 26)))
    parts = [moved(_body(round(broken, 1), lights, brake, 0.0), drive, t)]
    for i in range(4):
        parts.append(moved(_wheel(), lambda u, i=i: drive(u) @ car.hubs(steer, math.degrees(turn / car.WHEEL) % 360)[i], t))
    return parts


SIT = dict(sit=True, legL=94, legR=92, kneeL=40, kneeR=37)


def passengers(t, feels, detail=0.8):
    """[feels]: name -> (mood, gaze, turn of the head, nod)."""
    parts = []
    for who, (feel, gaze, yaw, nod) in feels.items():
        x, y, z = car.SEATS[who]
        bump = 0.12 * math.sin(t * 17 + x)
        if who == "father":
            pose = dict(SIT, lean=-7.0, armL=68, armR=64, armL_side=-5, armR_side=-5, armL_bend=20, armR_bend=20, fingers=1.0)
        elif who == "mother":
            pose = dict(SIT, lean=-8.0, armL=30, armR=26, armL_bend=46, armR_bend=50)
        else:
            pose = dict(SIT, lean=9.0, legL=70, legR=68, kneeL=80, kneeR=80, armL=58, armR=54, armL_side=22, armR_side=22, armL_bend=30, armR_bend=30)
        pose.update(head_yaw=float(yaw), head_pitch=float(nod) - pose["lean"], roll=1.2 * math.sin(t * 5.3 + 0.4))
        parts.append(person(who, lambda u, p=(x, y, z + bump): drive(u) @ T(*p), t, pose, feel, gaze, blinks(t, x) if feel["eyes"] < 1.2 else 0.0, detail))
    return parts


DAY = dict(sun=(0.90, 0.36, 0.25), light=(1.15, 0.80, 0.50), zenith=(0.15, 0.20, 0.32), horizon=(0.60, 0.44, 0.33), glow=(0.95, 0.50, 0.20), ground=(0.075, 0.066, 0.05), thick=0.00092, high=95.0, start=90.0, clouds=0.75)


def headlights(t, way=drive, strength=1.0):
    M = way(t)
    p = lambda v: (M @ np.array([*v, 1.0]))[:3]
    return [spot(p((48.5, s * 12.2, 13)), p((150, s * 13.5, 4)), WARM * 1700 * strength, 4, 34, 2.4) for s in (-1, 1)]


def bounce(t, at, strength):
    """Soft light on the faces behind the windshield, like the reflector beside a camera car."""
    return lamp((drive(t) @ np.array([*at, 1.0]))[:3], np.array((1.0, 0.84, 0.66)) * strength, 13.0)


def on_the_road(t):
    """1: The car comes towards us through the evening forest."""
    k = t / 3.8

    def cam(u):
        q = u / 3.8
        c = drive(u)[:3, 3]
        e = c + mix((196, 62, 30), (150, 34, 25), smooth(q)) + shake(u, 0.35, 0.8)
        return Camera(e, c + np.array((4, 0, 19.5 + 1.5 * (1 - q))), fov=36, lens=0.8)
    calm, happy = face.mood("calm"), face.mood("happy")
    feels = {"father": (face.mood("calm", "happy", 0.45), (0, 0), 0, 0), "mother": (happy, (12, 0), 34 * smooth(k * 1.6) * (1 - ease(t, 2.6, 3.4)), 0),
             "daughter": (happy, (0, 4), -14, 0), "son": (calm, (-20, 6), 26, -4)}
    return [Part(sets.road()), *the_car(t), *passengers(t, feels, 1.3)], cam, Air(**DAY, exposure=1.35, fade=ease(t, 0, 0.7)), [*headlights(t), bounce(t, (96, 40, 62), 9000)]


def in_the_car(t):
    """2: Through the windshield: everybody is happy, then the father sees something (his face alone), then all of them do."""
    k = t - 3.8

    def cam(u):
        M = drive(u)
        p = lambda v: (M @ np.array([*v, 1.0]))[:3]
        if k < 1.05:
            eye, to, fov, unrest = mix((58, 3.0, 29.5), (54, 2.2, 29.2), smooth((u - 3.8) / 1.05)), (0, 0.1, 25.6), 42, 0.16
        elif k < 2.1:
            eye, to, fov, unrest = mix((34, 5.6, 28.6), (28, 6.0, 28.2), smooth((u - 4.85) / 1.05)), (0, 5.3, 26.6), 39, 0.10
        else:
            eye, to, fov, unrest = mix((52, 0.8, 29.2), (45, 0.4, 28.6), smooth((u - 5.9) / 1.1)), (0, 0.15, 25.8), 42, 0.30
        return Camera(p(eye) + shake(u, unrest, 1.1), p(to), fov=fov, lens=0.3)
    see, fear, others = ease(k, 1.15, 1.4), ease(k, 1.75, 2.05), ease(k, 1.9, 2.25)
    father = face.mood("calm", "alarm", see) if fear <= 0 else face.mood("alarm", "horror", fear)
    mother = face.mood("happy", "horror", others)
    children = face.mood("happy", "horror", ease(k, 2.05, 2.4))
    feels = {"father": (father, (0, 1), -8 * ease(k, 0.2, 0.6) * (1 - ease(k, 0.9, 1.2)), -3 * see), "mother": (mother, (0, 0), 40 * (1 - ease(k, 1.55, 1.95)), 2 * (1 - others)),
             "daughter": (children, (0, 0), -16 * (1 - ease(k, 1.9, 2.2)), -3), "son": (children, (0, 2), 18 * (1 - ease(k, 1.95, 2.3)), -3)}
    return [Part(sets.road()), *the_car(t), *passengers(t, feels, 0.6)], cam, Air(**DAY, exposure=1.42), [bounce(t, (60, 9, 40), 4200)]


# ---------------------------------------------------------------- The horde
@functools.lru_cache(None)
def horde():
    """(kind, x, y, speed, phase, turn of the head) of everybody on the road, the closest ones first."""
    r = np.random.default_rng(12)
    kinds = ["zombie"] * 13 + ["biter"] * 7 + ["armored"] * 4 + ["basher"] * 3 + ["mutant"] * 2 + ["nightmare"]
    out = []
    for i, kind in enumerate(kinds):
        size = zombies.LOOKS[kind]["scale"]
        for _ in range(200):
            x, y = 4590 + 26 * i ** 0.92 + r.uniform(0, 150) + (170 if size > 1.6 else 0), r.uniform(-88, 88)
            if all(math.hypot(x - q[1], (y - q[2]) * 1.15) > 15 * (size + zombies.LOOKS[q[0]]["scale"]) for q in out):
                break
        out.append((kind, x, y, r.uniform(9, 15) * size ** 0.5, r.random(), r.uniform(-20, 20)))
    return out


def walkers(t, whom=None, since=0.0, detail=1.0):
    parts = []
    for i, (kind, x, y, speed, phase, turn) in enumerate(horde()):
        if whom is not None and i not in whom:
            continue
        size = zombies.LOOKS[kind]["scale"]
        way = lambda u, x=x, y=y, v=speed: T(x - v * (u - since), y, 0.0) @ Rz(180)
        p = round((phase + speed * t / (gait.STRIDES["zombie"] * sets.TILE * size)) % 1 * 24) / 24 % 1
        parts.append(moved(_zombie(kind, "walk", p, round(turn / 5) * 5), way, t, detail))
    return parts


def over_the_roof(t):
    """3: The camera rises behind the car, looks along the road, and there they are."""
    def cam(u):
        c = drive(u)[:3, 3]
        q = (u - 7.0) / 3.6
        e = c + along(q, (0, (-128, -20, 21)), (0.42, (-138, -14, 44)), (1.0, (-150, 6, 104)))
        a = c + along(q, (0, (60, 2, 24)), (0.42, (230, 8, 26)), (0.80, (800, 14, 14)), (1.0, (1040, 8, 22)))
        return Camera(e + shake(u, 0.35, 0.9), a, fov=along(q, (0, 42), (0.45, 40), (0.85, 24), (1, 20)), lens=0.0)
    horror = face.mood("horror")
    feels = {w: (horror, (0, 0), 0, 0) for w in car.SEATS}
    return [Part(sets.road()), *the_car(t, brake=t > 9.2), *passengers(t, feels, 1.3), *walkers(t, since=8.0)], cam, Air(**DAY, exposure=1.3), headlights(t)


def the_crash(t):
    """4: Brakes, a skid to both sides, the old tree."""
    k = t - SKID
    after = k - CRASH
    broken = min(1.0, max(0.0, after / 0.09))

    def cam(u):
        c = drive(u)[:3, 3]
        q = u - SKID
        e = mix((TREE[0] + 262, TREE[1] + 6, 23), (TREE[0] + 236, TREE[1] - 2, 27), smooth(q / 3.0))
        a = c + np.array((14, -4, 21))
        hit = max(0.0, 1 - (q - CRASH) / 0.55) if q > CRASH else 0.0
        return Camera(e + shake(u, 0.4 + 5.0 * hit * hit, 1.6), a + shake(u, 3.0 * hit * hit, 2.1, 5), fov=along(q, (0, 22), (1.4, 36), (3.0, 40)), roll=2.2 * hit * math.sin(q * 40))
    puffs = []
    for i in range(26):                                                # dust of the tires, first on the road, then on the verge
        born = 0.10 + i * 0.075
        if born > min(k, CRASH):
            break
        age = k - born
        for s in (-1, 1):
            M = drive(SKID + born)
            p = (M @ np.array((-26, s * 15, 2, 1.0)))[:3]
            grass = p[1] < -62
            puffs.append((p[0] + 26 * age, p[1] + s * 5 * age, 3 + 11 * age, 5 + 20 * min(1, age) ** 0.7, (0.9 if grass else 0.5) * max(0, 1 - age / 1.9) * min(1, age * 14), (168, 146, 112) if grass else (186, 182, 176), born * 3.1 + s))
    lights = headlights(t) if after < 0 else headlights(t)[:1]
    parts = [Part(sets.road()), *the_car(t, brake=after < 0.3, broken=broken), *walkers(t, since=8.0)]
    # Thrown forward by the impact, then they hang in their seats.
    slack = ease(after, 0.0, 0.10) * (1 - 0.35 * ease(after, 0.2, 0.7))
    feel = face.mood("horror", "hurt", ease(after, 0.05, 0.3))
    parts += passengers(t, {w: (feel, (0, 0), 14 * slack * (-1) ** i, 34 * slack) for i, w in enumerate(car.SEATS)}, 1.4)
    if after > 0:
        front = (drive(t) @ np.array((38, 0, 20, 1.0)))[:3]
        puffs += column(*front, k, CRASH + 0.05, (226, 226, 224), rise=26, wide=5, grow=19, thick=1.5, n=22, life=2.4)
        sc, r = Scene(), np.random.default_rng(3)                      # what flies away from the front
        for i in range(34):
            v = np.array((r.uniform(-70, 30), r.uniform(-20, 90), r.uniform(20, 105)))
            p = np.array((TREE[0] - 8, TREE[1] + 12, 12.0)) + v * after - np.array((0, 0, 98.0)) * after * after
            if p[2] > 0:
                with sc.push(T(*p) @ Rz(i * 40 + 500 * after) @ Rx(700 * after + i * 25)):
                    a = r.uniform(0.5, 1.8)
                    sc.box(-a, -a * 0.6, -0.15, a, a * 0.6, 0.15, [car.BLUE, car.CHROME, of((96, 80, 60), "bark"), of((190, 200, 200), "glass")][i % 4])
        parts.append(Part(sc))
    black = 1 - ease(t, 13.62, 13.86)
    return parts, cam, Air(**DAY, exposure=1.4, fade=black), lights, puffs


# ---------------------------------------------------------------- The rescue
NIGHT = dict(sun=(-0.4, 0.3, 0.6), light=(0.055, 0.072, 0.11), zenith=(0.040, 0.060, 0.115), horizon=(0.125, 0.130, 0.180), glow=(0.02, 0.02, 0.03), ground=(0.03, 0.032, 0.036), thick=0.0019, high=75.0, start=50.0, clouds=0.5, exposure=1.55, bloom=0.75)
REFUGE = np.array((TREE[0] - 10.0, TREE[1] + 66.0, -1.0))                # in front of the left side of the car, towards the road


def at(right, near, z=0.0, view=50.0):
    """Point beside the family for somebody who looks at it from the direction [view]: so far to his right and towards him."""
    a = math.radians(view)
    return T(REFUGE[0] + near * math.cos(a) - right * math.sin(a), REFUGE[1] + near * math.sin(a) + right * math.cos(a), REFUGE[2] + z)


# The soldiers come along the road from the right and shoot past the car, never towards the family (`test_shots.py`): (begin, end) as for [at].
SQUAD = {"soldier_a": ((98, 86), (35, 86)), "soldier_b": ((88, 46), (30, 54)), "soldier_c": ((116, 112), (50, 110))}
# (kind, to the right, towards the camera, when it is hit, phase, by whom)
PREY = [("biter", 6, 64, 1.50, 0.5, "soldier_b"), ("armored", -17, 90, 2.05, 0.7, "soldier_a"), ("zombie", -21, 60, 2.25, 0.1, "soldier_b"), ("zombie", -29, 74, 2.62, 0.3, "soldier_a"),
        ("zombie", -30, 108, 2.85, 0.9, "soldier_c")]
NOTICE = 0.80        # the light and the noise of the jeep: they turn away from the family


@functools.lru_cache(None)
def _prey(i):
    """Way of a zombie as rows (x, y, yaw), one every 1/48 s until it is hit: towards the family first, then towards the soldiers."""
    kind, right, near, hit, phase, by = PREY[i]
    x, y = at(right, near)[:2, 3]
    ex, ey = at(*SQUAD[by][1])[:2, 3]
    speed = 11.0 * zombies.LOOKS[kind]["scale"] ** 0.5 / 48
    first = math.degrees(math.atan2(REFUGE[1] - y, REFUGE[0] - x))
    rows = [(x, y, first)]
    for n in range(1, round(hit * 48) + 1):
        to = math.degrees(math.atan2(ey - y, ex - x))
        yaw = first + ((to - first + 180) % 360 - 180) * smooth((n / 48 - NOTICE - 0.2 * phase) / 0.5)
        x, y = x + math.cos(math.radians(yaw)) * speed, y + math.sin(math.radians(yaw)) * speed
        rows.append((x, y, yaw))
    return rows


def prey_at(i, k):
    """Where a zombie is [k] seconds after the scene began, and where it looks. Whoever was hit stays there."""
    rows = _prey(i)
    f = min(max(k, 0.0) * 48, len(rows) - 1.0)
    a, b = rows[int(f)], rows[min(int(f) + 1, len(rows) - 1)]
    return tuple(p + (q - p) * (f - int(f)) for p, q in zip(a, b))


def _aim(who, k):
    """Direction to the zombie a soldier has to deal with next."""
    mine = [i for i, p in enumerate(PREY) if p[5] == who]
    i = next((i for i in mine if k <= PREY[i][3] + 0.03), mine[-1])
    x, y = _step(who, k)
    p = prey_at(i, k)
    return math.degrees(math.atan2(p[1] - y, p[0] - x)) % 360


def _step(who, k):
    begin, end = SQUAD[who]
    return at(*mix(begin, end, ease(k, 0.75, 3.1)))[:2, 3]


def soldier_at(who, k):
    """Place and direction of a soldier. He turns from one target to the next within a third of a second."""
    around = [_aim(who, k + d / 24) for d in range(-3, 4)]
    return (*_step(who, k), around[0] + sum((a - around[0] + 180) % 360 - 180 for a in around) / len(around))


def crouch(who, t, extra=None):
    s = math.sin(t * 2.1 + len(who))
    pose = {"father": dict(legL=68, legR=-6, kneeL=88, kneeR=90, lean=6 + s, armL=36, armR=34, armL_side=62, armR_side=62, armL_bend=8, armR_bend=8),
            "mother": dict(legL=66, legR=60, kneeL=128, kneeR=122, lean=10 + s, armL=60, armR=62, armL_side=20, armR_side=20, armL_bend=62, armR_bend=64),
            "daughter": dict(legL=60, legR=52, kneeL=118, kneeR=112, lean=8 + 1.5 * s, armL=94, armR=92, armL_side=-12, armR_side=-12, armL_bend=62, armR_bend=62),
            "son": dict(legL=66, legR=62, kneeL=126, kneeR=122, lean=8 + 1.5 * s, armL=100, armR=98, armL_side=-10, armR_side=-10, armL_bend=58, armR_bend=58)}[who]
    return dict(pose, **(extra or {}))


HUDDLE = {"father": ((7.5, 5.0), 40), "mother": ((-6.5, -4.0), 58), "daughter": ((-2.5, 4.5), 50), "son": ((-11.5, 3.0), 66)}


def wreck(t):
    parts = [Part(_body(1.0, True, False, 0.0), WRECK)]
    for hub in car.hubs(26):
        parts.append(Part(_wheel(), WRECK @ hub))
    return parts


def fallen():
    """The zombies after the fight, they still lie there in the next scene."""
    return [Part(_zombie(p[0], "die", 1.0, 0), (lambda q: T(q[0], q[1], REFUGE[2]) @ Rz(q[2]))(prey_at(i, p[3]))) for i, p in enumerate(PREY)]


def shots_of(who, t):
    """Whether a soldier fires at this moment: a short burst for every zombie, the last shot hits it."""
    return any(p[5] == who and -0.01 <= p[3] - t < 0.33 and round((p[3] - t) * FPS) % 3 == 0 for p in PREY)


def the_rescue(t):
    """5: Night has fallen and there is no way out. Then headlights and shots from the side, and the zombies turn away from the family."""
    k = t - RESCUE

    def cam(u):
        q = (u - RESCUE) / 4.2
        e = at(*along(q, (0, (5, 246, 33)), (0.45, (3, 238, 33)), (1, (1, 216, 31))))[:3, 3]
        return Camera(e + shake(u, 0.5, 1.2), at(7, 0, 20)[:3, 3], fov=along(q, (0, 45), (1, 41)), lens=0.4)
    parts, lights = [Part(sets.road()), *wreck(t)], []
    hope = ease(k, 1.5, 2.6)
    for who, ((right, near), yaw) in HUDDLE.items():
        feel = face.mood("horror" if who in ("father", "mother") else "crying", "alarm", hope)
        parts.append(person(who, lambda u, p=(right, near), a=yaw: at(*p) @ Rz(a), t, crouch(who, t, dict(head_pitch=-6.0, head_yaw=6.0 * math.sin(k * 1.7 + right))), feel, detail=0.8))
    for i, (kind, _, _, hit, phase, _) in enumerate(PREY):
        size = zombies.LOOKS[kind]["scale"]
        way = lambda u, i=i: (lambda p: T(p[0], p[1], REFUGE[2]) @ Rz(p[2]))(prey_at(i, u - RESCUE))
        if k < hit:
            p = round((phase + 11.0 * size ** 0.5 * k / (gait.STRIDES["zombie"] * sets.TILE * size)) % 1 * 24) / 24 % 1
            scene = _zombie(kind, "walk", p, 0)
        else:
            scene = _zombie(kind, "die", round(min(1.0, (k - hit) / 0.8) * 20) / 20, 0)
        parts.append(moved(scene, way, t))
    # The jeep stops on the road, outside of the picture. Its lights shine past the car.
    here = ease(k, 0.55, 1.05)
    if here > 0:
        lights += [spot(at(118 + 90 * (1 - here), 67 + s * 6, 24)[:3, 3], at(-14, 56 + s * 8, 8)[:3, 3], np.array((1.0, 0.85, 0.62)) * 31000 * here, 12, 36, 3.0) for s in (-1, 1)]
    for who in SQUAD:
        way = lambda u, w=who: (lambda p: T(p[0], p[1], REFUGE[2]) @ Rz(p[2]))(soldier_at(w, u - RESCUE))
        fires = shots_of(who, k)
        aim = dict(gait.pose("soldier", "attack", 0.4 if fires else 0.05))
        if 0.02 < ease(k, 0.75, 3.1) < 0.98:
            step = gait.pose("soldier", "walk", (k * 1.25 + len(who) * 0.1) % 1)
            aim.update({n: step[n] for n in ("legL", "legR", "kneeL", "kneeR")})
        parts.append(person(who, way, t, aim, face.mood("grim"), detail=1.0))
        if fires:
            lights.append(lamp((way(t) @ np.array((25, -2, 29, 1.0)))[:3], FIRE * 2600, 1.2))
    front = (WRECK @ np.array((36, 0, 20, 1.0)))[:3]
    lights.append(spot((WRECK @ np.array((46, -12, 13, 1.0)))[:3], (WRECK @ np.array((120, -14, 22, 1.0)))[:3], WARM * 2600, 12, 34, 1.4))
    lights.append(lamp(at(-46, 74, 80)[:3, 3], COLD * 5600, 10.0))
    return parts, cam, Air(**dict(NIGHT, fade=ease(t, RESCUE, RESCUE + 0.35))), lights, column(*front, t, RESCUE - 6, (196, 198, 204), rise=17, wide=5, grow=17, thick=0.7, n=16, life=3.6)


def the_hand(t):
    """6: A hand, and the first smile for days."""
    k = t - HAND
    V = 70.0                                                              # from where we look
    put = lambda right, near, z=0.0: at(right, near, z, V)

    def cam(u):
        q = smooth((u - HAND) / 3.0)
        return Camera(put(*mix((-3, 98, 25), (-1, 76, 24.5), q))[:3, 3] + shake(u, 0.25, 0.7), put(*mix((-1.5, 0, 18.5), (-0.5, 0, 20.5), q))[:3, 3], fov=41, lens=0.5)
    parts = [Part(sets.road()), *wreck(t), *fallen()]
    safe = ease(k, 0.6, 1.5)
    stand = {"father": ((9.0, -2.0), V - 24), "mother": ((-1.5, -4.0), V - 30), "daughter": ((-3.0, 6.5), V - 46)}
    poses = {"father": dict(legL=4, legR=-4, lean=3, armL=62, armR=62, armL_side=4, armR_side=4, armL_bend=40, armR_bend=66),
             "mother": dict(legL=5, legR=-3, lean=5, armL=34, armR=46, armL_side=8, armR_side=2, armL_bend=30, armR_bend=34),
             "daughter": dict(legL=5, legR=-4, lean=2, armL=16, armR=16 + 46 * ease(k, 0.7, 1.4), armL_side=14, armR_side=6, armL_bend=20, armR_bend=14)}
    moods = {"father": face.mood("alarm", "relief", safe), "mother": face.mood("crying", "relief", safe), "daughter": face.mood("crying", "happy", 0.85 * ease(k, 0.9, 1.9))}
    look = {"father": (-6, -2), "mother": (-8 + 14 * ease(k, 1.7, 2.4), 8 - 6 * safe), "daughter": (-2, -16)}
    for who, ((right, near), yaw) in stand.items():
        pose = dict(poses[who], head_yaw=float(look[who][0]), head_pitch=float(look[who][1]), roll=0.8 * math.sin(k * 1.9 + right))
        parts.append(person(who, lambda u, p=(right, near), a=yaw: put(*p) @ Rz(a), t, pose, moods[who], (0, 0), blinks(k, 1.9 + right), 0.5))
    # The little one sits on his father's arm.
    parts.append(person("son", lambda u: put(6.2, 4.0, 22.2 + 0.12 * math.sin(u * 1.9)) @ Rz(V - 30), t, dict(sit=True, legL=70, legR=64, kneeL=62, kneeR=58, lean=2, armL=50, armR=62, armL_side=20, armR_side=20, armL_bend=34, armR_bend=30,
                        head_yaw=4.0, head_pitch=-4.0), face.mood("crying", "happy", ease(k, 1.0, 1.9)), (0, 0), blinks(k, 0.7), 0.5))
    reach = ease(k, 0.0, 0.8)
    parts.append(person("soldier_b", lambda u: put(-19.5 - 5 * (1 - ease(u - HAND, 0, 0.8)), 7.0) @ Rz(V + 96), t, dict(legL=34, legR=-12, kneeL=44, kneeR=22, lean=13, armL=66 * reach + 8, armR=18, armL_side=4, armR_side=14, armL_bend=6, armR_bend=30, head_pitch=2.0,
                        head_yaw=-8.0), face.mood("grim", "relief", safe), (0, 0), 0.0, 0.6))
    lights = [spot(put(-70, 150, 40)[:3, 3], put(0, 0, 16)[:3, 3], WARM * 21000, 12, 34, 5.0), lamp(put(60, 20, 60)[:3, 3], COLD * 1500, 8.0)]
    return parts, cam, Air(**dict(NIGHT, exposure=1.35, fade=min(ease(t, HAND, HAND + 0.2), 1 - ease(t, HAND + 2.75, HAND + 3.0)))), lights


# ---------------------------------------------------------------- Home
GX, GY = sets.GATE
EVENING = dict(sun=(-0.35, -0.90, 0.10), light=(0.05, 0.04, 0.035), zenith=(0.060, 0.085, 0.165), horizon=(0.40, 0.235, 0.150), glow=(0.55, 0.24, 0.08), ground=(0.03, 0.03, 0.028), thick=0.00020, high=220.0, start=260.0, clouds=0.85, exposure=1.75, bloom=0.8)


@functools.lru_cache(None)
def lamps_of_the_base():
    layout, stage = sets.data()
    t = lambda v: v * sets.TILE
    out = []
    for q in stage["lamps"]:
        x, y, z = t(q["x"]), t(q["y"]), q["z"] / 0.866
        if q["wall"]:                                                  # under the edge of the roof, on the side that looks into the land
            side = np.array((x - 9.5 * sets.TILE, y - 9.0 * sets.TILE))
            side = np.array((0.0, 1.0)) if q["y"] == 20 else side / np.linalg.norm(side)
            out.append(lamp((x + side[0] * 34, y + side[1] * 34, z - 26), WARM * 1500, 2.5))
        else:
            out.append(lamp((x + q["dx"] * 0.7, y - q["dx"] * 0.7, z - 5), WARM * 3000, 2.2))
    out += [lamp((t(q["x"]), t(q["y"]), 34), FIRE * 3000, 3.0) for q in stage["fires"]]
    hq = next(p for p in layout["plots"] if p["plot"] == "HQ")
    return out + [lamp((t(hq["x"] + 1.5), t(hq["y"] + 3.3), 60), WARM * 7000, 6.0)]


def group(t):
    """Everybody walks behind the jeep, the family in the middle."""
    parts = []
    y0 = GY + 262 - 27 * (t - HOME)

    def walks(who, dx, dy, feel, kind="settler", extra=None, turn=0.0, z=0.0):
        size = family.SIZE.get(who, 1.0)
        way = lambda u: T(GX + dx, GY + 262 - 27 * (u - HOME) + dy, z) @ Rz(-90)
        p = ((t - HOME) * 27 / (gait.STRIDES[kind] * sets.TILE * size) + dy * 0.013) % 1
        pose = dict(gait.pose(kind, "walk", p), head_yaw=turn, **(extra or {}))
        parts.append(person(who, way, t, pose, feel, detail=0.9))
    calm, relief = face.mood("grim"), face.mood("relief")
    walks("father", -10, 0, relief, extra=dict(armL=58, armL_side=8, armL_bend=74))
    parts.append(person("son", lambda u: T(GX - 10 - 4.6 + 8.4, GY + 262 - 27 * (u - HOME) - 5.6, 21.6) @ Rz(70), t, dict(sit=True, legL=70, legR=64, kneeL=62, kneeR=58, lean=4, armL=70, armR=72, armL_bend=40, armR_bend=40, head_yaw=12.0), relief, detail=0.9))
    walks("mother", 12, 6, relief, extra=dict(armR=14.0, armR_side=16.0), turn=8.0)
    walks("daughter", 25, 5, relief, extra=dict(armL=16.0, armL_side=20.0), turn=-14.0)
    walks("soldier_a", -34, -14, calm, "soldier", turn=18.0)
    walks("soldier_b", 48, 2, calm, "soldier", turn=-24.0)
    walks("soldier_c", 4, 44, calm, "soldier", turn=30.0)
    return parts, y0


def home(t):
    """7: The gate opens for them. The camera leaves, until the whole base lies in front of us."""
    k = t - HOME

    def cam(u):
        q = (u - HOME) / 10.4
        e = along(q, (0, (GX + 108, GY + 372, 40)), (0.25, (GX + 118, GY + 470, 78)), (0.62, (GX + 60, GY + 1020, 470)), (0.88, (GX + 6, GY + 1560, 760)), (1, (GX, GY + 1600, 775)))
        a = along(q, (0, (GX - 4, GY + 120, 34)), (0.25, (GX - 2, GY + 10, 40)), (0.62, (GX - 24, GY - 420, 60)), (0.88, (GX - 60, GY - 700, 90)), (1, (GX - 62, GY - 700, 92)))
        return Camera(e + shake(u, 0.4 * (1 - q), 0.8), a, fov=along(q, (0, 42), (0.62, 48), (1, 50)))
    # Open for the jeep and for them, closed again behind the last soldier.
    open_ = ease(k, 0.1, 1.5) * (1 - ease(k, 12.4 - 3.2, 10.2))
    left, right = sets.wings(open_)
    left2, right2 = sets.wings(ease(k + SHUTTER, 0.1, 1.5) * (1 - ease(k + SHUTTER, 9.2, 10.2)))
    parts = [Part(sets.base()), Part(sets.leaf(), left, left2), Part(sets.leaf(True), right, right2)]
    jeep = lambda u: T(GX, GY + 128 - 31 * (u - HOME) - 1.5 * max(0, u - HOME - 2) ** 2, 0) @ Rz(-90)
    lights = list(lamps_of_the_base())
    if jeep(t)[1, 3] > 11 * sets.TILE:
        parts.append(moved(_jeep(True), jeep, t))
        M = jeep(t)
        p = lambda v: (M @ np.array([*v, 1.0]))[:3]
        lights += [spot(p((34, s * 9, 13)), p((130, s * 10, 6)), WARM * 9000, 13, 34, 1.6) for s in (-1, 1)]
    people, _ = group(t)
    parts += people
    # Guards on both sides of the gate and on the towers.
    _, stage = sets.data()
    for i, x in enumerate((GX - 128, GX + 128)):
        parts.append(person("soldier_c" if i else "soldier_a", lambda u, x=x: T(x, GY + 34, 0) @ Rz(90), t, dict(gait.pose("soldier", "idle", (k * 0.2 + i * 0.4) % 1)), face.mood("grim"), detail=1.2))
    for i, g in enumerate(stage["guards"]):
        parts.append(moved(_guard(i % 3), lambda u, g=g: T(g["x"] * sets.TILE, g["y"] * sets.TILE, g["z"] / 0.866) @ Rz({"se": 0, "sw": 90, "nw": 180, "ne": 270}[g["dir"]] + 14 * math.sin(k * 0.5 + g["x"])), t))
    puffs = []
    layout, _ = sets.data()
    for i, p in enumerate(q for q in layout["plots"] if q["plot"] in ("R3", "R7", "R10")):
        puffs += column((p["x"] + 1.0) * sets.TILE, (p["y"] + 0.8) * sets.TILE, 150, t + i * 0.7, -20, (96, 92, 94), rise=26, wide=10, grow=44, thick=0.9, wind=(10, -3), n=12, life=6.5)
    return parts, cam, Air(**dict(EVENING, fade=ease(t, HOME, HOME + 0.4))), lights, puffs


@functools.lru_cache(None)
def _guard(i):
    sc = Scene()
    figures.person(sc, "soldier", gait.pose("soldier", "idle", i / 3), models.HUMAN_COLORS["soldier"], True)
    return sc


RESCUE, HAND, HOME = 14.3, 18.5, 21.8
SHOTS = [("unterwegs", 0.0, 3.8, on_the_road), ("familie", 3.8, 7.0, in_the_car), ("horde", 7.0, SKID, over_the_roof), ("unfall", SKID, 13.9, the_crash), ("schwarz", 13.9, RESCUE, None), ("rettung", RESCUE, HAND, the_rescue),
         ("hand", HAND, 21.5, the_hand), ("schwarz", 21.5, HOME, None), ("heimkehr", HOME, 32.2, home)]
LENGTH = SHOTS[-1][2]
FRAMES = round(LENGTH * FPS)


def shot_at(t):
    return next((s for s in SHOTS if s[1] <= t + 1e-6 < s[2]), SHOTS[-1])


def frame_at(number):
    """Everything film.cpp needs for one frame: parts, camera now and at the end of the exposure, air, lights, smoke. `None` = black."""
    t = number / FPS
    build = shot_at(t)[3]
    if build is None:
        return None
    parts, cam, air, lights, *puffs = build(t)
    return parts, cam(t), cam(t + SHUTTER), air, lights, puffs[0] if puffs else ()
