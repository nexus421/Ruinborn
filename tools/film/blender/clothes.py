"""Clothes: cut from the shape of the body, a little wider, then they fall as cloth while the person moves from standing into the pose."""
import os
from pathlib import Path

import bpy
import numpy as np

import people as P

CACHE = Path(os.environ.get("FILM_CACHE", Path.home() / ".cache/ruinborn-film"))
TORSO = ("root", "pelvis.L", "pelvis.R", "spine01", "spine02", "spine03", "spine04", "spine05", "breast.L", "breast.R", "clavicle.L", "clavicle.R", "shoulder01.L", "shoulder01.R")
ARMS = tuple(f"{p}.{s}" for p in ("upperarm01", "upperarm02", "lowerarm01", "lowerarm02") for s in "LR")
LEGS = tuple(f"{p}.{s}" for p in ("upperleg01", "upperleg02", "lowerleg01", "lowerleg02") for s in "LR")
FEET = tuple(v for s in "LR" for v in (f"foot.{s}", *(f"toe{i}-{j}.{s}" for i in range(1, 6) for j in range(1, 4))))


def weights(b):
    """(vertices, bones) with the share every bone has in a vertex, and the names of the bones."""
    names = [x.name for x in b.parent.data.bones if x.name in b.vertex_groups]
    index = {b.vertex_groups[n].index: i for i, n in enumerate(names)}
    w = np.zeros((len(b.data.vertices), len(names)))
    for v in b.data.vertices:
        for g in v.groups:
            if g.group in index:
                w[v.index, index[g.group]] = g.weight
    return w / np.maximum(w.sum(1, keepdims=True), 1e-9), names


def garment(b, name, bones, ends, wide, levels=1, thick=0.003, soft=True):
    """
    [bones]: whose skin it covers. [ends]: (point, direction, bones) planes at which it stops, whatever of these bones lies behind them is left out and the rim is
    drawn onto the plane. [wide]: distance from the skin in meters, a number or a function of (points, share of every bone by name).
    """
    r = b.parent
    co = P.shape(b)
    w, names = weights(b)
    share = lambda which: w[:, [names.index(n) for n in which if n in names]].sum(1)
    body = np.zeros(len(co), bool)
    body[P.groups(b, "body")] = True
    keep = body & (share(bones) > 0.5)
    for p, d, which in ends:
        keep &= ~((share(which) > 0.3) & ((co - p) @ d > 0))
    vn = P.Surface(b, np.nonzero(body)[0], co).vn
    o, used = P.cut(b, name, np.nonzero(keep)[0], co)
    gap = wide(co[used], lambda *n: share(n)[used]) if callable(wide) else np.full(len(used), wide)
    new = co[used] + vn[used] * gap[:, None]
    # The rim: vertices with an edge that belongs to one face only.
    edges = {}
    for f in o.data.polygons:
        for e in f.edge_keys:
            edges[e] = edges.get(e, 0) + 1
    rim = np.array(sorted({v for e, k in edges.items() if k == 1 for v in e}), int)
    for p, d, which in ends:
        near = rim[(share(which)[used[rim]] > 0.2) & (np.abs((new[rim] - p) @ d) < 0.045)]
        new[near] -= ((new[near] - p) @ d)[:, None] * d
    new = relax(o, new, rim, 25 if soft else 0)
    o.data.vertices.foreach_set("co", new.ravel())
    knit(o, b, co[used], share, used)
    a = o.data.attributes.new("rest", "FLOAT_VECTOR", "POINT")
    a.data.foreach_set("vector", co[used].ravel())
    a = o.data.attributes.new("rim", "FLOAT", "POINT")
    dist = np.full(len(used), 1.0)
    for p, d, which in ends:
        k = share(which)[used] > 0.05
        dist[k] = np.minimum(dist[k], np.abs((co[used][k] - p) @ d))
    a.data.foreach_set("value", dist)
    for i, n in enumerate(names):
        k = np.nonzero(w[used, i] > 0.001)[0]
        if len(k):
            g = o.vertex_groups.new(name=n)
            for v in k:
                g.add([int(v)], float(w[used[v], i]), "REPLACE")
    o.parent = r
    if levels:
        m = o.modifiers.new("finer", "SUBSURF")
        m.levels = m.render_levels = levels
    m = o.modifiers.new("bones", "ARMATURE")
    m.object = r
    o["thick"] = thick
    return o


