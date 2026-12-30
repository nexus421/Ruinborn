"""
Poses of people and zombies for every moment of a movement. A phase runs from 0 to 1, so a movement can have any number of pictures.
Angles in degrees as in figures.py: legs and arms 0 = down, positive = forward.
"""
import math

import zombies

SOLDIERS = ("soldier", "shooter")
# How far a figure of size 1 gets with two steps, in tiles. The client moves the legs by this, so that no foot slides.
STRIDES = {"settler": 0.285, "settler_b": 0.27, "worker": 0.285, "soldier": 0.205, "shooter": 0.205, "zombie": 0.165}


def _bump(p, center, width):
    """1 at [center] of the cycle, 0 far away from it."""
    return math.exp(-(((p - center + 0.5) % 1 - 0.5) / width) ** 2)


def _between(keys, p):
    """The pose at [p] between key poses [(phase, pose)]. Whatever is no number belongs to the pose before."""
    if p <= keys[0][0]:
        return dict(keys[0][1])
    for (a, x), (b, y) in zip(keys, keys[1:]):
        if p <= b:
            t = (p - a) / (b - a)
            t = t * t * (3 - 2 * t)
            number = lambda v: isinstance(v, (int, float)) and not isinstance(v, bool)
            return {k: x[k] + (y[k] - x[k]) * t if number(x.get(k)) and number(y.get(k)) else x.get(k, y.get(k)) for k in {**x, **y}}
    return dict(keys[-1][1])


def stand(kind):
    """How somebody stands who does nothing."""
    if kind in zombies.LOOKS:
        return dict(armL=78, armR=66, armL_side=9, armR_side=9, lean=9, head_roll=12, legL=6, legR=-5)
    if kind in SOLDIERS:
        return dict(armL=38, armR=34, armL_side=-12, armR_side=-4, weapon="carry", legL=3, legR=-3)
    if kind == "worker":
        return dict(armL=10, armR=12, tool="hammer", legL=3, legR=-3)
    return dict(armL=8, armR=10, legL=3, legR=-3)


def idle(kind, p):
    """The weight goes from one leg to the other, the head looks around."""
    s, c = math.sin(2 * math.pi * p), math.cos(2 * math.pi * p)
    b = stand(kind)
    if kind in zombies.LOOKS:
        return dict(b, roll=3.6 * s, lean=9 + 2.2 * c, armL=78 + 6 * s, armR=66 - 7 * s, head_roll=12 - 10 * s, head_yaw=16 * s, head_pitch=3 * c, twist=4 * s)
    if kind in SOLDIERS:
        return dict(b, roll=1.0 * s, lean=1.2 * c, head_yaw=26 * s, twist=5 * s)
    talk = 34 * max(0.0, s) if kind.startswith("settler") else 0
    return dict(b, roll=1.6 * s, lean=1.0 * c, head_yaw=16 * s, twist=4 * s, armL=8 - 4 * s, armR=10 + talk + 3 * s, armR_side=8 + talk * 0.3)


def walk(kind, p):
    left, right = p % 1, (p + 0.5) % 1
    s, c = math.sin(2 * math.pi * p), math.cos(2 * math.pi * p)
    if kind in zombies.LOOKS:                       # drags the left leg behind
        return dict(stand(kind), legL=9 * math.cos(2 * math.pi * left) - 3, legR=17 * math.cos(2 * math.pi * right),
                    kneeL=7 + 12 * _bump(left, 0.75, 0.13), kneeR=8 + 34 * _bump(right, 0.74, 0.12), armL=76 + 7 * s, armR=62 - 9 * s,
                    lean=11 + 4 * math.cos(4 * math.pi * p + 0.6), roll=5 * s, head_roll=12 - 9 * s, head_pitch=4 * c)
    soldier = kind in SOLDIERS
    a, up, bend = (17, 34, 7) if soldier else (24, 46, 9)
    hips = [a * math.cos(2 * math.pi * q) + 2 for q in (left, right)]
    knees = [7 + up * _bump(q, 0.74, 0.115) + bend * _bump(q, 0.14, 0.08) for q in (left, right)]
    pose = dict(stand(kind), legL=hips[0], legR=hips[1], kneeL=knees[0], kneeR=knees[1], lean=4 + 1.2 * math.cos(4 * math.pi * p), roll=1.6 * s, twist=(3 if soldier else 6) * c)
    if soldier:
        return pose
    tool = 0.55 if kind == "worker" else 0.95       # the arm with the hammer swings less
    return dict(pose, armL=-hips[0] * 0.95 + 6, armR=-hips[1] * tool + 6)


def attack(kind, p):
    if kind not in zombies.LOOKS:                   # bursts: aim, fire, recoil
        aim = dict(weapon="aim", armL=84, armR=88, armL_side=-26, armR_side=-14, legL=12, legR=-10)
        return dict(aim, flash=True, lean=-3) if 0.3 <= p < 0.6 else dict(aim, lean=-1) if p >= 0.6 else aim
    b = stand(kind)
    return _between([(0.0, dict(b, armL=104, armR=96, lean=2, legL=8, legR=-6, twist=0)),
                     (0.35, dict(b, armL=158, armR=146, lean=-9, legL=2, legR=-10, twist=-12, head_pitch=-10)),
                     (0.55, dict(b, armL=70, armR=58, lean=20, legL=20, legR=-14, kneeL=26, kneeR=10, twist=12, head_pitch=8)),
                     (0.72, dict(b, armL=40, armR=30, lean=25, legL=22, legR=-16, kneeL=30, kneeR=12, twist=16, head_pitch=12)),
                     (1.0, dict(b, armL=104, armR=96, lean=2, legL=8, legR=-6, twist=0))], p)


