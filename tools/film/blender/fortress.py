"""
The fortress of level 50 from the game as a place one can film: its triangles come from export.py, surfaces, trees and lamps are made here.
The gate stands at the origin, the road leads from it to the viewer (-y), the yard lies behind it (+y). In meters outside, the mesh itself keeps the units of
the game (5 cm), so that the sizes of bricks and boards are those of the sprites.
"""
import math

import bpy
import numpy as np
from mathutils import Matrix, Vector

import clothes as K
import people as P
import place as O

UNIT = 0.05
LAMPS = ("fort.glow", "fort.lit", "car.bulb", "car.lamp", "car.red", "jeep.lamp", "jeep.red", "flame")


# ---------------------------------------------------------------- Surfaces
class Wall(P.Nodes):
    """Nodes with what every surface needs: place, texture axes, color and seed of the piece."""

    def __init__(self, tree):
        super().__init__(tree)
        a = lambda name: self("ShaderNodeAttribute", dict(attribute_name=name))
        self.p = self("ShaderNodeTexCoord").outputs["Object"]
        self.x, self.y, self.z = self("ShaderNodeSeparateXYZ", Vector=self.p).outputs[:3]
        s = self("ShaderNodeSeparateXYZ", Vector=self("ShaderNodeUVMap", dict(uv_map="uv")).outputs[0])
        self.u, self.v = s.outputs[0], s.outputs[1]
        self.color, self.seed, self.w, self.h = a("col").outputs["Color"], a("seed").outputs["Fac"], a("wide").outputs["Fac"], a("high").outputs["Fac"]
        self.level = self.math("ABSOLUTE", self("ShaderNodeSeparateXYZ", Vector=self("ShaderNodeNewGeometry").outputs["True Normal"]).outputs[2])
        self.upright = self.math("LESS_THAN", self.level, 0.55)
        self.q = self.math("FRACT", self.seed)

    def xyz(self, a, b, c=0.0):
        return self("ShaderNodeCombineXYZ", X=a, Y=b, Z=c).outputs[0]

    def fbm(self, vector, scale=1.0, detail=4.0, rough=0.55):
        return self("ShaderNodeTexNoise", Vector=vector, Scale=scale, Detail=detail, Roughness=rough).outputs[0]

    def face(self, fu, fv, detail=4.0, shift=30.0):
        """Noise that lies on the surface, [fu] and [fv] per unit."""
        m = self.math
        return self.fbm(self.xyz(m("MULTIPLY", self.u, fu), m("MULTIPLY", self.v, fv), m("MULTIPLY", self.q, shift)), 1.0, detail)

    def step(self, v, a, b):
        return self.ramp(v, (a, 0.0), (b, 1.0)) if a < b else self.ramp(v, (b, 1.0), (a, 0.0))

    def times(self, c, k):
        """A color times a number."""
        return self.mix(1.0, c, self("ShaderNodeCombineColor", Red=k, Green=k, Blue=k).outputs[0], "MULTIPLY")

    def lin(self, a, *pairs):
        """a + b * c + ..."""
        for b, c in pairs:
            a = self.math("MULTIPLY_ADD", b, c, a)
        return a

    def cell(self, a, b):
        return self("ShaderNodeTexWhiteNoise", dict(noise_dimensions="3D"), Vector=self.xyz(a, b, self.seed)).outputs[0]

    def edge(self, a, w):
        """Distance to the next line when lines run every [w] units."""
        m = self.math
        d = m("DIVIDE", a, w)
        return m("MULTIPLY", m("ABSOLUTE", m("SUBTRACT", d, m("ROUND", d))), w)

    def grime(self, c, much, rust=False):
        m = self.math
        s = self.step(self.fbm(self.xyz(m("MULTIPLY", self.u, 0.42), m("MULTIPLY", self.v, 0.045), m("MULTIPLY", m("ADD", self.x, self.y), 0.01)), 1.0, 4), 0.47, 0.72)
        c = self.mix(m("MULTIPLY", m("MULTIPLY", s, self.upright), 0.45 * much), c, (0.040, 0.036, 0.030))
        if rust:
            r = self.step(self.fbm(self.xyz(m("MULTIPLY", self.u, 0.6), m("MULTIPLY", self.v, 0.05), 4.0), 1.0, 4), 0.56, 0.74)
            c = self.mix(m("MULTIPLY", m("MULTIPLY", r, self.upright), 0.60 * much), c, (0.100, 0.040, 0.018))
        low = m("MULTIPLY", m("EXPONENT", m("DIVIDE", m("MAXIMUM", m("SUBTRACT", self.z, 2.0), 0.0), -4.5)), self.lin(0.3, (self.fbm(self.p, 0.35, 4), 1.0)))
        c = self.mix(m("MULTIPLY", low, 0.8 * much, clamp=True), c, (0.100, 0.080, 0.056))
        return self.times(c, self.lin(0.80, (self.fbm(self.p, 0.055, 4), 0.40)))

    def moss(self, c, much, scale=0.10, a=0.52, b=0.76):
        return self.mix(self.math("MULTIPLY", self.step(self.fbm(self.p, scale, 6), a, b), much), c, (0.052, 0.062, 0.024))


def _plain(rough=0.85, metal=0.0, spec=0.35, grime=0.6, rust=False, tone=(0.55, 0.45, 0.45), fine=1.6, relief=0.003):
    def make(n):
        a, b = n.face(0.45, 0.45, 6), n.face(0.06, 0.06, 5)
        c = n.times(n.color, n.lin(tone[0], (a, tone[1]), (b, tone[2])))
        return n.grime(c, grime, rust), n.lin(rough - 0.12, (a, 0.24)), n.fbm(n.p, fine, 5), relief, metal, spec
    return make