def relax(o, co, rim, times):
    """Evens out what the body draws into the cloth. The rims become round first."""
    e = np.array([x.vertices[:] for x in o.data.edges])
    on = np.zeros(len(co), bool)
    on[rim] = True
    border = e[on[e].all(1)]
    for edges, free, n in ((border, on, 30), (e, ~on, times)):
        for _ in range(n):
            total, count = np.zeros_like(co), np.zeros(len(co))
            for i, j in ((0, 1), (1, 0)):
                np.add.at(total, edges[:, i], co[edges[:, j]])
                np.add.at(count, edges[:, i], 1)
            k = free & (count > 0)
            co[k] = co[k] * 0.5 + total[k] / count[k, None] * 0.5
    return co


def knit(o, b, rest, share, used):
    """
    Coordinates along the threads in meters: around the body or the arm, and along it. They belong to the corners of the faces, so that sleeves and body are pieces
    of their own with a seam between them.
    """
    j = joints(b)
    n = len(o.data.polygons)
    start, total = np.empty(n, int), np.empty(n, int)
    o.data.polygons.foreach_get("loop_start", start)
    o.data.polygons.foreach_get("loop_total", total)
    vert = np.empty(len(o.data.loops), int)
    o.data.loops.foreach_get("vertex_index", vert)
    face = np.repeat(np.arange(n), total)
    middle = lambda v: np.bincount(face, v[vert], n) / total
    k = np.linalg.norm(j["wrist.L"] - j["upperarm01.L"]) / 0.52                         # children have thinner arms
    c = j["spine03"]
    uv = np.zeros((len(vert), 3))

    def around(x, y, radius, along, faces):
        a = np.arctan2(x, y)
        m = np.arctan2(middle(x), middle(y))[face]                                       # all corners of a face on the same side of the jump
        a = m + (a[vert] - m + np.pi) % (2 * np.pi) - np.pi
        pick = faces[face]
        uv[pick, 0], uv[pick, 1] = a[pick] * radius, along[vert][pick]
    around(rest[:, 0] - c[0], -(rest[:, 1] - c[1]), 0.155 * k, rest[:, 2], np.ones(n, bool))
    for s in "LR":
        arm = middle(share((f"upperarm01.{s}", f"upperarm02.{s}", f"lowerarm01.{s}", f"lowerarm02.{s}", f"wrist.{s}"))[used]) > 0.62
        a, d = j[f"upperarm01.{s}"], P.unit(j[f"wrist.{s}"] - j[f"upperarm01.{s}"])
        x = P.unit(np.cross(d, (0, 1.0, 0)))
        around((rest - a) @ x, (rest - a) @ np.cross(d, x), 0.050 * k, (rest - a) @ d, arm)
    x = o.data.attributes.new("knit", "FLOAT_VECTOR", "CORNER")
    x.data.foreach_set("vector", uv.ravel())


