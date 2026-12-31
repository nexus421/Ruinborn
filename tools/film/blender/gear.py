"""Hard things of the soldiers: helmet with goggles, pouches, pack and rifle. Everything hangs on a bone and is built around the resting body."""
import math

import bmesh
import bpy
import numpy as np
from mathutils import Matrix, Vector

import clothes as K
import people as P
import wagon as W


def join(name, parts):
    """One object from many, their modifiers applied."""
    dep = bpy.context.evaluated_depsgraph_get()
    bm = bmesh.new()
    mats, m = [], bpy.data.meshes.new(name)
    for o in parts:
        e = o.evaluated_get(dep)
        q = bpy.data.meshes.new_from_object(e)
        q.transform(o.matrix_world)
        mat = o.data.materials[0]
        if mat not in mats:
            mats.append(mat)
        n = len(bm.faces)
        bm.from_mesh(q)
        bm.faces.ensure_lookup_table()
        for f in bm.faces[n:]:
            f.material_index, f.smooth = mats.index(mat), True
        bpy.data.meshes.remove(q)
        bpy.data.objects.remove(o)
    bm.to_mesh(m)
    for x in mats:
        m.materials.append(x)
    o = bpy.data.objects.new(name, m)
    bpy.context.collection.objects.link(o)
    return o


def tube(name, a, b, r, mat, n=20, r1=None):
    a, b = Vector(a), Vector(b)
    d = b - a
    bm = bmesh.new()
    bmesh.ops.create_cone(bm, cap_ends=True, segments=n, radius1=r, radius2=r if r1 is None else r1, depth=d.length)
    m = bpy.data.meshes.new(name)
    bm.to_mesh(m)
    m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
    m.materials.append(mat)
    o = bpy.data.objects.new(name, m)
    o.matrix_world = Matrix.Translation((a + b) / 2) @ d.to_track_quat("Z", "Y").to_matrix().to_4x4()
    bpy.context.collection.objects.link(o)
    k = o.modifiers.new("bevel", "BEVEL")
    k.width, k.segments, k.limit_method, k.angle_limit = min(0.0012, r * 0.2), 2, "ANGLE", 1.0
    return o


def rifle():
    """A plain assault rifle. The barrel points to -y, the grip lies in the origin, z is up. Length 0.86 m."""
    metal, poly = W.simple("gun.metal", (0.026, 0.026, 0.028), 0.42, 0.7, noise=0.25), W.simple("gun.poly", (0.018, 0.018, 0.017), 0.62, noise=0.3)
    lens = W.simple("gun.lens", (0.02, 0.03, 0.05), 0.05, 0.2, 1.0)
    B = lambda a, b, m, k=0.003: W.box("gun", a, b, m, k)
    p = [B((-0.0155, -0.155, 0.028), (0.0155, 0.075, 0.068), metal), B((-0.0135, -0.13, 0.008), (0.0135, 0.070, 0.032), metal),                       # receiver
         B((-0.011, -0.012, -0.095), (0.011, 0.024, 0.012), poly, 0.006), B((-0.0045, -0.052, -0.022), (0.0045, -0.012, -0.018), metal, 0.001),         # grip and guard
         B((-0.0105, -0.128, -0.175), (0.0105, -0.070, 0.012), metal, 0.003),                                                                              # magazine
         B((-0.019, -0.400, 0.028), (0.019, -0.155, 0.070), poly, 0.007),                                                                                  # handguard
         tube("gun", (0, -0.400, 0.049), (0, -0.560, 0.049), 0.0085, metal), tube("gun", (0, -0.545, 0.049), (0, -0.605, 0.049), 0.0125, metal),            # barrel, flash hider
         tube("gun", (0, 0.075, 0.048), (0, 0.190, 0.048), 0.0135, metal), B((-0.015, 0.145, -0.022), (0.015, 0.258, 0.070), poly, 0.008), B((-0.016, 0.255, -0.030), (0.016, 0.268, 0.074), poly, 0.003),   # stock
         B((-0.0105, -0.390, 0.069), (0.0105, 0.065, 0.077), metal, 0.001), tube("gun", (0, -0.075, 0.100), (0, 0.005, 0.100), 0.0185, metal), tube("gun", (0, -0.0765, 0.100), (0, -0.0740, 0.100), 0.0160, lens),
         B((-0.012, -0.055, 0.076), (0.012, -0.015, 0.088), metal, 0.002), B((-0.013, -0.330, -0.052), (0.013, -0.302, 0.030), poly, 0.005), tube("gun", (0.026, -0.345, 0.052), (0.026, -0.420, 0.052), 0.0105, metal)]
    for i in range(18):
        p.append(B((-0.0115, -0.385 + i * 0.024, 0.0765), (0.0115, -0.374 + i * 0.024, 0.0800), metal, 0.0006))
    p[2].rotation_euler = (-0.30, 0, 0)
    p[4].rotation_euler = (0.08, 0, 0)
    bpy.context.view_layer.update()
    return join("rifle", p)


