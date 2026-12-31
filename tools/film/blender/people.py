"""
The people of the intro in Blender: body and face from MPFB (https://static.makehumancommunity.org/mpfb.html), skin, eyes, hair and beard on top of it.
One unit is a meter. Everybody stands at the origin and looks to -y.
"""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

ADDON = "bl_ext.user_default.mpfb"


def services():
    if ADDON not in bpy.context.preferences.addons:
        bpy.ops.preferences.addon_enable(module=ADDON)
    from bl_ext.user_default.mpfb.services.humanservice import HumanService
    from bl_ext.user_default.mpfb.services.targetservice import TargetService
    return HumanService, TargetService


# ---------------------------------------------------------------- Nodes
def material(name):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    m.node_tree.nodes.clear()
    return m, Nodes(m.node_tree)


class Nodes:
    """Short way to write a shader: n("ShaderNodeTexNoise", Scale=4)."""

    def __init__(self, tree):
        self.tree = tree

    def __call__(self, kind, _set=None, **inputs):
        node = self.tree.nodes.new(kind)
        for k, v in (_set or {}).items():
            setattr(node, k, v)
        for k, v in inputs.items():
            self.put(node, k.replace("_", " "), v)
        return node

    def put(self, node, key, v):
        slot = node.inputs[key] if not key.isdigit() else node.inputs[int(key)]
        if hasattr(v, "is_output"):
            self.tree.links.new(v, slot)
        else:
            slot.default_value = v

    def math(self, op, a, b=0.0, c=0.0, clamp=False):
        node = self("ShaderNodeMath", dict(operation=op, use_clamp=clamp))
        for i, v in enumerate((a, b, c)):
            self.put(node, str(i), v)
        return node.outputs[0]

    def mix(self, f, a, b, blend="MIX"):
        node = self("ShaderNodeMix", dict(data_type="RGBA", blend_type=blend))
        for i, v in ((0, f), (6, a), (7, b)):
            self.put(node, str(i), v if hasattr(v, "is_output") or i == 0 else (*v[:3], 1.0))
        return node.outputs[2]

    def ramp(self, v, *stops):
        node = self("ShaderNodeValToRGB", Fac=v)
        r = node.color_ramp
        while len(r.elements) < len(stops):
            r.elements.new(0.5)
        for e, (p, c) in zip(r.elements, stops):
            e.position = p
            e.color = (*c, 1.0) if isinstance(c, tuple) else (c, c, c, 1.0)
        return node.outputs[0]


# ---------------------------------------------------------------- Body
def body(name, gender, age, muscle=0.5, weight=0.5, height=0.5, details=(), proportions=0.6):
    """[details]: (target, strength) for the shape of the face, see data/targets of MPFB."""
    human, target = services()
    macro = target.get_default_macro_info_dict()
    macro.update(gender=gender, age=age, muscle=muscle, weight=weight, height=height, proportions=proportions, race=dict(asian=0.0, caucasian=1.0, african=0.0))
    b = human.create_human(macro_detail_dict=macro)
    b.name = name
    set_targets(b, details)
    return b


def set_targets(b, details):
    _, target = services()
    for t, w in details:
        for side in (("l-", "r-") if t.startswith("*") else ("",)):
            file = target.target_full_path(side + t.lstrip("*"))
            if not file:
                raise ValueError(f"kein Regler {side}{t}")
            target.load_target(b, file, weight=w)


def groups(b, *names):
    """Indices of the vertices in any of the groups."""
    ids = {b.vertex_groups[n].index for n in names}
    return np.array([v.index for v in b.data.vertices if any(g.group in ids for g in v.groups)])


def shape(b):
    """Places of all vertices with every shape key, before the modifiers."""
    keys = b.data.shape_keys.key_blocks
    n = len(b.data.vertices)
    base = np.empty(n * 3)
    keys[0].data.foreach_get("co", base)
    out = base.copy()
    for k in keys[1:]:
        if k.value:
            co = np.empty(n * 3)
            k.data.foreach_get("co", co)
            out += (co - base) * k.value
    return out.reshape(-1, 3)


def cut(b, name, vertices, co=None):
    """A mesh of its own from some vertices of the body."""
    co = shape(b) if co is None else co
    keep = np.zeros(len(b.data.vertices), bool)
    keep[vertices] = True
    faces = [list(p.vertices) for p in b.data.polygons if keep[list(p.vertices)].all()]
    used = sorted({v for f in faces for v in f})
    new = {v: i for i, v in enumerate(used)}
    m = bpy.data.meshes.new(name)
    m.from_pydata(co[used].tolist(), [], [[new[v] for v in f] for f in faces])
    m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
    o = bpy.data.objects.new(name, m)
    bpy.context.collection.objects.link(o)
    return o, np.array(used)


