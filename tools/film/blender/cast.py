"""Who plays in the intro: faces, hair, clothes and gear of everybody. `dress` builds a person that stands there with his arms away, act.py makes him move."""
import math
import sys
from pathlib import Path

import bpy
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import clothes as K  # noqa: E402
import people as P  # noqa: E402

LOOKS = {
    "father": dict(body=dict(gender=1.0, age=0.63, muscle=0.62, weight=0.55, height=0.62), seed=4,
                   face=[("head-square", 0.45), ("head-fat-decr", 0.25), ("*cheek-bones-incr", 0.4), ("nose-hump-incr", 0.35), ("nose-scale-vert-incr", 0.25), ("chin-prominent-incr", 0.3), ("chin-width-incr", 0.35),
                         ("*eye-bag-incr", 0.45), ("eyebrows-trans-down", 0.35), ("mouth-scale-horiz-incr", 0.2), ("*eye-eyefold-angle-down", 0.3)],
                   skin=dict(tone=(0.52, 0.300, 0.200), blush=0.55, age=0.55, dirt=0.30), iris=(0.085, 0.082, 0.045), hair=(0.93, 0.25), brows=1.15, lashes=0.8, beard=(0.90, 0.40), cut=dict(style="short"),
                   sweater=dict(color=(0.050, 0.095, 0.066), stitch=0.0062), trousers=(0.055, 0.065, 0.090)),
    "mother": dict(body=dict(gender=0.0, age=0.58, muscle=0.45, weight=0.46, height=0.55), seed=7,
                   face=[("head-oval", 0.6), ("*cheek-bones-incr", 0.45), ("nose-scale-horiz-decr", 0.4), ("nose-point-up", 0.2), ("*eye-scale-incr", 0.25), ("mouth-lowerlip-volume-incr", 0.3), ("mouth-upperlip-volume-incr", 0.2),
                         ("chin-width-decr", 0.35), ("*eye-bag-incr", 0.2)],
                   skin=dict(tone=(0.56, 0.340, 0.240), blush=0.85, freckles=0.55, age=0.40, dirt=0.40), iris=(0.060, 0.115, 0.150), hair=(0.52, 0.95), brows=0.75, lashes=1.35, cut=dict(style="long", length=0.33),
                   sweater=dict(color=(0.235, 0.050, 0.032), stitch=0.0052), trousers=(0.075, 0.075, 0.080)),
    "daughter": dict(body=dict(gender=0.0, age=0.185, muscle=0.45, weight=0.45, height=0.5), seed=11,
                     face=[("head-round", 0.3), ("*eye-scale-incr", 0.35), ("nose-scale-vert-decr", 0.3), ("nose-point-up", 0.35), ("*cheek-volume-incr", 0.3)],
                     skin=dict(tone=(0.56, 0.345, 0.245), blush=1.0, freckles=0.75, age=0.12, dirt=0.45), iris=(0.065, 0.110, 0.135), hair=(0.60, 0.70), brows=0.60, lashes=1.3, cut=dict(style="tails", length=0.19),
                     sweater=dict(color=(0.420, 0.235, 0.038), stitch=0.0050), trousers=(0.060, 0.080, 0.125)),
    "son": dict(body=dict(gender=1.0, age=0.125, muscle=0.45, weight=0.48, height=0.5), seed=15,
                face=[("head-round", 0.45), ("*eye-scale-incr", 0.35), ("nose-scale-vert-decr", 0.35), ("nose-point-up", 0.3), ("*cheek-volume-incr", 0.45)],
                skin=dict(tone=(0.54, 0.325, 0.230), blush=1.0, freckles=0.35, age=0.12, dirt=0.50), iris=(0.075, 0.070, 0.035), hair=(0.78, 0.50), brows=0.55, lashes=1.2, cut=dict(style="short", length=0.058, messy=0.45),
                sweater=dict(color=(0.050, 0.115, 0.165), stitch=0.0048), trousers=(0.115, 0.080, 0.045)),
}


def _soldier(age, muscle, face, tone, iris, hair, seed, beard=None):
    return dict(body=dict(gender=1.0, age=age, muscle=muscle, weight=0.55, height=0.62), face=face, seed=seed, skin=dict(tone=tone, blush=0.5, age=age * 0.8, dirt=0.65), iris=iris, hair=hair, brows=1.2, lashes=0.7,
                **(dict(beard=beard, beard_cut=dict(length=0.004, n=22000)) if beard else {}), cut=dict(style="short", length=0.012, messy=0.1), kind="soldier")


def _undead(gender, age, weight, face, hair, cut, shirt, trousers, seed, sort="sweater", height=0.55):
    return dict(body=dict(gender=gender, age=age, muscle=0.40, weight=weight, height=height), face=[("*cheek-volume-decr", 0.8), ("*eye-bag-incr", 0.7), ("head-fat-decr", 0.6), *face], seed=seed,
                skin=dict(tone=(0.36, 0.285, 0.215), blush=0.1, age=0.9, dirt=0.95, dead=0.72), iris=(0.40, 0.42, 0.36), hair=hair, brows=0.7, lashes=0.6, cut=cut, kind="undead", shirt=shirt, sort=sort, trousers=trousers)


