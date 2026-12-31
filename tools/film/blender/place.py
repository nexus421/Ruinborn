"""Where the intro happens: the road through the fir forest, by night and by day. The road runs along x, the wreck stands beside it."""
import math
import os

import bpy
import numpy as np
from mathutils import Euler, Vector

import clothes as K
import people as P

MODELS = K.CACHE / "models"


def models(name, pick):
    """Objects of a Poly Haven model whose names pass [pick], out of sight, to be copied."""
    with bpy.data.libraries.load(str(MODELS / name / f"{name}.blend")) as (a, b):
        b.objects = [o for o in a.objects if pick(o)]
    out = []
    for o in b.objects:
        o.location = (0, 0, 0)
        out.append(o)
    return out


def put(model, at, turn=0.0, size=1.0, tilt=(0.0, 0.0)):
    o = bpy.data.objects.new(model.name, model.data)
    o.location, o.rotation_euler, o.scale = at, Euler((tilt[0], tilt[1], turn)), (size,) * 3
    o.cycles.use_motion_blur = False                                                # it stands still, ten thousands of them need not be checked for every picture
    bpy.context.collection.objects.link(o)
    return o


def surface(name, source, scale, tint=(1, 1, 1), rough=1.0, relief=0.02, wet=0.0, extra=None):
    """A ground with the pictures of [source], [scale] times per meter, without visible repeats: two layers turned against each other."""
    m, n = P.material(name)
    o = n("ShaderNodeTexCoord").outputs["Object"]
    def layer(kind, k, turn, color=False):
        t = n("ShaderNodeTexImage", Vector=n("ShaderNodeMapping", Vector=o, Scale=(k,) * 3, Rotation=(0, 0, turn)).outputs[0])
        t.image = K.picture(source, kind, color)
        return t.outputs[0]
    f = n.ramp(n("ShaderNodeTexNoise", Vector=o, Scale=0.7, Detail=3.0).outputs[0], (0.42, 0.0), (0.58, 1.0))
    both = lambda kind, color=False: n.mix(f, layer(kind, scale, 0.0, color), layer(kind, scale * 0.83, 2.1, color))
    c = n.mix(1.0, both("diffuse", True), tuple(tint), "MULTIPLY")
    big = n("ShaderNodeTexNoise", Vector=o, Scale=0.35, Detail=6.0).outputs[0]
    c = n.mix(0.5, c, n.ramp(big, (0.35, 0.55), (0.7, 1.15)), "MULTIPLY")
    r = n.math("MULTIPLY", both("rough"), rough)
    if wet:
        r = n.math("SUBTRACT", r, n.math("MULTIPLY", n.ramp(big, (0.45, 0.0), (0.62, 1.0)), wet), clamp=True)
    if extra:
        c, r = extra(n, o, c, r)
    b = n("ShaderNodeBump", Strength=1.0, Distance=relief, Height=both("displacement"))
    p = n("ShaderNodeBsdfPrincipled", Base_Color=c, Roughness=r, Normal=b.outputs[0], Specular_IOR_Level=0.4)
    n("ShaderNodeOutputMaterial", Surface=p.outputs[0])
    return m


def ground(size=70.0, road=(-6.2, 0.0), seed=1):
    """Forest floor with a road between two values of y. Returns the height of the ground at (x, y)."""
    from mathutils import noise
    def height(x, y):
        d = max(0.0, max(road[0] - y, y - road[1]) - 0.35)
        k = min(1.0, d / 3.0)
        return -0.03 + k * (0.10 + 0.55 * noise.noise(Vector((x * 0.10, y * 0.10, seed))) + 0.16 * noise.noise(Vector((x * 0.45, y * 0.45, seed + 5)))) - 0.10 * math.exp(-((d - 0.7) / 0.5) ** 2)
    n = 220
    xs = np.linspace(-1, 1, n)
    xs = np.sign(xs) * np.abs(xs) ** 1.7 * size                                     # finer in the middle
    v = [(x, y, height(x, y)) for x in xs for y in xs]
    f = [(i * n + j, (i + 1) * n + j, (i + 1) * n + j + 1, i * n + j + 1) for i in range(n - 1) for j in range(n - 1)]
    import wagon as W
    W.mesh("ground", v, f, surface("ground", "forrest_ground_01", 0.42, (0.50, 0.47, 0.42), relief=0.05))

    def lines(nn, o, c, r):
        s = nn("ShaderNodeSeparateXYZ", Vector=o)
        def band(y, w):
            return nn.math("LESS_THAN", nn.math("ABSOLUTE", nn.math("SUBTRACT", s.outputs[1], y)), w)
        dash = nn.math("LESS_THAN", nn.math("FRACT", nn.math("DIVIDE", s.outputs[0], 6.0)), 0.5)
        mark = nn.math("MAXIMUM", nn.math("MULTIPLY", band((road[0] + road[1]) / 2, 0.06), dash), nn.math("MAXIMUM", band(road[1] - 0.22, 0.055), band(road[0] + 0.22, 0.055)))
        worn = nn.ramp(nn("ShaderNodeTexNoise", Vector=o, Scale=9.0, Detail=8.0, Roughness=0.7).outputs[0], (0.40, 0.15), (0.60, 0.95))
        return nn.mix(nn.math("MULTIPLY", mark, worn), c, (0.42, 0.41, 0.37)), r
    W.mesh("road", [(-size, road[0], 0.0), (size, road[0], 0.0), (size, road[1], 0.0), (-size, road[1], 0.0)], [(0, 1, 2, 3)], surface("road", "asphalt_02", 0.36, (0.62, 0.62, 0.64), 0.9, 0.012, 0.35, lines), False)
    return height


