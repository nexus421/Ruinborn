"""
Renders the intro, in as many stages as one likes: every picture is a file of its own, what is there is not rendered again.
  blender -b -P render.py -- --hours 4                 goes on where it was and stops after four hours
  blender -b -P render.py -- --shot rescue --quality preview
  blender -b -P render.py -- --only 14.9 16.2          single moments in seconds
Two of them may run at once, one on the graphics card and one on the processor (FILM_DEVICE=CPU). See film.sh.
"""
import argparse
import os
import sys
import time
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
import place as O  # noqa: E402
import script as F  # noqa: E402

QUALITY = {"preview": ((270, 540), 16, 0.1, 3), "full": ((720, 1440), 40, 0.03, 1)}      # size, rays per pixel, noise that is left, every n-th picture
NIGHT = {"rescue": (56, 0.022), "hand": (56, 0.022)}                                     # in the dark and in fog it takes more rays until nothing is left of the noise
OUT = Path(__file__).resolve().parent.parent / "out"
EXPOSURE = {"rescue": 0.4, "hand": 0.4, "home": 1.2, "road": 0.6, "family": 0.42, "horde": 0.6, "crash": 0.6}


def claim(path):
    """True if nobody else renders this picture at the moment. A claim older than half an hour comes from somebody who was switched off."""
    lock = path.with_suffix(".lock")
    if lock.exists() and time.time() - lock.stat().st_mtime > 1800:
        lock.unlink(missing_ok=True)
    try:
        os.close(os.open(lock, os.O_CREAT | os.O_EXCL))
        return True
    except FileExistsError:
        return False


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--quality", choices=QUALITY, default="full")
    a.add_argument("--shot", nargs="+")
    a.add_argument("--only", nargs="+", type=float)
    a.add_argument("--hours", type=float, default=0.0)
    a.add_argument("--out", type=Path, default=OUT)
    a.add_argument("--backwards", action="store_true", help="for the second one of two")
    q = a.parse_args(sys.argv[sys.argv.index("--") + 1:])
    size, rays, noise, step = QUALITY[q.quality]
    folder = q.out / f"blender-{q.quality}"
    folder.mkdir(parents=True, exist_ok=True)
    end = time.time() + q.hours * 3600 if q.hours else None
    wanted = [round(t * F.FPS) for t in q.only] if q.only else range(0, F.FRAMES, step)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    import stage
    todo = {}
    for n in wanted:
        s = F.shot_at(n)
        if s and s[0] in stage.OPEN and (not q.shot or s[0] in q.shot) and (q.only or not (folder / f"{n:04d}.png").exists()):
            todo.setdefault(s[0], []).append((n, s[1]))
    print(f"noch {sum(map(len, todo.values()))} Bilder", flush=True)
    for name, pictures in (reversed(list(todo.items())) if q.backwards else todo.items()):
        bpy.ops.wm.read_factory_settings(use_empty=True)
        s = None
        stage.A.Player.KEPT.clear()                                                    # the people of the last shot
        for n, k in reversed(pictures) if q.backwards else pictures:
            path = folder / f"{n:04d}.png"
            if end and time.time() > end:
                print("Zeit ist um, beim nächsten Mal geht es hier weiter.", flush=True)
                return
            if not q.only and (path.exists() or not claim(path)):
                continue
            begin = time.time()
            s = s or stage.OPEN[name]()
            s.frame(k)
            bpy.context.scene.frame_set(0)
            half = path.with_name(f"{n:04d}-{os.getpid()}.part.png")
            many, left = NIGHT[name] if name in NIGHT and q.quality == "full" else (rays, noise)
            O.render(half, size, many, left, EXPOSURE.get(name, 0.0) + getattr(s, "exposure", 0.0), blur=True)
            half.replace(path)
            path.with_suffix(".lock").unlink(missing_ok=True)
            print(f"BILD {n} {name} {time.time() - begin:.0f} s", flush=True)


main()
