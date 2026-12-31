"""
The script of the intro: who does what when. Everything is computed from the time in seconds since the film began, so any picture can be made on its own and the
work can be spread over several days. Places in meters: the road runs along x between y = -6.2 and 0, the wreck stands at the origin beside it.
"""
import functools
import math

import numpy as np

import moves as M
from moves import blend, ease, smooth

FPS = 24
# (name, begin, end)
SHOTS = [("road", 0.0, 3.8), ("family", 3.8, 7.0), ("horde", 7.0, 10.2), ("crash", 10.2, 13.9), ("rescue", 14.3, 18.5), ("hand", 18.5, 21.5), ("home", 21.8, 32.2)]
LENGTH = SHOTS[-1][2]
FRAMES = round(LENGTH * FPS)
BEGIN = {n: a for n, a, _ in SHOTS}


def shot_at(number):
    """Name of the shot and seconds since it began, None between two shots."""
    t = number / FPS
    for name, a, b in SHOTS:
        if a <= t + 1e-6 < b:
            return name, t - a
    return None


def pictures(name):
    """Numbers of all pictures of a shot."""
    return [n for n in range(FRAMES) if (shot_at(n) or ("",))[0] == name]


# ---------------------------------------------------------------- The rescue
# The family kneels beside the wreck. x to the right, y away from the camera, the soldiers come along the road from the right and shoot past the car.
FAMILY = {"father": (-0.33, 0.30, 0.00, 6), "mother": (0.44, 0.84, 0.00, -4), "daughter": (0.03, 0.66, 0.27, 8), "son": (0.42, 0.50, 0.00, 2)}
SQUAD = {"soldier_a": ((5.78, -2.64), (1.72, -2.64)), "soldier_b": ((4.53, -1.30), (2.73, -2.08)), "soldier_c": ((7.29, -3.03), (3.53, -4.27))}
# who, where it begins, when it is hit, seed of its walk, by whom
PREY = [("undead_a", (0.87, -2.06), 1.50, 0.50, "soldier_b"), ("undead_e", (0.74, -3.45), 2.05, 0.70, "soldier_a"), ("undead_b", (-2.10, -2.02), 2.25, 0.10, "soldier_b"),
        ("undead_c", (-1.87, -4.07), 2.62, 0.30, "soldier_a"), ("undead_d", (1.08, -4.80), 2.85, 0.90, "soldier_c")]
NOTICE = 0.80        # light and noise of the jeep: they turn away from the family
PACE = 0.55
SPAN = 4.2
CUTS = (1.42, 3.05)      # family, fight, family


def heading(p, q):
    """Turn of somebody at [p] who looks at [q]: 0 = to the camera, positive = to the right."""
    return math.degrees(math.atan2(q[0] - p[0], -(q[1] - p[1])))


def apart(a, b):
    return (a - b + 180) % 360 - 180


@functools.lru_cache(None)
def _prey(i):
    """Way of an undead as rows (x, y, turn), one every 1/48 s until it is hit: towards the family first, then towards the soldiers."""
    _, (x, y), hit, seed, by = PREY[i]
    goal, foe = (0.1, 0.5), SQUAD[by][1]
    first = heading((x, y), goal)
    rows = [(x, y, first)]
    for n in range(1, round(hit * 48) + 1):
        turn = first + apart(heading((x, y), foe), first) * smooth((n / 48 - NOTICE - 0.2 * seed) / 0.55)
        x, y = x + math.sin(math.radians(turn)) * PACE / 48, y - math.cos(math.radians(turn)) * PACE / 48
        rows.append((x, y, turn))
    return rows


def prey_at(i, k):
    """Where an undead is and where it looks. Whoever was hit stays there."""
    rows = _prey(i)
    f = min(max(k, 0.0) * 48, len(rows) - 1.0)
    a, b = rows[int(f)], rows[min(int(f) + 1, len(rows) - 1)]
    return tuple(p + (q - p) * (f - int(f)) for p, q in zip(a, b))


