"""
Movement. A performance is computed once from the first to the last picture of a shot: bones, face, falling cloth, hair, eyes. What comes out are places of points
for every picture (cast/<name>.npz) and the figure itself (cast/<name>.blend). `show` puts a picture of it into a scene.
"""
import math
import sys
import time
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
import clothes as K  # noqa: E402
import people as P  # noqa: E402

FPS = 24
X, Y, Z = (1, 0, 0), (0, 1, 0), (0, 0, 1)


# ---------------------------------------------------------------- Bones
class Rig:
    """The skeleton in the words of tools/sprites/gait.py: legs and arms 0 = down, positive = forwards, in degrees."""

    def __init__(self, r):
        self.r = r
        j = {b.name: np.array(b.head_local) for b in r.data.bones}
        self.hang = {}
        for s in "LR":                                                    # in the resting body the arms stand away
            d = j[f"wrist.{s}"] - j[f"upperarm01.{s}"]
            self.hang[s] = math.degrees(math.atan2(abs(d[0]), -d[2])), math.degrees(math.atan2(d[1], -d[2]))
        self.j = j
        self.pelvis = (j["pelvis.L"] + j["pelvis.R"]) / 2
        self.gun = None                                                   # where the rifle is, for whoever has one

    def clear(self):
        for p in self.r.pose.bones:
            p.rotation_quaternion, p.location, p.scale = (1, 0, 0, 0), (0, 0, 0), (1, 1, 1)
        bpy.context.view_layer.update()

    def turn(self, bone, axis, deg):
        if abs(deg) > 0.01:
            P.turn(self.r, bone, axis, deg)

    def head(self, bone):
        return np.array(self.r.pose.bones[bone].head)

    def pose(self, d):
        """[d]: a pose as gait.py makes it."""
        g = lambda k, v=0.0: d.get(k, v)
        t = self.turn
        self.clear()
        fall = g("fall")
        t("root", X, fall)
        t("spine05", X, g("lean") * 0.35), t("spine03", X, g("lean") * 0.35), t("spine02", X, g("lean") * 0.30)
        t("spine05", Y, g("roll") * 0.5), t("spine02", Y, g("roll") * 0.5), t("spine03", Z, g("twist") * 0.6), t("spine01", Z, g("twist") * 0.4)
        axis = np.array(X, float)
        front = np.array((0, math.cos(math.radians(fall)), math.sin(math.radians(fall))))
        for s, k in (("L", 1), ("R", -1)):
            leg, knee = g("leg" + s), g("knee" + s, 7.0 + max(0.0, -g("leg" + s)) * 1.05)
            t(f"upperleg01.{s}", axis, -leg), t(f"lowerleg01.{s}", axis, knee)
            t(f"upperleg01.{s}", front, -k * g("leg" + s + "_side", 0.0))
            pitch = max(-32.0, min(24.0, (leg - knee) * 0.75))                      # the sole stays level as long as it can
            t(f"foot.{s}", axis, (leg - knee) - pitch * 0.35 if fall > -20 else -18)
            if "hands" in d:
                continue
            arm, side = g("arm" + s, 8.0), g(f"arm{s}_side", 8.0)
            bend = g(f"arm{s}_bend", 24 + max(0, 60 - abs(arm - 60)) * 0.5)
            t(f"upperarm01.{s}", front, k * (self.hang[s][0] - side)), t(f"upperarm01.{s}", axis, -arm - self.hang[s][1])
            t(f"lowerarm01.{s}", axis, -bend)
        t("neck02", Z, g("head_yaw") * 0.4), t("head", Z, g("head_yaw") * 0.6), t("neck02", X, g("head_pitch") * 0.4 - g("lean") * 0.4), t("head", X, g("head_pitch") * 0.6), t("head", Y, g("head_roll"))
        for s in "LR":
            self.curl(s, g("curl" + s, g("curl", 22.0)))

    def curl(self, s, deg, thumb=0.45):
        """Closes a hand around the line of its knuckles."""
        a, b, w = self.head(f"finger2-1.{s}"), self.head(f"finger5-1.{s}"), self.head(f"wrist.{s}")
        axis = P.unit(a - b) * (-1 if s == "L" else 1)                        # towards the palm, where the thumb is
        palm = P.unit(np.cross(a - b, a - w))
        for i in range(2, 6):
            for k in (1, 2, 3):
                self.turn(f"finger{i}-{k}.{s}", axis, deg * (0.6, 1.0, 0.7)[k - 1] * (0.82 + 0.06 * i))
        for k in (2, 3):
            self.turn(f"finger1-{k}.{s}", palm, deg * thumb)

    def hand(self, s, goal, elbow, along=None, across=None, free=False):
        """The wrist goes to [goal], the elbow points towards [elbow]. [along]: where the fingers point to, [across]: from the little finger to the thumb side. The
        wrist only gives way as far as that of a human, unless [free]: then the hand holds something in exactly this way."""
        a, e, w = self.head(f"upperarm01.{s}"), self.head(f"lowerarm01.{s}"), self.head(f"wrist.{s}")
        l1, l2 = np.linalg.norm(e - a), np.linalg.norm(w - e)
        d = np.asarray(goal, float) - a
        n = min(np.linalg.norm(d), (l1 + l2) * 0.995)
        u = P.unit(d)
        x = (l1 * l1 - l2 * l2 + n * n) / (2 * n)
        q = np.asarray(elbow, float) - u * (np.asarray(elbow, float) @ u)
        joint = a + u * x + P.unit(q) * math.sqrt(max(0.0, l1 * l1 - x * x))
        self.point(f"upperarm01.{s}", f"lowerarm01.{s}", joint)
        self.point(f"lowerarm01.{s}", f"wrist.{s}", a + u * n)
        if along is not None:
            if not free:
                along, across = self.limited(s, along, across)
            self.point(f"wrist.{s}", f"finger3-1.{s}", self.head(f"wrist.{s}") + np.asarray(along, float))
            f = P.unit(np.asarray(along, float))
            now, want = self.head(f"finger2-1.{s}") - self.head(f"finger5-1.{s}"), np.asarray(across, float)
            now, want = P.unit(now - f * (now @ f)), P.unit(want - f * (want @ f))
            self.turn(f"wrist.{s}", f, math.degrees(math.atan2(np.cross(now, want) @ f, now @ want)))

    def limited(self, s, along, across, side=7.0, bend=38.0):
        """The direction of a hand and of its thumb, turned until the wrist is bent by no more than [side] degrees to the side and [bend] towards palm or back."""
        u = P.unit(self.head(f"wrist.{s}") - self.head(f"lowerarm01.{s}"))
        f = P.unit(np.asarray(along, float))
        t = np.asarray(across, float)
        t = P.unit(t - f * (t @ f))

        def spin(v, axis, a):
            return v * math.cos(a) + np.cross(axis, v) * math.sin(a) + axis * (axis @ v) * (1 - math.cos(a))
        for _ in range(4):
            palm = np.cross(t, f)
            for axis, other, most in ((palm, t, side), (t, palm, bend)):
                a = math.atan2(u @ np.cross(axis, f), u @ f)                              # from the hand to the forearm, around this axis
                more = a - max(-math.radians(most), min(math.radians(most), a))
                f, t, palm = spin(f, axis, more), spin(t, axis, more), spin(palm, axis, more)
                del other
        return f, t

    def wrists(self):
        """How far the wrists are bent to the side, in degrees."""
        out = []
        for s in "LR":
            w = self.head(f"wrist.{s}")
            u, f = P.unit(w - self.head(f"lowerarm01.{s}")), P.unit(self.head(f"finger3-1.{s}") - w)
            t = self.head(f"finger2-1.{s}") - self.head(f"finger5-1.{s}")
            t = P.unit(t - f * (t @ f))
            out.append(abs(math.degrees(math.atan2(u @ t, u @ f))))
        return out

    def point(self, bone, tip, goal):
        """Turns [bone] so that the joint [tip] lies in the direction of [goal]."""
        a = self.head(bone)
        now, want = P.unit(self.head(tip) - a), P.unit(np.asarray(goal, float) - a)
        ax = np.cross(now, want)
        n = np.linalg.norm(ax)
        if n > 1e-6:
            self.turn(bone, ax / n, math.degrees(math.atan2(n, now @ want)))


