#!/usr/bin/env python3
"""
Makes the film out of the pictures of render.py: glow around bright lights, darker corners, grain, fades. Runs with the Python of the system.
  python3 cut.py                       full/intro.mp4, if every picture is there
  python3 cut.py --quality preview     pictures that are missing show the one before
"""
import argparse
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import test_script  # noqa: E402,F401  (makes script.py usable outside of Blender)
import script as F  # noqa: E402


def finish(picture, number, strength=1.0):
    """[picture]: (height, width, 3) bytes. What a lens and film do to it."""
    p = (picture.astype(np.float32) / 255) ** 2.2
    h, w, _ = p.shape
    light = p.max(2, keepdims=True)
    high = p * np.clip((light - 0.62) / 0.38, 0, 1)
    small = high[::4, ::4]
    glow = sum(k * np.stack([ndimage.gaussian_filter(small[..., c], w * s / 4) for c in range(3)], 2) for s, k in ((0.010, 0.22), (0.045, 0.16)))
    p = p + strength * np.repeat(np.repeat(glow, 4, 0), 4, 1)[:h, :w]
    y, x = np.mgrid[-1:1:h * 1j, -1:1:w * 1j]
    p *= (1 - 0.32 * np.clip((x * x * 0.8 + y * y * 0.75 - 0.35) / 1.2, 0, 1) ** 1.3)[..., None]
    p = np.clip(p * F.fade(number), 0, 1) ** (1 / 2.2)
    grain = np.random.default_rng(number).normal(0, 1, (h, w)).astype(np.float32)
    grain = ndimage.gaussian_filter(grain, 0.55) * 0.011
    return (np.clip(p + (grain * (0.35 + p.mean(2)) * (F.fade(number) > 0))[..., None], 0, 1) * 255 + 0.5).astype(np.uint8)


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--quality", default="full")
    a.add_argument("--out", type=Path, default=HERE.parent / "out")
    a.add_argument("--crf", type=int, default=20)
    q = a.parse_args()
    folder = q.out / f"blender-{q.quality}"
    there = {int(p.stem): p for p in folder.glob("????.png")}
    missing = [n for n in range(F.FRAMES) if F.shot_at(n) and n not in there]
    if missing and q.quality == "full":
        sys.exit(f"Es fehlen noch {len(missing)} Bilder, das erste ist {missing[0]}.")
    size = Image.open(next(iter(there.values()))).size
    video = q.out / ("intro.mp4" if q.quality == "full" else f"intro-{q.quality}.mp4")
    ff = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{size[0]}x{size[1]}", "-r", str(F.FPS), "-i", "-", "-c:v", "libx264", "-preset", "slow", "-crf", str(q.crf), "-pix_fmt", "yuv420p",
                           "-profile:v", "high", "-level", "4.0", "-movflags", "+faststart", str(video)], stdin=subprocess.PIPE)
    last = np.zeros((size[1], size[0], 3), np.uint8)
    for n in range(F.FRAMES):
        if n in there:
            last = np.array(Image.open(there[n]).convert("RGB"))
        elif F.shot_at(n) is None:
            last = np.zeros_like(last)
        ff.stdin.write(finish(last, n).tobytes())
    ff.stdin.close()
    if ff.wait():
        sys.exit("ffmpeg ist gescheitert")
    print(f"Fertig: {video} ({video.stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