# ---------------------------------------------------------------- Skin
def skin(b, tone, blush=0.5, freckles=0.0, age=0.4, dirt=0.0, dead=0.0):
    """Layers of a face: tone, blotches, red cheeks, nose and ears, freckles, pores, oil on forehead and nose. [tone] is linear."""
    co = shape(b)
    lm = landmarks(b, co)
    head = lm["head"]
    # Masks per vertex: they follow the face, whoever it belongs to.
    def near(points, r):
        d = np.min([np.linalg.norm((co - p) / r, axis=1) for p in points], axis=0)
        return np.clip(1 - d, 0, 1) ** 1.2
    e = lm["eyes"]
    k = lm["size"]
    cheeks = [e[i] + k * np.array((0.10 * s, 0.02, -0.33)) for i, s in ((0, 1), (1, -1))]
    red = near(cheeks, k * 0.34) * 0.8 + near([lm["nose"]], k * 0.22) + near([lm["chin"]], k * 0.2) * 0.4
    red[groups(b, "ears")] = 0.9
    oil = near([lm["nose"], lm["nose"] + k * np.array((0, 0.05, 0.35)), lm["brow"] + k * np.array((0, 0.05, 0.35))], k * 0.42)
    dark = near([p + k * np.array((0, -0.02, -0.12)) for p in e], k * np.array((0.26, 0.3, 0.13)))
    lips = np.zeros(len(co))
    lips[groups(b, "lips")] = 1.0
    for n, v in (("m_red", red), ("m_oil", oil), ("m_eye", dark), ("m_lips", lips)):          # groups of vertices share the names of attributes
        a = b.data.attributes.new(n, "FLOAT", "POINT")
        a.data.foreach_set("value", np.clip(v, 0, 1))
    a = b.data.attributes.new("rest", "FLOAT_VECTOR", "POINT")
    a.data.foreach_set("vector", co.ravel())
    m, n = material(b.name + ".skin")
    obj = n("ShaderNodeAttribute", dict(attribute_name="rest")).outputs["Vector"]          # spots and pores stay where they are when the face moves
    get = lambda a: n("ShaderNodeAttribute", dict(attribute_name=a)).outputs["Fac"]
    noise = lambda s, d=4.0, r=0.55: n("ShaderNodeTexNoise", Vector=obj, Scale=s, Detail=d, Roughness=r).outputs[0]
    base = np.array(tone)
    c = n.mix(n.ramp(noise(9, 5), (0.35, 0.0), (0.65, 1.0)), tuple(base * (1.06, 1.04, 1.0)), tuple(base * (0.94, 0.86, 0.80)))
    c = n.mix(n.math("MULTIPLY", n.ramp(noise(70, 3), (0.50, 0.0), (0.72, 1.0)), 0.35), c, tuple(base * (0.92, 0.66, 0.58)))         # small vessels
    c = n.mix(n.math("MULTIPLY", n.ramp(noise(420, 3), (0.42, 0.0), (0.70, 1.0)), 0.16 + 0.22 * age), c, tuple(base * (0.68, 0.52, 0.46)))      # grain of the pores
    moles = n("ShaderNodeTexVoronoi", Vector=obj, Scale=30.0, Randomness=1.0)
    c = n.mix(n.math("MULTIPLY", n.ramp(moles.outputs["Distance"], (0.030, 1.0), (0.048, 0.0)), 0.55 * age), c, tuple(base * (0.34, 0.22, 0.17)))
    c = n.mix(n.math("MULTIPLY", get("m_red"), n.math("MULTIPLY", n.ramp(noise(26, 4), (0.30, 0.35), (0.70, 1.0)), blush)), c, tuple(base * (0.92, 0.46, 0.40)))
    c = n.mix(n.math("MULTIPLY", get("m_eye"), 0.30 + 0.45 * age), c, tuple(base * (0.62, 0.44, 0.42)))
    if freckles:
        v = n("ShaderNodeTexVoronoi", Vector=obj, Scale=230.0, Randomness=1.0)
        spot = n.math("MULTIPLY", n.ramp(v.outputs["Distance"], (0.16, 1.0), (0.30, 0.0)), n.ramp(noise(40, 2), (0.45, 0.0), (0.62, 1.0)))
        c = n.mix(n.math("MULTIPLY", spot, freckles), c, tuple(base * (0.60, 0.40, 0.30)))
    c = n.mix(n.math("MULTIPLY", get("m_lips"), 0.62), c, tuple(base * (0.78, 0.36, 0.34)))
    if dead:
        c = n.mix(dead, c, (0.118, 0.122, 0.088))
        c = n.mix(n.math("MULTIPLY", n.ramp(noise(9, 7, 0.65), (0.44, 0.0), (0.64, 1.0)), 0.85 * dead), c, (0.060, 0.050, 0.040))           # decay
        vein = n.math("ABSOLUTE", n.math("SUBTRACT", n("ShaderNodeTexNoise", Vector=obj, Scale=21.0, Detail=5.0, Roughness=0.5, Distortion=1.6).outputs[0], 0.5))
        c = n.mix(n.math("MULTIPLY", n.ramp(vein, (0.0, 1.0), (0.014, 0.0)), 0.55 * dead), c, (0.030, 0.026, 0.040))
        c = n.mix(n.math("MULTIPLY", get("m_eye"), 0.8 * dead), c, (0.022, 0.014, 0.014))
        c = n.mix(n.math("MULTIPLY", n.ramp(noise(23, 6), (0.60, 0.0), (0.66, 1.0)), 0.8 * dead), c, (0.050, 0.012, 0.009))                 # sores
    if dirt:
        c = n.mix(n.math("MULTIPLY", n.ramp(noise(17, 8, 0.7), (0.50, 0.0), (0.74, 1.0)), dirt), c, (0.045, 0.033, 0.024))
    # Pores and fine lines
    pores = n("ShaderNodeTexVoronoi", Vector=obj, Scale=1100.0)
    fine = n("ShaderNodeTexVoronoi", dict(feature="DISTANCE_TO_EDGE"), Vector=obj, Scale=620.0)
    h = n.math("ADD", n.math("MULTIPLY", pores.outputs["Distance"], 0.45), n.math("MULTIPLY", n.ramp(fine.outputs["Distance"], (0.0, 0.0), (0.18, 1.0)), 0.40))
    h = n.math("ADD", h, n.math("MULTIPLY", noise(180, 4), 0.9 + age))
    lumps = n.math("MULTIPLY", noise(95, 6, 0.62), 1.2)
    bump = n("ShaderNodeBump", Strength=0.40 + 0.35 * age, Distance=0.0007, Height=n.math("ADD", h, lumps))
    rough = n.math("SUBTRACT", n.math("ADD", 0.50, n.math("MULTIPLY", noise(60, 3), 0.10)), n.math("MULTIPLY", n.math("ADD", get("m_oil"), get("m_lips")), 0.15))
    p = n("ShaderNodeBsdfPrincipled", dict(subsurface_method="RANDOM_WALK"), Base_Color=c, Roughness=rough, Normal=bump.outputs[0], Specular_IOR_Level=0.45, Subsurface_Weight=0.85 if not dead else 0.4,
          Subsurface_Radius=(1.0, 0.36, 0.17), Subsurface_Scale=0.0042, Coat_Weight=0.06, Coat_Roughness=0.35, Sheen_Weight=0.05)
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    b.data.materials.clear()
    b.data.materials.append(m)
    b.data.polygons.foreach_set("material_index", [0] * len(b.data.polygons))
    return m