def forest(height, rnd, free, near=9.0, far=60.0, count=320, big=True):
    """Firs, saplings and dead wood. [free](x, y): where nothing may stand."""
    fir = models("fir_tree_01", lambda o: "LOD1" in o or o.endswith("a_LOD0"))
    trees = [o for o in fir if o.name.endswith("LOD1") and o.dimensions.z > 5]
    young = [o for o in models("fir_sapling_medium", lambda o: o.endswith(("_a_LOD1", "_b_LOD1", "_c_LOD1")) and "twig" not in o) if o.dimensions.z > 3]
    taken = []
    for i in range(count * 6):
        if len(taken) >= count:
            break
        r, a = near + (far - near) * rnd.random() ** 0.75, rnd.uniform(0, 2 * math.pi)
        x, y = r * math.cos(a), r * math.sin(a)
        if free(x, y) or any((x - u) ** 2 + (y - v) ** 2 < 2.4 ** 2 for u, v in taken):
            continue
        taken.append((x, y))
        o = young[rnd.integers(len(young))] if rnd.random() < 0.45 and young else trees[rnd.integers(len(trees))]
        put(o, (x, y, height(x, y) - 0.08), rnd.uniform(0, 6.28), rnd.uniform(0.75, 1.25), (rnd.normal(0, 0.02), rnd.normal(0, 0.02)))
    return taken


def avenue(height, rnd, free, x0=-150.0, x1=150.0, count=900, road=(-6.2, 0.0)):
    """Firs on both sides of the whole road, close to it more of them."""
    fir = models("fir_tree_01", lambda o: "LOD1" in o)
    trees = [o for o in fir if o.dimensions.z > 5]
    young = [o for o in models("fir_sapling_medium", lambda o: o.endswith(("_a_LOD1", "_b_LOD1", "_c_LOD1")) and "twig" not in o) if o.dimensions.z > 3]
    taken = np.zeros((0, 2))
    for i in range(count * 8):
        if len(taken) >= count:
            break
        x, d = rnd.uniform(x0, x1), 2.3 + 40 * rnd.random() ** 1.7
        y = road[1] + d if rnd.random() < 0.5 else road[0] - d
        if free(x, y) or (len(taken) and np.hypot(taken[:, 0] - x, taken[:, 1] - y).min() < 2.3):
            continue
        taken = np.vstack((taken, (x, y)))
        o = young[rnd.integers(len(young))] if rnd.random() < (0.6 if d < 6 else 0.3) else trees[rnd.integers(len(trees))]
        put(o, (x, y, height(x, y) - 0.10), rnd.uniform(0, 6.28), rnd.uniform(0.75, 1.3), (rnd.normal(0, 0.02), rnd.normal(0, 0.02)))
    return trees