def fall(b, garments, pose, still=22, frames=30, stiff=1.0):
    """
    Lets the garments fall. [pose](share) sets the person into his pose, 0 = standing with his arms away, 1 = the pose. Afterwards they are plain meshes.
    """
    sc = bpy.context.scene
    r = b.parent
    sc.frame_start, sc.frame_end = 1, still + frames
    # The way into the pose at a few moments, Blender fills up between them. Nothing but bones may be computed meanwhile.
    asleep = [(m, m.show_viewport) for o in (b, *garments) for m in o.modifiers]
    for m, _ in asleep:
        m.show_viewport = False
    last = {}
    for k in range(7):
        pose(k / 6)
        f = 1 + round(still * k / 6)
        for p in r.pose.bones:
            q = p.rotation_quaternion
            if p.name in last and last[p.name].dot(q) < 0:
                p.rotation_quaternion = -q
            last[p.name] = p.rotation_quaternion.copy()
            p.keyframe_insert("rotation_quaternion", frame=f)
            p.keyframe_insert("location", frame=f)
    for m, v in asleep:
        m.show_viewport = v
    keep = [(m, m.show_viewport) for m in b.modifiers]
    for m in b.modifiers:
        if m.type not in ("ARMATURE",):
            m.show_viewport = False
    hide = b.modifiers.new("no helpers", "MASK")
    hide.vertex_group = "body"
    col = b.modifiers.new("collision", "COLLISION")
    b.collision.thickness_outer, b.collision.thickness_inner = 0.004, 0.05
    b.collision.cloth_friction = 12
    for o in garments:
        if o.get("firm"):
            continue
        c = o.modifiers.new("cloth", "CLOTH")
        s = c.settings
        s.quality, s.mass, s.air_damping = 9, 0.35, 1.5
        s.tension_stiffness, s.compression_stiffness = 26 * stiff, 14 * stiff
        s.shear_stiffness, s.bending_stiffness = 12 * stiff, o.get("bend", 0.9) * stiff
        s.tension_damping = s.compression_damping = 18
        s.shrink_min = -o.get("extra", 0.0)                          # more cloth than body: that makes the folds
        if "pin" in o.vertex_groups:
            s.vertex_group_mass, s.pin_stiffness = "pin", 1.0
        c.collision_settings.collision_quality, c.collision_settings.distance_min = 3, 0.004
        c.collision_settings.use_self_collision = False
        c.point_cache.frame_start, c.point_cache.frame_end = 1, still + frames
    for f in range(1, still + frames + 1):
        sc.frame_set(f)
    dep = bpy.context.evaluated_depsgraph_get()
    out = []
    for o in garments:
        m = bpy.data.meshes.new_from_object(o.evaluated_get(dep), preserve_all_data_layers=True, depsgraph=dep)
        n = bpy.data.objects.new(o.name, m)
        n.parent = r
        m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
        bpy.context.collection.objects.link(n)
        s = n.modifiers.new("smooth", "CORRECTIVE_SMOOTH")
        s.iterations, s.use_only_smooth, s.factor = 3, True, 0.4
        s = n.modifiers.new("thick", "SOLIDIFY")
        s.thickness, s.offset = o["thick"], 1.0
        s = n.modifiers.new("fine", "SUBSURF")
        s.levels = s.render_levels = 1
        for q in o.data.materials:
            if not m.materials:
                m.materials.append(q)
        out.append(n)
        bpy.data.objects.remove(o)
    held = {p.name: (p.rotation_quaternion.copy(), p.location.copy()) for p in r.pose.bones}
    r.animation_data_clear()                                                             # from here on the pose is just there
    for p in r.pose.bones:
        p.rotation_quaternion, p.location = held[p.name]
    b.modifiers.remove(col)
    b.modifiers.remove(hide)
    for m, v in keep:
        m.show_viewport = v
    return out


# ---------------------------------------------------------------- Fabrics
def picture(name, kind="diffuse", color=False):
    i = bpy.data.images.load(str(CACHE / f"surfaces/{name}/{kind}.jpg"), check_existing=True)
    i.colorspace_settings.name = "sRGB" if color else "Non-Color"
    return i