def work(kind, p):
    b = dict(stand(kind), armR_side=2, armL=30, legL=13, legR=-9, kneeL=16, kneeR=8)
    return _between([(0.0, dict(b, armR=96, lean=3, twist=2)), (0.30, dict(b, armR=168, lean=-5, twist=-10)), (0.42, dict(b, armR=160, lean=-4, twist=-8)),
                     (0.60, dict(b, armR=34, lean=15, twist=12)), (0.70, dict(b, armR=44, lean=13, twist=10)), (1.0, dict(b, armR=96, lean=3, twist=2))], p)


def hoe(kind, p):
    """Weeds between the rows: the blade goes into the soil in front of him, he pulls it towards himself and lifts it a little. [grip]: angle of the arms, [pole]: of the handle."""
    b = dict(stand(kind), tool="hoe", legL=15, legR=-10, kneeL=17, kneeR=9, twist=0)
    return _between([(0.0, dict(b, grip=74, pole=66, lean=9)), (0.22, dict(b, grip=88, pole=84, lean=5)), (0.45, dict(b, grip=62, pole=43, lean=17, kneeL=22)),
                     (0.72, dict(b, grip=40, pole=25, lean=14, kneeL=20)), (1.0, dict(b, grip=74, pole=66, lean=9))], p)


def chop(kind, p):
    """Splits wood: the axe goes up behind the head and comes down on the block."""
    b = dict(stand(kind), tool="axe", legL=14, legR=-10, kneeL=14, kneeR=8, twist=0)
    return _between([(0.0, dict(b, grip=112, pole=128, lean=3)), (0.30, dict(b, grip=166, pole=214, lean=-7)), (0.42, dict(b, grip=162, pole=206, lean=-6)),
                     (0.60, dict(b, grip=52, pole=62, lean=23, kneeL=30, kneeR=14)), (0.72, dict(b, grip=54, pole=64, lean=22, kneeL=28, kneeR=13)), (1.0, dict(b, grip=112, pole=128, lean=3))], p)


def die(kind, p):
    """Hit from the front: the head flies back, the knees give way, at the end it lies on its back."""
    zombie = kind in zombies.LOOKS
    b = dict(stand(kind), kneeL=8, kneeR=8, fall=0)
    held = {} if zombie else dict(weapon="carry" if p < 0.2 else "dropped")
    # On its back "forward" is up in the air: one arm lies beside the head, the other one away from the body.
    lying = dict(armL=172, armR=6, armL_side=30, armR_side=62, armL_bend=6, armR_bend=8, legL=4, legR=-2, kneeL=5, kneeR=16, lean=-7, roll=3, head_roll=34, head_pitch=-6, twist=-6)
    keys = [(0.0, dict(b, armL=104, armR=44, armL_side=30, armR_side=34, lean=-15, twist=14, head_pitch=-22, head_roll=6, fall=-3)),
            (0.25, dict(b, armL=122, armR=86, armL_side=44, armR_side=48, lean=-10, twist=18, head_pitch=-16, kneeL=52, kneeR=38, legL=26, legR=6, fall=-16)),
            (0.52, dict(b, armL=138, armR=112, armL_side=52, armR_side=58, lean=-6, twist=8, head_pitch=6, kneeL=60, kneeR=44, legL=34, legR=14, fall=-50, armL_bend=24, armR_bend=24)),
            (0.78, dict(b, armL=158, armR=44, armL_side=44, armR_side=64, armL_bend=12, armR_bend=16, lean=-6, twist=-2, head_pitch=4, kneeL=30, kneeR=34, legL=16, legR=2, fall=-80)),
            (1.0, dict(b, **lying, fall=-90))]
    return dict(_between(keys, p), **held)


def sit(kind, p, wheel):
    """In a car, [wheel] = with both hands on it. The hips are where the figure would stand."""
    s = math.sin(2 * math.pi * p)
    b = dict(sit=True, legL=78, legR=76, kneeL=66, kneeR=62, lean=-5, roll=0.8 * s)
    return dict(b, armL=62, armR=60, armL_side=-6, armR_side=-6) if wheel else dict(b, weapon="carry", head_yaw=-18 + 10 * s)


MOVES = dict(idle=idle, walk=walk, attack=attack, work=work, hoe=hoe, chop=chop, die=die)


def pose(kind, action, p):
    return MOVES[action](kind, p)


def phases(action, frames):
    """Moments of [frames] pictures: a movement that repeats starts again after the last one, dying ends with it."""
    if action == "die":
        return [f / max(frames - 1, 1) for f in range(frames)]
    if action == "attack" and frames == 4:
        return [0.0, 0.32, 0.55, 0.74]
    if action in ("work", "chop") and frames == 6:
        return [0.0, 0.16, 0.36, 0.52, 0.64, 0.82]
    if action in ("work", "chop") and frames == 4:
        return [0.05, 0.36, 0.62, 0.82]
    return [f / frames for f in range(frames)]