# ---------------------------------------------------------------- Performance
def perform(actor, name, frames, pose, face=None, look=None, gear=(), lead=20, still=0, soft=True):
    """
    [actor]: from cast.dress. [frames]: pictures of the shot. [pose](rig, t) sets the bones for the time t in seconds since the first picture, [face](t) gives the
    muscles, [look](t) the eyes. [gear]: (object, bone) for stiff things. The cloth starts [lead] pictures earlier with a standing person.
    """
    begin = time.time()
    sc = bpy.context.scene
    b, r, clothes, hair, balls = (actor[k] for k in ("body", "rig", "clothes", "hair", "eyes"))
    rig, rest = Rig(r), actor["rest"]
    n = len(frames)
    sc.frame_start, sc.frame_end = 1, lead + n
    objects = (b, *clothes)
    asleep = [(m, m.show_viewport) for o in objects for m in o.modifiers]
    for m, _ in asleep:
        m.show_viewport = False
    last, guns, bent = {}, [], 0.0

    def key(f):
        for p in r.pose.bones:
            if p.name in last and last[p.name].dot(p.rotation_quaternion) < 0:
                p.rotation_quaternion.negate()
            last[p.name] = p.rotation_quaternion.copy()
            p.keyframe_insert("rotation_quaternion", frame=f)
    # From standing into the first picture, then the shot.
    pose(rig, 0.0)
    first = {p.name: p.rotation_quaternion.copy() for p in r.pose.bones}
    rig.clear()
    key(1)
    for p in r.pose.bones:
        p.rotation_quaternion = first[p.name]
    key(lead + 1 - 6)
    step = 1 if n < 60 else 2
    for i in [*range(0, n, step), n - 1]:
        pose(rig, i / FPS)
        key(lead + 1 + i)
        guns.append((i, rig.gun))
        bent = max(bent, max(rig.wrists()))
    if bent > 32 and all(g is None for _, g in guns):
        print(f"HANDGELENK {name}: {bent:.0f} Grad zur Seite", flush=True)
    if soft:
        prepare(b, [o for o in clothes if not o.get("firm")], lead + n)
    for m, v in asleep:
        m.show_viewport = v or m.type == "ARMATURE"
    for m in b.modifiers:
        if m.type == "MASK" and m.name != "no helpers":
            m.show_viewport = False
    out = {}
    hidden = K.covered(b, actor.get("collar", 0.004))
    stiff = [(o, bone, np.array(o.matrix_world), None if bone == "rifle" else np.array(r.data.bones[bone].matrix_local.inverted())) for o, bone in gear]
    shown, torn = None, set()
    keys = b.data.shape_keys.key_blocks
    for f in range(1, lead + n + 1):
        now = time.time()
        sc.frame_set(f)
        if time.time() - now > 4:
            print(f"LANGSAM {name} Bild {f - lead - 1}: {time.time() - now:.0f} s", flush=True)         # cloth that got caught
        i = f - lead - 1
        if i < 0:
            continue
        if face:
            for k in keys:
                if k.name.startswith("x-"):
                    k.value = 0.0
            P.express(b, **face(i / FPS))
        co = whole(b)
        if shown is None:                                                          # the figure as it will be shown, with everything it is made of
            shown = figure(actor, co, hidden)
            shown["pelvis"] = rig.pelvis
        put = lambda k, v: out.setdefault(k, []).append(v.astype(np.float32))
        put("skin", co[shown["skin_index"]])
        for k, part in shown["mouth"]:
            put(k, co[part])
        dep = bpy.context.evaluated_depsgraph_get()
        for o in clothes:
            e = o.evaluated_get(dep)
            m = e.to_mesh()
            v = np.empty(len(m.vertices) * 3, np.float32)
            m.vertices.foreach_get("co", v)
            e.to_mesh_clear()
            v = v.reshape(-1, 3)
            put(o.name, v)
            off = max(float((co.min(0) - v.min(0)).max()), float((v.max(0) - co.max(0)).max()))
            if off > 0.22 and o.name not in torn:
                torn.add(o.name)
                print(f"REISST AUS {name} {o.name} Bild {i}: {off:.2f} m", flush=True)
        put("body", co)                                                            # the hair follows it, see Player
        P.place_eyes(b, balls, co, look(i / FPS) if look else (0, 0))
        put("eyes", np.array([[*o.location, *o.rotation_quaternion] for o in balls]))
        if stiff:
            put("gear", np.array([between(guns, i) if inv is None else np.array(r.pose.bones[bone].matrix) @ inv @ w for _, bone, w, inv in stiff]))
        put("low", np.array([co[actor["feet"]][:, 2].min()]))
    finish(actor, name, shown, out, [o for o, *_ in stiff], frames)
    print(f"FERTIG {name} {n} Bilder {time.time() - begin:.0f} s", flush=True)