def fabric(name, color, source="knitted_fleece", scale=5.0, rough=0.85, sheen=0.5, relief=0.0012, rib=0.05, dirt=0.35, worn=0.0, pattern=None, stitch=0.0, creases=0.0, torn=0.0):
    """[scale]: repeats per meter. [rib]: ribbed for so many meters from the rim. [pattern](n, rest) gives a color of its own."""
    m, n = P.material(name)
    rest = n("ShaderNodeAttribute", dict(attribute_name="rest")).outputs["Vector"]
    rim = n("ShaderNodeAttribute", dict(attribute_name="rim")).outputs["Fac"]
    at = n("ShaderNodeMapping", Vector=rest, Scale=(scale,) * 3).outputs[0]
    def tex(kind, color_=False):
        t = n("ShaderNodeTexImage", dict(projection="BOX", projection_blend=0.25), Vector=at)
        t.image = picture(source, kind, color_)
        return t.outputs[0]
    noise = lambda s, d=5.0: n("ShaderNodeTexNoise", Vector=rest, Scale=s, Detail=d, Roughness=0.6).outputs[0]
    c = np.array(color)
    weave = n("ShaderNodeRGBToBW", Color=tex("diffuse")).outputs[0]
    base = pattern(n, rest) if pattern else n.mix(n.ramp(noise(6), (0.3, 0.0), (0.7, 1.0)), tuple(c * 0.82), tuple(np.minimum(c * 1.12, 1)))
    col = n.mix(0.55, base, n.ramp(weave, (0.10, 0.25), (0.45, 1.0)), "MULTIPLY")
    col = n.mix(n.math("MULTIPLY", n.ramp(noise(11, 8), (0.50, 0.0), (0.72, 1.0)), dirt), col, (0.030, 0.023, 0.017))
    if worn:
        col = n.mix(n.math("MULTIPLY", n.ramp(noise(5, 6), (0.52, 0.0), (0.70, 1.0)), worn), col, tuple(np.minimum(c * 2.2 + 0.04, 1)))
    h = n.math("ADD", tex("displacement"), n.math("MULTIPLY", noise(55, 5), 0.8))
    if creases:                                                           # across the legs, mostly at knees and hips
        long = n("ShaderNodeMapping", Vector=rest, Scale=(7.0, 7.0, 24.0)).outputs[0]
        w = n("ShaderNodeTexNoise", Vector=long, Scale=1.0, Detail=3.0, Roughness=0.45, Distortion=1.3).outputs[0]
        h = n.math("ADD", h, n.math("MULTIPLY", n.ramp(w, (0.36, 0.0), (0.66, 1.0)), creases))
    if stitch:                                                            # rows of V, and ribs near the rims
        q = n("ShaderNodeSeparateXYZ", Vector=n("ShaderNodeAttribute", dict(attribute_name="knit")).outputs["Vector"])
        u = n.math("ABSOLUTE", n.math("SUBTRACT", n.math("FRACT", n.math("DIVIDE", q.outputs[0], stitch)), 0.5))
        row = n.math("SINE", n.math("MULTIPLY", n.math("ADD", n.math("DIVIDE", q.outputs[1], stitch * 0.78), n.math("MULTIPLY", u, 1.5)), 2 * np.pi))
        arch = n.math("SUBTRACT", 1.0, n.math("POWER", n.math("ABSOLUTE", n.math("SUBTRACT", n.math("MULTIPLY", u, 4.0), 1.0)), 2.0))
        v = n.math("ADD", n.math("MULTIPLY", arch, 0.6), n.math("MULTIPLY", n.math("MULTIPLY_ADD", row, 0.5, 0.5), 0.55))
        band = n.ramp(n.math("SINE", n.math("MULTIPLY", q.outputs[0], np.pi / stitch)), (0.35, 0.0), (0.65, 1.0))
        v = n.math("ADD", v, n.math("MULTIPLY", n.math("MULTIPLY", band, n.math("LESS_THAN", rim, rib)), 1.8))
        h = n.math("ADD", n.math("MULTIPLY", h, 0.35), v)
        col = n.mix(n.math("MULTIPLY", n.math("SUBTRACT", 1.0, v, clamp=True), 0.6), col, tuple(c * 0.22))
    b = n("ShaderNodeBump", Strength=0.85, Distance=relief if not stitch else stitch * 0.42, Height=h)
    p = n("ShaderNodeBsdfPrincipled", Base_Color=col, Roughness=rough, Sheen_Weight=sheen, Sheen_Roughness=0.6, Normal=b.outputs[0], Specular_IOR_Level=0.12)
    if torn:                                                              # holes, most of them near the rims
        t = n("ShaderNodeTexNoise", Vector=n("ShaderNodeMapping", Vector=rest, Scale=(11.0, 11.0, 6.0)).outputs[0], Scale=1.0, Detail=7.0, Roughness=0.72, Distortion=0.6).outputs[0]
        gone = n.math("GREATER_THAN", n.math("ADD", t, n.math("MULTIPLY", n.ramp(rim, (0.0, 1.0), (0.13, 0.0)), 0.16)), torn + 0.06)
        n.put(p, "Alpha", n.math("SUBTRACT", 1.0, gone))
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    return m


