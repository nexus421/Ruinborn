"""
Zombies of the map from the second stage on (E-123) and the map boss (E-124). Their bodies are in figures.py, they use the
poses of the people in models.py.
"""
import math

import numpy as np

import figures
from iso3d import Rx, Ry, Rz, S, T, of, shade

BONE = of((206, 196, 170), 'bone')
BLOOD = (140, 44, 38)
METAL = of((120, 124, 130), 'metal')
METAL_DK = (74, 78, 86)

# Looks: size, colors, width of the body and what the figure has. The "brute" guards nests.
LOOKS = {
    "zombie": dict(scale=1.0, skin=(128, 138, 112), shirt=(104, 82, 72), pants=(62, 68, 84), eye=(226, 190, 120), wide=1.0, feat=()),
    "brute": dict(scale=1.35, skin=(150, 152, 130), shirt=(88, 94, 84), pants=(68, 60, 54), eye=(232, 170, 90), wide=1.3, feat=("belly",)),
    "biter": dict(scale=1.14, skin=(134, 146, 112), shirt=(122, 62, 54), pants=(58, 54, 60), eye=(255, 196, 40), wide=1.08, feat=("jaw", "gore", "ribs")),
    "armored": dict(scale=1.28, skin=(126, 138, 112), shirt=(74, 84, 66), pants=(66, 72, 56), eye=(255, 90, 30), wide=1.18, feat=("helmet", "vest", "pads")),
    "basher": dict(scale=1.50, skin=(170, 160, 132), shirt=(92, 62, 50), pants=(58, 50, 48), eye=(255, 60, 30), wide=1.42, feat=("belly", "jaw", "club", "chain")),
    "mutant": dict(scale=1.74, skin=(158, 104, 94), shirt=(96, 50, 56), pants=(50, 44, 52), eye=(255, 226, 70), wide=1.45, feat=("spikes", "bigarm", "jaw", "claws", "gore")),
    "nightmare": dict(scale=2.00, skin=(84, 78, 88), shirt=(48, 42, 56), pants=(38, 34, 44), eye=(255, 70, 30), wide=1.55, feat=("spikes", "horns", "cracks", "claws", "jaw", "bigarm")),
    "boss": dict(scale=4.1, skin=(116, 118, 94), shirt=(72, 58, 52), pants=(48, 42, 42), eye=(255, 210, 60), wide=1.75,
                 feat=("spikes", "horns", "cracks", "claws", "jaw", "bigarm", "belly", "plates", "chain", "crown")),
}
GLOW = (255, 120, 30)


def figure(sc, name, pose):
    """Draws one figure into the scene, [pose] comes from `models.human_frames`."""
    figures.zombie(sc, name, LOOKS[name], pose)


def skull(sc, pole=True):
    """Trophy beside the base of whoever beat the last boss: its skull with horns and crown on a pole. As an icon it has none."""
    wood, dark, plate = of((108, 80, 56), "bark"), of((34, 22, 18), "rubber"), of((108, 112, 118), "polish")
    if pole:
        sc.prism(0, 0, 0, 26, 1.7, wood)
        with sc.push(Rz(45)):
            sc.beam((0, -9, 21), (0, 9, 21), 2, 2, wood)
    M = T(0, 0, 25) @ Rz(45) @ S(1.55)
    f = figures.Figure(sc, 0.3)
    I = np.eye(4)
    f.cone(I, (-1.4, 0, 7.4), 4.5, (0.6, 0, 7.8), 4.2, BONE)
    for s in (-1, 1):
        f.cone(I, (2.6, s * 2.6, 4.2), 1.3, (0.4, s * 3.4, 4.6), 1.1, BONE)                 # cheekbones
        f.cone(I, (3.6, s * 0.4, 6.9), 0.95, (2.9, s * 2.9, 6.9), 0.95, BONE)               # brow
        f.cone(I, (0.2, s * 3.0, 3.8), 0.9, (3.0, s * 1.6, -1.2), 1.0, BONE)                # jaw
    f.cone(I, (2.9, 0, 4.6), 1.7, (3.3, 0, 2.2), 1.7, BONE)
    f.cone(I, (3.2, -1.2, -1.4), 1.0, (3.2, 1.2, -1.4), 1.0, BONE)
    with sc.push(M):
        sc.body(f.cones, 0.7, 0.42, 0.3)
        for s in (-1, 1):
            sc._ball(3.5, s * 1.75, 5.3, 1.25, dark, 0.0, 1.0, False)
            sc._ball(4.35, s * 1.75, 5.3, 0.55, of(GLOW, "ember"), 0.0, 1.0, True)
        sc._ball(4.7, 0, 3.6, 0.62, dark, 0.0, 1.0, False)
        for i in range(6):
            y = -1.75 + 0.7 * i
            sc.box(4.4 - abs(y) * 0.35, y - 0.28, 0.6, 5.0 - abs(y) * 0.35, y + 0.28, 1.8, BONE)
            sc.box(3.9 - abs(y) * 0.35, y - 0.26, -1.0, 4.4 - abs(y) * 0.35, y + 0.26, 0.2, BONE)
        for s in (-1, 1):
            pts = [np.array(p) for p in ((0.2, s * 3.6, 9.4), (0.2, s * 6.4, 10.8), (0.8, s * 8.8, 13.4), (2.0, s * 9.8, 16.6))]
            for i, (a, b) in enumerate(zip(pts, pts[1:])):
                d = b - a
                u = d / np.linalg.norm(d)
                x = np.cross(u, (0.3, 0.5, 0.8))
                x /= np.linalg.norm(x)
                m = np.eye(4)
                m[:3, 0], m[:3, 1], m[:3, 2], m[:3, 3] = x, np.cross(u, x), u, a
                with sc.push(m):
                    sc.prism(0, 0, -0.2, np.linalg.norm(d), (1.5, 1.15, 0.7)[i], shade(BONE, 0.8), r_top=(1.15, 0.7, 0.05)[i])
        for i in range(9):
            a = 2 * math.pi * i / 9
            sc.cone(3.4 * math.cos(a) - 0.4, 3.4 * math.sin(a), 10.6, 14.0, 0.7, plate)
        sc.prism(-0.4, 0, 10.2, 11.2, 3.7, plate)