def verge(height, rnd, free, x0, x1, count, road=(-6.2, 0.0), wide=3.2):
    """Grass, ferns and twigs along the road."""
    blades = lambda o: "geometry_nodes" not in o and "LOD1" in o and any(k in o for k in ("_large", "_mid", "_tall", "_small"))
    grass = [o for o in models("grass_medium_01", blades) if o.type == "MESH"]
    rest = [o for n in ("fern_02", "dry_branches_medium_01") for o in models(n, lambda o: "geometry_nodes" not in o) if o.type == "MESH"]
    for i in range(count):
        d = 0.02 + wide * rnd.random() ** 1.5
        x, y = rnd.uniform(x0, x1), road[1] + d if rnd.random() < 0.5 else road[0] - d
        if free(x, y):
            continue
        o = rest[rnd.integers(len(rest))] if d > 0.6 and rnd.random() < 0.04 else grass[rnd.integers(len(grass))]
        put(o, (x, y, height(x, y) - 0.02), rnd.uniform(0, 6.28), rnd.uniform(0.9, 2.0), (rnd.normal(0, 0.08), rnd.normal(0, 0.08)))


def undergrowth(height, rnd, free, reach=9.0, grass=2600, middle=(0.0, 0.0)):
    # The files also hold a sphere that shows how the plants look on a surface.
    blades = lambda o: "geometry_nodes" not in o and "LOD0" in o and any(k in o for k in ("_large", "_mid", "_tall", "_small"))
    kinds = [(models("grass_medium_01", blades), grass, (1.0, 2.1)), (models("grass_medium_02", lambda o: "geometry_nodes" not in o and "LOD1" not in o and "LOD2" not in o), grass // 3, (1.0, 1.7)),
             (models("fern_02", lambda o: "geometry_nodes" not in o), 60, (0.5, 0.9)), (models("dry_branches_medium_01", lambda o: "geometry_nodes" not in o), 60, (0.7, 1.3))]
    for found, n, (a, b) in kinds:
        found = [o for o in found if o.type == "MESH"]
        for _ in range(n):
            r, w = reach * rnd.random() ** 0.6, rnd.uniform(0, 2 * math.pi)
            x, y = middle[0] + r * math.cos(w), middle[1] + r * math.sin(w)
            if not free(x, y):
                put(found[rnd.integers(len(found))], (x, y, height(x, y) - 0.02), rnd.uniform(0, 6.28), rnd.uniform(a, b), (rnd.normal(0, 0.08), rnd.normal(0, 0.08)))


def lamp(kind, at, to, power, color, size=0.05, angle=40.0, blend=0.6):
    l = bpy.data.lights.new("lamp", kind)
    l.energy, l.color = power, color
    if kind == "SPOT":
        l.spot_size, l.spot_blend, l.shadow_soft_size = math.radians(angle), blend, size
    elif kind == "SUN":
        l.angle = size
    elif kind == "POINT":
        l.shadow_soft_size = size
    else:
        l.size = size
    o = bpy.data.objects.new("lamp", l)
    o.location = at
    o.rotation_euler = (Vector(to) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o)
    return o


def sky(name, strength, turn=0.0, tint=(1, 1, 1), fog=0.0, fog_color=(1, 1, 1)):
    w = bpy.data.worlds.new("sky")
    bpy.context.scene.world = w
    w.use_nodes = True
    w.node_tree.nodes.clear()
    n = P.Nodes(w.node_tree)
    e = n("ShaderNodeTexEnvironment", Vector=n("ShaderNodeMapping", Vector=n("ShaderNodeTexCoord").outputs["Generated"], Rotation=(0, 0, turn)).outputs[0])
    e.image = bpy.data.images.load(str(K.CACHE / f"skies/{name}.hdr"), check_existing=True)
    c = n.mix(1.0, e.outputs[0], tuple(tint), "MULTIPLY")
    out = n("ShaderNodeOutputWorld", Surface=n("ShaderNodeBackground", Color=c, Strength=strength).outputs[0])
    if fog:
        v = n("ShaderNodeVolumeScatter", Color=(*fog_color, 1), Density=fog, Anisotropy=0.55)
        n.put(out, "Volume", v.outputs[0])

        def density(d):
            """Mist from now on. Without any the sky gets through again."""
            for l in list(out.inputs["Volume"].links):
                w.node_tree.links.remove(l)
            if d:
                v.inputs["Density"].default_value = d
                n.put(out, "Volume", v.outputs[0])
        return density


def bring(who, pose, at, turn=0.0):
    """A person from cast.py."""
    with bpy.data.libraries.load(str(K.CACHE / f"cast/{who}-{pose}.blend")) as (a, b):
        b.objects = a.objects
    for o in b.objects:
        bpy.context.collection.objects.link(o)
    r = next(o for o in b.objects if o.type == "ARMATURE")
    r.location.x += at[0]
    r.location.y += at[1]
    r.location.z += at[2]
    r.rotation_euler = (0, 0, math.radians(turn))
    r.hide_render = True
    return r


def camera(eye, to, lens=50.0, stop=2.8, focus=None, shift=0.0):
    c = bpy.data.cameras.new("camera")
    c.lens, c.sensor_fit, c.sensor_height, c.shift_y = lens, "VERTICAL", 36.0, shift
    o = bpy.data.objects.new("camera", c)
    o.location = eye
    o.rotation_euler = (Vector(to) - Vector(eye)).to_track_quat("-Z", "Y").to_euler()
    if stop:
        c.dof.use_dof, c.dof.aperture_fstop = True, stop
        c.dof.focus_distance = (Vector(focus or to) - Vector(eye)).length
    bpy.context.collection.objects.link(o)
    bpy.context.scene.camera = o
    return o


def device():
    """The graphics card if there is one Blender can compute with, otherwise the processor."""
    p = bpy.context.preferences.addons["cycles"].preferences
    for kind in ("OPTIX", "CUDA", "HIP", "ONEAPI", "METAL"):
        try:
            p.compute_device_type = kind
        except TypeError:
            continue
        p.refresh_devices()
        cards = [d for d in p.devices if d.type == kind]
        if cards:
            for d in p.devices:
                d.use = d.type == kind
            if hasattr(p, "use_hiprt"):
                p.use_hiprt = os.environ.get("FILM_HIPRT", "1") == "1"
            return "GPU"
    return "CPU"


def render(path, size=(720, 1440), samples=128, threshold=0.02, exposure=0.0, look="AgX - Medium High Contrast", denoise=True, blur=False):
    s = bpy.context.scene
    s.render.engine = "CYCLES"
    s.cycles.device = os.environ.get("FILM_DEVICE") or device()
    s.render.resolution_x, s.render.resolution_y = size
    s.cycles.samples, s.cycles.adaptive_threshold, s.cycles.use_adaptive_sampling = samples, threshold, True
    s.cycles.max_bounces, s.cycles.transparent_max_bounces, s.cycles.volume_bounces = 6, 24, 0
    s.cycles.sample_clamp_indirect = 4.0
    s.cycles.use_light_tree = True
    if s.world:
        s.world.cycles.sampling_method, s.world.cycles.sample_map_resolution = "MANUAL", 1024
    s.render.use_motion_blur, s.render.motion_blur_shutter, s.render.motion_blur_position = blur, 1.0, "START"        # the keys 0 and 1 are the open shutter
    s.cycles.use_denoising = denoise
    if denoise:
        s.cycles.denoiser, s.cycles.denoising_input_passes, s.cycles.denoising_prefilter = "OPENIMAGEDENOISE", "RGB_ALBEDO_NORMAL", "ACCURATE"
    s.view_settings.view_transform, s.view_settings.look, s.view_settings.exposure = "AgX", look, exposure
    s.render.use_persistent_data = True
    s.render.filepath = str(path)
    bpy.ops.render.render(write_still=True)


def luggage(car, rnd):
    """Suitcases on the roof rack, held by straps."""
    from mathutils import Matrix
    parts = [o for o in models("vintage_suitcase", lambda n: True) if o.type == "MESH"]
    sets = sorted({o.name.rsplit("_", 1)[0] for o in parts})
    import wagon as W
    strap = W.simple("strap", (0.030, 0.026, 0.020), 0.8)
    for i, (x, y, turn, up) in enumerate(((0.28, -0.24, 0.04, 0), (0.95, -0.22, -0.03, 0), (0.30, 0.27, 0.0, 0), (1.42, 0.20, 1.55, 0), (0.86, 0.26, 0.05, 0), (0.62, -0.05, 0.09, 1))):
        group = [o for o in parts if o.name.startswith(sets[i % len(sets)])]
        low = min((o.matrix_basis @ Vector(c)).y for o in group for c in o.bound_box)
        for o in group:
            q = bpy.data.objects.new(o.name, o.data)
            # Lying flat: what was its front looks up.
            q.matrix_basis = Matrix.Translation((x, y, 1.535 + up * 0.215 - low)) @ Matrix.Rotation(turn, 4, "Z") @ Matrix.Rotation(math.pi / 2, 4, "X") @ o.matrix_basis
            bpy.context.collection.objects.link(q)
            q.parent = car
    for x in (0.18, 1.02):
        for s in (-1, 1):
            b = W.box("strap", (x - 0.016, s * 0.565 - 0.003, 1.50), (x + 0.016, s * 0.565 + 0.003, 1.72), strap, 0.001)
            b.parent = car