def prey_frames(i):
    """How long the performance of an undead is: until he lies still, the next scene shows him like that."""
    return round((max(CUTS[1], PREY[i][2] + 1.4)) * FPS) + 2


def _step(who, k):
    (ax, ay), (bx, by) = SQUAD[who]
    s = ease(k, 0.55, 3.0)
    return ax + (bx - ax) * s, ay + (by - ay) * s


def soldier_pace(who, k):
    a, b = _step(who, k - 0.04), _step(who, k + 0.04)
    return math.dist(a, b) / 0.08


def walked(who, k):
    return math.dist(_step(who, 0.0), _step(who, k))


@functools.lru_cache(None)
def _steps(who):
    rows = [0.0]
    for n in range(round(SPAN * 48)):
        v = soldier_pace(who, n / 48)
        rows.append(rows[-1] + v / (0.72 + 0.46 * v) / 48)                               # the faster, the longer the step
    return rows


def steps(who, k):
    """How many double steps a soldier has made."""
    rows = _steps(who)
    f = min(max(k, 0.0) * 48, len(rows) - 1.0)
    return rows[int(f)] + (rows[min(int(f) + 1, len(rows) - 1)] - rows[int(f)]) * (f - int(f))


def _aim(who, k):
    mine = [i for i, p in enumerate(PREY) if p[4] == who]
    i = next((i for i in mine if k <= PREY[i][2] + 0.03), mine[-1])
    return heading(_step(who, k), prey_at(i, k)[:2])


def soldier_at(who, k):
    """Place and turn of a soldier. He turns from one target to the next within a third of a second."""
    around = [_aim(who, k + d / 24) for d in range(-3, 4)]
    return (*_step(who, k), around[0] + sum(apart(a, around[0]) for a in around) / len(around))


def fires(who, k):
    """A short burst for every undead, the last shot hits it."""
    return any(p[4] == who and -0.01 <= p[2] - k < 0.33 and round((p[2] - k) * FPS) % 3 == 0 for p in PREY)


def shake(t, size, speed, seed=0.0):
    """A camera on a shoulder: slow, never the same."""
    return np.array([size * (math.sin(t * speed * a + seed + b) + 0.5 * math.sin(t * speed * a * 2.3 + b * 3)) for a, b in ((1.0, 0.3), (0.83, 2.1), (1.21, 4.4))])


def along(t, *keys):
    """Value at the moment [t] on a soft way through keys (time, value). A value may be a number or a point."""
    keys = [(a, np.asarray(b, float)) for a, b in keys]
    if t <= keys[0][0]:
        return keys[0][1]
    for i, ((t0, a), (t1, b)) in enumerate(zip(keys, keys[1:])):
        if t < t1:
            d = t1 - t0
            m0 = (b - keys[i - 1][1]) / (t1 - keys[i - 1][0]) * d if i else 0 * a
            m1 = (keys[i + 2][1] - a) / (keys[i + 2][0] - t0) * d if i + 2 < len(keys) else 0 * a
            k = (t - t0) / d
            return (2 * k ** 3 - 3 * k * k + 1) * a + (k ** 3 - 2 * k * k + k) * m0 + (3 * k * k - 2 * k ** 3) * b + (k ** 3 - k * k) * m1
    return keys[-1][1]


def mix(a, b, k):
    return np.asarray(a, float) * (1 - k) + np.asarray(b, float) * k


def rescue_camera(k):
    """(eye, to, lens, focus, stop) of the rescue."""
    a, b = CUTS
    s = shake(k, 0.006, 1.7)
    if k < a:                                                                          # past an undead on the family, there is no way out
        q = k / a
        return np.array((-0.42 - 0.05 * q, -6.35 + 0.42 * q, 1.30)) + s, np.array((0.00, 0.60, 0.86)) + s * 0.4, 50, (0.0, 0.5, 0.9), 2.8
    if k < b:                                                                          # low on the road, behind the undead, against the lights
        q = (k - a) / (b - a)
        return np.array((-5.45 + 0.35 * q, -0.72, 1.05)) + s * 1.6, np.array((1.70, -2.62, 1.16)) + s, 32, (0.2, -2.4, 1.1), 3.2
    q = (k - b) / (SPAN - b)
    return np.array((0.30, -2.62 + 0.18 * q, 1.12)) + s, np.array((0.07, 0.75, 0.88)) + s * 0.4, 54, (0.20, 0.45, 0.95), 3.2