def camouflage(n, rest):
    """Woodland: four muted colors in large soft patches."""
    blob = lambda s, o: n("ShaderNodeTexNoise", Vector=n("ShaderNodeMapping", Vector=rest, Location=(o, o * 2, o * 3)).outputs[0], Scale=s, Detail=3.0, Roughness=0.5, Distortion=0.9).outputs[0]
    hard = lambda v, t: n.ramp(v, (t - 0.012, 0.0), (t + 0.012, 1.0))
    c = n.mix(hard(blob(7.0, 0.0), 0.50), (0.115, 0.100, 0.058), (0.052, 0.062, 0.030))
    c = n.mix(hard(blob(8.5, 3.1), 0.56), c, (0.060, 0.040, 0.024))
    return n.mix(hard(blob(10.0, 7.7), 0.62), c, (0.012, 0.013, 0.011))


# ---------------------------------------------------------------- What people wear
def joints(b):
    r = b.parent
    return {x.name: np.array(x.head_local) for x in r.data.bones} | {x.name + ">": np.array(x.tail_local) for x in r.data.bones}


def sweater(b, fabric_, loose=1.0, collar=0.004, hem=0.11, vest=False, cuffs=False):
    """[vest]: something stiff is worn above it and holds it at the chest."""
    j = joints(b)
    up = np.array((0, 0, 1.0))
    hip = np.array((0, 0, j["pelvis.L"][2] - hem))
    neck, nd = j["neck01"] + (0, 0, collar), P.unit(np.array((0, -0.35, 1.0)))
    ends = [(neck, nd, ("neck01", "neck02", "neck03", "head", "spine01", "clavicle.L", "clavicle.R")), (hip, -up, ("root", "pelvis.L", "pelvis.R", "spine05", "upperleg01.L", "upperleg01.R", "upperleg02.L", "upperleg02.R"))]
    for s in "LR":
        w, e = j[f"wrist.{s}"], j[f"lowerarm01.{s}"]
        d = P.unit(w - e)
        ends.append((w - d * 0.012, d, (f"lowerarm02.{s}", f"wrist.{s}", f"lowerarm01.{s}")))

    def wide(p, share):
        t = np.clip((j["clavicle.L"][2] - p[:, 2]) / 0.25, 0, 1)                    # on the shoulders it lies close, towards the hem it hangs free
        if vest:
            t = np.clip((j["spine04"][2] + 0.03 - p[:, 2]) / 0.12, 0, 1)
        return 0.0085 + loose * (0.030 * t * share(*TORSO) + 0.014 * share(*ARMS)) - 0.002 * share("neck01", "neck02")
    o = garment(b, b.name + ".sweater", TORSO + ARMS + ("neck01", "neck02", "wrist.L", "wrist.R", "upperleg01.L", "upperleg01.R"), ends, wide, thick=0.0045)
    o["bend"], o["extra"] = 0.55, 0.10 * loose
    o.data.materials.append(fabric_)
    pin(o, neck, 0.022)
    w, names = weights(b)
    rest = np.empty(len(o.data.vertices) * 3, np.float32)
    o.data.attributes["rest"].data.foreach_get("vector", rest)
    rest = rest.reshape(-1, 3)
    for s in "LR" if cuffs else "":                                          # knitted cuffs sit tight, they do not slip up when somebody stretches his arm
        d = P.unit(j[f"wrist.{s}"] - j[f"lowerarm01.{s}"])
        back = -((rest - j[f"wrist.{s}"]) @ d)
        side = np.sign(rest[:, 0]) == np.sign(j[f"wrist.{s}"][0])
        for i in np.nonzero(side & (np.abs(rest[:, 0]) > abs(j[f"lowerarm01.{s}"][0]) * 0.8) & (back < 0.060))[0]:
            o.vertex_groups["pin"].add([int(i)], float(np.clip((0.060 - back[i]) / 0.025, 0.05, 0.9)), "REPLACE")
    if vest:
        chest = w[:, [names.index(n) for n in TORSO]].sum(1)[P.Nearest(P.shape(b)).query(rest)[1]]
        k = np.clip((chest - 0.45) / 0.3, 0, 1) * np.clip((rest[:, 2] - j["spine04"][2]) / 0.05, 0, 1)
        for i in np.nonzero(k > 0.02)[0]:
            o.vertex_groups["pin"].add([int(i)], float(k[i]), "REPLACE")
    return o


