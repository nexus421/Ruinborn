"""
The shots of the intro on their sets. A set is built once, then every picture only moves what moves:
  s = OPEN["rescue"](); s.frame(k)          k = seconds since the shot began
"""
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
import act as A  # noqa: E402
import fortress as T  # noqa: E402
import moves as M  # noqa: E402
import place as O  # noqa: E402
import script as F  # noqa: E402
import wagon as W  # noqa: E402

SHUTTER = 0.5 / F.FPS
WARM, COLD = (1.0, 0.80, 0.56), (0.55, 0.68, 1.0)


def key(o, frame, *paths):
    for p in paths:
        o.keyframe_insert(p, frame=frame)


class Cam:
    """The camera of a shot, see script.py. It is keyed for the open shutter, so its movement blurs. [parent]: it rides along with it."""

    def __init__(self, shot, parent=None):
        self.path, self.shot = lambda k: F.camera(shot, k), shot
        self.o = O.camera((0, -5, 1), (0, 0, 1), 50, 2.8)
        self.o.parent = parent

    def frame(self, k):
        for f, t in ((0, k), (1, F.shutter(self.shot, k))):
            eye, to, lens, focus, stop = self.path(t)
            c = self.o
            c.location = eye
            q = (Vector(to) - Vector(eye)).to_track_quat("-Z", "Y").to_euler()
            c.rotation_euler = q
            key(c, f, "location", "rotation_euler")
            c.data.lens, c.data.dof.aperture_fstop, c.data.dof.focus_distance = lens, stop, (Vector(focus) - Vector(eye)).length
            key(c.data, f, "lens")


class Night:
    """The place of the accident by night, for the rescue and the hand."""

    def __init__(self, fog=0.012, seed=3, grass=11000, free=None):
        """[free]: places where somebody stands, there is no grass."""
        rnd = np.random.default_rng(seed)
        self.h = h = O.ground()
        self.car = W.wagon()
        self.car.location, self.car.rotation_euler = (-0.15, 2.15, h(0, 2.1) + 0.03), (0.02, 0, math.radians(-4))
        O.luggage(self.car, rnd)
        W.crumple(self.car, 1.0)
        tree = [o for o in O.models("fir_tree_01", lambda o: o.endswith("a_LOD1"))][0]
        O.put(tree, (-2.86, 2.32, h(-2.86, 2.3) - 0.15), 0.8, 1.15)                          # the one they ran into
        O.forest(h, rnd, lambda x, y: -7.6 < y < 4.8 and abs(x) < 200 and (y < 1.0 or abs(x) < 5.5), near=5.5, far=52, count=300)
        spots = free or [p[:2] for p in F.FAMILY.values()]
        O.undergrowth(h, rnd, lambda x, y: -6.3 < y < 0.04 or (abs(x + 0.15) < 2.35 and 1.35 < y < 3.0) or any((x - u) ** 2 + (y - v) ** 2 < 0.17 ** 2 for u, v in spots), reach=6.5, grass=grass, middle=(0, 1.2))
        self.g = h(0, 0.7)
        self.ground = lambda x, y: 0.0 if y < 0 else h(x, y)
        self.fog = O.sky("narrow_moonlit_road", 0.15, 1.2, (0.70, 0.80, 1.0), fog, (0.75, 0.85, 1.0))
        self.moon = O.lamp("SUN", (-7, 16, 12), (0, 0, 0.5), 1.8, (0.62, 0.74, 1.0), 0.02)
        O.lamp("SPOT", (-9, 26, 7), (1, 2, 1.0), 12000, COLD, 0.4, 50, 0.8)
        T.haze(0.016, 7.0, (0.010, 0.016, 0.030))                                                  # the depth of the forest
        self.fill = O.lamp("AREA", (-3.2, -2.6, 3.0), (0, 0.6, 0.8), 45, (0.45, 0.60, 1.0), 2.0)