# ---------------------------------------------------------------- The drive
# The car drives towards -x on the right lane. The place is always the same piece of forest, every shot begins where it needs to.
SPEED, LANE = 17.0, -1.55
WRECK = (-0.15, 2.15, 0.0, -4.0)                                                       # x, y, z, turn: where it ends, see Night in stage.py
TREE = (-2.86, 2.32)
CRASH = 1.92
SEATS = {"father": (0.06, -0.37, 0.44), "mother": (0.06, 0.37, 0.44), "daughter": (0.93, 0.13, 0.52), "son": (0.91, -0.22, 0.58)}      # in the car: where they sit, height of the seat
STEERING = (-0.585, -0.37, 0.845)


def drive(shot, k):
    """The car: (x, y, z, turn, pitch, roll) in meters and degrees. It bounces a little, brakes at the end of the third shot and skids into the tree in the fourth."""
    bump = lambda t: (0.004 * math.sin(t * 17) + 0.003 * math.sin(t * 29.3), 0.14 * math.sin(t * 9.1), 0.35 * math.sin(t * 5.3))
    z, pitch, roll = bump(k + 2.0 * len(shot))
    if shot != "crash":
        x = {"road": 50.0, "family": 40.0, "horde": 38.0}[shot] - SPEED * k
        if shot == "horde":                                                            # sees them and brakes
            b = max(0.0, k - 2.45)
            x += 4.6 * b * b
            pitch -= 1.5 * ease(k, 2.4, 2.8)
        return x, LANE + 0.06 * math.sin(k * 1.1), z, 0.5 * math.cos(k * 1.1), pitch, roll
    d = min(k, CRASH)
    x, y, turn = along(d, (0, (27.0, LANE, 0)), (0.45, (20.0, LANE - 0.55, -9)), (0.95, (12.6, LANE + 0.55, 17)), (1.45, (6.0, 0.55, 19)), (CRASH, (WRECK[0] + 0.02, WRECK[1], WRECK[3] - 1)))
    x = 27.0 - SPEED * d + (SPEED * CRASH - 27.0 + WRECK[0] + 0.02) / CRASH ** 2 * d * d                 # slower and slower, but not slow enough
    after = k - CRASH
    if after > 0:                                                                      # it bounces back a hand's breadth
        x, y, turn = along(after, (0, (WRECK[0] + 0.02, WRECK[1], WRECK[3] - 1)), (0.06, (WRECK[0] - 0.10, WRECK[1] + 0.01, WRECK[3] - 3)), (0.40, (WRECK[0] + 0.03, WRECK[1], WRECK[3] + 0.6)), (0.8, WRECK[:2] + (WRECK[3],)))
        z, pitch, roll = 0.0, float(along(after, (0, 0), (0.09, -8.0), (0.42, 1.6), (0.75, 0.0))), float(along(after, (0, 2), (0.13, -6), (0.5, 1.5), (0.8, 1.1)))
        z = 0.10 * max(0.0, 1 - abs(after - 0.13) / 0.13)
    else:
        roll += float(along(d, (0, 0), (0.45, 4.5), (0.95, -6), (1.45, -4), (CRASH, 2)))
        pitch -= 2.0 * ease(d, 0, 0.3)
    return float(x), float(y), z, float(turn), pitch, roll


def broken(k):
    """How far the front is pushed in."""
    return min(1.0, max(0.0, (k - CRASH) / 0.09))


