"""The family's station wagon, a box of the eighties: 4.75 m long, its front looks to -x, it stands on z = 0."""
import math

import bmesh
import bpy
import numpy as np

import clothes as K
import people as P

L, HW = 2.37, 0.855


def mesh(name, verts, faces, mat, smooth=True, bevel=0.0, sub=0, crease=()):
    m = bpy.data.meshes.new(name)
    m.from_pydata([tuple(v) for v in verts], [], faces)
    m.validate()
    m.polygons.foreach_set("use_smooth", [smooth] * len(m.polygons))
    o = bpy.data.objects.new(name, m)
    bpy.context.collection.objects.link(o)
    m.materials.append(mat)
    if bevel:
        b = o.modifiers.new("bevel", "BEVEL")
        b.width, b.segments, b.limit_method, b.angle_limit = bevel, 3, "ANGLE", 0.6
        w = o.modifiers.new("normals", "WEIGHTED_NORMAL")
        w.keep_sharp = True
    if sub:
        s = o.modifiers.new("fine", "SUBSURF")
        s.levels = s.render_levels = sub
    return o


def box(name, a, b, mat, bevel=0.006):
    (x0, y0, z0), (x1, y1, z1) = a, b
    v = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
    return mesh(name, v, [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)], mat, bevel=min(bevel, 0.45 * min(abs(x1 - x0), abs(y1 - y0), abs(z1 - z0))))


def paint(color=(0.100, 0.200, 0.265)):
    """Old light blue paint: orange peel, dust below, rust at the edges, scratches."""
    m, n = P.material("car.paint")
    o = n("ShaderNodeTexCoord").outputs["Object"]
    s = n("ShaderNodeSeparateXYZ", Vector=o)
    noise = lambda k, d=6.0, v=o: n("ShaderNodeTexNoise", Vector=v, Scale=k, Detail=d, Roughness=0.62).outputs[0]
    c = np.array(color)
    col = n.mix(n.ramp(noise(1.6), (0.35, 0.0), (0.7, 1.0)), tuple(c), tuple(c * 0.82 + 0.012))
    low = n.ramp(n.math("ADD", s.outputs[2], n.math("MULTIPLY", noise(5.0), 0.35)), (0.40, 1.0), (0.78, 0.0))
    dust = n.math("MULTIPLY", low, 0.75)
    col = n.mix(dust, col, (0.085, 0.066, 0.046))
    rust = n.math("MULTIPLY", n.ramp(noise(4.2, 9), (0.60, 0.0), (0.66, 1.0)), n.ramp(s.outputs[2], (0.30, 1.0), (0.60, 0.05)))
    col = n.mix(rust, col, (0.115, 0.042, 0.016))
    streak = n("ShaderNodeMapping", Vector=o, Scale=(9.0, 9.0, 0.7)).outputs[0]
    col = n.mix(n.math("MULTIPLY", n.ramp(noise(3.0, 6, streak), (0.52, 0.0), (0.75, 1.0)), 0.35), col, (0.055, 0.045, 0.034))
    rough = n.math("ADD", 0.22, n.math("ADD", n.math("MULTIPLY", dust, 0.55), n.math("MULTIPLY", rust, 0.5)), clamp=True)
    b = n("ShaderNodeBump", Strength=0.12, Distance=0.0006, Height=noise(420, 2))
    p = n("ShaderNodeBsdfPrincipled", Base_Color=col, Roughness=rough, Metallic=0.0, Coat_Weight=0.55, Coat_Roughness=0.10, Normal=b.outputs[0])
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    return m


def simple(name, color, rough=0.5, metal=0.0, coat=0.0, glass=0.0, noise=0.0, light=0.0):
    m, n = P.material(name)
    c = (*color, 1.0)
    if noise:
        t = n("ShaderNodeTexNoise", Vector=n("ShaderNodeTexCoord").outputs["Object"], Scale=7.0, Detail=7.0).outputs[0]
        c = n.mix(n.ramp(t, (0.4, 0.0), (0.75, noise)), color, (0.06, 0.048, 0.034))
    p = n("ShaderNodeBsdfPrincipled", Base_Color=c, Roughness=rough, Metallic=metal, Coat_Weight=coat, Transmission_Weight=glass, IOR=1.45, Emission_Color=(*color, 1.0), Emission_Strength=light)
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    return m


