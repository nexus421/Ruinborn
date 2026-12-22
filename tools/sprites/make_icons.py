"""Builds the desktop app icons (desktop/icons) from the Android launcher icon.

Run from the repository root: python3 tools/sprites/make_icons.py
Needs Pillow. The source is 192 x 192, larger sizes are upscaled (placeholder art, like all sprites).
"""
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "android/src/main/res/mipmap-xxxhdpi/ic_launcher.png"
OUT = ROOT / "desktop/icons"


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    icon = Image.open(SOURCE).convert("RGBA")
    big = icon.resize((512, 512), Image.LANCZOS)
    big.save(OUT / "ruinborn.png")
    icon.save(OUT / "ruinborn.ico", sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
    big.save(OUT / "ruinborn.icns")
    print("Icons written to", OUT)


if __name__ == "__main__":
    main()