class Rescue:
    """Close on the family, then the fight against the light, then the family again."""
    def __init__(self):
        self.set = n = Night()
        self.jeep = W.jeep()
        self.lights = [O.lamp("SPOT", (0, 0, 0), (1, 0, 0), 0, WARM, 0.09, 36, 0.7) for _ in range(2)]
        self.family = {w: A.Player(f"rescue-{w}") for w in F.FAMILY}
        self.squad = {w: A.Player(f"rescue-{w}") for w in F.SQUAD}
        self.prey = [A.Player(f"rescue-{p[0]}") for p in F.PREY]
        self.flash = {w: O.lamp("POINT", (0, 0, 0), (0, 0, 1), 0, (1.0, 0.62, 0.26), 0.03) for w in F.SQUAD}
        self.fire = {w: W.muzzle(w) for w in F.SQUAD}
        self.glow = O.lamp("AREA", (4.6, -1.6, 3.3), (0, 0.6, 0.9), 0, WARM, 1.2)                     # what fog and trees throw back from the lights, over the heads of the undead
        self.cam = Cam("rescue")

    def frame(self, k):
        i = round(k * F.FPS)
        t = k + SHUTTER
        fight = F.CUTS[0] <= k < F.CUTS[1]
        self.set.fog(0.012 if fight else 0.0)                                         # beams of light only where one looks into them
        self.exposure = 1.25 if fight else 0.7 * (1 - M.ease(k, 0.42, 0.95))
        dark = 1 - M.ease(k, 0.42, 0.85)                                             # before the jeep comes there is only the moon
        self.glow.data.energy = 0.0 if fight else (420.0 if k < F.CUTS[0] else 60.0) * (1 - dark)
        self.set.moon.data.energy, self.set.fill.data.energy = 1.8 + 2.6 * dark, 45 + 90 * dark
        for w, p in self.family.items():
            x, y, z, turn = F.FAMILY[w]
            p.show(i, (x, y, self.set.g - 0.02 + z, turn))
        for w, p in self.squad.items():
            (x, y, a), (u, v, b) = F.soldier_at(w, k), F.soldier_at(w, t)
            p.show(i, (x, y, 0.0, a), (u, v, 0.0, b))
            on = F.fires(w, k)
            tip = muzzle_of(p)
            self.flash[w].location, self.flash[w].data.energy = tip + Vector((0, 0, 0.02)), 260.0 if on else 0.0
            self.fire[w].hide_render = not on
            if on:
                self.fire[w].matrix_world = p.gun() @ W.at_muzzle(i)
        for n, p in enumerate(self.prey):
            (x, y, a), (u, v, b) = F.prey_at(n, k), F.prey_at(n, t)
            p.show(i, (x, y, 0.0, a), (u, v, 0.0, b))
        # The jeep comes to a stop on the road, its lights sweep over the wreck.
        for f, q in ((0, k), (1, t)):
            here = M.ease(q, 0.35, 1.35)
            x, y = 8.8 + 9.0 * (1 - here), -3.9
            turn = 200 - 8 * (1 - here)
            self.jeep.location, self.jeep.rotation_euler = (x + 0.9, y + 0.3, 0.0), (0, 0, math.radians(turn - 180))
            key(self.jeep, f, "location", "rotation_euler")
            for j, l in enumerate(self.lights):
                s = -1 if j else 1
                l.location = (x, y + s * 0.62, 0.98)
                aim = Vector((-0.2 - 3.0 * (1 - here), 0.8 - 2.6 * (1 - here), 0.95)) - l.location
                l.rotation_euler = aim.to_track_quat("-Z", "Y").to_euler()
                l.data.energy = (7500 if fight else 4300) * M.ease(q, 0.42, 0.85)
                key(l, f, "location", "rotation_euler")
        self.cam.frame(k)


def muzzle_of(p):
    return p.gun() @ Vector((0, -0.62, 0.049))


# ---------------------------------------------------------------- What several shots need
def move(o, a, b=None):
    """[a], [b]: (x, y, z, turn, pitch, roll) at the beginning and at the end of the open shutter."""
    for f, p in ((0, a), (1, b or a)):
        o.location, o.rotation_euler = p[:3], tuple(math.radians(v) for v in (p[5], p[4], p[3]))
        key(o, f, "location", "rotation_euler")


def show(o, on):
    for c in (o, *o.children_recursive):
        if c.name.startswith("arch"):
            continue
        c.hide_render = not on