def pane(name="car.glass", mirror=1.6):
    """Thin window glass with dust: clear for light, mirrors at a flat angle."""
    m, n = P.material(name)
    f = n("ShaderNodeFresnel", IOR=1.5)
    o = n("ShaderNodeTexCoord").outputs["Object"]
    dirt = n.ramp(n("ShaderNodeTexNoise", Vector=o, Scale=3.5, Detail=8.0, Roughness=0.7).outputs[0], (0.42, 0.02), (0.75, 0.28))
    clear = n("ShaderNodeMixShader", Fac=n.math("MULTIPLY", f.outputs[0], mirror, clamp=True))
    n.put(clear, "1", n("ShaderNodeBsdfTransparent", Color=(0.80, 0.86, 0.84, 1)).outputs[0])
    n.put(clear, "2", n("ShaderNodeBsdfGlossy", Roughness=0.03).outputs[0])
    out = n("ShaderNodeMixShader", Fac=dirt)
    n.put(out, "1", clear.outputs[0])
    n.put(out, "2", n("ShaderNodeBsdfDiffuse", Color=(0.13, 0.115, 0.095, 1)).outputs[0])
    n("ShaderNodeOutputMaterial", Surface=out.outputs[0])
    return m


def loft(stations, section):
    """Skin over cross sections. [section](station) gives points (y, z) from the middle below around one side to the middle above."""
    verts, faces, k = [], [], None
    for s in stations:
        half = section(s)
        ring = [(s[0], -y, z) for y, z in half] + [(s[0], y, z) for y, z in reversed(half[1:-1])]
        k = len(ring)
        verts += ring
    for i in range(len(stations) - 1):
        for j in range(k):
            a, b = i * k + j, i * k + (j + 1) % k
            faces.append((a, b, b + k, a + k))
    faces += [tuple(range(k))[::-1], tuple(range((len(stations) - 1) * k, len(stations) * k))]
    return verts, faces


def wheel(x, y, tyre, rim, turn=0.0):
    out = []
    side = 1 if y > 0 else -1
    prof = [(0.205, 0.075), (0.225, 0.088), (0.285, 0.094), (0.312, 0.080), (0.318, 0.0), (0.312, -0.080), (0.285, -0.094), (0.225, -0.088), (0.205, -0.075)]
    n = 72
    v = [(r * math.cos(2 * math.pi * i / n), w, r * math.sin(2 * math.pi * i / n)) for i in range(n) for r, w in prof]
    k = len(prof)
    out.append(mesh("tyre", v, [(i * k + j, i * k + j + 1, ((i + 1) % n) * k + j + 1, ((i + 1) % n) * k + j) for i in range(n) for j in range(k - 1)], tyre))
    prof = [(0.0, 0.052), (0.045, 0.054), (0.050, 0.040), (0.110, 0.030), (0.150, 0.050), (0.185, 0.045), (0.190, 0.072), (0.207, 0.078)]
    v = [(r * math.cos(2 * math.pi * i / n), side * w, r * math.sin(2 * math.pi * i / n)) for i in range(n) for r, w in prof]
    k = len(prof)
    out.append(mesh("rim", v, [(i * k + j, i * k + j + 1, ((i + 1) % n) * k + j + 1, ((i + 1) % n) * k + j) for i in range(n) for j in range(k - 1)], rim))
    for i in range(10):
        a = 2 * math.pi * i / 10
        out.append(box("slot", (0.128 * math.cos(a) - 0.013, side * 0.034 - 0.012, 0.128 * math.sin(a) - 0.013), (0.128 * math.cos(a) + 0.013, side * 0.034 + 0.012, 0.128 * math.sin(a) + 0.013), bpy.data.materials["car.black"], 0.005))
    for o in out:
        o.location, o.rotation_euler = (x, y, 0.312), (0, turn, 0)
    return out