def horde(front=-46.0, n=46, seed=12):
    """(who, x, y, seed of the walk, turn) of everybody on the road, the closest ones first. They come towards the car."""
    r = np.random.default_rng(seed)
    out = []
    for i in range(n):
        for _ in range(300):
            x, y = front - 0.62 * i ** 0.98 - r.uniform(0, 6), r.uniform(-7.4, 1.3)
            if all(math.hypot(x - q[1], y - q[2]) > 0.85 for q in out):
                break
        out.append((f"undead_{'abcde'[i % 5]}", x, y, int(r.integers(3)), 90 + r.uniform(-14, 14)))
    return out


UNDEAD_LOOP, UNDEAD_PACE = 76, 0.86 / (38 / FPS)                                        # two steps take 38 pictures
WALK_LOOP, WALK_PACE = 126, 1.15 / (21 / FPS)                                           # and 21 for somebody alive


def road_camera(shot, k):
    x, y, z, turn, *_ = drive(shot, k)
    car = np.array((x, y, 0.0))
    if shot == "road":                                                                 # in front of them, it lets them come closer
        q = smooth(k / 3.8)
        s = shake(k, 0.010, 1.3)
        return car + mix((-10.4, -2.5, 1.55), (-7.5, -1.35, 1.42), q) + s, car + np.array((-1.6, -0.12, 1.06 + 0.10 * (1 - q))) + s * 0.5, 41, car + np.array((0.0, 0.0, 1.15)), 4.0
    if shot == "horde":                                                                # rises behind the car until one sees them
        q = k / 3.2
        s = shake(k, 0.012, 1.3)
        e = along(q, (0, (6.8, 0.9, 1.35)), (0.40, (7.3, 0.7, 2.3)), (1.0, (7.9, 0.1, 4.4)))
        a = along(q, (0, (0.0, 0.0, 1.25)), (0.35, (-8.0, -0.2, 1.3)), (0.80, (-42.0, -0.9, 0.8)), (1.0, (-46.0, -1.2, 0.9)))
        f = along(q, (0, 5.5), (0.35, 9.0), (0.75, 40.0), (1.0, 46.0))
        d = P_unit(a - e)
        return car + e + s, car + a + s * 3, float(along(q, (0, 42), (0.45, 45), (0.85, 74), (1, 84))), car + e + d * float(f), 5.6
    hit = max(0.0, 1 - (k - CRASH) / 0.55) if k > CRASH else 0.0                         # crash: from the edge of the road, it swings along and trembles
    s = shake(k, 0.012, 1.9) + shake(k, 0.055 * hit * hit, 23.0, 5)
    q = smooth(k / 3.2)
    return mix((-9.8, -2.9, 1.25), (-8.0, -2.75, 1.42), q) + s, np.array((x - 0.9, y - 0.15, 0.95)) + s, float(along(k, (0, 70), (1.3, 42), (3.0, 40))), (x - 1.6, y, 0.95), 4.0


def P_unit(v):
    return v / np.linalg.norm(v)


FAMILY_CUTS = (1.05, 2.10)       # all of them, the father, all of them


def family_camera(k):
    """In the car, seen through the windshield. Points in its own space."""
    a, b = FAMILY_CUTS
    if k < a:
        q = smooth(k / a)
        return mix((-2.18, 0.10, 1.42), (-2.05, 0.08, 1.41), q) + shake(k, 0.005, 2.3), np.array((0.25, 0.0, 1.29)), 28.5, (0.0, -0.37, 1.1), 4.0
    if k < b:
        q = smooth((k - a) / (b - a))
        return mix((-1.62, -0.20, 1.26), (-1.45, -0.22, 1.25), q) + shake(k, 0.004, 2.3), np.array((0.0, -0.365, 1.13)), 50, (-0.07, -0.37, 1.16), 2.8
    q = smooth((k - b) / 1.1)
    return mix((-2.02, 0.05, 1.40), (-1.80, 0.02, 1.37), q) + shake(k, 0.011, 3.1), np.array((0.25, 0.0, 1.27)), 28.5, (0.05, -0.2, 1.1), 4.5