LOOKS |= {
    "soldier_a": _soldier(0.60, 0.72, [("head-square", 0.6), ("chin-width-incr", 0.5), ("nose-scale-horiz-incr", 0.3), ("eyebrows-trans-down", 0.5)], (0.46, 0.27, 0.18), (0.05, 0.085, 0.11), (0.85, 0.3), 21, (0.85, 0.3)),
    "soldier_b": _soldier(0.52, 0.66, [("head-oval", 0.4), ("nose-hump-incr", 0.3), ("chin-prominent-incr", 0.3), ("mouth-scale-horiz-incr", 0.3)], (0.34, 0.185, 0.115), (0.05, 0.033, 0.018), (0.97, 0.15), 22),
    "soldier_c": _soldier(0.66, 0.70, [("head-rectangular", 0.5), ("*cheek-bones-incr", 0.5), ("nose-scale-vert-incr", 0.4)], (0.50, 0.30, 0.21), (0.07, 0.08, 0.05), (0.70, 0.5), 23, (0.70, 0.6)),
    "undead_a": _undead(1.0, 0.70, 0.40, [("head-triangular", 0.3)], (0.85, 0.3), dict(style="short", length=0.06, messy=0.9, n=26000), (0.085, 0.036, 0.028), (0.045, 0.050, 0.065), 31),
    "undead_b": _undead(1.0, 0.55, 0.62, [("head-round", 0.4)], (0.95, 0.2), dict(style="short", length=0.03, messy=0.6, n=24000), (0.110, 0.115, 0.105), (0.060, 0.048, 0.034), 32),
    "undead_c": _undead(0.0, 0.62, 0.42, [("head-oval", 0.4)], (0.75, 0.4), dict(style="long", length=0.24, n=26000, wave=0.9), (0.055, 0.075, 0.095), (0.035, 0.036, 0.040), 33),
    "undead_d": _undead(1.0, 0.85, 0.50, [("nose-hump-incr", 0.6)], (0.25, 0.2), dict(style="short", length=0.05, messy=0.9, n=14000), (0.170, 0.150, 0.105), (0.050, 0.046, 0.040), 34),
    "undead_e": _undead(1.0, 0.48, 0.70, [("head-square", 0.6)], (0.93, 0.2), dict(style="short", length=0.02, messy=0.4, n=24000), (0.040, 0.052, 0.036), (0.032, 0.036, 0.030), 35, height=0.75),
}


def dress(who, detail=1.0):
    """The person with everything he wears. [detail]: share of the hairs, those far away need few."""
    bpy.ops.wm.read_factory_settings(use_empty=True)
    q = LOOKS[who]
    kind, rnd = q.get("kind", "family"), np.random.default_rng(q["seed"])
    b = P.body(who, details=q["face"], **q["body"])
    P.skin(b, **q["skin"])
    balls = P.eyes(b, q["iris"], tired=0.3 if kind != "undead" else 1.6)
    mat = P.hair_material(who + ".hair", *q["hair"])
    hair = [P.brows(b, mat, rnd, q["brows"], n=int(1300 * max(detail, 0.3))), P.lashes(b, P.hair_material(who + ".lash", 0.95, 0.3), rnd, q["lashes"])]
    if "beard" in q:
        c = dict(q.get("beard_cut", {}))
        c["n"] = int(c.get("n", 42000) * detail)
        hair.append(P.beard(b, P.hair_material(who + ".beard", *q["beard"]), rnd, **c))
    cut = dict(q["cut"])
    style = cut.pop("style")
    cut["n"] = int(cut.get("n", 70000 if style == "short" else 60000) * detail)
    hair.append(P.short_hair(b, mat, rnd, **cut) if style == "short" else P.long_hair(b, mat, rnd, tails=style == "tails", **cut))
    rest = P.shape(b)
    r = P.rig(b)
    gear, collar = [], 0.004
    if kind == "family":
        wool = dict(q["sweater"])
        clothes = [K.sweater(b, K.fabric(who + ".wool", wool.pop("color"), **wool), cuffs=True), K.trousers(b, jeans(who, q["trousers"]), loose=1.5)]
    elif kind == "undead":
        c = np.array(q["shirt"])
        clothes = [K.sweater(b, K.fabric(who + ".shirt", tuple(c), "cotton_jersey", 4.0, 0.95, 0.05, 0.0009, 0.0, 0.95, 0.35, creases=6.0, torn=0.62), loose=0.8), K.trousers(b, jeans(who, q["trousers"], 0.95, 0.60), loose=1.5)]
    else:
        clothes = [K.sweater(b, K.fabric(who + ".jacket", (0.06, 0.06, 0.04), "rough_linen", 5.0, 0.95, 0.05, 0.0008, 0.0, 0.5, 0.2, pattern=K.camouflage, creases=7.0), loose=1.9, collar=0.030, hem=0.13, vest=True, cuffs=True),
                   K.trousers(b, K.fabric(who + ".camo", (0.06, 0.06, 0.04), "rough_linen", 5.0, 0.95, 0.05, 0.0008, 0.0, 0.6, 0.2, pattern=K.camouflage, creases=8.0), loose=2.4, tucked=1.0)]
    clothes.append(K.lining(b, tuple(0.35 * np.array(q.get("trousers", (0.03, 0.03, 0.025))))))
    import gear as G
    if kind == "soldier":
        clothes += [K.gloves(b), K.vest(b)]
        gear = G.kit(b, r)
    gear += G.boots(b, (0.060, 0.038, 0.022) if kind == "family" else (0.022, 0.019, 0.015), 0.10 if kind == "soldier" else 0.0)
    for o in clothes[2:]:
        o["firm"] = 1
    bpy.context.view_layer.update()
    return dict(body=b, rig=r, clothes=clothes, hair=hair, eyes=balls, rest=rest, feet=P.groups(b, "body"), collar=collar, gear=gear, kind=kind)


def jeans(who, color, dirt=0.6, torn=0.0):
    return K.fabric(who + ".denim", tuple(0.5 * np.array(color)), "knitted_fleece", 9.0, 0.92, 0.05, 0.0011, 0.0, dirt, 0.35, creases=9.0, torn=torn)