def between(guns, i):
    """The rifle at picture [i], it is only known for some of them. Who has none in his hands: it is far below the ground."""
    if guns[0][1] is None:
        return np.array(Matrix.Translation((0, 0, -90)))
    for (a, m), (b, n) in zip(guns, guns[1:]):
        if a <= i <= b and b > a:
            return np.array(Matrix(m).lerp(Matrix(n), (i - a) / (b - a)))
    return np.array(guns[-1][1] if guns[-1][1] is not None else Matrix.Identity(4))


def whole(b):
    """All vertices with face and pose, whatever hides some of them."""
    mask = [m for m in b.modifiers if m.type in ("MASK", "COLLISION", "SUBSURF")]
    seen = [m.show_viewport for m in mask]
    for m in mask:
        m.show_viewport = False
    dep = bpy.context.evaluated_depsgraph_get()
    e = b.evaluated_get(dep)
    m = e.to_mesh()
    co = np.empty(len(m.vertices) * 3)
    m.vertices.foreach_get("co", co)
    e.to_mesh_clear()
    for m, v in zip(mask, seen):
        m.show_viewport = v
    return co.reshape(-1, 3)


def prepare(b, garments, last):
    """The garments become cloth that lies on the body."""
    hide = b.modifiers.new("no helpers", "MASK")
    hide.vertex_group = "body"
    b.modifiers.new("collision", "COLLISION")
    b.collision.thickness_outer, b.collision.thickness_inner, b.collision.cloth_friction = 0.004, 0.05, 12
    for o in garments:
        c = o.modifiers.new("cloth", "CLOTH")
        s = c.settings
        s.quality, s.mass, s.air_damping = 8, 0.35, 1.5
        s.tension_stiffness, s.compression_stiffness = 26, 14
        s.shear_stiffness, s.bending_stiffness = 12, o.get("bend", 0.9)
        s.tension_damping = s.compression_damping = 18
        s.shrink_min = -o.get("extra", 0.0)
        if "pin" in o.vertex_groups:
            s.vertex_group_mass, s.pin_stiffness = "pin", 1.0
        c.collision_settings.collision_quality, c.collision_settings.distance_min, c.collision_settings.use_self_collision = 3, 0.004, False
        c.collision_settings.impulse_clamp = 6.0                                   # cloth between two limbs must not be shot away
        c.point_cache.frame_start, c.point_cache.frame_end = 1, last