def _concrete(n):
    m = n.math
    a, b = n.face(0.5, 0.5, 8), n.face(0.06, 0.06, 5)
    c = n.times(n.color, n.lin(0.42, (a, 0.55), (b, 0.60)))
    crack = n("ShaderNodeTexVoronoi", dict(feature="DISTANCE_TO_EDGE"), Vector=n("ShaderNodeVectorMath", dict(operation="ADD"), **{"0": n.p, "1": n("ShaderNodeTexNoise", Vector=n.p, Scale=0.12, Detail=6.0).outputs[1]}).outputs[0], Scale=0.045).outputs[0]
    c = n.mix(m("MULTIPLY", n.step(crack, 0.014, 0.003), n.step(n.fbm(n.p, 0.03, 2), 0.48, 0.55)), c, (0.045, 0.040, 0.034))
    seam = m("MINIMUM", n.edge(n.v, 11.0), n.edge(n.u, 17.0))                                # traces of the boards
    line = m("MULTIPLY", n.step(seam, 0.34, 0.12), n.upright)
    c = n.times(c, m("SUBTRACT", 1.0, m("MULTIPLY", line, 0.32)))
    hole = m("MULTIPLY", m("LESS_THAN", n("ShaderNodeVectorMath", dict(operation="LENGTH"), **{"0": n.xyz(n.edge(m("ADD", n.u, 4.2), 8.5), n.edge(m("ADD", n.v, 5.5), 11.0))}).outputs["Value"], 0.42), n.upright)      # anchor holes
    c = n.mix(hole, c, (0.025, 0.023, 0.021))
    c = n.mix(m("MULTIPLY", n.step(n.level, 0.6, 0.9), n.step(n.fbm(n.p, 0.10, 6), 0.50, 0.72)), c, (0.055, 0.062, 0.030))
    h = m("SUBTRACT", n.lin(0.0, (n.fbm(n.p, 0.9, 8, 0.65), 0.5)), m("MAXIMUM", m("MULTIPLY", line, 0.7), m("MULTIPLY", hole, 1.5)))
    return n.grime(c, 1.0), n.lin(0.75, (a, 0.25)), h, 0.010, 0.0, 0.35


def _masonry(n):
    m = n.math
    w, h = n.lin(0.0, (m("LESS_THAN", n.w, 0.5), 9.0), (m("GREATER_THAN", n.w, 0.5), n.w)), n.lin(0.0, (m("LESS_THAN", n.h, 0.5), 4.0), (m("GREATER_THAN", n.h, 0.5), n.h))
    warp = n("ShaderNodeVectorMath", dict(operation="ADD"), **{"0": n.xyz(n.u, n.v), "1": n("ShaderNodeVectorMath", dict(operation="SCALE"), **{"0": n("ShaderNodeTexNoise", Vector=n.xyz(n.u, n.v, n.seed), Scale=0.6, Detail=4.0).outputs[1], "Scale": 0.7}).outputs[0]}).outputs[0]
    b = n("ShaderNodeTexBrick", dict(offset=0.5, squash=1.0), Vector=warp, Color1=(0.0, 0.0, 0.0, 1), Color2=(1.0, 1.0, 1.0, 1), Mortar=(0.5, 0.5, 0.5, 1), Scale=1.0, Mortar_Size=0.30, Mortar_Smooth=0.35, Brick_Width=w, Row_Height=h)
    a = n.face(0.55, 0.55, 7)
    stone = n.times(n.color, n.lin(0.36, (n("ShaderNodeSeparateColor", Color=b.outputs[0]).outputs[0], 0.50), (a, 0.62)))
    c = n.mix(b.outputs["Fac"], stone, n.times(n.color, 0.52))
    c = n.moss(c, 0.55, 0.085, 0.54, 0.74)
    h_ = m("SUBTRACT", n.lin(0.0, (n.fbm(n.p, 0.8, 7, 0.62), 0.6)), m("MULTIPLY", b.outputs["Fac"], 1.0))
    return n.grime(c, 0.9), 0.88, h_, 0.018, 0.0, 0.3


def _wood(n):
    m = n.math
    w = n.lin(0.0, (m("LESS_THAN", n.w, 0.5), 3.6), (m("GREATER_THAN", n.w, 0.5), n.w))
    single = m("LESS_THAN", n.w, -0.5)
    row = m("FLOOR", m("DIVIDE", n.v, w))
    one = n.cell(row, 2.0)
    grain = n.fbm(n.xyz(m("MULTIPLY_ADD", n.u, 0.11, m("MULTIPLY", one, 40.0)), m("MULTIPLY", n.v, 2.1), m("MULTIPLY", one, 9.0)), 1.0, 7, 0.62)
    c = n.times(n.color, m("MULTIPLY", n.lin(0.28, (grain, 1.05)), n.lin(0.72, (one, 0.48))))
    c = n.mix(m("MULTIPLY", n.step(n.fbm(n.p, 0.07, 4), 0.42, 0.70), 0.45), c, n.times((0.20, 0.188, 0.170), n.lin(0.5, (grain, 0.9))))          # gray from the weather
    gap = m("MULTIPLY", n.step(n.edge(n.v, w), 0.32, 0.06), m("SUBTRACT", 1.0, single))
    cut = m("MULTIPLY", m("LESS_THAN", n.edge(m("MULTIPLY_ADD", one, 190.0, n.u), 38.0), 0.16), m("SUBTRACT", 1.0, single))
    joint = m("MAXIMUM", gap, cut)
    c = n.mix(m("MULTIPLY", joint, 0.85), c, (0.014, 0.011, 0.009))
    return n.grime(c, 0.7), 0.82, m("SUBTRACT", m("MULTIPLY", grain, 0.35), m("MULTIPLY", joint, 1.2)), 0.012, 0.0, 0.25