class Crowd:
    """Many who walk around, made of a few performances. [who]: (name of the performance, first picture) for everybody."""

    def __init__(self, who, loop):
        self.loop, self.kinds, self.all = loop, {}, []
        for name, first in who:
            if (name, first) not in self.kinds:
                p = A.Player(name, loop)
                c = bpy.data.collections.new(f"{name}-{first}")
                for o in p.objects:
                    for u in list(o.users_collection):
                        u.objects.unlink(o)
                    c.objects.link(o)
                self.kinds[name, first] = p, c
            e = bpy.data.objects.new(name, None)
            e.instance_type, e.instance_collection = "COLLECTION", self.kinds[name, first][1]
            bpy.context.collection.objects.link(e)
            self.all.append(e)

    def frame(self, i, places):
        """[places]: ((x, y, z, turn) now, the same at the end of the open shutter) for everybody."""
        for (_, first), (p, _) in self.kinds.items():
            p.show(i + first, (0, 0, 0, 0))
        for e, (a, b) in zip(self.all, places):
            move(e, (*a, 0, 0), (*b, 0, 0))


class Puffs:
    """Steam, smoke and dust: soft clouds that always look at the camera."""

    def __init__(self, n, camera, color):
        import people as P
        m, k = P.material("puff")
        o = k("ShaderNodeTexCoord").outputs["Object"]
        info = k("ShaderNodeObjectInfo")
        r = k("ShaderNodeVectorMath", dict(operation="LENGTH"), **{"0": o}).outputs["Value"]
        noise = k("ShaderNodeTexNoise", dict(noise_dimensions="4D"), Vector=o, W=k.math("MULTIPLY", info.outputs["Random"], 50.0), Scale=1.7, Detail=6.0, Roughness=0.6).outputs[0]
        soft = k.ramp(k.math("ADD", r, k.math("MULTIPLY", k.math("SUBTRACT", noise, 0.5), 0.9)), (0.15, 1.0), (0.92, 0.0))
        a = k.math("MULTIPLY", soft, info.outputs["Alpha"])
        thin = k("ShaderNodeMixShader", Fac=0.5)
        k.put(thin, "1", k("ShaderNodeBsdfDiffuse", Color=(*color, 1)).outputs[0])
        k.put(thin, "2", k("ShaderNodeBsdfTranslucent", Color=(*color, 1)).outputs[0])
        both = k("ShaderNodeMixShader", Fac=0.72)                                                   # light goes around in steam, the shadow of a branch does not cut it in pieces
        k.put(both, "1", thin.outputs[0])
        k.put(both, "2", k("ShaderNodeEmission", Color=(*color, 1), Strength=0.42).outputs[0])
        m.cycles.emission_sampling = "NONE"
        out = k("ShaderNodeMixShader", Fac=a)
        k.put(out, "1", k("ShaderNodeBsdfTransparent").outputs[0])
        k.put(out, "2", both.outputs[0])
        k("ShaderNodeOutputMaterial", Surface=out.outputs[0])
        m["haze"] = 1
        self.camera, self.all = camera, []
        for i in range(n):
            q = W.mesh("puff", [(-1, -1, 0), (1, -1, 0), (1, 1, 0), (-1, 1, 0)], [(0, 1, 2, 3)], m, False)
            q.visible_shadow = False
            self.all.append(q)

    def frame(self, puffs):
        """[puffs]: (x, y, z, radius, how thick) for some of them, the others are not there."""
        eye = self.camera.location
        for i, q in enumerate(self.all):
            on = i < len(puffs) and puffs[i][4] > 0.004
            q.hide_render = not on
            if on:
                x, y, z, r, a = puffs[i]
                q.location, q.scale, q.color = (x, y, z), (r, r, r), (1, 1, 1, min(1.0, a))
                q.rotation_euler = (Vector(eye) - q.location).to_track_quat("Z", "Y").to_euler()


def column(at, t, begin, rise=1.2, wide=0.18, grow=0.85, thick=0.5, wind=(0.25, 0.1), n=16, life=2.6):
    """Steam that rises from a point since [begin]."""
    out = []
    for i in range(n):
        born = begin + (math.floor((t - begin) / (life / n)) - i) * life / n
        age = t - born
        if born < begin - 1e-6 or not 0 < age < life:
            continue
        k, s = age / life, born * 7.7
        out.append((at[0] + wind[0] * age + 0.13 * math.sin(s) * age, at[1] + wind[1] * age + 0.13 * math.cos(s * 1.3) * age, at[2] + rise * age * (1 - 0.25 * k), wide + grow * k ** 0.8, thick * (1 - k) ** 1.4 * min(1, k * 9)))
    return out


