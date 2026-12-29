#!/usr/bin/env python3
"""
Generates all placeholder sprites as single frames (assets-raw/sprites/), the buildings of the base as one strip
per look (assets/building/), metadata (tools/sprites/sprites.json) and the Kotlin catalog
(core/.../render/gfx/SpriteCatalog.kt).

  python3 tools/sprites/generate.py    # regenerate everything, about 5 minutes
Then paint the landscape around it (./gradlew :tools:paintScenery) and pack with the libGDX TexturePacker (./gradlew :tools:packTextures).

Conventions
  * File name  <name>_<index>.png -> atlas region "<folder>/<name>", index = frame
  * All frames of ONE sprite have identical size and the same anchor
    (no whitespace stripping), so animations cannot "wobble".
  * Anchor (anchorX/anchorY) = ground center of the object in pixels,
    measured from the BOTTOM left (libGDX coordinates).
  * scale = pixels per unit. Phones show about 1.5 to 2 pixels per unit, so most sprites have 2.
  * Buildings grow: "<name>-<step>", every step is valid from a level on (stages.py, world.py).
  * City, fortresses, outposts and places (city.py, fortresses.py, outposts.py, places.py) are drawn from the back corner of their tiles.
"""
import json
import math
import shutil
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import city
import fortress_base
import fortresses
import iso3d
import outposts
import places
from iso3d import alpha_bbox, render
import stages
import world
from zombies import LOOKS
from models import (DECOS, FX, ICONS, TILES, UNITS, deco_scene, deco_shadow, explosion_frames, icon_scene, tile_image,
                    unit_scene, unit_shadow)
from PIL import Image, features
import numpy as np

# Project root: tools/sprites/ -> ../..
ROOT = Path(__file__).resolve().parent.parent.parent
RAW = ROOT / "assets-raw" / "sprites"
BASE = ROOT / "assets" / "building"
HERE = Path(__file__).resolve().parent
KOTLIN_PACKAGE = "bayern.kickner.ruinborn.client.render.gfx"
KOTLIN_OUT = ROOT / "core" / "src" / "main" / "kotlin" / "bayern" / "kickner" / "ruinborn" / "client" / "render" / "gfx" / "SpriteCatalog.kt"

# Unit facings: (key, yaw angle in degrees, world direction dx, dy).
# For 8 directions simply add s/w/n/e with 45/135/225/315 degrees.
DIRS = [("se", 0, (1, 0)), ("sw", 90, (0, 1)), ("nw", 180, (-1, 0)), ("ne", 270, (0, -1))]


UNIT_PX = 2          # pixels per unit: units and decoration
BASE_PX = 2          # buildings in the base, only the 20 own ones are loaded
ICON_SIZE = 128


def save(img, rel):
    p = RAW / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    img.save(p, optimize=True)


ON_MAP = {"mapbase"}   # looks from stages.py that belong to the world map


def _px(base, name):
    return BASE_PX if base and name not in ON_MAP or name.startswith("field_") else 1


# ---------------------------------------------------------------- Workers (parallel)
def _render_building(args):
    base, name, step, frame, px = args
    _, N, _, frames, _, fn = next(b for b in (stages if base else world).BUILDINGS if b[0] == name)
    W, H = N * 128 + 64, N * 64 + 360
    return render(fn(step, frame, frames), W, H, W / 2, H - N * 64 - 8, catch=True, px=px)