def _metal(n):
    m = n.math
    a, b = n.face(0.4, 0.4, 5), n.face(0.05, 0.9, 5)
    rust = n.step(n.fbm(n("ShaderNodeVectorMath", dict(operation="ADD"), **{"0": n.p, "1": n.xyz(m("MULTIPLY", n.q, 91.0), 3.0, 7.0)}).outputs[0], 0.15, 8, 0.62), 0.56, 0.68)
    c = n.mix(m("MULTIPLY", rust, 0.75), n.times(n.color, n.lin(0.45, (a, 0.5), (b, 0.4))), n.mix(a, (0.055, 0.024, 0.012), (0.160, 0.070, 0.030)))
    return n.grime(c, 0.6), m("MAXIMUM", n.lin(0.30, (a, 0.25)), m("MULTIPLY", rust, 0.85)), n.fbm(n.p, 0.8, 6), 0.004, m("MULTIPLY", m("SUBTRACT", 1.0, rust), 0.65), 0.5


def _paint(n):
    m = n.math
    a = n.face(0.35, 0.35, 5)
    far = n("ShaderNodeVectorMath", dict(operation="ADD"), **{"0": n.p, "1": n.xyz(m("MULTIPLY", n.q, 91.0), 5.0, 2.0)}).outputs[0]
    chip = n.step(n.lin(0.0, (n.fbm(far, 0.16, 6), 0.72), (n.fbm(far, 0.8, 5), 0.32)), 0.590, 0.615)
    c = n.mix(chip, n.times(n.color, n.lin(0.62, (a, 0.55))), n.mix(n.fbm(n.p, 0.6, 5), (0.045, 0.020, 0.012), (0.150, 0.068, 0.030)))
    return n.grime(c, 0.8, True), m("ADD", 0.42, m("MULTIPLY", chip, 0.45)), m("MULTIPLY", chip, -1.0), 0.004, 0.0, 0.45


def _sheet(n):
    m = n.math
    w = n.lin(0.0, (m("LESS_THAN", n.w, 0.5), 3.2), (m("GREATER_THAN", n.w, 0.5), n.w))
    wave = n.lin(0.5, (m("SINE", m("MULTIPLY", m("DIVIDE", n.u, w), 2 * math.pi)), 0.5))
    one = n.cell(m("FLOOR", m("DIVIDE", n.u, 22.0)), 4.0)
    a, b = n.fbm(n.p, 0.09, 6), n.fbm(n.p, 0.42, 5)
    rust = n.step(n.lin(0.0, (a, 0.60), (b, 0.26), (n.face(0.5, 0.05, 4), 0.18), (one, 0.05)), 0.50, 0.63)
    c = n.mix(m("MULTIPLY", rust, 0.9), n.times(n.color, m("MULTIPLY", n.lin(0.55, (b, 0.6)), n.lin(0.82, (one, 0.34)))), n.mix(b, (0.060, 0.027, 0.014), (0.200, 0.090, 0.040)))
    c = n.times(c, n.lin(0.62, (wave, 0.42)))
    seam = m("LESS_THAN", n.edge(n.u, 22.0), 0.25)
    return n.grime(n.mix(m("MULTIPLY", seam, 0.6), c, (0.02, 0.017, 0.015)), 0.6, True), m("MAXIMUM", 0.38, m("MULTIPLY", rust, 0.85)), wave, 0.022, m("MULTIPLY", m("SUBTRACT", 1.0, rust), 0.5), 0.45


def _tiles(n):
    m = n.math
    w, h = n.lin(0.0, (m("LESS_THAN", n.w, 0.5), 3.4), (m("GREATER_THAN", n.w, 0.5), n.w)), n.lin(0.0, (m("LESS_THAN", n.h, 0.5), 3.6), (m("GREATER_THAN", n.h, 0.5), n.h))
    row = m("DIVIDE", n.v, h)
    r, f = m("FLOOR", row), m("FRACT", row)
    x = m("ADD", m("DIVIDE", n.u, w), m("MULTIPLY", m("FLOORED_MODULO", r, 2.0), 0.5))
    one, fx = n.cell(m("FLOOR", x), r), m("FRACT", x)
    c = n.times(n.color, n.lin(0.40, (one, 0.62), (n.face(0.9, 0.4, 5), 0.42)))
    lip = m("MULTIPLY", n.step(f, 0.0, 0.16), n.step(m("MINIMUM", fx, m("SUBTRACT", 1.0, fx)), 0.0, 0.07))
    c = n.moss(n.times(c, n.lin(0.25, (lip, 0.75))), 0.6, 0.075, 0.54, 0.72)
    return c, 0.70, n.lin(m("MULTIPLY", f, -1.0), (m("SINE", m("MULTIPLY", fx, math.pi)), 0.6), (lip, 0.5)), 0.030, 0.0, 0.4


def _roofing(n):
    m = n.math
    a, b = n.face(1.1, 1.1, 6), n.face(0.045, 0.045, 5)
    c = n.times(n.color, n.lin(0.36, (a, 0.55), (b, 0.60)))
    seam = n.step(n.edge(n.u, 16.0), 0.36, 0.15)
    pool = n.step(n.fbm(n.p, 0.045, 5), 0.50, 0.66)
    c = n.moss(n.times(c, m("SUBTRACT", 1.0, m("MAXIMUM", m("MULTIPLY", seam, 0.4), m("MULTIPLY", pool, 0.35)))), 0.45, 0.09, 0.55, 0.78)
    return c, m("SUBTRACT", 0.90, m("MULTIPLY", pool, 0.62)), m("ADD", m("MULTIPLY", a, 0.4), seam), 0.006, 0.0, 0.4


def _panel(n):
    m = n.math
    w, h = n.lin(0.0, (m("LESS_THAN", n.w, 0.5), 14.0), (m("GREATER_THAN", n.w, 0.5), n.w)), n.lin(0.0, (m("LESS_THAN", n.h, 0.5), 10.0), (m("GREATER_THAN", n.h, 0.5), n.h))
    a = n.face(0.3, 0.3, 6)
    one = n.cell(m("ROUND", m("DIVIDE", n.u, w)), m("ROUND", m("DIVIDE", n.v, h)))
    seam = n.step(m("MINIMUM", n.edge(n.u, w), n.edge(n.v, h)), 0.26, 0.10)
    c = n.times(n.color, n.lin(0.62, (a, 0.42), (one, 0.14)))
    c = n.times(c, m("SUBTRACT", 1.0, m("MULTIPLY", seam, 0.55)))
    return n.grime(c, 0.75, True), n.lin(0.34, (a, 0.30)), m("SUBTRACT", m("MULTIPLY", a, 0.12), seam), 0.008, 0.0, 0.45