def wagon(luggage=True):
    """Returns an empty everything hangs on."""
    before = set(bpy.data.objects)
    body, glass = paint(), pane()
    black, rubber = simple("car.black", (0.012, 0.012, 0.012), 0.55), simple("car.rubber", (0.020, 0.020, 0.020), 0.72, noise=0.6)
    chrome, rim = simple("car.chrome", (0.62, 0.62, 0.60), 0.16, 1.0, noise=0.35), simple("car.rim", (0.30, 0.30, 0.30), 0.38, 0.9, noise=0.55)
    red, amber, cloth = simple("car.red", (0.30, 0.012, 0.008), 0.18, coat=1.0), simple("car.amber", (0.50, 0.14, 0.010), 0.2, coat=1.0), simple("car.seat", (0.055, 0.047, 0.040), 0.9)
    lamp = simple("car.lamp", (1.0, 0.90, 0.72), 0.08, 0.0, 1.0, light=0.10)
    simple("car.bulb", (1.0, 0.86, 0.62), 0.2, light=22.0)
    # Lower body: (x, half width, height of the edge, height of the bottom)
    st = [(-L, 0.775, 0.800, 0.36), (-L + 0.03, 0.805, 0.855, 0.31), (-1.95, 0.835, 0.895, 0.24), (-1.36, HW, 0.925, 0.22), (-0.95, HW, 0.950, 0.22), (-0.2, HW, 0.955, 0.22), (0.9, HW, 0.950, 0.22), (1.40, HW, 0.945, 0.22), (2.0, 0.840, 0.935, 0.25),
          (L - 0.04, 0.815, 0.915, 0.30), (L, 0.795, 0.880, 0.34)]
    v, f = loft(st, lambda s: [(0.0, s[3]), (s[1] - 0.09, s[3]), (s[1] - 0.012, s[3] + 0.07), (s[1], 0.52), (s[1] + 0.004, 0.70), (s[1] - 0.010, 0.735), (s[1] - 0.030, s[2] - 0.028), (s[1] - 0.075, s[2]), (s[1] - 0.45, s[2] + 0.016), (0.0, s[2] + 0.022)])
    low = mesh("body", v, f, body, bevel=0.010)
    for x in (-1.36, 1.38):                                                                # wheel arches
        bm = bmesh.new()
        bmesh.ops.create_cone(bm, cap_ends=True, segments=64, radius1=0.362, radius2=0.362, depth=2.4)
        me = bpy.data.meshes.new("arch")
        bm.to_mesh(me)
        a = bpy.data.objects.new("arch", me)
        a.rotation_euler, a.location = (math.pi / 2, 0, 0), (x, 0, 0.325)
        bpy.context.collection.objects.link(a)
        a.hide_render = a.hide_viewport = True
        b = low.modifiers.new("arch", "BOOLEAN")
        b.object, b.solver = a, "EXACT"
        low.modifiers.move(len(low.modifiers) - 1, 0)
        box("well", (x - 0.36, -0.62, 0.20), (x + 0.36, 0.62, 0.72), black)
        for s in (-1, 1):
            wheel(x, s * 0.755, rubber, rim, x)
    room = box("arch room", (-0.965, -0.745, 0.35), (2.20, 0.745, 1.30), black, 0.0)                  # the lower body is hollow, somebody sits in it
    room.hide_render = room.hide_viewport = True
    b = low.modifiers.new("room", "BOOLEAN")
    b.object, b.solver = room, "EXACT"
    low.modifiers.move(len(low.modifiers) - 1, 0)
    # Above the belt: roof, pillars, windows
    belt, roof, wy, ry = 0.945, 1.425, 0.780, 0.640
    x0, x1, r0, r1 = -1.02, L - 0.09, -0.42, L - 0.26                                         # below and above, front and back
    v, f = loft([(r0 - 0.05, ry - 0.05, roof - 0.030), (r0 + 0.05, ry, roof), (0.7, ry + 0.005, roof + 0.020), (r1 - 0.05, ry, roof + 0.004), (r1 + 0.05, ry - 0.03, roof - 0.022)],
                lambda s: [(0.0, s[2] - 0.022), (s[1] - 0.03, s[2] - 0.028), (s[1] + 0.012, s[2] - 0.026), (s[1] + 0.012, s[2] - 0.004), (s[1] - 0.045, s[2] + 0.018), (0.0, s[2] + 0.034)])
    mesh("roof", v, f, body, bevel=0.006)

    def post(xb, xt, w, name="post", mat=body):
        for s in (-1, 1):
            q = [(xb, s * wy, belt - 0.02), (xb + w, s * wy, belt - 0.02), (xt + w * 0.8, s * ry, roof - 0.005), (xt, s * ry, roof - 0.005)]
            v = q + [(x, y - s * 0.045, z) for x, y, z in q]
            mesh(name, v, [(0, 1, 2, 3), (7, 6, 5, 4), (0, 4, 5, 1), (1, 5, 6, 2), (2, 6, 7, 3), (3, 7, 4, 0)], mat, bevel=0.007)
    post(x0, r0 - 0.03, 0.075), post(0.18, 0.20, 0.085, mat=black), post(1.10, 1.08, 0.10), post(x1 - 0.13, r1 - 0.09, 0.15)
    cuts = [(x0 + 0.075, 0.18, r0 + 0.03, 0.20), (0.265, 1.10, 0.268, 1.08), (1.20, x1 - 0.13, 1.16, r1 - 0.09)]
    for a, b, c, d in cuts:
        for s in (-1, 1):
            e = 0.010
            mesh("window", [(a, s * (wy - e), belt - 0.01), (b, s * (wy - e), belt - 0.01), (d, s * (ry - e), roof - 0.01), (c, s * (ry - e), roof - 0.01)], [(0, 1, 2, 3)], glass, False)
            for p, q in (((a, belt), (b, belt)), ((c, roof - 0.022), (d, roof - 0.022))):       # rubber and trim along the edges
                y = wy if p[1] == belt else ry
                box("trim", (p[0], s * y - 0.006, p[1] - 0.010), (q[0], s * y + 0.006, p[1] + 0.010), chrome, 0.003)
    mesh("windshield", [(x0 + 0.03, -wy + 0.04, belt), (x0 + 0.03, wy - 0.04, belt), (r0, ry - 0.04, roof - 0.01), (r0, -ry + 0.04, roof - 0.01)], [(0, 1, 2, 3)], pane("car.windshield", 0.55), False)
    mesh("back window", [(x1, -wy + 0.05, belt), (x1, wy - 0.05, belt), (r1 + 0.02, ry - 0.05, roof - 0.02), (r1 + 0.02, -ry + 0.05, roof - 0.02)], [(0, 1, 2, 3)], glass, False)
    # Doors: joints, handles, strip, mirrors, sill
    for s in (-1, 1):
        y = s * HW
        for x in (-0.90, 0.215, 1.02):
            box("joint", (x - 0.0028, y - 0.02, 0.30), (x + 0.0028, y + s * 0.0065, 0.915), black, 0.0)
        box("joint", (-0.90, y - 0.02, 0.297), (1.02, y + s * 0.004, 0.303), black, 0.0)
        for x in (0.045, 0.86):
            box("handle", (x - 0.075, y - 0.004, 0.775), (x + 0.075, y + s * 0.030, 0.800), chrome, 0.008)
            box("handle", (x - 0.055, y - 0.004, 0.745), (x + 0.055, y + s * 0.006, 0.785), black, 0.004)
        box("strip", (-1.93, y - 0.01, 0.590), (2.10, y + s * 0.018, 0.632), rubber, 0.008)
        box("strip", (-1.93, y - 0.01, 0.606), (2.10, y + s * 0.021, 0.616), chrome, 0.002)
        box("sill", (-0.98, y - 0.06, 0.205), (1.00, y - s * 0.004, 0.262), black, 0.02)
        box("mirror", (-0.93, y - s * 0.05, 0.965), (-0.82, y + s * 0.135, 1.075), black, 0.025)
        box("side light", (-2.18, y - s * 0.040, 0.70), (-2.06, y - s * 0.015, 0.745), amber, 0.006)
        box("rear light", (L - 0.06, s * 0.60, 0.56), (L + 0.012, s * 0.79, 0.80), red, 0.012)
        box("rear light", (L - 0.06, s * 0.60, 0.50), (L + 0.012, s * 0.79, 0.555), amber, 0.010)
        # Head light: chrome bowl, a bright bulb, ribbed glass in front of it, the turn signal around the corner
        a, b = sorted((s * 0.50, s * 0.755))
        box("bowl", (-L + 0.030, a, 0.600), (-L + 0.060, b, 0.770), chrome, 0.01), box("bezel", (-L - 0.006, a - 0.010, 0.588), (-L + 0.05, b + 0.010, 0.600), chrome, 0.003), box("bezel", (-L - 0.006, a - 0.010, 0.770), (-L + 0.05, b + 0.010, 0.782), chrome, 0.003)
        box("bulb", (-L + 0.010, (a + b) / 2 - 0.045, 0.645), (-L + 0.030, (a + b) / 2 + 0.045, 0.725), bpy.data.materials["car.bulb"], 0.02)
        for i in range(17):
            y0 = a + (b - a) * i / 17
            box("rib", (-L - 0.012, y0, 0.602), (-L - 0.002, y0 + (b - a) / 17 * 0.93, 0.768), lamp, 0.003)
        box("signal", (-L + 0.004, min(s * 0.765, s * 0.800), 0.605), (-L + 0.10, max(s * 0.765, s * 0.800), 0.765), amber, 0.008)
    box("grille", (-L + 0.020, -0.485, 0.60), (-L + 0.05, 0.485, 0.77), black, 0.004)
    for i in range(6):
        box("slat", (-L - 0.004, -0.485, 0.607 + i * 0.0275), (-L + 0.025, 0.485, 0.616 + i * 0.0275), chrome if i in (0, 5) else simple("car.slat", (0.05, 0.05, 0.05), 0.4), 0.003)
    box("badge", (-L - 0.012, -0.045, 0.655), (-L + 0.01, 0.045, 0.715), chrome, 0.012)
    for x, d in ((-L - 0.092, -1), (L + 0.092, 1)):                                              # plates
        box("plate", (x - 0.004, -0.26, 0.405), (x + 0.004, 0.26, 0.515), simple("car.plate", (0.52, 0.52, 0.48), 0.5, noise=0.5), 0.004)
        t = bpy.data.curves.new("plate", "FONT")
        t.body, t.size, t.align_x, t.align_y, t.extrude = "RB 0741", 0.105, "CENTER", "CENTER", 0.0008
        t.materials.append(black)
        o = bpy.data.objects.new("plate text", t)
        o.location, o.rotation_euler = (x + d * 0.006, 0.0, 0.459), (math.pi / 2, 0, d * math.pi / 2)
        bpy.context.collection.objects.link(o)
        for y in (-0.25, 0.25):
            box("seam", (-1.95 if d < 0 else 1.7, y * 2.2 - 0.002, 0.90), (-1.05 if d < 0 else 1.9, y * 2.2 + 0.002, 0.905), black, 0.0)
    for x, d in ((-L - 0.085, 1), (L - 0.03, 1)):
        box("bumper", (x, -0.835, 0.40), (x + 0.115, 0.835, 0.52), rubber, 0.03)
        box("bumper", (x - 0.002, -0.80, 0.475), (x + 0.117, 0.80, 0.492), chrome, 0.004)
    # Inside
    box("floor", (-1.0, -0.72, 0.30), (L - 0.12, 0.72, 0.36), black)
    def cushion(a, b, tilt=0.0, soft=0.05):
        """Upholstery between two corners, leaned back by [tilt] degrees around its lower edge."""
        m = [(p + q) / 2 for p, q in zip(a, b)]
        o = box("seat", *[tuple(c - n for c, n in zip(p, (a[0], m[1], a[2]))) for p in (a, b)], cloth, soft)
        o.location, o.rotation_euler = (a[0], m[1], a[2]), (0, math.radians(tilt), 0)
        s = o.modifiers.new("soft", "SUBSURF")
        s.levels = s.render_levels = 1
        return o
    for s in (-1, 1):
        y = s * 0.37
        cushion((-0.34, y - 0.25, 0.27), (0.20, y + 0.25, 0.43), -4, 0.06)
        cushion((0.17, y - 0.24, 0.36), (0.29, y + 0.24, 0.94), 13, 0.05)
        cushion((0.31, y - 0.12, 0.99), (0.39, y + 0.12, 1.15), 10, 0.03)
        for w in (-0.05, 0.05):
            box("rod", (0.335, y + w - 0.006, 0.90), (0.347, y + w + 0.006, 1.02), chrome, 0.002)
    cushion((0.62, -0.62, 0.33), (1.10, 0.62, 0.50), -4, 0.06), cushion((1.07, -0.62, 0.42), (1.19, 0.62, 1.00), 13, 0.05)
    box("dash", (-1.0, -0.72, 0.60), (-0.70, 0.72, 0.915), black, 0.06), box("dash", (-0.86, -0.60, 0.90), (-0.70, -0.14, 0.955), black, 0.03)
    # Steering wheel, seen from the driver a ring that leans away from him
    ring, spoke = [], simple("car.wheel", (0.020, 0.019, 0.018), 0.45)
    for i in range(56):
        a = 2 * math.pi * i / 56
        for j in range(10):
            w = 2 * math.pi * j / 10
            r = 0.188 + 0.0135 * math.cos(w)
            ring.append((0.0135 * math.sin(w), r * math.sin(a), r * math.cos(a)))
    turn = bpy.data.objects.new("steering", None)
    bpy.context.collection.objects.link(turn)
    for o in (mesh("ring", ring, [(i * 10 + j, i * 10 + (j + 1) % 10, ((i + 1) % 56) * 10 + (j + 1) % 10, ((i + 1) % 56) * 10 + j) for i in range(56) for j in range(10)], spoke),
              box("spoke", (-0.018, -0.185, -0.026), (-0.004, 0.185, 0.020), spoke, 0.006), box("spoke", (-0.030, -0.065, -0.060), (0.004, 0.065, 0.045), spoke, 0.015), box("spoke", (-0.018, -0.02, -0.185), (-0.004, 0.02, 0.0), spoke, 0.006)):
        o.parent = turn
    turn.location, turn.rotation_mode, turn.rotation_euler = (-0.585, -0.37, 0.845), "XYZ", (0, math.radians(-22), 0)
    box("column", (-0.80, -0.40, 0.70), (-0.62, -0.34, 0.80), black, 0.02)
    for s in (-1, 1):
        box("lining", (-0.95, s * 0.735 - 0.012, 0.36), (1.05, s * 0.735 + 0.012, 0.925), cloth, 0.01)
    box("mirror", (-0.50, -0.12, 1.300), (-0.475, 0.12, 1.355), black, 0.012), box("mirror", (-0.474, -0.11, 1.306), (-0.470, 0.11, 1.349), chrome, 0.002)
    head = simple("car.headliner", (0.20, 0.185, 0.16), 0.95)
    v = [(x, y, z) for x, w, z in ((-0.40, 0.585, 1.385), (0.6, 0.605, 1.402), (2.05, 0.590, 1.385)) for y in (-w, 0.0, w)]
    mesh("headliner", v, [(i * 3 + j, i * 3 + j + 1, i * 3 + j + 4, i * 3 + j + 3) for i in range(2) for j in range(2)], head)
    # Rack with luggage
    for s in (-1, 1):
        box("rail", (-0.20, s * 0.565 - 0.012, 1.500), (1.90, s * 0.565 + 0.012, 1.526), chrome, 0.01)
        for x in (-0.12, 0.55, 1.20, 1.82):
            box("foot", (x - 0.014, s * 0.565 - 0.014, 1.425), (x + 0.014, s * 0.565 + 0.014, 1.505), black, 0.006)
    for x in (-0.05, 0.42, 0.90, 1.38, 1.80):
        box("bar", (x - 0.012, -0.57, 1.512), (x + 0.012, 0.57, 1.532), chrome, 0.008)
    hub = bpy.data.objects.new("wagon", None)
    bpy.context.collection.objects.link(hub)
    for o in set(bpy.data.objects) - before - {hub}:
        if o.parent is None:
            o.parent = hub
    return hub