def landmarks(b, co):
    """Points of the face: MPFB marks its joints with little cubes."""
    mid = lambda g: co[groups(b, g)].mean(0)
    eyes = [mid("helper-l-eye"), mid("helper-r-eye")]
    size = np.linalg.norm(eyes[0] - eyes[1])
    eyes_mid = (eyes[0] + eyes[1]) / 2
    face = groups(b, "body")
    face = face[(co[face, 2] > eyes_mid[2] - 1.6 * size) & (np.abs(co[face, 0] - eyes_mid[0]) < 0.1 * size)]
    front = lambda z0, z1: min((co[i] for i in face if eyes_mid[2] + z0 * size < co[i, 2] < eyes_mid[2] + z1 * size), key=lambda p: p[1])
    lips = co[groups(b, "lips")]
    return dict(eyes=eyes, size=size, nose=front(-0.85, -0.45), brow=front(0.2, 0.55), chin=front(-1.9, -1.45), mouth=lips.mean(0), lips=lips, head=mid("joint-head"), jaw=mid("joint-jaw"), neck=mid("joint-neck"))


# ---------------------------------------------------------------- Eyes
def eyes(b, iris, tired=0.3):
    """Two balls with a wet, slightly bulged cornea, a structured iris and veins. Returns them, they can be turned."""
    co = shape(b)
    m, n = material(b.name + ".eye")
    obj = n("ShaderNodeTexCoord").outputs["Object"]
    s = n("ShaderNodeSeparateXYZ", Vector=obj)
    r = n.math("SQRT", n.math("ADD", n.math("POWER", s.outputs[0], 2.0), n.math("POWER", s.outputs[2], 2.0)))      # radius of the ball = 1, it looks to -y
    ang = n.math("ARCTAN2", s.outputs[2], s.outputs[0])
    front = n.math("LESS_THAN", s.outputs[1], 0.0)
    ray = n("ShaderNodeCombineXYZ", X=n.math("MULTIPLY", ang, 9.0), Y=n.math("MULTIPLY", r, 5.0))
    fib = n("ShaderNodeTexNoise", Vector=ray.outputs[0], Scale=2.2, Detail=6.0, Roughness=0.65).outputs[0]
    i = np.array(iris)
    ic = n.mix(n.ramp(fib, (0.32, 0.0), (0.68, 1.0)), tuple(i * 0.35), tuple(np.minimum(i * 1.9, 1)))
    ic = n.mix(n.ramp(r, (0.14, 1.0), (0.24, 0.0)), ic, tuple(i * (1.7, 1.15, 0.55)))
    ic = n.mix(n.ramp(r, (0.29, 0.0), (0.385, 0.95)), ic, (0.012, 0.012, 0.014))
    ic = n.mix(n.ramp(r, (0.135, 1.0), (0.152, 0.0)), ic, (0.0015, 0.0015, 0.0015))
    vein = n("ShaderNodeTexNoise", Vector=obj, Scale=3.4, Detail=9.0, Roughness=0.62, Distortion=1.4).outputs[0]
    lines = n.ramp(n.math("ABSOLUTE", n.math("SUBTRACT", vein, 0.5)), (0.0, 1.0), (0.018, 0.0))
    white = n.mix(n.math("MULTIPLY", lines, n.math("MULTIPLY", n.ramp(r, (0.5, 0.15), (0.95, 1.0)), 0.35 + tired * 0.5)), (0.62, 0.575, 0.53), (0.42, 0.10, 0.075))
    white = n.mix(n.ramp(r, (0.72, 0.0), (1.0, 0.55)), white, (0.50, 0.30, 0.25))
    col = n.mix(n.math("MULTIPLY", n.ramp(r, (0.375, 1.0), (0.415, 0.0)), front), white, ic)
    p = n("ShaderNodeBsdfPrincipled", Base_Color=col, Roughness=0.30, Subsurface_Weight=0.25, Subsurface_Radius=(1.0, 0.4, 0.25), Subsurface_Scale=0.002, Coat_Weight=1.0, Coat_Roughness=0.015, Coat_IOR=1.376)
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    out = []
    for g in ("helper-l-eye", "helper-r-eye"):
        q = co[groups(b, g)]
        c, rad = (q.max(0) + q.min(0)) / 2, (q.max(0) - q.min(0)).max() / 2
        bm = bmesh.new()
        bmesh.ops.create_uvsphere(bm, u_segments=96, v_segments=64, radius=1.0)
        for v in bm.verts:                                              # the poles lie in front and behind, the cornea stands out a little
            x, y, z = v.co
            v.co = Vector((x, -z, y))
            d = math.hypot(v.co.x, v.co.z)
            if v.co.y < 0 and d < 0.46:
                v.co.y -= 0.085 * (1 - (d / 0.46) ** 2) ** 1.3
        me = bpy.data.meshes.new(g)
        bm.to_mesh(me)
        me.polygons.foreach_set("use_smooth", [True] * len(me.polygons))
        o = bpy.data.objects.new(f"{b.name}.{g[7]}", me)
        o.location, o.scale = c, (rad,) * 3
        me.materials.append(m)
        bpy.context.collection.objects.link(o)
        out.append(o)
    return out


