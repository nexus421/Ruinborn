#!/usr/bin/env python3
"""
Renders the intro of Ruinborn (tools/film). Every frame is a file of its own, so it can be stopped at any time and goes on where it was.

    python3 render.py                     the whole film in full quality, a night on a fast computer
    python3 render.py --quality preview   small and rough, to see the movement
    python3 render.py --only 5.4 12.6     single moments in seconds, for a look
    python3 render.py --part 1/2          every second frame, the other computer takes 2/2

Needs Python 3 with numpy, scipy and Pillow, a C++ compiler and ffmpeg. It only uses the processor, no graphics card.
"""
import argparse
import multiprocessing
import os
import shutil
import subprocess
import sys
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
# size, rays per pixel, coarseness of the figures, every how many frames, quality of the video (smaller = better)
QUALITY = {"preview": ((240, 480), 9, 2.4, 2, 24), "fast": ((540, 1080), 16, 1.2, 1, 21), "full": ((720, 1440), 25, 1.0, 1, 20), "best": ((900, 1800), 49, 0.9, 1, 19)}


def check():
    """Says what is missing instead of failing in the middle."""
    missing = [n for n, m in (("numpy", "numpy"), ("scipy", "scipy"), ("Pillow", "PIL")) if not _has(m)]
    if missing:
        print("Es fehlen Python-Pakete:", ", ".join(missing), "\n  Debian/Ubuntu:  sudo apt install python3-numpy python3-scipy python3-pil\n  Fedora:         sudo dnf install python3-numpy python3-scipy python3-pillow\n"
              "  Arch:           sudo pacman -S python-numpy python-scipy python-pillow")
    if not shutil.which(os.environ.get("CXX", "g++")):
        missing.append("g++")
        print("Es fehlt der C++-Compiler g++.\n  Debian/Ubuntu:  sudo apt install g++\n  Fedora:         sudo dnf install gcc-c++\n  Arch:           sudo pacman -S gcc")
    if not shutil.which("ffmpeg"):
        print("Hinweis: ffmpeg fehlt. Die Bilder werden gerechnet, aber am Ende entsteht kein Video.")
    if missing:
        sys.exit(1)


def _has(module):
    try:
        __import__(module)
        return True
    except ImportError:
        return False


def _work(jobs, done, size, samples, coarse, folder, threads):
    os.nice(10)                                                    # the computer stays usable
    sys.path.insert(0, str(HERE))
    import frame
    import shots
    from PIL import Image
    frame.COARSE = coarse
    while True:
        number = jobs.get()
        if number is None:
            return
        begin = time.time()
        what = shots.frame_at(number)
        picture = Image.new("RGB", size) if what is None else Image.fromarray(frame.render(*what, size=size, samples=samples, number=number, threads=threads))
        path = folder / f"{number:04d}.png"
        half = path.with_suffix(".part")
        picture.save(half, "PNG", compress_level=3)
        half.replace(path)                                         # a frame is there completely or not at all
        done.put((number, time.time() - begin))


def main():
    a = argparse.ArgumentParser(description="Rechnet das Intro von Ruinborn.")
    a.add_argument("--quality", choices=QUALITY, default="full")
    a.add_argument("--only", nargs="+", type=float, metavar="SEKUNDE")
    a.add_argument("--part", default="1/1", metavar="N/VON")
    a.add_argument("--jobs", type=int, default=2, help="Bilder gleichzeitig")
    a.add_argument("--out", type=Path, default=None, help="Ordner für Bilder und Video")
    a.add_argument("--limit", type=int, default=0, help="nach so vielen Bildern aufhören")
    o = a.parse_args()
    check()
    sys.path.insert(0, str(HERE))
    import frame
    import shots
    frame.build()
    size, samples, coarse, step, crf = QUALITY[o.quality]
    out = o.out or HERE / "out"
    folder = out / o.quality
    folder.mkdir(parents=True, exist_ok=True)
    wanted = [round(t * frame.FPS) for t in o.only] if o.only else list(range(0, shots.FRAMES, step))
    n, of = (int(v) for v in o.part.split("/"))
    todo = [f for f in wanted[n - 1::of] if o.only or not (folder / f"{f:04d}.png").exists()]
    if o.limit:
        todo = todo[:o.limit]
    print(f"{len(wanted)} Bilder in {size[0]} x {size[1]}, davon noch {len(todo)} zu rechnen. Abbrechen mit Strg+C, danach geht es hier weiter.", flush=True)
    if todo:
        jobs, done = multiprocessing.Queue(), multiprocessing.Queue()
        for f in todo:
            jobs.put(f)
        workers = min(o.jobs, len(todo))
        threads = max(1, (os.cpu_count() or 2) * 3 // (2 * workers + 1)) if workers > 1 else None
        team = [multiprocessing.Process(target=_work, args=(jobs, done, size, samples, coarse, folder, threads), daemon=True) for _ in range(workers)]
        for p in team:
            jobs.put(None)
            p.start()
        begin, count = time.time(), 0
        try:
            while count < len(todo):
                try:
                    number, took = done.get(timeout=5)
                except Exception:                                   # nothing for a while: is somebody still working?
                    if not any(p.is_alive() for p in team):
                        sys.exit("Abgebrochen: Ein Bild ließ sich nicht rechnen, die Meldung steht darüber.")
                    continue
                count += 1
                left = (time.time() - begin) / count * (len(todo) - count)
                print(f"\rBild {number:4d}  {count}/{len(todo)}  {took:5.1f} s  noch etwa {int(left // 3600)} h {int(left % 3600 // 60):02d} min   ", end="", flush=True)
        except KeyboardInterrupt:
            for p in team:
                p.terminate()
            sys.exit("\nAngehalten. Derselbe Befehl macht weiter.")
        print()
    if o.only:
        print("Bilder liegen in", folder)
        return
    if any(not (folder / f"{f:04d}.png").exists() for f in wanted):
        print("Noch nicht vollständig, deshalb noch kein Video.")
        return
    if shutil.which("ffmpeg"):
        lines = "".join(f"file '{(folder / f'{f:04d}.png').resolve()}'\nduration {step / frame.FPS:.6f}\n" for f in wanted)
        (folder / "list.txt").write_text(lines)
        video = out / ("intro.mp4" if o.quality in ("full", "best") else f"intro-{o.quality}.mp4")
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", str(folder / "list.txt"), "-r", str(frame.FPS), "-c:v", "libx264", "-preset", "slow", "-crf", str(crf),
                        "-pix_fmt", "yuv420p", "-profile:v", "high", "-level", "4.0", "-movflags", "+faststart", str(video)], check=True)
        print(f"Fertig: {video} ({video.stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
