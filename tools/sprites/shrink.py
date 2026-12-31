#!/usr/bin/env python3
"""
Gives the pages of the atlases a palette of 256 colors: a quarter of the size, on a phone not a visible difference. Run it last, after paintScenery
and packTextures. The page `ui` stays as it is, its small letters need every shade.
"""
from pathlib import Path

from PIL import Image

from generate import _save_small

ASSETS = Path(__file__).resolve().parent.parent.parent / "assets"

if __name__ == "__main__":
    for path in sorted([*ASSETS.glob("base/*.png"), *(ASSETS / "atlas" / f"{n}.png" for n in ("world", "people", "horde", "siege"))]):
        page = Image.open(path)
        if page.mode != "P":
            before = path.stat().st_size
            _save_small(page.convert("RGBA"), path)
            print(f"{path.relative_to(ASSETS)}  {before // 1024} -> {path.stat().st_size // 1024} KB")