# ---------------------------------------------------------------- Hair
def hair_material(name, melanin, red, rough=0.32, tint=None):
    m, n = material(name)
    info = n("ShaderNodeHairInfo")
    p = n("ShaderNodeBsdfHairPrincipled", dict(parametrization="MELANIN", model="CHIANG"), Melanin=melanin, Melanin_Redness=red, Roughness=rough, Radial_Roughness=0.42, Random_Color=0.35, Random_Roughness=0.25,
          Random=info.outputs["Random"])
    if tint:
        p.inputs["Tint"].default_value = (*tint, 1.0)
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    return m


ROOTS = {}      # name of the hair → (points in the resting face, corners, shares)


def first(k, roots):
    return tuple(r[:k] for r in roots)


def together(*roots):
    return tuple(np.concatenate(r) for r in zip(*roots))


def frames(co, tri):
    a, b, c = (co[tri[:, i]] for i in range(3))
    x = unit(b - a)
    z = unit(np.cross(b - a, c - a))
    return np.stack([x, np.cross(z, x), z], -1)


def moved(name, before, after):
    """Places of the hairs [name] after the skin has moved from [before] to [after]."""
    p, tri, w = ROOTS[name] if isinstance(name, str) else name
    turn_ = np.einsum("nij,nkj->nik", frames(after, tri), frames(before, tri))
    r0, r1 = ((c[tri] * w[..., None]).sum(1) for c in (before, after))
    return np.einsum("nij,nsj->nsi", turn_, p - r0[:, None]) + r1[:, None]


def follow(o, before, after):
    """Moves every hair with the piece of skin it grows on. [before], [after]: places of the vertices of the body."""
    o.data.attributes["position"].data.foreach_set("vector", moved(o.name, before, after).astype(np.float32).ravel())
    o.data.update_tag()


def strands(name, points, roots, radius, mat, taper=0.35):
    """[points]: (hairs, points per hair, 3)."""
    k, n, _ = points.shape
    ROOTS[name] = (points, *roots)
    h = bpy.data.hair_curves.new(name)
    h.add_curves([n] * k)
    h.attributes["position"].data.foreach_set("vector", points.astype(np.float32).ravel())
    r = np.broadcast_to(np.asarray(radius, np.float32).reshape(-1, 1), (k, n)) * (1 - (1 - taper) * np.linspace(0, 1, n)[None] ** 2)
    a = h.attributes.get("radius") or h.attributes.new("radius", "FLOAT", "POINT")
    a.data.foreach_set("value", r.astype(np.float32).ravel())
    h.materials.append(mat)
    o = bpy.data.objects.new(name, h)
    bpy.context.collection.objects.link(o)
    return o


class Nearest:
    """Closest points, as scipy has it. The Python of Blender comes without."""

    def __init__(self, points):
        self.p = np.asarray(points, np.float32)
        self.n = (self.p ** 2).sum(1)

    def query(self, x, k=1):
        x = np.asarray(x, np.float32)
        d, i = [], []
        for a in range(0, len(x), 20000):
            q = x[a:a + 20000]
            m = np.maximum((q ** 2).sum(1)[:, None] + self.n - 2 * q @ self.p.T, 0)
            j = np.argpartition(m, k - 1, 1)[:, :k] if k > 1 else m.argmin(1)[:, None]
            e = np.take_along_axis(m, j, 1)
            o = np.argsort(e, 1)
            d.append(np.sqrt(np.take_along_axis(e, o, 1)))
            i.append(np.take_along_axis(j, o, 1))
        d, i = np.concatenate(d), np.concatenate(i)
        return (d[:, 0], i[:, 0]) if k == 1 else (d, i)


class Surface:
    """Triangles of the body: random points on it, and pushing things out of it."""

    def __init__(self, b, vertices, co=None):
        co = shape(b) if co is None else co
        keep = np.zeros(len(co), bool)
        keep[vertices] = True
        tri = []
        for p in b.data.polygons:
            v = list(p.vertices)
            if keep[v].all():
                tri += [(v[0], v[i], v[i + 1]) for i in range(1, len(v) - 1)]
        self.tri = np.array(tri)
        self.co = co
        a, q, c = (co[self.tri[:, i]] for i in range(3))
        nor = np.cross(q - a, c - a)
        self.area = np.linalg.norm(nor, axis=1) / 2
        self.normal = nor / np.maximum(self.area[:, None] * 2, 1e-12)
        vn = np.zeros_like(co)
        for i in range(3):
            np.add.at(vn, self.tri[:, i], nor)
        self.vn = vn / np.maximum(np.linalg.norm(vn, axis=1, keepdims=True), 1e-12)

    def sample(self, n, rnd, weight=None):
        """Points, normals and where they are rooted (corners, shares). [weight]: function of the points, how dense it is there."""
        p = self.area / self.area.sum()
        t = rnd.choice(len(p), n, p=p)
        u, v = rnd.random(n), rnd.random(n)
        f = u + v > 1
        u[f], v[f] = 1 - u[f], 1 - v[f]
        w = np.c_[1 - u - v, u, v]
        x = (self.co[self.tri[t]] * w[..., None]).sum(1)
        nn = (self.vn[self.tri[t]] * w[..., None]).sum(1)
        nn /= np.linalg.norm(nn, axis=1, keepdims=True)
        k = np.ones(n, bool) if weight is None else rnd.random(n) < weight(x)
        return x[k], nn[k], (self.tri[t][k], w[k])