def _cloth(n):
    a = n.fbm(n.p, 0.30, 5)
    c = n.times(n.color, n.lin(0.62, (n.face(0.05, 0.05, 4), 0.35), (n.fbm(n.p, 3.0, 3), 0.22)))
    return n.grime(c, 0.5), 0.95, a, 0.09, 0.0, 0.2


def _dirt(n):
    m = n.math
    near = n.fbm(n.p, 0.10, 6)
    c = n.times(n.color, n.lin(0.22, (n.fbm(n.p, 0.5, 8, 0.65), 0.62), (near, 0.62)))
    c = n.mix(m("MULTIPLY", n.step(n.fbm(n.p, 0.035, 6), 0.48, 0.64), 0.55), c, (0.070, 0.074, 0.030))                         # patches of low grass
    return c, 0.95, n.lin(0.0, (n.fbm(n.p, 0.5, 8, 0.65), 1.0), (n("ShaderNodeTexVoronoi", Vector=n.p, Scale=0.9).outputs[0], -0.25)), 0.050, 0.0, 0.2


def _tarmac(n):
    m = n.math
    a, g = n("ShaderNodeTexVoronoi", Vector=n.p, Scale=2.6).outputs[0], n.fbm(n.p, 0.045, 6)
    c = n.times(n.color, n.lin(0.40, (a, 0.35), (g, 0.62)))
    crack = n("ShaderNodeTexVoronoi", dict(feature="DISTANCE_TO_EDGE"), Vector=n("ShaderNodeVectorMath", dict(operation="ADD"), **{"0": n("ShaderNodeVectorMath", dict(operation="SCALE"), **{"0": n.p, "Scale": 0.016}).outputs[0], "1": n("ShaderNodeTexNoise", Vector=n.p, Scale=0.05, Detail=7.0).outputs[1]}).outputs[0], Scale=1.0).outputs[0]
    k = n.step(crack, 0.012, 0.003)
    wet = n.step(n.fbm(n.p, 0.03, 5), 0.52, 0.66)
    c = n.times(c, m("SUBTRACT", 1.0, m("MAXIMUM", m("MULTIPLY", k, 0.7), m("MULTIPLY", wet, 0.35))))
    dust = n.step(n.fbm(n.p, 0.06, 6), 0.54, 0.72)
    return n.mix(m("MULTIPLY", dust, 0.4), c, (0.115, 0.098, 0.072)), m("SUBTRACT", 0.88, m("MULTIPLY", wet, 0.45)), m("SUBTRACT", m("MULTIPLY", a, 0.5), k), 0.008, 0.0, 0.4


def _bark(n):
    a = n.fbm(n.xyz(n.x, n.y, n.math("MULTIPLY", n.z, 0.22)), 1.1, 7, 0.65)
    return n.times(n.color, n.lin(0.10, (a, 1.4))), 0.9, a, 0.06, 0.0, 0.2


def _logend(n):
    r = n("ShaderNodeVectorMath", dict(operation="LENGTH"), **{"0": n.xyz(n.u, n.v)}).outputs["Value"]
    ring = n.lin(0.5, (n.math("SINE", n.math("MULTIPLY_ADD", r, 6.0, n.math("MULTIPLY", n.fbm(n.p, 0.5, 4), 7.0))), 0.5))
    return n.grime(n.times(n.color, n.lin(0.45, (ring, 0.4), (n.fbm(n.p, 0.8, 5), 0.4))), 0.5), 0.8, ring, 0.006, 0.0, 0.2


MAKE = dict(concrete=_concrete, masonry=_masonry, wood=_wood, metal=_metal, paint=_paint, sheet=_sheet, tiles=_tiles, roofing=_roofing, panel=_panel, cloth=_cloth, dirt=_dirt, tarmac=_tarmac, pavement=_concrete, bark=_bark, logend=_logend,
            plaster=_plain(0.90, grime=1.0, relief=0.008), polish=_plain(0.32, 0.6, 0.5, 0.4), sand=_plain(0.95, relief=0.02), rock=_plain(0.9, relief=0.05, fine=0.4), rubber=_plain(0.8), cracked=_tarmac)