def crumple(car, much):
    """The front after the tree: pushed in, the hood stands up, everything bent."""
    from mathutils import Vector, noise
    for o in [c for c in car.children_recursive if c.type == "MESH"]:
        w = o.matrix_basis
        inv = w.inverted()
        if all((w @ v.co).x > -1.35 for v in o.data.vertices):
            continue
        for v in o.data.vertices:
            p = w @ v.co
            d = max(0.0, -1.35 - p.x)
            if d <= 0:
                continue
            hit = math.exp(-((p.y - 0.10) / 0.42) ** 2)                                    # the tree stands a little beside the middle
            n = noise.noise_vector(Vector((p.x * 3.1, p.y * 3.1, p.z * 3.1)))
            p.x += much * (d * (0.22 + 0.42 * hit)) + much * 0.05 * d * n.x
            p.z += much * d * (0.26 if p.z > 0.80 else -0.04) * (0.35 + 0.65 * hit) * max(0.0, 1.0 - d * 0.35) + much * 0.05 * d * n.z
            p.y += much * (0.10 * d * n.y + 0.05 * d * (1 if p.y > 0.1 else -1) * hit)
            v.co = inv @ p


def jeep():
    """Open army car, seen by night against its lights and at the gate from behind. Its front looks to -x."""
    before = set(bpy.data.objects)
    olive, black, rubber = simple("jeep.olive", (0.040, 0.044, 0.026), 0.62, noise=0.55), simple("car.black", (0.012, 0.012, 0.012), 0.55), simple("jeep.rubber", (0.018, 0.018, 0.018), 0.8, noise=0.6)
    lamp, red, cloth = simple("jeep.lamp", (1.0, 0.86, 0.62), 0.1, light=14.0), simple("jeep.red", (0.30, 0.012, 0.008), 0.2, coat=1.0, light=0.6), simple("jeep.canvas", (0.050, 0.048, 0.032), 0.95)
    B = lambda n, a, b, m, k=0.012: box("jeep." + n, a, b, m, k)
    B("hood", (-1.70, -0.62, 0.62), (-0.62, 0.62, 1.02), olive, 0.04), B("tub", (-0.62, -0.70, 0.42), (1.62, 0.70, 0.86), olive, 0.03), B("belly", (-1.62, -0.45, 0.34), (1.55, 0.45, 0.60), black, 0.03)
    for s in (-1, 1):
        B("fender", (-1.72, s * 0.62, 0.80), (-0.70, s * 0.86, 0.86), olive, 0.02), B("side", (-0.10, s * 0.68, 0.80), (1.62, s * 0.72, 1.08), olive, 0.015), B("rear fender", (0.70, s * 0.70, 0.80), (1.55, s * 0.86, 0.86), olive, 0.02)
        for x in (-1.22, 1.12):
            for o in wheel(x, s * 0.70, rubber, olive, x):
                o.scale = (1.22, 1.35, 1.22)
                o.location.z = 0.39
        B("lamp", (-1.735, s * 0.46 - 0.085, 0.78), (-1.69, s * 0.46 + 0.085, 0.95), lamp, 0.03), B("rear lamp", (1.60, s * 0.60 - 0.05, 0.70), (1.635, s * 0.60 + 0.05, 0.76), red, 0.01)
        B("frame", (-0.60, s * 0.62 - 0.022, 1.0), (-0.555, s * 0.62 + 0.022, 1.46), olive, 0.008), B("roll", (0.42, s * 0.64 - 0.024, 0.85), (0.47, s * 0.64 + 0.024, 1.66), olive, 0.01)
        B("seat", (-0.10, s * 0.34 - 0.24, 0.72), (0.38, s * 0.34 + 0.24, 0.90), cloth, 0.05), B("back", (0.30, s * 0.34 - 0.24, 0.86), (0.42, s * 0.34 + 0.24, 1.36), cloth, 0.05)
    B("frame", (-0.60, -0.64, 1.43), (-0.555, 0.64, 1.47), olive, 0.008), B("frame", (-0.60, -0.64, 1.00), (-0.555, 0.64, 1.04), olive, 0.008), B("roll", (0.42, -0.66, 1.62), (0.47, 0.66, 1.67), olive, 0.01)
    B("bumper", (-1.86, -0.78, 0.46), (-1.76, 0.78, 0.60), olive, 0.02), B("bumper", (1.64, -0.72, 0.46), (1.72, 0.72, 0.58), olive, 0.02)
    for i in range(7):
        B("grille", (-1.715, -0.27 + i * 0.09 - 0.014, 0.68), (-1.70, -0.27 + i * 0.09 + 0.014, 0.94), black, 0.004)
    mesh("jeep.glass", [(-0.58, -0.60, 1.05), (-0.58, 0.60, 1.05), (-0.58, 0.60, 1.42), (-0.58, -0.60, 1.42)], [(0, 1, 2, 3)], pane(), False)
    for o in wheel(1.80, 0.0, rubber, olive, 0.3):                                                 # spare wheel behind
        o.rotation_euler, o.location = (0, 0, math.pi / 2), (1.78, 0.0, 0.98)
    B("crate", (0.95, -0.55, 0.86), (1.50, 0.10, 1.16), cloth, 0.03), B("can", (1.10, 0.25, 0.86), (1.42, 0.45, 1.30), olive, 0.03)
    hub = bpy.data.objects.new("jeep", None)
    bpy.context.collection.objects.link(hub)
    for o in set(bpy.data.objects) - before - {hub}:
        if o.parent is None:
            o.parent = hub
    return hub