def grow(roots, normals, length, comb, steps, rnd, stiff=0.55, gravity=0.0, curl=0.0, collide=None, lift=0.002, combed=1.0):
    """
    Hairs from [roots]. They leave the skin along the normal and bend towards [comb] (one direction per hair) within their length. [collide]: a BVHTree nothing
    may go into, [lift] above it. [combed]: after this share of its length only the weight of a hair decides where it goes.
    """
    n = len(roots)
    length = np.broadcast_to(np.asarray(length, float), (n,))
    p = np.empty((n, steps, 3))
    p[:, 0] = roots
    d = normals * stiff + comb * (1 - stiff)
    d /= np.linalg.norm(d, axis=1, keepdims=True)
    phase, freq = rnd.random((n, 1)) * 2 * np.pi, 5 + 3 * rnd.random((n, 1))
    side = np.cross(comb, normals)
    side /= np.maximum(np.linalg.norm(side, axis=1, keepdims=True), 1e-9)
    for i in range(1, steps):
        q = i / (steps - 1)
        hold = 0.28 * max(0.0, 1 - q / combed) if combed < 1 else 0.28
        d = d * (1 - hold) + comb * hold + np.array((0, 0, -gravity * q))
        w = d + side * curl * np.sin(phase + freq * q * 2)
        w /= np.linalg.norm(w, axis=1, keepdims=True)
        p[:, i] = p[:, i - 1] + w * (length / (steps - 1))[:, None]
        if collide is not None:
            for j in range(n):
                hit, nor, _, _ = collide.find_nearest(Vector(p[j, i]))
                if hit is not None:
                    dist = (Vector(p[j, i]) - hit).dot(nor)
                    if dist < lift * (0.3 + q):
                        p[j, i] = np.array(hit + nor * lift * (0.3 + q))
        d = p[:, i] - p[:, i - 1]
        d /= np.maximum(np.linalg.norm(d, axis=1, keepdims=True), 1e-9)
    return p


def children(guides, roots, rnd, clump=0.6, spread=0.004, frizz=0.0015):
    """Fills up between guide hairs: every hair follows its three closest guides and gathers with the closest one towards its tip."""
    n, s, _ = guides.shape
    dist, idx = Nearest(guides[:, 0]).query(roots, k=3)
    w = 1 / np.maximum(dist, 1e-5) ** 2
    w /= w.sum(1, keepdims=True)
    shape_ = guides - guides[:, :1]
    rel = (shape_[idx] * w[..., None, None]).sum(1)
    out = roots[:, None] + rel * (0.86 + 0.22 * rnd.random((len(roots), 1, 1)))
    q = np.linspace(0, 1, s)[None, :, None]
    near = guides[idx[:, 0]] + rnd.normal(0, spread, (len(roots), 1, 3)) * (1 - 0.6 * q)
    out = out * (1 - clump * q ** 1.3) + near * clump * q ** 1.3
    wob = rnd.normal(0, frizz, (len(roots), s, 3)) * q
    return out + np.cumsum(wob, axis=1) * 0.5


def tree_of(b, vertices=None, co=None):
    co = shape(b) if co is None else co
    v = groups(b, "body") if vertices is None else vertices
    keep = np.zeros(len(co), bool)
    keep[v] = True
    return BVHTree.FromPolygons([tuple(c) for c in co], [tuple(p.vertices) for p in b.data.polygons if keep[list(p.vertices)].all()])


# ---------------------------------------------------------------- Face hair
def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-9)


def tangent(d, normals):
    """The part of [d] along the skin."""
    return unit(d - normals * (d * normals).sum(-1, keepdims=True))


def brows(b, mat, rnd, thick=1.0, n=1300, angle=0.0):
    co, out, roots = shape(b), [], []
    lm = landmarks(b, co)
    s = lm["size"]
    face = Surface(b, groups(b, "body"), co)
    for eye, side in zip(lm["eyes"], (1, -1)):
        def arc(t):
            return np.c_[eye[0] + side * s * (-0.33 + 0.80 * t), eye[2] + s * (0.265 + 0.13 * np.sin(np.pi * np.clip(t * 0.86 + 0.08, 0, 1)) - 0.05 * t + angle * (0.5 - t))]

        def weight(x):
            t = np.clip((side * (x[:, 0] - eye[0]) / s + 0.33) / 0.80, 0, 1)
            a = arc(t)
            width = s * 0.070 * thick * (0.55 + 0.75 * np.sin(np.pi * (0.12 + 0.75 * t))) * (1 - 0.55 * t)
            d = np.hypot(x[:, 0] - a[:, 0], x[:, 2] - a[:, 1]) / width
            return np.where((x[:, 1] < eye[1] + 0.1 * s), np.clip(1.5 - d, 0, 1), 0)
        x, nn, at = face.sample(900_000, rnd, weight)
        x, nn, at = x[:n], nn[:n], first(n, at)
        roots.append(at)
        t = np.clip((side * (x[:, 0] - eye[0]) / s + 0.33) / 0.80, 0, 1)[:, None]
        up = np.array((0, 0, 1.0))
        go = np.array((side, 0.15, 0.0)) * (0.35 + 0.65 * t) + up * (0.85 - 1.15 * t)
        out.append(grow(x, nn, s * (0.10 + 0.06 * rnd.random(len(x))), tangent(go + rnd.normal(0, 0.16, (len(x), 3)), nn), 6, rnd, stiff=0.30))
    return strands(b.name + ".brows", np.concatenate(out), together(*roots), 0.000058, mat, 0.25)