def _window(n, lit, door=False):
    """Window with frame and bars, [lit]: somebody is at home. The size of the opening comes with the surface."""
    m = n.math
    rim = m("MINIMUM", m("MINIMUM", n.u, m("SUBTRACT", n.w, n.u)), m("MINIMUM", n.v, m("SUBTRACT", n.h, n.v)))
    size = m("MULTIPLY", n.w, 0.09)
    bar = m("LESS_THAN", m("MINIMUM", m("ABSOLUTE", m("SUBTRACT", n.u, m("MULTIPLY", n.w, 0.5))), m("ABSOLUTE", m("SUBTRACT", n.v, m("MULTIPLY", n.h, 0.62)))), 0.28)
    frame = m("MAXIMUM", m("LESS_THAN", rim, size), bar)
    grain = n.face(0.4, 3.0, 5)
    if door:
        board = n.step(n.edge(n.u, m("MAXIMUM", 1.6, m("DIVIDE", n.w, 6.0))), 0.22, 0.05)
        iron = m("LESS_THAN", m("ABSOLUTE", m("SUBTRACT", m("ABSOLUTE", m("SUBTRACT", n.v, m("MULTIPLY", n.h, 0.5))), m("MULTIPLY", n.h, 0.28))), 0.5)
        c = n.times(n.color, m("MULTIPLY", n.lin(0.4, (grain, 0.9)), m("SUBTRACT", 1.0, m("MULTIPLY", board, 0.8))))
        return n("ShaderNodeBsdfPrincipled", Base_Color=n.mix(iron, c, (0.03, 0.028, 0.026)), Roughness=0.7).outputs[0]
    wood = n("ShaderNodeBsdfPrincipled", Base_Color=n.times(n.mix(m("GREATER_THAN", n.cell(1.0, 1.0), 0.5), (0.34, 0.31, 0.26), (0.075, 0.075, 0.08)), n.lin(0.55, (grain, 0.7))), Roughness=0.6).outputs[0]
    if lit:                                                                     # curtains at the sides, brighter near the lamp in the room, a thing on the sill
        gx, gy = m("DIVIDE", n.u, n.w), m("DIVIDE", n.v, n.h)
        side = m("ABSOLUTE", m("SUBTRACT", gx, 0.5))
        fold = n.lin(0.65, (m("SINE", m("MULTIPLY", n.u, 7.0)), 0.18))
        e = m("MULTIPLY", n.lin(0.45, (n.fbm(n.xyz(n.u, n.v, n.seed), 0.25, 3), 0.7), (gy, 0.35)), n.lin(1.0, (m("GREATER_THAN", side, 0.30), m("SUBTRACT", m("MULTIPLY", fold, 0.62), 1.0))))
        thing = m("LESS_THAN", n.v, n.lin(0.0, (n.fbm(n.xyz(n.u, 0.0, m("MULTIPLY", n.q, 90.0)), 0.55, 1), m("MULTIPLY", n.h, 0.55))))
        e = m("MULTIPLY", e, m("SUBTRACT", 1.0, m("MULTIPLY", thing, 0.8)))
        room = n("ShaderNodeEmission", Color=n.mix(0.45, n.color, (1.0, 0.56, 0.22)), Strength=m("MULTIPLY", e, 3.4)).outputs[0]
    else:
        room = n("ShaderNodeBsdfDiffuse", Color=(0.010, 0.011, 0.012, 1)).outputs[0]
    pane = n("ShaderNodeMixShader", Fac=m("MULTIPLY", n("ShaderNodeFresnel", IOR=1.5).outputs[0], 1.8, clamp=True))
    n.put(pane, "1", room)
    n.put(pane, "2", n("ShaderNodeBsdfGlossy", Roughness=0.04).outputs[0])
    out = n("ShaderNodeMixShader", Fac=frame)
    n.put(out, "1", pane.outputs[0])
    n.put(out, "2", wood)
    return out.outputs[0]


def material(kind):
    m = bpy.data.materials.new("fort." + kind)
    m.use_nodes = True
    m.node_tree.nodes.clear()
    n = Wall(m.node_tree)
    if kind in ("lit", "window", "hole", "door"):
        s = _window(n, kind == "lit", kind == "door")
    elif kind == "glow":
        s = n("ShaderNodeEmission", Color=n.color, Strength=4.0).outputs[0]
    elif kind == "glass":                                                                              # greenhouses and roofs, dark with the sky in them
        grid = n.step(n.math("MINIMUM", n.edge(n.u, n.math("MAXIMUM", n.w, 3.0)), n.edge(n.v, n.math("MULTIPLY", n.math("MAXIMUM", n.w, 3.0), 1.5))), 0.30, 0.14)
        k = n("ShaderNodeMixShader", Fac=grid)
        n.put(k, "1", n("ShaderNodeBsdfPrincipled", Base_Color=n.times(n.color, 0.16), Roughness=0.07, Specular_IOR_Level=0.7).outputs[0])
        n.put(k, "2", n("ShaderNodeBsdfPrincipled", Base_Color=(0.36, 0.37, 0.37, 1), Roughness=0.55).outputs[0])
        s = k.outputs[0]
    else:
        c, r, h, depth, metal, spec = MAKE.get(kind, _plain())(n)
        b = n("ShaderNodeBump", Strength=0.85, Distance=depth, Height=h)
        s = n("ShaderNodeBsdfPrincipled", Base_Color=c, Roughness=r, Metallic=metal, Specular_IOR_Level=spec, Normal=b.outputs[0]).outputs[0]
    n("ShaderNodeOutputMaterial", Surface=s)
    return m


# ---------------------------------------------------------------- What stands there
def build(name, rows, kinds, made):
    """One object per material, all below an empty."""
    hub = bpy.data.objects.new(name, None)
    bpy.context.collection.objects.link(hub)
    # The corners must run around the side one sees. For the old renderer that did not matter.
    rows = rows.copy()
    c, nn = rows[:, :9].reshape(-1, 3, 3), rows[:, 9:18].reshape(-1, 3, 3)
    back = (np.cross(c[:, 1] - c[:, 0], c[:, 2] - c[:, 0]) * nn.sum(1)).sum(1) < 0
    for first, wide in ((3, 3), (12, 3), (20, 2)):
        a, b = rows[back, first:first + wide].copy(), rows[back, first + wide:first + 2 * wide].copy()
        rows[back, first:first + wide], rows[back, first + wide:first + 2 * wide] = b, a
    kind = rows[:, 27].astype(int)
    # Pieces of the ground lie in each other: every one a few millimeters higher than the next, otherwise they shade each other.
    level = (np.abs(rows[:, 17]) > 0.95) & (rows[:, [2, 5, 8]].max(1) < 0.12) & (rows[:, [2, 5, 8]].min(1) > -1.6)
    rows[np.ix_(level, [2, 5, 8])] += ((np.abs(rows[level, 28]) * 7.13) % 1 * 0.10 + 0.12 * (kind[level] == kinds.index("tarmac"))
                                                + 0.32 * ~np.isin(kind[level], [kinds.index(k) for k in ("tarmac", "dirt", "concrete", "pavement")]))[:, None]      # the lines on the road
    for k in np.unique(kind):
        mat = kinds[k]
        sets_ = [(mat, kind == k)] if mat != "glow" else [("glow", (kind == k) & (rows[:, 29] <= 0)), ("lit", (kind == k) & (rows[:, 29] > 0))]
        for what, pick in sets_:
            t = rows[pick]
            if not len(t):
                continue
            n = len(t)
            m = bpy.data.meshes.new(f"{name}.{what}")
            m.vertices.add(3 * n), m.loops.add(3 * n), m.polygons.add(n)
            m.vertices.foreach_set("co", t[:, :9].astype(np.float32).ravel())
            m.loops.foreach_set("vertex_index", np.arange(3 * n, dtype=np.int32))
            m.polygons.foreach_set("loop_start", np.arange(0, 3 * n, 3, dtype=np.int32))
            m.polygons.foreach_set("use_smooth", np.ones(n, bool))
            uv = m.uv_layers.new(name="uv")
            uv.data.foreach_set("uv", t[:, 18:24].astype(np.float32).ravel())
            c = m.attributes.new("col", "FLOAT_COLOR", "CORNER")
            c.data.foreach_set("color", np.repeat(np.c_[t[:, 24:27], np.ones(n)], 3, 0).astype(np.float32).ravel())
            for key, col in (("seed", 28), ("wide", 29), ("high", 30)):
                a = m.attributes.new(key, "FLOAT", "FACE")
                a.data.foreach_set("value", t[:, col].astype(np.float32))
            m.update(calc_edges=True)
            m.validate()
            if len(m.loops) == 3 * n:
                nn = t[:, 9:18].reshape(-1, 3)
                m.normals_split_custom_set((nn / np.maximum(np.linalg.norm(nn, axis=1, keepdims=True), 1e-9)).tolist())
            if what not in made:
                made[what] = material(what)
            m.materials.append(made[what])
            o = bpy.data.objects.new(m.name, m)
            bpy.context.collection.objects.link(o)
            o.parent = hub
    return hub