def muzzle(name):
    """The flame in front of a barrel: a star of thin cones that glow."""
    m = simple("flame", (1.0, 0.55, 0.18), 1.0, light=60.0)
    v, f = [], []
    for i, (a, l, r) in enumerate(((0, 0.24, 0.020), (0.9, 0.13, 0.013), (-0.9, 0.13, 0.013), (0.55, 0.10, 0.012), (-0.55, 0.10, 0.012))):
        up = i > 2
        d = (0 if up else math.sin(a), -math.cos(a), math.sin(a) if up else 0)
        n = len(v)
        for q in range(8):
            w = 2 * math.pi * q / 8
            v.append((d[0] * 0.03 + r * math.cos(w), d[1] * 0.03, d[2] * 0.03 + r * math.sin(w)))
        v.append(tuple(x * l for x in d))
        f += [(n + q, n + (q + 1) % 8, n + 8) for q in range(8)]
    o = mesh("flame." + name, v, f, m)
    o.hide_render = True
    return o


def at_muzzle(i):
    """From the rifle to the end of its barrel, turned a little for every shot."""
    from mathutils import Matrix
    return Matrix.Translation((0, -0.605, 0.049)) @ Matrix.Rotation(i * 1.7, 4, "Y") @ Matrix.Scale(0.8 + 0.4 * ((i * 7) % 5) / 5, 4)
