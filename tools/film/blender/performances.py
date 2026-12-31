"""
All performances of the film. Every one is computed in a process of its own:
  blender -b -P performances.py -- rescue-father
"""
import math
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import act as A  # noqa: E402
import cast as C  # noqa: E402
import moves as M  # noqa: E402
import script as F  # noqa: E402

SNARL = dict(mouth_open=0.30, eye_slit=0.25, nose_compression=0.35, mouth_upward_retraction=0.25, eyebrows_down=0.4)
GRIM = dict(eyebrows_down=0.70, eye_slit=0.25, mouth_compression=0.35)


def rescue_family(who):
    look = lambda t: (12 + 10 * M.ease(t, 0.8, 1.2) - 8 * M.ease(t, 3.1, 3.6), (0 if who != "mother" else -4) + 2 * M.ease(t, 0.8, 1.2))
    return dict(who=who, pose=M.shelter(who), face=M.feeling(who, (0, M.FEAR[who]), (1.0, M.blend(M.FEAR[who], M.RELIEF[who], 0.3)), (3.0, M.RELIEF[who])), look=look, frames=round(F.SPAN * F.FPS))


def rescue_soldier(who):
    def pose(rig, k):
        d = M.run(k, F.steps(who, k) + 0.13 * len(who) + ord(who[-1]) * 0.21, F.soldier_pace(who, k))
        still = M.ease(F.soldier_pace(who, k), 0.02, 0.9)
        d = M.blend(dict(legL=9, legR=-8, kneeL=10, kneeR=6, lean=5), d, still)
        M.aim(rig, dict(d, lean=6 + d.get("lean", 0) * 0.3), 0.0, 0.014 if F.fires(who, k) else 0.0)
    return dict(who=who, pose=pose, face=lambda t: GRIM, frames=round(F.CUTS[1] * F.FPS) + 2, detail=0.35)          # after that one only sees the family


def rescue_undead(i):
    who, _, hit, seed, _ = F.PREY[i]

    def pose(rig, k):
        if k < hit:
            M.undead_walk(rig, k, F.PACE, seed, 8, 0.35 + 0.5 * M.ease(k, F.NOTICE, hit))
        else:
            M.undead_fall(rig, k - hit, M.undead_pose(hit, F.PACE, seed, 8, 0.85))
    return dict(who=who, pose=pose, face=lambda t: SNARL if t < hit else dict(mouth_open=0.55, eye_slit=0.6), frames=round(F.CUTS[1] * F.FPS) + 2, detail=0.35)


# ---------------------------------------------------------------- In the car
def _seat(who):
    x, y, z = F.SEATS[who]
    s = F.STEERING
    # Whoever sits there looks to -x: his left is -y, in front of him is -y of his own space.
    return M.seated(who, F.SEATS[who], (-(s[1] - y), s[0] - x, s[2] - (z + 0.09)) if who == "father" else None)


def drive(who):
    """They are on their way, everything is fine."""
    sit = _seat(who)
    yaw = {"father": lambda t: 5 * M.ease(t, 1.0, 1.5) * (1 - M.ease(t, 2.0, 2.5)), "mother": lambda t: 32 * M.ease(t, 0.2, 1.0) * (1 - M.ease(t, 2.4, 3.1)), "daughter": lambda t: -14 + 6 * math.sin(t * 1.4), "son": lambda t: 24 - 18 * M.ease(t, 1.5, 2.2)}[who]
    calm = {"father": dict(mouth_corner_puller=0.30, eye_slit=0.12)}.get(who, M.JOY[who])
    return dict(who=who, pose=lambda rig, t: sit(rig, t, yaw=yaw(t), nod=2.0 * math.sin(t * 1.1 + len(who)), turn=2.5 * math.sin(t * 1.3)), face=M.feeling(who, (0, calm)), look=lambda t: (0.25 * yaw(t), 0), frames=round(3.8 * F.FPS), detail=0.4)


def family(who):
    """Everybody is happy, then the father sees something, then all of them do."""
    sit = _seat(who)
    yaw = {"father": lambda t: -10 * M.ease(t, 0.15, 0.55) * (1 - M.ease(t, 0.85, 1.15)), "mother": lambda t: 36 * (1 - M.ease(t, 1.7, 2.1)), "daughter": lambda t: -16 * (1 - M.ease(t, 1.95, 2.25)), "son": lambda t: 18 * (1 - M.ease(t, 2.0, 2.35))}[who]
    calm = {"father": dict(mouth_corner_puller=0.45, eye_slit=0.18, mouth_open=0.04)}.get(who, M.JOY[who])
    alarm = M.blend(M.FEAR[who], M.SHOCK[who], 0.35)
    steps = [(0, calm), (1.15, alarm), (1.75, M.SHOCK[who])] if who == "father" else [(0, calm), ({"mother": 1.90, "daughter": 2.02, "son": 2.10}[who], M.SHOCK[who])]
    seen = 1.2 if who == "father" else 1.9
    return dict(who=who, pose=lambda rig, t: sit(rig, t, lean=4 * M.ease(t, seen, seen + 0.4), yaw=yaw(t), nod=1.5 * math.sin(t * 1.3 + len(who)) - 3 * M.ease(t, seen, seen + 0.3), turn=2.0 * math.sin(t * 1.3)), face=M.feeling(who, *steps),
                look=lambda t: (0.3 * yaw(t), 0), frames=round(3.2 * F.FPS))