class Fortress:
    def __init__(self, seed=5, trees=True):
        d = np.load(K.CACHE / "fortress.npz")
        kinds = [str(k) for k in d["materials"]]
        made = {}
        self.gate = np.array([*d["gate"], 0.0])
        # Half a turn, so that the road comes towards -y.
        self.M = Matrix.Scale(UNIT, 4) @ Matrix.Rotation(math.pi, 4, "Z") @ Matrix.Translation(-Vector(self.gate))
        rows = d["base"]
        far = np.hypot(rows[:, 0] - 9.5 * d["tile"], rows[:, 1] - 9.0 * d["tile"]) > 2250
        self.base = build("fortress", rows[~far], kinds, made)
        self.base.matrix_world = self.M
        self.mountains(rows[far])
        self.wings = [build("left", d["left"], kinds, made), build("right", d["right"], kinds, made)]
        self.half = float(d["half"])
        self.open(1.0)
        self.guards = [(*self.at(g[:3]), g[3]) for g in d["guards"]]
        self.smoke = [self.at(p) for p in d["smoke"]]
        rnd = np.random.default_rng(seed)
        if trees:
            self.plant(d["things"], [str(k) for k in d["kinds"]], rnd)
        self.lamps(d)

    def mountains(self, rows):
        """The hills on the horizon: one smooth piece with gullies and rocks instead of single triangles."""
        import wagon as W
        p = np.array([self.at(v) for v in rows[:, :9].reshape(-1, 3)])
        key_, at = np.unique(p.round(2), axis=0, return_inverse=True)
        faces = [f for f in at.reshape(-1, 3).tolist() if len(set(f)) == 3]
        m, n = P.material("hills")
        g = n("ShaderNodeNewGeometry")
        up = n("ShaderNodeSeparateXYZ", Vector=g.outputs["Normal"]).outputs[2]
        where = g.outputs["Position"]
        z = n("ShaderNodeSeparateXYZ", Vector=where).outputs[2]
        t = n("ShaderNodeTexNoise", Vector=where, Scale=0.045, Detail=12.0, Roughness=0.68).outputs[0]
        wood = n.math("MULTIPLY", n.ramp(n.math("ADD", up, n.math("MULTIPLY", t, 0.5)), (0.98, 0.0), (1.12, 1.0)), n.ramp(n.math("MULTIPLY_ADD", t, 30.0, n.math("SUBTRACT", 24.0, z)), (0.0, 0.0), (1.0, 1.0)))
        c = n.mix(wood, n.mix(t, (0.050, 0.045, 0.038), (0.135, 0.120, 0.100)), (0.018, 0.026, 0.015))
        b = n("ShaderNodeBump", Strength=1.0, Distance=5.0, Height=t)
        n("ShaderNodeOutputMaterial", Surface=n("ShaderNodeBsdfPrincipled", Base_Color=c, Roughness=0.95, Normal=b.outputs[0]).outputs[0])
        o = W.mesh("hills", key_, faces, m)
        k = o.modifiers.new("fine", "SUBSURF")
        k.levels, k.render_levels = 0, 3
        x = bpy.data.textures.new("rocks", "CLOUDS")
        x.noise_scale, x.noise_depth, x.noise_type = 34.0, 6, "SOFT_NOISE"
        k = o.modifiers.new("rocks", "DISPLACE")
        k.texture, k.strength, k.mid_level, k.texture_coords, k.direction = x, 15.0, 0.62, "GLOBAL", "Z"
        return o

    def at(self, p):
        return tuple(self.M @ Vector([float(v) for v in p]))

    def open(self, k, frame=None):
        """The wings of the gate, 0 = closed, 1 = open."""
        for o, s in zip(self.wings, (-1, 1)):
            o.matrix_world = self.M @ Matrix.Translation(Vector(self.gate) + Vector((s * self.half, 0, 0))) @ Matrix.Rotation(math.radians(s * 86 * k), 4, "Z")
            if frame is not None:
                o.keyframe_insert("rotation_euler", frame=frame)

    def plant(self, things, kinds, rnd):
        firs = [o for o in O.models("fir_tree_01", lambda o: "LOD1" in o) if o.dimensions.z > 5]
        young = [o for o in O.models("fir_sapling_medium", lambda o: o.endswith(("_a_LOD1", "_b_LOD1", "_c_LOD1")) and "twig" not in o) if o.dimensions.z > 3]
        grass = [o for o in O.models("grass_medium_01", lambda o: "geometry_nodes" not in o and "LOD1" in o and any(k in o for k in ("_large", "_mid", "_tall", "_small"))) if o.type == "MESH"]
        rock = [o for o in O.models("rock_moss_set_01", lambda o: "LOD0" in o or "LOD" not in o) if o.type == "MESH"]
        bag = _bag()
        n = 0
        for t in things:
            kind = kinds[int(t[0])]
            size = float(np.cbrt(abs(np.linalg.det(t[2:11].reshape(3, 3).astype(float)))))
            x, y, z = self.at(t[11:14])
            turn = float(rnd.uniform(0, 6.28))
            if kind in ("fir", "dead"):
                far = math.hypot(x, y)
                o = firs[rnd.integers(len(firs))] if far < 45 or rnd.random() < 0.6 or not young else young[rnd.integers(len(young))]
                O.put(o, (x, y, z - 0.15), turn, max(0.45, size * UNIT / max(o.dimensions.z, 1.0) * (1.25 if kind == "fir" else 1.0)), (rnd.normal(0, 0.02), rnd.normal(0, 0.02)))
            elif kind == "grass":
                O.put(grass[rnd.integers(len(grass))], (x, y, z), turn, float(rnd.uniform(0.9, 1.9)))
            elif kind in ("tree", "bush"):
                o = young[rnd.integers(len(young))]
                O.put(o, (x, y, z - 0.05), turn, size * UNIT * (1.6 if kind == "tree" else 1.0) / o.dimensions.z)
            elif kind == "rock" and rock:
                o = rock[rnd.integers(len(rock))]
                O.put(o, (x, y, z - 0.05), turn, 2 * size * UNIT / max(o.dimensions))
            elif kind == "bag":
                q = O.put(bag, (0, 0, 0))
                q.matrix_world = self.M @ Matrix([[*map(float, t[2 + 3 * i:5 + 3 * i]), float(t[11 + i])] for i in range(3)] + [[0, 0, 0, 1]])
            else:
                continue
            n += 1
        # More forest up to the hills. In front of the gate the land stays open.
        for _ in range(5200):
            r, a = rnd.uniform(75, 330), rnd.uniform(0, 2 * math.pi)
            x, y = r * math.cos(a), 45 + r * math.sin(a)
            if y < -20 and abs(x) < 14 + 0.35 * (-20 - y) or (abs(x) < 60 and -10 < y < 105):
                continue
            o = firs[rnd.integers(len(firs))] if rnd.random() < 0.5 or not young else young[rnd.integers(len(young))]
            O.put(o, (x, y, -0.4 + max(0.0, (r - 210) / 90) ** 1.6 * 3.0), rnd.uniform(0, 6.28), rnd.uniform(0.7, 1.25))
        print("Dinge gestellt", n, flush=True)

    def meadow(self, rnd, count):
        """Tall grass in front of the wall, close to the road where they walk it is dense."""
        blades = [o for o in O.models("grass_medium_01", lambda o: "geometry_nodes" not in o and "LOD1" in o and any(k in o for k in ("_large", "_mid", "_tall", "_small"))) if o.type == "MESH"]
        from mathutils import noise
        for i in range(count):
            near = i % 2 == 0
            x, y = 3.25 + (rnd.exponential(5.0) if near else 60 * rnd.random()), -1.0 - (rnd.exponential(17.0) if near else 85 * rnd.random())
            x *= 1 if rnd.random() < 0.5 else -1
            if not near and noise.noise(Vector((x * 0.09, y * 0.09, 3.0))) < rnd.normal(-0.02, 0.10):      # in patches
                continue
            if y > -1.8 and abs(x) < 9:                                         # the guards stand there
                continue
            O.put(blades[rnd.integers(len(blades))], (x, y, -0.06), rnd.uniform(0, 6.28), rnd.uniform(1.0, 2.1) if near else rnd.uniform(1.6, 3.0), (rnd.normal(0, 0.1), rnd.normal(0, 0.1)))

    def lamps(self, d):
        t = float(d["tile"])
        warm, fire = (1.0, 0.70, 0.40), (1.0, 0.42, 0.12)
        for x, y, z, wall, dx in d["lamps"]:
            if wall:                                                        # below the edge of the roof, on the side that looks into the land
                side = np.array((x - 9.5 * t, y - 9.0 * t))
                side = np.array((0.0, 1.0)) if y > 20.2 * t else side / np.linalg.norm(side)
                p = self.at((x + side[0] * 34, y + side[1] * 34, z - 26))
                O.lamp("POINT", p, (0, 0, 0), 330, warm, 0.12)
            else:
                O.lamp("POINT", self.at((x + dx * 0.7, y - dx * 0.7, z - 5)), (0, 0, 0), 620, warm, 0.11)
        self.fires = [O.lamp("POINT", self.at(p), (0, 0, 0), 560, fire, 0.15) for p in d["fires"]]
        O.lamp("POINT", self.at(d["hq"]), (0, 0, 0), 1200, warm, 0.30)