def figure(actor, co, hidden):
    """Plain meshes with the materials: skin without what lies below clothes, teeth, tongue, clothes."""
    b = actor["body"]
    before = set(bpy.data.objects)
    skin = P.visible(b, co, hidden)
    seen = np.zeros(len(co), bool)
    seen[P.groups(b, "body")] = True
    keep = seen & ~hidden
    used = sorted({v for p in b.data.polygons for v in p.vertices if keep[list(p.vertices)].all()})
    mouth = []
    for o, part in zip(P.mouth(b, co), ("helper-upper-teeth", "helper-lower-teeth", "helper-tongue")):
        g = np.zeros(len(co), bool)
        g[P.groups(b, part)] = True
        mouth.append((o.name, np.array(sorted({v for p in b.data.polygons for v in p.vertices if g[list(p.vertices)].all()}))))
    return dict(skin=skin, skin_index=np.array(used), mouth=mouth, new=set(bpy.data.objects) - before)


def finish(actor, name, shown, out, gear, frames):
    dep = bpy.context.evaluated_depsgraph_get()
    r = actor["rig"]
    keep = set(shown["new"]) | set(actor["hair"]) | set(actor["eyes"]) | set(gear)
    plain = []
    for o in actor["clothes"]:
        m = bpy.data.meshes.new_from_object(o.evaluated_get(dep), preserve_all_data_layers=True, depsgraph=dep)
        m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
        n = bpy.data.objects.new(o.name + ".worn", m)
        bpy.context.collection.objects.link(n)
        if not m.materials:
            m.materials.append(o.data.materials[0])
        s = n.modifiers.new("smooth", "CORRECTIVE_SMOOTH")
        s.iterations, s.use_only_smooth, s.factor = 3, True, 0.4
        s = n.modifiers.new("thick", "SOLIDIFY")
        s.thickness, s.offset = o["thick"], 1.0
        s = n.modifiers.new("fine", "SUBSURF")
        s.levels, s.render_levels = 0, 1
        keep.add(n)
        plain.append((o.name, n))
    hub = bpy.data.objects.new(name, None)
    bpy.context.collection.objects.link(hub)
    for o in list(bpy.data.objects):
        if o in keep:
            w = o.matrix_world.copy()
            o.parent = hub
            if o not in gear and o not in actor["eyes"]:
                o.matrix_world = Matrix.Identity(4)
            del w
        elif o is not hub:
            bpy.data.objects.remove(o)
    data = {k: np.array(v) for k, v in out.items()}
    data["rest"] = actor["rest"].astype(np.float32)
    data["pelvis"] = shown["pelvis"]
    for o in actor["hair"]:
        for k, v in zip(("points", "corners", "shares"), P.ROOTS[o.name]):
            data[f"{k}:{o.name}"] = v.astype(np.int32 if k == "corners" else np.float32)
    shown["skin"]["key"] = "skin"
    for k, _ in shown["mouth"]:
        bpy.data.objects[k]["key"] = k
    for k, o in plain:
        o["key"] = k
    for o in actor["hair"]:
        o["key"] = o.name
    for i, o in enumerate(actor["eyes"]):
        o["eye"] = i
    for i, o in enumerate(gear):
        o["gear"] = i
    bpy.ops.outliner.orphans_purge(do_recursive=True)
    folder = K.CACHE / "cast"
    folder.mkdir(parents=True, exist_ok=True)
    np.savez(folder / f"{name}.npz", frames=np.array(frames), **data)
    bpy.ops.wm.save_as_mainfile(filepath=str(folder / f"{name}.blend"), compress=False)