def crash(who):
    """Thrown to both sides, then forwards by the impact, then they hang in their seats."""
    sit = _seat(who)
    n = sum(map(ord, who)) % 5

    def pose(rig, t):
        after = t - F.CRASH
        slack = M.ease(after, 0.0, 0.11) * (1 - 0.35 * M.ease(after, 0.2, 0.7))
        side = float(F.along(t, (0, 0), (0.30, 9), (0.70, -13), (1.20, -8), (1.6, 6), (F.CRASH, 0)))
        brake = 9 * M.ease(t, 0.0, 0.3) * (1 - M.ease(t, F.CRASH - 0.1, F.CRASH))
        turn = float(F.along(t, (0, 0), (0.25, 38), (0.70, -52), (1.3, 30), (F.CRASH, -14)))
        sit(rig, t, lean=brake + (26 if who == "father" else 30) * slack, roll=side + 5 * slack * (-1) ** n, yaw=10 * slack * (-1) ** n, nod=26 * slack, turn=turn, loose=M.ease(t, 0.3, 0.8) * (1 - 0.7 * slack))
    hurt = dict(eye_closure=0.75, mouth_open=0.18, eyebrows_inner_up=0.4)
    return dict(who=who, pose=pose, face=M.feeling(who, (0, M.SHOCK[who]), (F.CRASH + 0.02, hurt)), frames=round(3.7 * F.FPS), detail=0.3)


# ---------------------------------------------------------------- After the fight, at home
def hand(who):
    mood = GRIM if who.startswith("soldier") else M.FEAR[who]
    glad = dict(mouth_corner_puller=0.35, eye_slit=0.20, eyebrows_inner_up=0.2) if who.startswith("soldier") else M.blend(M.RELIEF[who], M.JOY[who], 0.75 if who in ("daughter", "son") else 0.35)
    steps = [(0, mood), (0.7, glad)] if who.startswith("soldier") else [(0, mood), (0.65, M.RELIEF[who]), (1.35 + 0.1 * len(who) % 0.4, glad)]
    look = {"father": (-8, -6), "mother": (6, -8), "daughter": (-10, -2), "son": (-12, 4), "soldier_b": (2, 2)}[who]
    return dict(who=who, pose=M.together(who, F), face=M.feeling(who, *steps), look=lambda t: look, frames=round(3.0 * F.FPS))


def homewards(who):
    return dict(who=who, pose=M.homewards(who, F), face=M.feeling(who, (0, M.RELIEF[who])), frames=F.WALK_LOOP, detail=0.4)


def patrol(who):
    return dict(who=who, pose=M.patrol(F, 0.27 * ord(who[-1]), {"a": 22, "b": -26, "c": 34}[who[-1]]), face=lambda t: GRIM, frames=F.WALK_LOOP, detail=0.3)


def shuffle(who):
    """An undead who comes along the road, two loops of his walk."""
    n = "abcde".index(who[-1])
    beat = F.UNDEAD_LOOP / F.FPS / 2

    def pose(rig, t):
        M.undead_walk(rig, t, M.STRIDE["undead"] / beat, 0.19 * n, (-14, 10, 0, 18, -6)[n], (0.35, 0.75, 0.5, 0.2, 0.9)[n])
    return dict(who=who, pose=pose, face=lambda t: SNARL, frames=F.UNDEAD_LOOP, detail=0.12)


ALL = {f"rescue-{w}": lambda w=w: rescue_family(w) for w in F.FAMILY}
ALL |= {f"rescue-{w}": lambda w=w: rescue_soldier(w) for w in F.SQUAD}
ALL |= {f"rescue-{p[0]}": lambda i=i: rescue_undead(i) for i, p in enumerate(F.PREY)}
ALL |= {f"road-{w}": lambda w=w: drive(w) for w in F.SEATS}
ALL |= {f"family-{w}": lambda w=w: family(w) for w in F.SEATS}
ALL |= {f"crash-{w}": lambda w=w: crash(w) for w in F.SEATS}
ALL |= {f"walk-undead_{c}": lambda c=c: shuffle(f"undead_{c}") for c in "abcde"}
ALL |= {f"hand-{w}": lambda w=w: hand(w) for w in F.STAND}
ALL |= {f"home-{w}": lambda w=w: homewards(w) for w in F.SEATS}
ALL |= {f"home-{w}": lambda w=w: patrol(w) for w in F.SQUAD}
ALL["driver"] = lambda: dict(who="soldier_a", pose=M.seated("soldier_a", F.JEEP_SEAT, (0.0, -0.56, 0.20)), face=lambda t: GRIM, frames=4, detail=0.3)
ALL["guard"] = lambda: dict(who="soldier_a", pose=M.guard(4.0), face=lambda t: GRIM, frames=96, detail=0.3)


if __name__ == "__main__":
    for name in sys.argv[sys.argv.index("--") + 1:]:
        q = ALL[name]()
        actor = C.dress(q["who"], q.get("detail", 1.0))
        A.perform(actor, name, range(q["frames"]), q["pose"], q.get("face"), q.get("look"), gear=actor["gear"])