def _bag():
    """A sandbag with a radius of one unit."""
    import bmesh
    bm = bmesh.new()
    bmesh.ops.create_icosphere(bm, subdivisions=3, radius=1.0)
    for v in bm.verts:
        v.co = Vector([math.copysign(abs(c) ** 0.7, c) for c in v.co])
    m = bpy.data.meshes.new("bag")
    bm.to_mesh(m)
    m.polygons.foreach_set("use_smooth", [True] * len(m.polygons))
    m.materials.append(K.fabric("bag.linen", (0.23, 0.19, 0.12), "rough_linen", 1.2, 0.95, 0.05, 0.002, 0.0, 0.8, 0.3))
    return bpy.data.objects.new("bag", m)


def dusk(strength=1.0, turn=0.0, elevation=-1.0, clouds=0.6, horizon=(1.0, 0.46, 0.17), above=(0.34, 0.25, 0.27), much=0.72):
    """Sky after sunset with bands of cloud, computed. [turn]: where the sun went down, 0 = behind what one looks at (+y). [much]: how red the evening is."""
    w = bpy.data.worlds.new("dusk")
    bpy.context.scene.world = w
    w.use_nodes = True
    w.node_tree.nodes.clear()
    n = P.Nodes(w.node_tree)
    m = n.math
    s = n("ShaderNodeTexSky")
    s.sky_type = "MULTIPLE_SCATTERING"
    s.sun_disc = False
    s.sun_elevation, s.sun_rotation = math.radians(elevation), math.radians(turn)
    s.air_density, s.aerosol_density, s.ozone_density = 1.2, 2.0, 2.0
    d = n("ShaderNodeTexCoord").outputs["Generated"]
    x, y, z = n("ShaderNodeSeparateXYZ", Vector=d).outputs[:3]
    to = n("ShaderNodeVectorMath", dict(operation="DOT_PRODUCT"), **{"0": d, "1": (math.sin(math.radians(turn)), math.cos(math.radians(turn)), 0.05)}).outputs["Value"]
    side = n.ramp(m("MULTIPLY_ADD", to, 0.5, 0.5), (0.25, 0.28), (0.97, 1.0))                              # brighter where the sun went down
    rise = n.ramp(z, (0.0, 0.0), (0.55, 1.0))
    red = n.mix(1.0, n.mix(rise, horizon, above), n("ShaderNodeCombineColor", Red=side, Green=side, Blue=side).outputs[0], "MULTIPLY")
    base = n.mix(much, s.outputs[0], red)
    up = m("ADD", m("MAXIMUM", z, 0.0), 0.10)                                                          # clouds lie on a ceiling, towards the horizon they get flat
    q = n("ShaderNodeCombineXYZ", X=m("DIVIDE", x, up), Y=m("DIVIDE", y, up), Z=0.0).outputs[0]
    f = n("ShaderNodeTexNoise", Vector=n("ShaderNodeMapping", Vector=q, Scale=(0.42, 0.95, 1.0), Rotation=(0, 0, 0.35)).outputs[0], Scale=1.0, Detail=10.0, Roughness=0.58, Distortion=0.35).outputs[0]
    k = m("MULTIPLY", m("MULTIPLY", n.ramp(f, (0.44, 0.0), (0.68, 1.0)), clouds), n.ramp(z, (0.01, 0.0), (0.09, 1.0)))
    lit = m("MULTIPLY", side, n.ramp(z, (0.02, 1.0), (0.50, 0.15)))
    c = n.mix(k, base, n.mix(lit, (0.105, 0.085, 0.105), (0.95, 0.33, 0.16)))
    n("ShaderNodeOutputWorld", Surface=n("ShaderNodeBackground", Color=c, Strength=strength).outputs[0])
    return w