def lashes(b, mat, rnd, long=1.0):
    co, out, roots = shape(b), [], []
    lm = landmarks(b, co)
    s = lm["size"]
    skin_ = Surface(b, groups(b, "body"), co)
    middle = Nearest(co[skin_.tri].mean(1))
    for eye, l in zip(lm["eyes"], "lr"):
        for part, count, length, up in ((f"helper-{l}-eyelashes-1", 150, 0.155, 1.0), (f"helper-{l}-eyelashes-2", 90, 0.085, -0.8)):
            q = co[groups(b, part)]
            d = np.linalg.norm(q - eye, axis=1)
            root = q[d < np.median(d)]
            root = root[np.argsort(root[:, 0])]
            i = np.sort(rnd.random(count)) * (len(root) - 1)
            f = (i % 1)[:, None]
            a = root[i.astype(int)] * (1 - f) + root[np.minimum(i.astype(int) + 1, len(root) - 1)] * f
            outward = unit(np.c_[(a[:, 0] - eye[0]) * 0.9, np.full(count, -0.55 * s), np.full(count, 0.10 * s * up)])
            k = np.linspace(0, 1, 7)[None, :, None]
            le = (s * length * long * (0.75 + 0.4 * rnd.random(count)))[:, None, None]
            bend = np.array((0, 0, 1.0)) * up
            near = skin_.tri[middle.query(a)[1]]
            roots.append((near, np.full((count, 3), 1 / 3)))
            out.append(a[:, None] + outward[:, None] * k * le + bend * (k ** 2.0) * le * 0.62 + rnd.normal(0, 0.0003, (count, 1, 3)) * k)
    return strands(b.name + ".lashes", np.concatenate(out), together(*roots), 0.000045, mat, 0.15)


def beard(b, mat, rnd, length=0.0135, n=42000, high=0.0):
    """Full beard with moustache. Its edge on the cheeks runs from the corners of the mouth to the ears."""
    co = shape(b)
    lm = landmarks(b, co)
    s, m, nose, chin = lm["size"], lm["mouth"], lm["nose"], lm["chin"]
    lip = Nearest(lm["lips"])
    ear = co[groups(b, "ears")]
    ear_y = ear[:, 1].min()

    def weight(x):
        dx = np.abs(x[:, 0] - m[0]) / s
        z = (x[:, 2] - m[2]) / s
        edge = np.where(dx < 0.42, 0.34, 0.10 + high + (np.clip(dx, 0.42, 1.2) - 0.42) * 1.15)
        w = np.clip((edge - z) / 0.13, 0, 1)
        back = np.clip((x[:, 1] - chin[1]) / s, 0, 2)                                          # it ends just below the edge of the jaw
        w *= np.clip((z + 1.02 - back * 0.42) / 0.12, 0, 1)
        w *= np.clip((lip.query(x)[0] / s - 0.035) / 0.05, 0, 1)
        w *= np.clip((ear_y + 0.10 * s - x[:, 1]) / (0.12 * s), 0, 1)
        w *= np.where((dx < 0.10) & (z > 0.05), 0.55, 1.0)                                    # thin under the nose
        w *= np.where((dx > 0.12) & (dx < 0.36) & (z < -0.14) & (z > -0.42), 0.45, 1.0)       # and beside the lower lip
        return w
    face = Surface(b, groups(b, "body"), co)
    x, nn, at = face.sample(n * 30, rnd, weight)
    x, nn, at = x[:n], nn[:n], first(n, at)
    dx = (x[:, 0] - m[0]) / s
    z = (x[:, 2] - m[2]) / s
    down = np.c_[dx * 0.55, np.full(len(x), -0.10), np.full(len(x), -1.0)]
    side = np.c_[np.sign(dx) * 1.0, np.full(len(x), -0.1), np.full(len(x), -0.75)]
    go = np.where((z > -0.05)[:, None] & (np.abs(dx) < 0.45)[:, None], side, down)
    le = length * (0.5 + 0.7 * rnd.random(len(x))) * np.where((z > -0.05) & (np.abs(dx) < 0.45), 0.62, 1.0) * np.clip(0.55 - z * 0.75, 0.5, 1.35)
    p = grow(x, nn, le, tangent(go + rnd.normal(0, 0.22, (len(x), 3)), nn), 7, rnd, stiff=0.42, curl=0.22, collide=tree_of(b, co=co), lift=0.0012)
    return strands(b.name + ".beard", p, at, 0.00006, mat, 0.3)