def helmet(b, r):
    co = P.shape(b)
    q = co[np.concatenate([P.groups(b, "scalp"), P.groups(b, "ears")])]
    lo, hi = q.min(0), q.max(0)
    top = co[P.groups(b, "scalp")].max(0)[2]
    c = np.array(((lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2 + 0.004, top - 0.100))
    rx, ry, rz = 0.118, 0.140, 0.132
    shell, cover = [], K.fabric(b.name + ".cover", (0.06, 0.06, 0.04), "rough_linen", 6.0, 0.95, 0.05, 0.0010, 0.0, 0.6, 0.2, pattern=K.camouflage, creases=2.0)
    bm = bmesh.new()
    bmesh.ops.create_uvsphere(bm, u_segments=64, v_segments=40, radius=1.0)
    gone = []
    for v in bm.verts:
        x, y, z = v.co
        side = abs(x) ** 2
        rim = -0.02 - 0.42 * max(0.0, side - 0.25) - 0.30 * max(0.0, y) + 0.20 * max(0.0, -y - 0.3)          # lower over ears and neck, higher over the eyes
        if z < rim - 0.10:
            gone.append(v)
        elif z < rim:
            v.co.z = rim
        flare = max(0.0, 1 - (v.co.z - rim) / 0.16)
        v.co = Vector((c[0] + v.co.x * rx * (1 + 0.045 * flare), c[1] + v.co.y * ry * (1 + 0.045 * flare), c[2] + v.co.z * rz))
    bmesh.ops.delete(bm, geom=gone, context="VERTS")
    m = bpy.data.meshes.new("helmet")
    bm.to_mesh(m)
    m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
    m.materials.append(cover)
    for name in ("rest",):
        a = m.attributes.new(name, "FLOAT_VECTOR", "POINT")
        a.data.foreach_set("vector", np.array([v.co[:] for v in m.vertices], np.float32).ravel())
    o = bpy.data.objects.new(b.name + ".helmet", m)
    bpy.context.collection.objects.link(o)
    s = o.modifiers.new("thick", "SOLIDIFY")
    s.thickness, s.offset = 0.007, -1
    dark = W.simple(b.name + ".strap", (0.022, 0.021, 0.016), 0.85)
    glass = W.simple(b.name + ".goggle", (0.020, 0.024, 0.026), 0.06, 0.1, 1.0)
    # Goggles pushed up onto the front of the helmet.
    parts, n = [], 22
    v = []
    for i in range(n + 1):
        a = math.radians(-52 + 104 * i / n)
        for k, (dz, out) in enumerate(((0.020, 0.012), (0.026, 0.026), (0.062, 0.026), (0.070, 0.010))):
            e = math.sqrt(max(0.0, 1 - ((dz + 0.012) / rz) ** 2))
            v.append((c[0] + math.sin(a) * (rx * e + out), c[1] - math.cos(a) * (ry * e + out), c[2] + dz))
    parts.append(W.mesh("goggles", v, [(i * 4 + k, i * 4 + k + 1, i * 4 + k + 5, i * 4 + k + 4) for i in range(n) for k in range(3)], glass))
    for z, h in ((0.018, 0.009), (0.064, 0.009)):
        w = []
        for i in range(n + 1):
            a = math.radians(-54 + 108 * i / n)
            e = math.sqrt(max(0.0, 1 - ((z + 0.012) / rz) ** 2))
            for dz, out in ((0, 0.006), (0, 0.031), (h, 0.031), (h, 0.006)):
                w.append((c[0] + math.sin(a) * (rx * e + out), c[1] - math.cos(a) * (ry * e + out), c[2] + z + dz))
        parts.append(W.mesh("frame", w, [(i * 4 + k, i * 4 + (k + 1) % 4, i * 4 + (k + 1) % 4 + 4, i * 4 + k + 4) for i in range(n) for k in range(4)], dark))
    # Chin strap
    j = P.landmarks(b, co)
    chin = j["chin"] + (0, 0.022, -0.016)
    for s_ in (-1, 1):
        a = np.array((c[0] + s_ * (rx - 0.012), c[1] + 0.005, c[2] - 0.045))
        mid = np.array((c[0] + s_ * 0.080, (a[1] + chin[1]) / 2 + 0.012, chin[2] + 0.045))
        low = np.array((c[0] + s_ * 0.042, chin[1] + 0.012, chin[2] + 0.006))
        a[0] = c[0] + s_ * 0.092
        for u, w in ((a, mid), (mid, low), (low, chin)):
            parts.append(tube("strap", u, w, 0.0040, dark, 8))
    bpy.context.view_layer.update()
    return [(o, "head"), (join(b.name + ".goggles", parts), "head")]


def pouches(b, r):
    """Magazines and radio on the front of the vest, a pack on the back."""
    co = P.shape(b)
    j = K.joints(b)
    cloth = K.fabric(b.name + ".pouch", (0.055, 0.052, 0.034), "rough_linen", 8.0, 0.95, 0.05, 0.0010, 0.0, 0.7, 0.3)
    dark = W.simple(b.name + ".buckle", (0.014, 0.014, 0.013), 0.6)
    body = co[P.groups(b, "body")]
    z = j["spine03"][2]
    ring = body[(np.abs(body[:, 2] - z) < 0.05) & (np.abs(body[:, 0]) < 0.12)]
    front, back = ring[:, 1].min() - 0.040, ring[:, 1].max() + 0.036
    parts = []
    for i in (-1, 0, 1):
        parts.append(W.box("pouch", (i * 0.078 - 0.034, front - 0.036, z - 0.085), (i * 0.078 + 0.034, front + 0.014, z + 0.055), cloth, 0.010))
        parts.append(W.box("flap", (i * 0.078 - 0.036, front - 0.042, z + 0.018), (i * 0.078 + 0.036, front + 0.012, z + 0.062), cloth, 0.009))
        parts.append(W.box("buckle", (i * 0.078 - 0.009, front - 0.045, z + 0.008), (i * 0.078 + 0.009, front - 0.038, z + 0.026), dark, 0.002))
    parts.append(W.box("radio", (0.085, front - 0.006, z + 0.085), (0.128, front + 0.036, z + 0.190), dark, 0.006))
    parts.append(tube("antenna", (0.118, front + 0.022, z + 0.185), (0.128, front + 0.040, z + 0.40), 0.003, dark, 8, 0.0015))
    parts.append(W.box("pack", (-0.150, back - 0.015, z - 0.14), (0.150, back + 0.115, z + 0.20), cloth, 0.045))
    parts.append(W.box("pack", (-0.120, back + 0.085, z - 0.11), (0.120, back + 0.155, z + 0.05), cloth, 0.030))
    for s in (-1, 1):
        parts.append(W.box("strap", (s * 0.075 - 0.011, back + 0.10, z - 0.145), (s * 0.075 + 0.011, back + 0.160, z + 0.205), dark, 0.004))
    bpy.context.view_layer.update()
    o = join(b.name + ".pouches", parts)
    a = o.data.attributes.new("rest", "FLOAT_VECTOR", "POINT")
    a.data.foreach_set("vector", np.array([v.co[:] for v in o.data.vertices], np.float32).ravel())
    return [(o, "spine03")]


def boots(b, color, high=0.0):
    """Shoes with a sole, one piece per foot: the hull of the foot, smoothed. [high]: how far the shaft goes up the leg."""
    co = P.shape(b)
    w, names = K.weights(b)
    j = K.joints(b)
    leather = K.fabric(b.name + ".leather", color, "brown_leather", 5.0, 0.55, 0.0, 0.0008, 0.0, 0.8, 0.25, creases=2.0)
    rubber = W.simple(b.name + ".sole", (0.014, 0.013, 0.012), 0.85, noise=0.5)
    out = []
    for s in "LR":
        mine = [i for i, n in enumerate(names) if n.endswith("." + s) and n.startswith(("foot", "toe"))]
        q = co[w[:, mine].sum(1) > 0.5]
        q = q[q[:, 2] < j[f"foot.{s}"][2] + 0.035]
        c = q.mean(0)
        low = q[:, 2].min()
        bm = bmesh.new()
        for p in q:
            d = p - c
            v = c + d * (1.10, 1.06, 1.08) + np.sign(d) * (0.004, 0.006, 0.004)
            bm.verts.new((v[0], v[1], max(v[2], low - 0.004)))
        bmesh.ops.convex_hull(bm, input=bm.verts)
        bmesh.ops.delete(bm, geom=[v for v in bm.verts if not v.link_faces], context="VERTS")
        m = bpy.data.meshes.new("boot")
        bm.to_mesh(m)
        m.materials.append(leather)
        o = bpy.data.objects.new("boot", m)
        bpy.context.collection.objects.link(o)
        k = o.modifiers.new("even", "REMESH")
        k.mode, k.voxel_size, k.use_smooth_shade = "VOXEL", 0.0055, True
        k = o.modifiers.new("last", "SMOOTH")
        k.iterations, k.factor = 14, 0.6
        parts = [o]
        n, ring = 40, []                                                    # the sole follows the outline
        a = np.arctan2(q[:, 0] - c[0], q[:, 1] - c[1])
        r = np.hypot(q[:, 0] - c[0], q[:, 1] - c[1])
        flat = q[:, 2] < low + 0.045
        for i in range(n):
            t = -math.pi + 2 * math.pi * i / n
            near = flat & (np.abs((a - t + math.pi) % (2 * math.pi) - math.pi) < 0.22)
            ring.append((t, (r[near].max() if near.any() else 0.04) + 0.009))
        rr = np.array([x for _, x in ring])
        for _ in range(3):
            rr = (np.roll(rr, 1) + 2 * rr + np.roll(rr, -1)) / 4
        v = [(c[0] + math.sin(t) * x, c[1] + math.cos(t) * x, z) for z in (low - 0.016, low + 0.012) for (t, _), x in zip(ring, rr)]
        parts.append(W.mesh("sole", v, [tuple(range(n))[::-1], tuple(range(n, 2 * n))] + [(i, (i + 1) % n, n + (i + 1) % n, n + i) for i in range(n)], rubber, bevel=0.003))
        ankle, knee = j[f"foot.{s}"], j[f"lowerleg01.{s}"]
        d = P.unit(knee - ankle)
        parts.append(tube("shaft", ankle - d * 0.045 + (0, 0.004, 0), ankle + d * (0.050 + high) + (0, 0.004, 0), 0.050, leather, 32, 0.054))
        bpy.context.view_layer.update()
        o = join(f"{b.name}.boot.{s}", parts)
        x = o.data.attributes.new("rest", "FLOAT_VECTOR", "POINT")
        x.data.foreach_set("vector", np.array([u.co[:] for u in o.data.vertices], np.float32).ravel())
        out.append((o, f"foot.{s}"))
    return out


def kit(b, r):
    g = rifle()
    g.name = b.name + ".rifle"
    return [*helmet(b, r), *pouches(b, r), (g, "rifle")]