def pin(o, point, reach):
    """What is this close to the plane through [point] does not fall: collar and waistband."""
    co = np.empty(len(o.data.vertices) * 3)
    o.data.vertices.foreach_get("co", co)
    co = co.reshape(-1, 3)
    g = o.vertex_groups.new(name="pin")
    for i in np.nonzero(np.abs(co[:, 2] - point[2]) < reach)[0]:
        g.add([int(i)], 1.0, "REPLACE")


def trousers(b, fabric_, loose=1.0, tucked=0.5):
    """[tucked]: how firmly the hems are held, 1 = they are in the boots."""
    j = joints(b)
    up = np.array((0, 0, 1.0))
    waist = np.array((0, 0, j["spine05"][2] + 0.035))
    ends = [(waist, up, TORSO)]
    for s in "LR":
        ends.append((np.array((0, 0, j[f"foot.{s}"][2] - 0.025)), -up, (f"lowerleg02.{s}", f"foot.{s}")))
    wide = lambda p, share: 0.007 + loose * (0.013 * share("lowerleg01.L", "lowerleg01.R", "lowerleg02.L", "lowerleg02.R") + 0.008 * share("upperleg01.L", "upperleg01.R", "upperleg02.L", "upperleg02.R"))
    o = garment(b, b.name + ".trousers", ("root", "pelvis.L", "pelvis.R", "spine05", "spine04", "spine03") + LEGS + ("foot.L", "foot.R"), ends, wide, thick=0.0022)
    o["bend"], o["extra"] = 0.30, 0.15 * loose
    o.data.materials.append(fabric_)
    pin(o, waist, 0.035)
    for i, v in enumerate(o.data.vertices):
        k = 1.0 - (v.co.z - j["foot.L"][2] - 0.015) / 0.05
        if k > 0:
            o.vertex_groups["pin"].add([i], tucked * min(1.0, k), "REPLACE")
    return o


def lining(b, color):
    """What one sees where a hem gapes: dark cloth close to the body, from the neck to the ankles."""
    j = joints(b)
    ends = [(j["neck01"] - (0, 0, 0.012), P.unit(np.array((0, -0.35, 1.0))), ("neck01", "neck02", "neck03", "head", "clavicle.L", "clavicle.R", "spine01"))]
    for s in "LR":
        d = P.unit(j[f"wrist.{s}"] - j[f"lowerarm01.{s}"])
        ends.append((j[f"wrist.{s}"] - d * 0.03, d, (f"lowerarm02.{s}", f"wrist.{s}")))
    o = garment(b, b.name + ".lining", TORSO + ARMS + LEGS + FEET, ends, 0.0025, levels=1, thick=0.001, soft=False)
    o["firm"] = 1
    o.data.materials.append(fabric(b.name + ".lining", color, "cotton_jersey", 4.0, 0.95, 0.1, 0.0004, 0.0, 0.2))
    return o