# ---------------------------------------------------------------- On the set
class Player:
    """A finished performance in a scene. It stands where [at] says: (x, y, z, turn in degrees) for a time."""

    KEPT = {}                                                         # the same people may walk around several times

    def __init__(self, name, loop=0):
        """[loop]: after so many pictures it begins again."""
        self.loop = loop
        folder = K.CACHE / "cast"
        with bpy.data.libraries.load(str(folder / f"{name}.blend")) as (a, b):
            b.objects = a.objects
        for o in b.objects:
            bpy.context.collection.objects.link(o)
        self.objects = list(b.objects)
        self.hub = next(o for o in self.objects if o.type == "EMPTY" and o.parent is None)
        if name not in Player.KEPT:
            with np.load(folder / f"{name}.npz") as data:
                Player.KEPT[name] = {k: data[k] for k in data.files}
        self.cache = Player.KEPT[name]
        self.first = int(self.cache["frames"][0])
        self.count = len(self.cache["frames"])
        self.dress()

    def dress(self):
        """What lies below the clothes looks like the clothes: where a sleeve slips or gapes one sees more of the same cloth. No tongue between the lips."""
        by = {str(o.get("key", "")).split(".")[-1]: o for o in self.objects if o.type == "MESH"}
        for o in self.objects:
            if "tongue" in o.name:
                o.hide_render = True
            elif "teeth" in o.name and o.type == "MESH":                                       # little light gets into a mouth
                for p in [n for m in o.data.materials for n in m.node_tree.nodes if n.type == "BSDF_PRINCIPLED"]:
                    p.inputs["Emission Color"].default_value, p.inputs["Emission Strength"].default_value = (0.80, 0.72, 0.60, 1), 0.10
        self.scalp()
        low, top, legs = by.get("lining"), by.get("sweater"), by.get("trousers")
        if low is None or top is None or legs is None:
            return
        m = low.data
        rest = np.empty(len(m.vertices) * 3, np.float32)
        m.attributes["rest"].data.foreach_get("vector", rest)
        rest = rest.reshape(-1, 3)
        size = np.ptp(rest[:, 2])
        up = (rest[:, 2] > rest[:, 2].min() + 0.52 * size) | (np.abs(rest[:, 0]) > 0.17 * size)       # chest and arms
        first = np.empty(len(m.polygons), np.int32)
        m.polygons.foreach_get("loop_start", first)
        corner = np.empty(len(m.loops), np.int32)
        m.loops.foreach_get("vertex_index", corner)
        m.materials.clear()
        m.materials.append(legs.data.materials[0]), m.materials.append(top.data.materials[0])
        m.polygons.foreach_set("material_index", up[corner[first]].astype(np.int32))
        m.update()

    def scalp(self):
        """The skin below the hair has the color of its roots, otherwise every gap looks like a bald spot."""
        import cast as C
        skin = next((o for o in self.objects if o.get("key") == "skin"), None)
        hair = [k for k in self.cache if k.startswith("corners:") and k.endswith(".hair")]
        who = next((w for w in sorted(C.LOOKS, key=len, reverse=True) if any(k.startswith(f"corners:{w}.") for k in self.cache)), None)
        if skin is None or not hair or who is None:
            return
        body, own = self.cache["body"][0], self.cache["skin"][0]
        roots = np.unique(self.cache[hair[0]])
        d, _ = P.Nearest(body[roots]).query(own)
        m = skin.data
        a = m.attributes.get("m_scalp") or m.attributes.new("m_scalp", "FLOAT", "POINT")
        a.data.foreach_set("value", np.clip(1 - d / 0.012, 0, 1).astype(np.float32))
        melanin, red = C.LOOKS[who]["hair"]
        dark = -math.log(max(1e-3, 1 - melanin)) * ((1 - red) * np.array((0.506, 0.841, 1.653)) + red * np.array((0.343, 0.733, 1.924)))
        color = 0.45 * np.exp(-3.2 * dark) + 0.004
        for mat in m.materials:
            for p in [n for n in mat.node_tree.nodes if n.type == "BSDF_PRINCIPLED"]:
                slot = p.inputs["Base Color"]
                n = P.Nodes(mat.node_tree)
                before = slot.links[0].from_socket if slot.is_linked else tuple(slot.default_value)[:3]
                c = n.mix(n.math("MULTIPLY", n("ShaderNodeAttribute", dict(attribute_name="m_scalp")).outputs["Fac"], 0.92), before, tuple(float(v) for v in color))
                mat.node_tree.links.new(c, slot)

    def show(self, i, place, before=None, floor=True, blur=True):
        """Picture [i] of the performance at [place] = (x, y, z, turn). [before]: place at the end of the open shutter, for blur."""
        i = i % self.loop if self.loop else min(max(i, 0), self.count - 1)
        j = (i + 1) % self.loop if self.loop else min(i + 1, self.count - 1)
        c = self.cache
        speed = 0.5                                                              # way during the open shutter, that is what a frame is here
        for o in self.objects:
            k = o.get("key")
            if k is not None:
                if o.type == "MESH":
                    now, then = c[k][i], c[k][j]
                else:
                    root = tuple(c[f"{q}:{k}"] for q in ("points", "corners", "shares"))
                    now, then = (P.moved(root, c["rest"], c["body"][q]).reshape(-1, 3) for q in (i, j))
                    now, then = now.astype(np.float32), then.astype(np.float32)
                if o.type == "MESH":
                    o.data.vertices.foreach_set("co", now.ravel())
                else:
                    o.data.attributes["position"].data.foreach_set("vector", now.ravel())
                if blur:
                    v = o.data.attributes.get("velocity") or o.data.attributes.new("velocity", "FLOAT_VECTOR", "POINT")
                    v.data.foreach_set("vector", ((then - now) * speed).ravel())
                o.data.update_tag()
            elif "eye" in o:
                e = c["eyes"][i][o["eye"]]
                o.rotation_mode = "QUATERNION"
                o.location, o.rotation_quaternion = e[:3], e[3:]
            elif "gear" in o:
                o.matrix_local = Matrix(c["gear"][i][o["gear"]].tolist())
        self.i = i
        low = float(c["low"][i][0]) if floor else 0.0
        for f, p in ((0, place), (1, before or place)):
            self.hub.location, self.hub.rotation_euler = (p[0], p[1], p[2] - low), (0, 0, math.radians(p[3]))
            self.hub.keyframe_insert("location", frame=f)
            self.hub.keyframe_insert("rotation_euler", frame=f)

    def gun(self):
        """Where the rifle is in the room."""
        n = next(o["gear"] for o in self.objects if o.name.split(".")[-1].startswith("rifle") or ".rifle" in o.name)
        bpy.context.view_layer.update()
        return self.hub.matrix_world @ Matrix(self.cache["gear"][self.i][n].tolist())