# ---------------------------------------------------------------- The drive
class Drive:
    """The road through the forest in the last light, the sun stands low where the road leads to."""

    def __init__(self, shot):
        self.shot = shot
        rnd = np.random.default_rng(3)
        self.h = h = O.ground(150.0)
        way = lambda x, y: 0.0 <= y < 5.0 and -2.5 < x < 16.0                                      # where they will leave the road
        near = {"road": (-40, 70), "family": (-60, 60), "horde": (-75, 40), "crash": (-16, 45)}[shot]
        trees = O.avenue(h, rnd, lambda x, y: way(x, y) or math.hypot(x - F.TREE[0], y - F.TREE[1]) < 2.0)
        O.put(trees[0], (*F.TREE, h(*F.TREE) - 0.15), 0.8, 1.15)
        O.verge(h, rnd, lambda x, y: math.hypot(x - F.TREE[0], y - F.TREE[1]) < 0.3, *near, 13000 if shot != "family" else 5000)
        if shot == "family":                                                                       # the sun comes from the side and models the faces, no tree gets in its way
            for o in bpy.context.scene.objects:
                if o.type == "MESH" and o.name not in ("ground", "road"):
                    o.visible_shadow = False
        self.seat = bpy.data.objects.new("seat", None)                                             # carries the people
        bpy.context.collection.objects.link(self.seat)
        self.cars = [W.wagon()]
        O.luggage(self.cars[0], np.random.default_rng(3))
        if shot == "crash":
            self.cars.append(W.wagon())
            O.luggage(self.cars[1], np.random.default_rng(3))
            W.crumple(self.cars[1], 1.0)
        T.dusk(0.75, -82, 2.0, 0.55, much=0.55)
        O.lamp("SUN", (-60, -34, 15) if shot == "family" else (-60, -3.0, 8.5), (0, 0, 0), 6.0 if shot == "family" else 7.0, (1.0, 0.60, 0.32), 0.025)
        if shot == "family":                                                                       # the camera is inside, there is no glass in front of it
            for o in self.cars[0].children_recursive:
                if o.name.startswith(("windshield", "seam")) or o.name.startswith("mirror"):
                    o.hide_render = True
        self.people = {}
        for w in F.SEATS:
            p = self.people[w] = A.Player(f"{'crash' if shot == 'horde' else shot}-{w}")
            p.hub.parent = self.seat
        self.bounce = O.lamp("AREA", (-1.15, 0, 1.32), (0.3, 0, 1.05), {"road": 9, "family": 6}.get(shot, 4), (1.0, 0.80, 0.62), 0.7)       # the reflector of the film crew
        self.beams = [O.lamp("SPOT", (-2.42, s * 0.63, 0.69), (-26, s * 1.0, 0.35), 420, WARM, 0.06, 34, 0.9) for s in (-1, 1)]
        for o in (self.bounce, *self.beams):
            o.parent = self.seat
        lit = bpy.data.collections.new("lit")                                                     # it only shines on the people and the seats, not on the hood
        for o in [q for p in self.people.values() for q in p.objects if q.type != "EMPTY"] + [q for c in self.cars for q in c.children_recursive if q.name.startswith(("seat", "ring", "spoke", "rod"))]:
            lit.objects.link(o)
        self.bounce.light_linking.receiver_collection = lit
        if shot in ("crash", "road"):                                                              # the side in the shadow of the forest, seen from the road
            O.lamp("AREA", (-12, -14, 9), (0, 0.5, 0.8), 2600 if shot == "crash" else 0, (0.80, 0.80, 1.0), 9.0)
        self.cam = Cam(shot, self.seat if shot == "family" else None)
        self.crowd = None
        if shot in ("horde", "crash"):
            who = F.horde() if shot == "horde" else F.horde(-13.5, 24)
            self.who = who
            self.crowd = Crowd([(f"walk-{w}", 25 * s) for w, _, _, s, _ in who], F.UNDEAD_LOOP)
        if shot == "crash":
            self.puffs = Puffs(92, self.cam.o, (0.55, 0.50, 0.44))
            self.bits = self.debris(np.random.default_rng(3))
        T.haze(0.0065, 9.0, (0.17, 0.125, 0.115), (0.62, 0.33, 0.16), -82)

    def debris(self, r):
        mats = [bpy.data.materials["car.paint"], bpy.data.materials["car.chrome"], bpy.data.materials["car.black"], W.simple("splinter", (0.55, 0.58, 0.58), 0.12, coat=1.0)]
        out = []
        for i in range(46):
            a = r.uniform(0.008, 0.045)
            o = W.box("bit", (-a, -a * r.uniform(0.3, 0.9), -0.004), (a, a * 0.6, 0.004), mats[i % 4], 0.002)
            out.append((o, np.array((r.uniform(-3.6, 1.2), r.uniform(-4.0, 1.5), r.uniform(1.0, 4.6))), r.uniform(-9, 9, 3)))
        return out

    def frame(self, k):
        i, t, shot = round(k * F.FPS), k + SHUTTER, self.shot
        a, b = F.drive(shot, k), F.drive(shot, t)
        move(self.seat, a, b)
        wreck = shot == "crash" and k > F.CRASH + 0.02
        for c, on in zip(self.cars, (not wreck, wreck)):
            show(c, on)
            move(c, a, b)
            steer = 0.0 if shot != "crash" else float(F.along(k, (0, 0), (0.25, 24), (0.7, -28), (1.3, 22), (F.CRASH, 12), (F.CRASH + 0.3, 26)))
            for o in c.children:
                if o.name.startswith(("tyre", "rim", "slot")):
                    for f, x in ((0, a[0]), (1, b[0])):
                        o.rotation_euler = (0, x / 0.318 if k < F.CRASH or shot != "crash" else 0.0, math.radians(steer) if o.location.x < 0 else 0.0)
                        key(o, f, "rotation_euler")
        if shot == "family":
            for o in self.cars[0].children_recursive:
                if o.name.startswith(("windshield", "seam", "mirror")):
                    o.hide_render = True
        braking = (shot == "horde" and k > 2.45) or (shot == "crash" and k < F.CRASH + 0.3)
        bpy.data.materials["car.red"].node_tree.nodes["Principled BSDF"].inputs["Emission Strength"].default_value = 9.0 if braking else 0.8
        for n, l in enumerate(self.beams):
            l.data.energy = 0 if wreck and n else 420
        for w, p in self.people.items():
            x, y, z = F.SEATS[w]
            at = (x, y, z + 0.09 - float(p.cache["pelvis"][2]), -90)
            p.show(0 if shot == "horde" else i, at, floor=False)
        if self.crowd:
            since = k if shot == "horde" else k + 3.2
            far = lambda s: [(x + math.sin(math.radians(turn)) * F.UNDEAD_PACE * s, y - math.cos(math.radians(turn)) * F.UNDEAD_PACE * s, 0.0, turn) for _, x, y, _, turn in self.who]
            now, then = far(k), far(t)
            self.crowd.frame(round(since * F.FPS), list(zip(now, then)))
        if shot == "crash":
            self.effects(k)
        self.cam.frame(k)

    def effects(self, k):
        after = k - F.CRASH
        puffs = []
        for j in range(26):                                                                        # dust of the tires, first on the road, then on the verge
            born = 0.08 + j * 0.073
            age = k - born
            if born > F.CRASH or not 0 < age < 1.9:
                continue
            x, y, _, turn, *_ = F.drive("crash", born)
            grass = y > -0.3
            for s in (-1, 1):
                puffs.append((x + 1.3 + 1.1 * age, y + s * (0.75 + 0.25 * age), 0.12 + 0.5 * age, 0.25 + 1.0 * min(1, age) ** 0.7, (0.42 if grass else 0.20) * (1 - age / 1.9) * min(1, age * 14)))
        if after > 0:
            puffs = column((F.WRECK[0] - 1.75, F.WRECK[1], 0.95), k, F.CRASH + 0.05, wide=0.24, grow=1.05, n=40, thick=0.34) + puffs
        self.puffs.frame(puffs)
        for o, v, w in self.bits:
            on = after > 0
            o.hide_render = not on
            if on:
                for f, s in ((0, after), (1, after + SHUTTER)):
                    s = min(s, (v[2] + math.sqrt(v[2] ** 2 + 2 * 9.81 * 0.65)) / 9.81)                 # until it lies on the ground
                    o.location = np.array((F.WRECK[0] - 2.1, F.WRECK[1], 0.68)) + v * s - np.array((0, 0, 4.905)) * s * s
                    o.rotation_euler = w * s
                    key(o, f, "location", "rotation_euler")