def haze(density, height, color, warm=None, turn=0.0, far=0.0):
    """
    Mist in the air, thinner towards the top: [density] per meter on the ground, a third of it [height] meters higher. It is part of every surface, so it costs no
    rays and makes no noise. [warm]: its color in the direction of the light, [turn] as for `dusk`.
    [far]: per meter what stays the same up to the peaks.
    """
    for mat in bpy.data.materials:
        if not mat.use_nodes or mat.node_tree is None or mat.get("haze"):
            continue
        out = next((o for o in mat.node_tree.nodes if o.type == "OUTPUT_MATERIAL" and o.is_active_output and o.inputs[0].is_linked), None)
        if out is None:
            continue
        mat["haze"] = 1
        # For Cycles mist is light, and it would take every blade of grass for a lamp. Only what really shines may be one.
        if not mat.name.startswith(LAMPS):
            mat.cycles.emission_sampling = "NONE"
        before = out.inputs[0].links[0].from_socket
        n = P.Nodes(mat.node_tree)
        m = n.math
        g = n("ShaderNodeNewGeometry")
        away, always = n("ShaderNodeCameraData").outputs["View Distance"], far
        zp = n("ShaderNodeSeparateXYZ", Vector=g.outputs["Position"]).outputs[2]
        look = n("ShaderNodeSeparateXYZ", Vector=g.outputs["Incoming"])                                       # towards the camera
        zc = m("MULTIPLY_ADD", look.outputs[2], away, zp)
        e = lambda z: m("EXPONENT", m("DIVIDE", m("MAXIMUM", z, 0.0), -height))
        thick = m("MULTIPLY", m("ADD", m("ADD", e(zp), e(zc)), m("MULTIPLY", e(m("MULTIPLY", m("ADD", zp, zc), 0.5)), 4.0)), density / 6.0)      # rule of Simpson
        k = m("SUBTRACT", 1.0, m("EXPONENT", m("MULTIPLY", m("MULTIPLY", m("ADD", thick, always), away), -1.0)))
        k = m("MULTIPLY", k, n("ShaderNodeLightPath").outputs["Is Camera Ray"], clamp=True)
        leaf = next((x.inputs["Alpha"].links[0].from_socket for x in mat.node_tree.nodes if "Alpha" in x.inputs and x.inputs["Alpha"].is_linked), None)
        if leaf is not None:                                                          # there is no mist on the clear part of the picture of a leaf
            k = m("MULTIPLY", k, leaf)
        c = color
        if warm:
            t = m("MULTIPLY_ADD", n("ShaderNodeVectorMath", dict(operation="DOT_PRODUCT"), **{"0": g.outputs["Incoming"], "1": (-math.sin(math.radians(turn)), -math.cos(math.radians(turn)), 0.0)}).outputs["Value"], 0.5, 0.5)
            c = n.mix(m("POWER", t, 5.0), color, warm)
        air = n("ShaderNodeEmission", Color=c if hasattr(c, "is_output") else (*c, 1.0), Strength=1.0)
        both = n("ShaderNodeMixShader", Fac=k)
        n.put(both, "1", before)
        n.put(both, "2", air.outputs[0])
        mat.node_tree.links.new(both.outputs[0], out.inputs[0])