# ---------------------------------------------------------------- The hand
# After the fight. The soldier has knelt down in front of the children, the others stand behind them. x, y, height above the grass, turn.
STAND = {"father": (0.50, 0.92, 0.0, -14), "mother": (-0.44, 0.98, 0.0, 14), "daughter": (-0.16, 0.42, 0.0, -26), "son": (0.36, 0.46, 0.0, -30), "soldier_b": (-0.86, -0.30, 0.0, 122)}
GRASP = np.array((-0.38, 0.03, 0.74))                                                  # where the hand of the girl and that of the soldier meet


def hand_camera(k):
    q = smooth(k / 3.0)
    s = shake(k, 0.005, 1.1)
    return mix((0.42, -4.30, 1.36), (0.26, -3.75, 1.28), q) + s, mix((-0.17, 0.40, 1.10), (-0.15, 0.40, 1.07), q) + s * 0.4, 41, (-0.10, 0.35, 1.1), 3.2


# ---------------------------------------------------------------- Home
# The gate of the fortress stands at the origin, they come from -y. Offsets inside the group: x, y, how far one looks around.
GROUP = {"father": (0.55, 0.0), "son": (0.02, -0.05), "mother": (-0.52, -0.02), "daughter": (-1.04, -0.12), "soldier_a": (2.15, 0.7), "soldier_b": (-2.55, 0.1), "soldier_c": (0.35, -2.3)}
JEEP_SEAT = (0.10, -0.34, 0.86)
GUARDS = [(-6.3, -1.75, 0.0, 12.0), (6.3, -1.75, 0.0, -14.0)]


def group_at(who, k):
    x, y = GROUP[who]
    return x, -13.1 + WALK_PACE * k + y, 180.0


def jeep_at(k):
    return 0.0, -6.0 + 1.55 * k + 0.075 * max(0.0, k - 2) ** 2


def gate_open(k):
    """The guards are just opening it for them."""
    return 0.25 + 0.75 * ease(k, 0.0, 1.3)


def home_camera(k):
    q = k / 10.4
    e = along(q, (0, (-0.9, -20.2, 1.75)), (0.25, (-3.4, -24.6, 4.4)), (0.62, (-3.0, -51.0, 23.5)), (0.88, (-0.3, -78.0, 38.0)), (1, (0.0, -80.0, 38.8)))
    a = along(q, (0, (-0.1, -9.0, 1.35)), (0.25, (0.1, -1.5, 1.9)), (0.62, (1.2, 21.0, 3.0)), (0.88, (3.0, 35.0, 4.5)), (1, (3.1, 35.0, 4.6)))
    y = group_at("father", k)[1]
    return e + shake(k, 0.012 * (1 - q), 0.9), a, float(along(q, (0, 42), (0.62, 40), (1, 38.6))), (0.0, y, 1.2), 5.6


def shutter(shot, k):
    """When the shutter closes that opened at [k]: after half a picture, but before the next cut."""
    end = k + 0.5 / FPS
    for cut in {"family": FAMILY_CUTS, "rescue": CUTS}.get(shot, ()):
        if k < cut <= end:
            end = k + 0.9 * (cut - k)
    return end


def camera(shot, k):
    if shot == "family":
        return family_camera(k)
    return {"rescue": rescue_camera, "hand": hand_camera, "home": home_camera}.get(shot, functools.partial(road_camera, shot))(k)


def fade(number):
    """How bright a picture is: the film comes out of the dark, the accident ends in it."""
    t = number / FPS
    at = shot_at(number)
    if at is None:
        return 0.0
    light = {"road": ease(at[1], 0.0, 0.7), "crash": 1 - ease(at[1], 3.36, 3.62), "rescue": ease(at[1], 0.0, 0.35), "hand": 1 - ease(at[1], 2.70, 2.98), "home": ease(at[1], 0.0, 0.4)}
    return light.get(at[0], 1.0) * (1 - ease(t, LENGTH - 0.02, LENGTH))