def short_hair(b, mat, rnd, length=0.045, n=70000, messy=0.3, part=0.0):
    """Hair of a man or a boy: from the crown forwards and to the sides."""
    co = shape(b)
    scalp = Surface(b, groups(b, "scalp"), co)
    q = co[groups(b, "scalp")]
    lo, hi = q.min(0), q.max(0)
    crown = np.array(((lo[0] + hi[0]) / 2 + part, hi[1] - 0.22 * (hi[1] - lo[1]), hi[2]))
    low = lambda x: np.clip((x[:, 2] - lo[2]) / (hi[2] - lo[2]), 0, 1)
    g, gn, _ = scalp.sample(2600, rnd)

    def comb(x, nn, noise):
        d = x - crown
        go = np.c_[d[:, 0] * 1.0, d[:, 1] * 1.15 - 0.02, d[:, 2] * 0.55]
        front = np.clip((lo[1] + 0.35 * (hi[1] - lo[1]) - x[:, 1]) / 0.05, 0, 1)[:, None] * low(x)[:, None]
        go = unit(go) * (1 - front) + front * np.array((0.75 if part >= 0 else -0.75, -0.15, 0.35))       # the front goes up and aside
        return tangent(go + rnd.normal(0, noise, (len(x), 3)), nn)
    le = length * (0.42 + 0.72 * low(g) ** 0.8) * (0.8 + 0.4 * rnd.random(len(g)))
    guides = grow(g, gn, le, comb(g, gn, messy), 9, rnd, stiff=0.62, gravity=0.10, curl=0.18, collide=tree_of(b, co=co), lift=0.007)
    x, _, at = scalp.sample(n, rnd)
    return strands(b.name + ".hair", children(guides, x, rnd, clump=0.55, spread=0.0035, frizz=0.0011), at, 0.000042, mat, 0.3)


def long_hair(b, mat, rnd, length=0.34, n=60000, part=0.012, tails=False, wave=0.25, behind=0.35):
    """
    Long hair from a parting, over head and shoulders. [tails]: gathered into two pigtails. [behind]: share of it that lies behind the shoulders.
    """
    co = shape(b)
    scalp = Surface(b, groups(b, "scalp"), co)
    q = co[groups(b, "scalp")]
    lo, hi = q.min(0), q.max(0)
    mid = (lo[0] + hi[0]) / 2
    wall = tree_of(b, co=co)
    g, gn, _ = scalp.sample(2400, rnd)
    side = np.where(g[:, 0] - mid > part, 1.0, -1.0)
    ear = co[groups(b, "ears")]
    ez, ey = ear[:, 2].mean(), ear[:, 1].mean()
    up = np.clip((g[:, 2] - lo[2]) / (hi[2] - lo[2]), 0, 1)
    if tails:
        # First tight along the head to the band, then free.
        band = np.c_[mid + side * (np.abs(ear[:, 0] - mid).max() + 0.004), np.full(len(g), ey + 0.045), np.full(len(g), ez - 0.012)]
        steps, out = 10, []
        for i in range(steps):
            t = i / (steps - 1)
            p = g * (1 - t) + band * t + gn * 0.020 * math.sin(math.pi * t)
            for j in range(len(p)):
                hit, nor, _, _ = wall.find_nearest(Vector(p[j]))
                if (Vector(p[j]) - hit).dot(nor) < 0.004:
                    p[j] = np.array(hit + nor * 0.004)
            out.append(p)
        out[-1] = band + rnd.normal(0, 0.0032, band.shape)
        head = np.stack(out, 1)
        fall = grow(out[-1], np.c_[side * 0.9, np.full(len(g), 0.35), np.full(len(g), -0.1)], length * (0.8 + 0.3 * rnd.random(len(g))), unit(np.c_[side * 0.12, np.full(len(g), 0.05), np.full(len(g), -1.0)] + rnd.normal(0, 0.09, (len(g), 3))), 14, rnd,
                    stiff=0.75, gravity=0.35, curl=wave, collide=wall, lift=0.016)
        guides = np.concatenate([head, fall[:, 1:]], 1)
    else:
        go = np.c_[side * (0.75 - 0.2 * up), 0.30 + 0.55 * (g[:, 1] - lo[1]) / (hi[1] - lo[1]), -0.55 + 0.1 * up]
        guides = grow(g, gn, length * (0.62 + 0.42 * up) * (0.92 + 0.16 * rnd.random(len(g))), tangent(go + rnd.normal(0, 0.10, (len(g), 3)), gn), 30, rnd, stiff=0.30, gravity=1.1, curl=wave * 0.22, collide=wall, lift=0.009, combed=0.38)
    x, _, at = scalp.sample(n, rnd)
    # Nobody follows guides from the other side of the parting.
    both = []
    for s_ in (1.0, -1.0):
        k = np.where(x[:, 0] - mid > part, 1.0, -1.0) == s_
        both.append((children(guides[side == s_], x[k], rnd, clump=0.62 if not tails else 0.45, spread=0.0045 if not tails else 0.0022, frizz=0.00045), first_mask(k, at)))
    p, roots = np.concatenate([a for a, _ in both]), together(*[c for _, c in both])
    return strands(b.name + ".hair", p, roots, 0.000040, mat, 0.35)


def first_mask(k, roots):
    return tuple(r[k] for r in roots)


# ---------------------------------------------------------------- Pose and face
UNITS = "expression/units/caucasian/"


def express(b, **units):
    """Muscles of the face, e.g. mouth_open=0.3, eyebrows_inner_up=0.8 (both sides) or eye_left_closure=1."""
    _, target = services()
    from pathlib import Path
    folder = Path(target.target_full_path("head/head-oval") or target.target_full_path("head-oval")).parent.parent / UNITS
    for name, w in units.items():
        name = name.replace("_", "-")
        part, _, rest = name.partition("-")
        both = [name] if (folder / f"{name}.target.gz").exists() else [f"{part}-{s}-{rest}" for s in ("left", "right")]
        for f in both:
            key = "x-" + f
            if key not in b.data.shape_keys.key_blocks:
                target.load_target(b, str(folder / f"{f}.target.gz"), weight=0.0, name=key)
            b.data.shape_keys.key_blocks[key].value = w