HANDS = tuple(f"{p}.{s}" for s in "LR" for p in ("wrist", "metacarpal1", "metacarpal2", "metacarpal3", "metacarpal4", *(f"finger{i}-{j}" for i in range(1, 6) for j in range(1, 4))))


def gloves(b):
    j = joints(b)
    ends = []
    for s in "LR":
        d = P.unit(j[f"wrist.{s}"] - j[f"lowerarm01.{s}"])
        ends.append((j[f"wrist.{s}"] - d * 0.02, -d, (f"lowerarm02.{s}", f"wrist.{s}")))
    o = garment(b, b.name + ".gloves", HANDS + ("lowerarm02.L", "lowerarm02.R"), ends, 0.0022, levels=1, thick=0.0012, soft=False)
    o.data.materials.append(fabric(b.name + ".glove", (0.030, 0.027, 0.022), "brown_leather", 6.0, 0.7, 0.0, 0.0008, 0.0, 0.5))
    return o


def vest(b):
    """Plate carrier: stiff cloth around the chest."""
    j = joints(b)
    up = np.array((0, 0, 1.0))
    top, low = np.array((0, 0, j["clavicle.L"][2] + 0.012)), np.array((0, 0, j["spine04"][2] - 0.02))
    ends = [(top, up, TORSO + ("neck01",)), (low, -up, TORSO)]
    for s, k in (("L", 1.0), ("R", -1.0)):
        ends.append((np.array((k * (abs(j[f"upperarm01.{s}"][0]) - 0.045), 0, 0)), np.array((k, 0, 0)), TORSO + ARMS))
    o = garment(b, b.name + ".vest", TORSO, ends, 0.036, levels=1, thick=0.008)
    o.data.materials.append(fabric(b.name + ".carrier", (0.058, 0.056, 0.036), "rough_linen", 7.0, 0.95, 0.05, 0.0012, 0.0, 0.6, 0.25))
    return o


def shoes(b, color=(0.045, 0.030, 0.020)):
    j = joints(b)
    ends = [(np.array((0, 0, j["foot.L"][2] + 0.045)), np.array((0, 0, 1.0)), ("lowerleg02.L", "lowerleg02.R", "foot.L", "foot.R"))]
    o = garment(b, b.name + ".shoes", FEET + ("lowerleg02.L", "lowerleg02.R"), ends, 0.007, levels=2, thick=0.004)
    s = o.modifiers.new("last", "SMOOTH")
    s.iterations, s.factor = 14, 0.6
    o.modifiers.move(len(o.modifiers) - 1, 0)
    o["firm"] = 1                                                                        # leather does not fall
    o.data.materials.append(fabric(b.name + ".shoe", color, "brown_leather", 4.0, 0.5, 0.0, 0.0006, 0.0, 0.7))
    return o


def covered(b, collar=0.004):
    """For every vertex of the body whether clothes lie over it. A little of the neck and of the wrists stays below the rims."""
    j = joints(b)
    co = P.shape(b)
    w, names = weights(b)
    share = lambda which: w[:, [names.index(n) for n in which if n in names]].sum(1)
    out = share(TORSO + ARMS + LEGS + FEET) > 0.5
    neck, up = j["neck01"] + (0, 0, collar), P.unit(np.array((0, -0.35, 1.0)))
    out &= ~(((co - neck) @ up > -0.035) & (share(ARMS) < 0.05) & (np.abs(co[:, 0]) < 0.12))
    for s in "LR":
        e = j[f"wrist.{s}"]
        d = P.unit(e - j[f"lowerarm01.{s}"])
        out &= ~(((co - e) @ d > -0.035) & (share((f"lowerarm02.{s}", f"wrist.{s}")) > 0.3))
    return out