def _crop(imgs, N, px, key):
    """Same size for all frames, the anchor in the middle. Returns the frames and the anchor from the bottom."""
    W, H = imgs[0].size
    x0, y0, x1, y1 = alpha_bbox(imgs)
    assert x0 > 0 and y0 > 0 and x1 < W and y1 < H, f"{key}: Canvas zu klein {x0, y0, x1, y1}"
    half = max(W // 2 - x0, x1 - W // 2) + 1
    top, bottom = y0 - 1, y1 + 1
    return [im.crop((W // 2 - half, top, W // 2 + half, bottom)) for im in imgs], bottom - (H - (N * 32 + 8) * px)


def _render_unit(args):
    name, kind, scale, action, n, yaw = args
    return [render(unit_scene(kind, scale, action, f, n, yaw), 160, 160, 80, 110,
                   under=unit_shadow(kind, scale, yaw), px=UNIT_PX) for f in range(n)]


# The map boss is as large as a base, so it stays out of the atlas: one file per action, like the buildings of the base (E-124).
BOSS = [("idle", 2, 0.6, True), ("attack", 3, 0.16, True)]


def _render_boss(args):
    action, frame = args
    kind, scale = "boss", LOOKS["boss"]["scale"]
    return render(unit_scene(kind, scale, action, frame, 0, 0), 400, 380, 200, 280, under=unit_shadow(kind, scale, 0), px=UNIT_PX)


# ---------------------------------------------------------------- City, fortresses, outposts and places (E-132 to E-137)
CITY_PX = 1.45       # as sharp as the atlas `world` has room for
PICTURE_PX = 2       # outposts and places are files of their own, loaded when they come into view
STREET_PX = 2        # trees and cars
FORT_PX = 1.75       # walls, towers, gate and headquarters of a fortress inside the base
FORT_CANVAS = dict(wall=(200, 240, 152), tower=(200, 400, 280), gate=(520, 400, 240), hq=(400, 600, 440))


def _scene(kind, name, i):
    """A scene with its origin at the back corner of its tiles."""
    if kind == "city":
        return next(b for b in city.BUILDINGS if b[0] == name)[3](i)
    if kind == "street":
        return next(s for s in city.SMALL if s[0] == name)[2](i)
    if kind == "fortress":
        return dict(fortresses.FORTRESSES)[name](0, 1)
    if kind == "fort":
        return fortress_base.piece(name, i)
    if kind == "outpost":
        return outposts.yard(name, held=i == 1)
    return outposts.cloth(i, CLOTH_FRAMES) if kind == "cloth" else places.place(name)


def _render_scene(args):
    """The picture cut to what is visible, and its anchor: the middle of its N tiles, from the bottom left."""
    kind, name, i, N, px = args
    W, H, top = FORT_CANVAS.get(i, FORT_CANVAS["wall"]) if kind == "fort" else (240, 240, 144) if N == 0 else (N * 128 + 96, N * 64 + 400, 360)
    full = math.ceil(px)
    # Pieces of a fortress stand on the painted ground of the base. The others bring a plate that only catches the shadow.
    im = render(_scene(kind, name, i), W, H, W / 2, top, catch=kind != "fort", ground_shadow=kind != "fort", px=full)
    if full != px:
        im = im.resize((round(W * px), round(H * px)), Image.LANCZOS)
    x0, y0, x1, y1 = alpha_bbox([im])
    assert x0 > 0 and y0 > 0 and x1 < im.width and y1 < im.height, f"{kind} {name}: Canvas zu klein {x0, y0, x1, y1}"
    return im.crop((x0, y0, x1, y1)), round(W / 2 * px) - x0, y1 - round((top + N * 32) * px)


def _entry(region, picture, px, frames=1, duration=1.0):
    im, ax, ay = picture
    return dict(region=region, frames=frames, duration=duration, loop=frames > 1, w=im.width, h=im.height, ax=ax, ay=ay, scale=px)


def _save_small(im, path):
    """256 colors are enough for flat shading and need a third of the room. libimagequant keeps the hues better, but not every PIL has it."""
    exact = features.check("libimagequant")
    if not exact and not _save_small.warned:
        print("Achtung: Pillow ohne libimagequant. Die Bilder bekommen andere Farbtabellen als im Repository.")
        _save_small.warned = True
    best = Image.Quantize.LIBIMAGEQUANT if exact else Image.Quantize.FASTOCTREE
    im.quantize(256, method=best, dither=Image.Dither.NONE).save(path, optimize=True)


_save_small.warned = False
CLOTH_FRAMES = 4


def scenes(*kinds):
    """Everything from city.py, fortresses.py, outposts.py and places.py as arguments for [_render_scene]."""
    every = [("city", n, i, N, CITY_PX) for n, N, variants, _ in city.BUILDINGS for i in variants]
    every += [("street", n, i, 0, STREET_PX) for n, variants, _ in city.SMALL for i in variants]
    every += [("fortress", n, 0, 2, 1) for n, _ in fortresses.FORTRESSES]
    every += [("outpost", n, i, 3, PICTURE_PX) for n, *_ in outposts.OUTPOSTS for i in (0, 1)]
    every += [("place", n, 0, 3, PICTURE_PX) for n, _ in places.PLACES]
    return [s for s in every if not kinds or s[0] in kinds]


def forts():
    """All pieces of all fortresses for the base as arguments for [_render_scene]."""
    return [("fort", name, file, 0, FORT_PX) for name in fortress_base.DESIGNS for file in [p[0] for p in fortress_base.pieces(name)] + ["tower", "gate", "hq"]]


def draw_forts(catalog, jobs):
    """One atlas with walls, towers and gate per fortress, only the one that is worn gets loaded. The headquarters is a file like every building."""
    for e in catalog["fortresses"]:
        name = e["name"]
        file = f"fort-{name.replace('_', '-')}"
        pictures = {s[2]: j.result() for s, j in jobs.items() if s[1] == name}
        hq = pictures.pop("hq")
        _save_small(hq[0], BASE / f"{file}-hq.png")
        # The top of the flag pole and the lamp of a tower, in units of the screen.
        sx, sy = iso3d.project(np.array([fortress_base.flag_top(name), (0, 0, fortress_base.DESIGNS[name].lamp)]), 0, 0)
        e.update(hq=_entry(f"building/{file}-hq", hq, FORT_PX), flag=(round(float(sx[0]), 1), round(-float(sy[0]), 1)), lamp=round(-float(sy[1]), 1) + 0.0)
        _atlas(pictures, file)
    print(f"building/fort-*  {len(catalog['fortresses'])} Festungen")


def _atlas(pictures, name):
    """A page in the format of the libGDX TexturePacker, with a palette. The middle of every region is the point the piece stands on."""
    gap, width = 4, 1024
    rows, x, y, high = {}, gap, gap, 0
    for key, (im, _, _) in sorted(pictures.items(), key=lambda p: -p[1][0].height):
        if x + im.width + gap > width:
            x, y, high = gap, y + high + gap, 0
        rows[key] = (x, y)
        x, high = x + im.width + gap, max(high, im.height)
    height = 1 << (y + high + gap - 1).bit_length()
    page = Image.new("RGBA", (width, height))
    lines = [f"{name}.png", f"size:{width},{height}", "filter:MipMapLinearNearest,Linear", "repeat:none"]
    for key, (x, y) in rows.items():
        im, ax, ay = pictures[key]
        page.paste(im, (x, y))
        region, index = key.rsplit("_", 1) if "_" in key else (key, 0)
        w, h = 2 * max(ax, im.width - ax), 2 * max(ay, im.height - ay)
        lines += [region, f"index:{index}", f"bounds:{x},{y},{im.width},{im.height}", f"offsets:{w // 2 - ax},{h // 2 - ay},{w},{h}"]
    _save_small(page, BASE / f"{name}.png")
    (BASE / f"{name}.atlas").write_text("\n".join(lines) + "\n")


def draw_scenes(catalog, jobs):
    """Saves the finished pictures: the city and the fortresses for the atlas, outposts and places as files of their own."""
    for s, job in jobs.items():
        kind, name, i, N, px = s
        picture = job.result()
        if kind in ("city", "street"):
            same = [q for q in jobs if q[:2] == s[:2]]
            key = f"{name}_{same.index(s) + 1}" if len(same) > 1 else name
            save(picture[0], f"city/{key.replace('_', '-')}_0.png")
            catalog["city"].append(dict(name=key, footprint=max(N, 1), small=N == 0, **_entry(f"city/{key.replace('_', '-')}", picture, px)))
        elif kind == "fortress":
            save(picture[0], f"fortress/{name.replace('_', '-')}_0.png")
            catalog["fortresses"].append(dict(name=name, **_entry(f"fortress/{name.replace('_', '-')}", picture, px)))
        else:
            file = f"{kind}-{name.replace('_', '-')}" + (("-ruin", "-held")[i] if kind == "outpost" else "")
            _save_small(picture[0], BASE / f"{file}.png")
            entry = _entry(f"building/{file}", picture, px)
            if kind == "place":
                catalog["places"].append(dict(name=name, **entry))
            elif i == 0:
                x, y, z = next(o[3] for o in outposts.OUTPOSTS if o[0] == name)
                sx, sy = iso3d.project(np.array([(x, y, z)]), 0, 0)
                catalog["outposts"].append(dict(name=name, ruin=entry, flag=(round(float(sx[0]), 1), round(N * 32 - float(sy[0]), 1))))
            else:
                catalog["outposts"][-1]["held"] = entry
    cloths = [_render_scene(("cloth", "flag", f, 0, STREET_PX)) for f in range(CLOTH_FRAMES)]
    left, right = max(ax for _, ax, _ in cloths), max(im.width - ax for im, ax, _ in cloths)
    down, up = max(ay for _, _, ay in cloths), max(im.height - ay for im, _, ay in cloths)
    for f, (im, ax, ay) in enumerate(cloths):
        whole = Image.new("RGBA", (left + right, down + up))
        whole.paste(im, (left - ax, up - (im.height - ay)))
        save(whole, f"deco/flag_{f}.png")
    catalog["decos"].append(dict(name="flag", **_entry("deco/flag", (whole, left, down), STREET_PX, CLOTH_FRAMES, 0.2)))
    print(f"city, fortresses, outposts, places: {len(jobs)} Bilder")


def main():
    if RAW.exists():
        shutil.rmtree(RAW)
    RAW.mkdir(parents=True)
    catalog = dict(tile=dict(w=128, h=64), dirs=[[k, dx, dy] for k, _, (dx, dy) in DIRS],
                   buildings=[], base=[], boss=[], city=[], fortresses=[], outposts=[], places=[], units=[], tiles=[], decos=[], icons=[], fx=[])
    pool = ProcessPoolExecutor()

    # ---- Buildings: one look per step, anchor = center of the footprint
    if BASE.exists():
        shutil.rmtree(BASE)
    BASE.mkdir(parents=True)
    todo = [(True, *b) for b in stages.BUILDINGS] + [(False, *b) for b in world.BUILDINGS]
    jobs = {(b[1], i, f): pool.submit(_render_building, (b[0], b[1], i + 1, f, _px(b[0], b[1])))
            for b in todo for i in range(len(b[3])) for f in range(b[4])}
    unit_jobs = {(u[0], a, d): pool.submit(_render_unit, (*u[:3], a, n, yaw))
                 for u in UNITS for a, n, _, _ in u[3] for d, yaw, _ in DIRS}
    boss_jobs = {(a, f): pool.submit(_render_boss, (a, f)) for a, n, _, _ in BOSS for f in range(n)}
    scene_jobs = {s: pool.submit(_render_scene, s) for s in scenes()}
    fort_jobs = {s: pool.submit(_render_scene, s) for s in forts()}
    for base, name, N, steps, frames, dur, _ in todo:
        looks = []
        for i, level in enumerate(steps):
            key = f"{name}-{i + 1}"
            imgs, ay = _crop([jobs[name, i, f].result() for f in range(frames)], N, _px(base, name), key)
            W, H = imgs[0].size
            own = base and name not in ON_MAP
            if own:                                              # frames next to each other in one file
                strip = Image.new("RGBA", (W * frames, H))
                for f, im in enumerate(imgs):
                    strip.paste(im, (f * W, 0))
                strip.save(BASE / f"{key}.png", optimize=True)
            else:
                for f, im in enumerate(imgs):
                    save(im, f"building/{key}_{f}.png")
            looks.append(dict(level=level, region=f"building/{key}", frames=frames, duration=dur, loop=frames > 1,
                              w=W, h=H, ax=W // 2, ay=ay, scale=_px(base, name)))
        catalog["base" if base and name not in ON_MAP else "buildings"].append(dict(name=name, footprint=N, looks=looks))
        print(f"building/{name:18s} {len(steps)} looks {frames}f")

    # ---- Boss: all actions share one frame size
    rendered = {k: j.result() for k, j in boss_jobs.items()}
    x0, y0, x1, y1 = alpha_bbox(list(rendered.values()))
    assert x0 > 0 and y0 > 0 and x1 < 400 * UNIT_PX and y1 < 380 * UNIT_PX, f"boss: Canvas zu klein {x0, y0, x1, y1}"
    mid = 200 * UNIT_PX
    half = max(mid - x0, x1 - mid) + 1
    W, H, ay = 2 * half, y1 - y0 + 2, y1 + 1 - 280 * UNIT_PX
    for a, n, dur, loop in BOSS:
        strip = Image.new("RGBA", (W * n, H))
        for f in range(n):
            strip.paste(rendered[a, f].crop((mid - half, y0 - 1, mid + half, y1 + 1)), (f * W, 0))
        strip.save(BASE / f"boss-{a}.png", optimize=True)
        catalog["boss"].append(dict(name=a, region=f"building/boss-{a}", frames=n, duration=dur, loop=loop, w=W, h=H, ax=half, ay=ay, scale=UNIT_PX))
    print(f"building/boss {W}x{H}")

    draw_scenes(catalog, scene_jobs)
    draw_forts(catalog, fort_jobs)

    # ---- Units: all actions + directions share one frame size
    for name, _, _, actions in UNITS:
        rendered = {(a, d): unit_jobs[name, a, d].result() for a, _, _, _ in actions for d, _, _ in DIRS}
        allimgs = [im for v in rendered.values() for im in v]
        x0, y0, x1, y1 = alpha_bbox(allimgs)
        assert x0 > 0 and y0 > 0 and x1 < 160 * UNIT_PX and y1 < 160 * UNIT_PX, f"{name}: Canvas zu klein {x0, y0, x1, y1}"
        mid = 80 * UNIT_PX
        half = max(mid - x0, x1 - mid) + 1
        cx0, cx1, cy0, cy1 = mid - half, mid + half, y0 - 1, y1 + 1
        W, H = cx1 - cx0, cy1 - cy0
        for (a, d), imgs in rendered.items():
            for i, im in enumerate(imgs):
                save(im.crop((cx0, cy0, cx1, cy1)), f"unit/{name}/{a}_{d}_{i}.png")
        catalog["units"].append(dict(name=name, w=W, h=H, ax=W // 2, ay=cy1 - 110 * UNIT_PX, scale=UNIT_PX,
                                     actions=[dict(action=a, frames=n, duration=dur, loop=loop)
                                              for a, n, dur, loop in actions]))
        print(f"unit/{name:22s} {len(allimgs)}f {W}x{H} anchor=({W // 2},{cy1 - 110 * UNIT_PX})")

    # ---- Tiles: 128x64, anchor = diamond center
    for name, variants in TILES:
        for v in range(variants):
            save(tile_image(name, v), f"tile/{name}_{v}.png")
        catalog["tiles"].append(dict(name=name, region=f"tile/{name}", frames=variants, duration=1.0, loop=False,
                                     w=128, h=64, ax=64, ay=32))
    print(f"tile/*  {len(TILES)} Sprites")

    # ---- Decoration: anchor = center on the ground
    for name in DECOS:
        im = render(deco_scene(name), 128, 128, 64, 96, under=deco_shadow(name), px=UNIT_PX)
        x0, y0, x1, y1 = alpha_bbox([im])
        mid = 64 * UNIT_PX
        half = max(mid - x0, x1 - mid) + 1
        cy0, cy1 = y0 - 1, y1 + 1
        W, H = 2 * half, cy1 - cy0
        save(im.crop((mid - half, cy0, mid + half, cy1)), f"deco/{name}_0.png")
        catalog["decos"].append(dict(name=name, region=f"deco/{name}", frames=1, duration=1.0, loop=False,
                                     w=W, h=H, ax=half, ay=cy1 - 96 * UNIT_PX, scale=UNIT_PX))
    print(f"deco/*  {len(DECOS)} Sprites")

    # ---- Icons: square, centered
    k = ICON_SIZE // 64
    for name in ICONS:
        probe = alpha_bbox([render(icon_scene(name), 128, 128, 64, 90)])
        scale = 54.0 / max(probe[2] - probe[0], probe[3] - probe[1])      # icon fills ~54 of 64 units
        im = render(icon_scene(name, scale), 128, 128, 64, 90, px=k)
        x0, y0, x1, y1 = alpha_bbox([im])
        assert x0 > 0 and y0 > 0 and x1 < 128 * k and y1 < 128 * k, f"icon {name}: Canvas zu klein"
        assert x1 - x0 <= 62 * k and y1 - y0 <= 62 * k, f"icon {name} zu gross"
        out = Image.new("RGBA", (ICON_SIZE, ICON_SIZE), (0, 0, 0, 0))
        out.alpha_composite(im.crop((x0, y0, x1, y1)), ((ICON_SIZE - (x1 - x0)) // 2, (ICON_SIZE - (y1 - y0)) // 2))
        save(out, f"icon/{name}_0.png")
        catalog["icons"].append(dict(name=name, region=f"icon/{name}", frames=1, duration=1.0, loop=False,
                                     w=ICON_SIZE, h=ICON_SIZE, ax=ICON_SIZE // 2, ay=ICON_SIZE // 2, scale=k))
    print(f"icon/*  {len(ICONS)} Sprites")

    # ---- Effects
    for name, dur, loop in FX:
        frames, W, H, ax, ay = explosion_frames()
        for i, im in enumerate(frames):
            save(im, f"fx/{name}_{i}.png")
        catalog["fx"].append(dict(name=name, region=f"fx/{name}", frames=len(frames), duration=dur, loop=loop,
                                  w=W, h=H, ax=ax, ay=ay))
    print(f"fx/*    {len(FX)} Sprites")
    pool.shutdown()

    (HERE / "sprites.json").write_text(json.dumps(catalog, indent=2))
    write_kotlin(catalog)
    n = len(list(RAW.rglob("*.png")))
    print(f"fertig: {n} PNG-Frames in {RAW}")


# ---------------------------------------------------------------- Kotlin catalog
def _const(name):
    return name.upper()


def _f(v):
    return f"{v}f"


def _def(e):
    return (f'SpriteDef("{e["region"]}", {e["frames"]}, {_f(e["duration"])}, {str(e["loop"]).lower()}, '
            f'{e["w"]}, {e["h"]}, {e["ax"]}, {e["ay"]}' + (f', {_f(e["scale"])}' if e.get("scale", 1) != 1 else "") + ")")


def write_kotlin(c):
    L = []
    a = L.append
    a("// GENERATED by tools/sprites/generate.py. Do not edit by hand, regenerate instead.")
    a(f"package {KOTLIN_PACKAGE}")
    a("")
    a("import kotlin.math.sqrt")
    a("")
    a("/**")
    a(" * A sprite in the atlas: region name, number of frames (animation or variants), frame duration,")
    a(" * pixel size and anchor. The anchor is the ground center of the object, measured from the BOTTOM left.")
    a(" * [scale] = pixels per unit: a sprite with scale 2 is drawn at half its pixel size.")
    a(" */")
    a("data class SpriteDef(")
    a("    val region: String,")
    a("    val frames: Int,")
    a("    val frameDuration: Float,")
    a("    val loop: Boolean,")
    a("    val width: Int,")
    a("    val height: Int,")
    a("    val anchorX: Int,")
    a("    val anchorY: Int,")
    a("    val scale: Float = 1f,")
    a(")")
    a("")
    a("/** Look of a building from [level] on. */")
    a("data class Look(val level: Int, val def: SpriteDef)")
    a("")
    a("data class AnimSpec(val frames: Int, val frameDuration: Float, val loop: Boolean)")
    a("")
    a("/** Facing of a unit. dx/dy = direction in world (tile) coordinates. */")
    a("enum class Dir(val key: String, val dx: Float, val dy: Float) {")
    for k, dx, dy in c["dirs"]:
        ln = (dx * dx + dy * dy) ** 0.5
        a(f'    {k.upper()}("{k}", {_f(round(dx / ln, 6))}, {_f(round(dy / ln, 6))}),')
    a("    ;")
    a("")
    a("    companion object {")
    a("        /** Closest direction for a movement (dx, dy) in world coordinates. */")
    a("        fun fromDelta(dx: Float, dy: Float): Dir {")
    a("            val len = sqrt(dx * dx + dy * dy)")
    a("            if (len < 1e-6f) return entries.first()")
    a("            return entries.maxBy { it.dx * dx / len + it.dy * dy / len }")
    a("        }")
    a("    }")
    a("}")
    a("")
    actions = sorted({x["action"] for u in c["units"] for x in u["actions"]},
                     key=["idle", "walk", "attack", "work", "die", "drive", "wreck"].index)
    a("enum class UnitAction(val key: String) {")
    for x in actions:
        a(f'    {x.upper()}("{x}"),')
    a("}")
    a("")
    a("enum class UnitSprite(")
    a("    val key: String,")
    a("    val width: Int,")
    a("    val height: Int,")
    a("    val anchorX: Int,")
    a("    val anchorY: Int,")
    a("    val scale: Float,")
    a("    val actions: Map<UnitAction, AnimSpec>,")
    a(") {")
    for u in c["units"]:
        acts = ", ".join(f"UnitAction.{x['action'].upper()} to AnimSpec({x['frames']}, {_f(x['duration'])}, "
                         f"{str(x['loop']).lower()})" for x in u["actions"])
        a(f'    {_const(u["name"])}("{u["name"]}", {u["w"]}, {u["h"]}, {u["ax"]}, {u["ay"]}, {_f(u["scale"])}, mapOf({acts})),')
    a("    ;")
    a("")
    a('    fun region(action: UnitAction, dir: Dir): String = "unit/$key/${action.key}_${dir.key}"')
    a("}")
    a("")
    for enum, key, doc in (
        ("BuildingSprite", "buildings", "Object of the world map, in the atlas. footprint = edge length in tiles at full size."),
        ("BaseSprite", "base", "Building of the base, one file per look: assets/<region>.png with the frames next to each other."),
    ):
        a(f"/** {doc} */")
        a(f"enum class {enum}(val footprint: Int, val looks: List<Look>) {{")
        for b in c[key]:
            a(f'    {_const(b["name"])}({b["footprint"]}, listOf(')
            for e in b["looks"]:
                a(f'        Look({e["level"]}, {_def(e)}),')
            a("    )),")
        a("    ;")
        a("")
        a("    /** First look, e.g. for things that never change. */")
        a("    val def: SpriteDef get() = looks.first().def")
        a("")
        a("    /** Look at [level]: the last one that has already begun. */")
        a("    fun at(level: Int): SpriteDef = (looks.lastOrNull { it.level <= level } ?: looks.first()).def")
        a("}")
        a("")
    a("/** The map boss, one file per action: assets/<region>.png with the frames next to each other. */")
    a("enum class BossSprite(val def: SpriteDef) {")
    for e in c["boss"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    a("/** Things of the ruined city, in the atlas. footprint = edge length in tiles, [small] = a tree or a car, nobody misses it from far away. */")
    a("enum class CitySprite(val def: SpriteDef, val footprint: Int = 1, val small: Boolean = false) {")
    for e in c["city"]:
        a(f"    {_const(e['name'])}({_def(e)}" + (f", {e['footprint']}" if e["footprint"] > 1 else "") + (", small = true" if e["small"] else "") + "),")
    a("}")
    a("")
    a("/**")
    a(" * A fortress: its picture on the map and in the profile [def], and inside the own base the headquarters [hq] (a file of its own) with a flag at")
    a(" * ([flagX], [flagY]) units from the middle of its plot. Walls, towers and gate are in assets/building/[key].atlas, [lamp] = height of the light on a")
    a(" * tower, 0 without one.")
    a(" */")
    a("enum class FortressSprite(val key: String, val def: SpriteDef, val hq: SpriteDef, val flagX: Float, val flagY: Float, val lamp: Float) {")
    for e in c["fortresses"]:
        a(f"    {_const(e['name'])}(")
        a(f"        \"fort-{e['name'].replace('_', '-')}\", {_def(e)},")
        a(f"        {_def(e['hq'])}, {_f(e['flag'][0])}, {_f(e['flag'][1])}, {_f(e['lamp'])},")
        a("    ),")
    a("}")
    a("")
    a("/** Both looks of an outpost, one file each: assets/<region>.png. The flag flies at ([flagX], [flagY]) units from the middle of its tiles. */")
    a("enum class OutpostSprite(val ruin: SpriteDef, val held: SpriteDef, val flagX: Float, val flagY: Float) {")
    for e in c["outposts"]:
        a(f"    {_const(e['name'])}({_def(e['ruin'])},")
        a(f"        {_def(e['held'])}, {_f(e['flag'][0])}, {_f(e['flag'][1])}),")
    a("}")
    a("")
    a("/** Special places, one file each: assets/<region>.png. The names are those of `WorldPlace`. */")
    a("enum class PlaceSprite(val def: SpriteDef) {")
    for e in c["places"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    a("/** Overlays for one tile. */")
    a("enum class TileSprite(val def: SpriteDef) {")
    for e in c["tiles"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    a("enum class DecoSprite(val def: SpriteDef) {")
    for e in c["decos"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    a("enum class IconSprite(val def: SpriteDef) {")
    for e in c["icons"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    a("enum class FxSprite(val def: SpriteDef) {")
    for e in c["fx"]:
        a(f"    {_const(e['name'])}({_def(e)}),")
    a("}")
    a("")
    out = KOTLIN_OUT
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(L))


if __name__ == "__main__":
    sys.exit(main())