def rig(b):
    human, _ = services()
    r = human.add_builtin_rig(b, "default")
    for p in r.pose.bones:
        p.rotation_mode = "QUATERNION"
    return r


def turn(r, bone, axis, degrees):
    """Turns a bone and everything behind it around an axis of the room (x: to his left, y: backwards, z: up)."""
    from mathutils import Matrix
    bpy.context.view_layer.update()
    p = r.pose.bones[bone]
    h = p.matrix.translation.copy()
    p.matrix = Matrix.Translation(h) @ Matrix.Rotation(math.radians(degrees), 4, Vector(axis)) @ Matrix.Translation(-h) @ p.matrix
    p.scale = (1, 1, 1)                                       # otherwise the errors of many turns add up to fingers of several meters
    bpy.context.view_layer.update()


def reach(r, bone, chain, target, pole=None, angle=0.0):
    """The end of [bone] goes to [target], [chain] bones bend for it, the joint in the middle towards [pole]."""
    c = r.pose.bones[bone].constraints.new("IK")
    for key, p in (("target", target), ("pole_target", pole)):
        if p is not None:
            e = bpy.data.objects.new(f"{r.name}.{bone}.{key}", None)
            e.location = p
            e.parent = r
            e.empty_display_size = 0.02
            bpy.context.collection.objects.link(e)
            setattr(c, key, e)
    c.chain_count, c.pole_angle, c.iterations = chain, math.radians(angle), 200
    bpy.context.view_layer.update()


def posed(b):
    """Places of all vertices in the current pose and with the current face."""
    keep = [(m, m.show_viewport) for m in b.modifiers]
    for m in b.modifiers:
        m.show_viewport = m.type == "ARMATURE"
    dep = bpy.context.evaluated_depsgraph_get()
    dep.update()
    e = b.evaluated_get(dep)
    m = e.to_mesh()
    co = np.empty(len(m.vertices) * 3)
    m.vertices.foreach_get("co", co)
    e.to_mesh_clear()
    for m, v in keep:
        m.show_viewport = v
    return co.reshape(-1, 3)


def place_eyes(b, balls, co, look=(0.0, 0.0), lids=None):
    """Puts the eyes where the head is. [look]: degrees to his left and upwards."""
    from mathutils import Matrix
    r = b.parent
    head = r.pose.bones["head"]
    turn_ = (head.matrix @ head.bone.matrix_local.inverted()).to_3x3()
    for o, g in zip(balls, ("helper-l-eye", "helper-r-eye")):
        q = co[groups(b, g)]
        o.parent = r
        o.rotation_mode = "QUATERNION"
        o.location = q.mean(0)
        o.rotation_quaternion = (turn_ @ Matrix.Rotation(math.radians(look[0]), 3, "Z") @ Matrix.Rotation(math.radians(-look[1]), 3, "X")).to_quaternion()


# ---------------------------------------------------------------- Mouth
def mouth(b, co):
    """Teeth and tongue, wet. [co]: the places of the vertices in the pose."""
    out = []
    for part, color, rough, sss in (("helper-upper-teeth", (0.62, 0.54, 0.42), 0.18, 0.3), ("helper-lower-teeth", (0.58, 0.49, 0.38), 0.20, 0.3), ("helper-tongue", (0.36, 0.105, 0.09), 0.30, 0.5)):
        o, _ = cut(b, b.name + part[6:], groups(b, part), co)
        m, n = material(o.name)
        obj = n("ShaderNodeTexCoord").outputs["Object"]
        c = n.mix(n("ShaderNodeTexNoise", Vector=obj, Scale=130.0, Detail=5.0).outputs[0], tuple(np.array(color) * 0.75), color)
        p = n("ShaderNodeBsdfPrincipled", Base_Color=c, Roughness=rough, Subsurface_Weight=sss, Subsurface_Radius=(1.0, 0.5, 0.35), Subsurface_Scale=0.002, Coat_Weight=0.8, Coat_Roughness=0.08)
        n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
        o.data.materials.append(m)
        s = o.modifiers.new("fine", "SUBSURF")
        s.levels = s.render_levels = 2
        o.parent = b.parent
        out.append(o)
    return out


def visible(b, co, hidden):
    """
    What one sees of the skin: a plain mesh of head, neck and hands in the pose. Everything below the clothes is gone, nobody in these files has a body without
    clothes. [hidden]: for every vertex whether cloth covers it.
    """
    skin_ = np.zeros(len(co), bool)
    skin_[groups(b, "body")] = True
    o, used = cut(b, b.name + ".skin", np.nonzero(skin_ & ~hidden)[0], co)
    for a in [x for x in b.data.attributes if x.name == "rest" or x.name.startswith("m_")]:
        kind, field, size = (a.data_type, "vector", 3) if a.name == "rest" else (a.data_type, "value", 1)
        v = np.empty(len(b.data.vertices) * size, np.float32)
        a.data.foreach_get(field, v)
        o.data.attributes.new(a.name, kind, "POINT").data.foreach_set(field, v.reshape(-1, size)[used].ravel())
    o.data.materials.append(b.data.materials[0])
    o.parent = b.parent
    m = o.modifiers.new("fine", "SUBSURF")
    m.levels, m.render_levels = 0, 1
    return o