# ---------------------------------------------------------------- After the fight
class Hand:
    """A hand, and the first smile for days."""

    def __init__(self):
        self.set = n = Night(grass=9000, free=[p[:2] for p in F.STAND.values()])
        n.fog(0.0)
        self.people = {w: A.Player(f"hand-{w}") for w in F.STAND}
        self.fallen = [A.Player(f"rescue-{p[0]}") for p in F.PREY]
        for j in (-1, 1):
            O.lamp("SPOT", (8.8, -3.9 + j * 0.62, 1.0), (-0.2, 0.6, 0.95), 4300, WARM, 0.09, 34, 0.7)
        n.fill.data.energy = 70
        self.cam = Cam("hand")

    def frame(self, k):
        i = round(k * F.FPS)
        for w, p in self.people.items():
            x, y, z, turn = F.STAND[w]
            p.show(i, (x, y, self.set.ground(x, y) + z, turn))
        for n, p in enumerate(self.fallen):
            x, y, a = F.prey_at(n, 9)
            p.show(10 ** 6, (x, y, 0.0, a))
        self.cam.frame(k)


# ---------------------------------------------------------------- Home
class Home:
    """The gate opens for them. The camera leaves, until the whole fortress lies in front of us."""

    def __init__(self):
        self.fort = T.Fortress()
        self.fort.meadow(np.random.default_rng(4), 36000)
        T.dusk(0.5, 12, -1.0, horizon=(1.0, 0.56, 0.17), above=(0.36, 0.27, 0.33), much=0.84)
        O.lamp("SUN", (-30, 100, 30), (0, 0, 0), 1.6, (1.0, 0.56, 0.28), 0.10)                          # the last light above the hills, on heads and shoulders
        O.lamp("AREA", (-9, -48, 24), (0, -8, 1), 5200, (1.0, 0.74, 0.62), 22.0)                       # the bright sky behind the viewer
        self.jeep = W.jeep()
        self.people = {w: A.Player(f"home-{w}", F.WALK_LOOP) for w in F.GROUP}
        self.gate = [A.Player("guard", 96) for _ in F.GUARDS]
        self.driver = A.Player("driver")
        self.driver.hub.parent = self.jeep
        self.tower = Crowd([("guard", 40 * (i % 2)) for i in range(len(self.fort.guards))], 96)
        for s in (-1, 1):
            l = O.lamp("SPOT", (-1.76, s * 0.46, 0.87), (-12, s * 0.5, 0.0), 900, WARM, 0.07, 60, 0.7)
            l.parent = self.jeep
        self.cam = Cam("home")
        self.smoke = Puffs(12 * len(self.fort.smoke), self.cam.o, (0.24, 0.18, 0.16))
        T.haze(0.0017, 13.0, (0.120, 0.088, 0.092), (0.52, 0.270, 0.130), 12, far=0.0007)

    def frame(self, k):
        i, t = round(k * F.FPS), k + SHUTTER
        for f, q in ((0, k), (1, t)):
            self.fort.open(F.gate_open(q), f)
            x, y = F.jeep_at(q)
            self.jeep.location, self.jeep.rotation_euler = (x, y, 0.0), (0, 0, math.radians(-90))
            key(self.jeep, f, "location", "rotation_euler")
        sx, sy, sz = F.JEEP_SEAT
        self.driver.show(0, (sx, sy, sz + 0.09 - float(self.driver.cache["pelvis"][2]), -90), floor=False)
        for w, p in self.people.items():
            (x, y, a), (u, v, b) = F.group_at(w, k), F.group_at(w, t)
            p.show(i, (x, y, 0.0, a), (u, v, 0.0, b))
        for n, (p, g) in enumerate(zip(self.gate, F.GUARDS)):
            p.show(i + 37 * n, g)
        self.tower.frame(i, [((x, y, z, math.degrees(math.atan2(-math.cos(math.radians(a)), math.sin(math.radians(a))))),) * 2 for x, y, z, a in self.fort.guards])
        self.smoke.frame([q for n, p in enumerate(self.fort.smoke) for q in column(p, k + 0.7 * n, -20.0, rise=1.3, wide=0.5, grow=2.2, thick=0.16, wind=(0.5, 0.15), n=12, life=6.5)])
        self.cam.frame(k)


OPEN = {"rescue": Rescue, "hand": Hand, "home": Home, **{s: (lambda s=s: Drive(s)) for s in ("road", "family", "horde", "crash")}}
