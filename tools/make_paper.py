#!/usr/bin/env python3
"""Generates the beige paper background, app/res/drawable-nodpi/bg_paper.jpg.

The texture is deterministic (fixed seed): a warm base colour with soft, large
blotches and slightly darker edges. No fine grain or fibres: on a phone they turned
into visible specks behind the letters and distracted from reading.
It is portrait and about half the screen size, so the app scales it up only about
twice and stays smooth. The app stretches it over the whole page, so it does not
need to tile.

    python3 tools/make_paper.py [output.jpg]
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

WIDTH, HEIGHT = 540, 1170
BASE = np.array([226.0, 197.0, 152.0])          # warm beige, RGB
SEED = 1215
AMPLITUDE = float(sys.argv[2]) if len(sys.argv) > 2 else 2.0   # blotch strength, RGB units


def periodic_noise(rng, cells_x, cells_y):
    """Smooth value noise that wraps around the image edges."""
    grid = rng.random((cells_y, cells_x))
    xs = np.linspace(0, cells_x, WIDTH, endpoint=False)
    ys = np.linspace(0, cells_y, HEIGHT, endpoint=False)
    x0, y0 = np.floor(xs).astype(int), np.floor(ys).astype(int)
    tx, ty = xs - x0, ys - y0
    tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)       # smoothstep
    x1, y1 = (x0 + 1) % cells_x, (y0 + 1) % cells_y
    top = grid[y0][:, x0] * (1 - tx) + grid[y0][:, x1] * tx
    bottom = grid[y1][:, x0] * (1 - tx) + grid[y1][:, x1] * tx
    return top * (1 - ty)[:, None] + bottom * ty[:, None]


def main():
    out = Path(sys.argv[1] if len(sys.argv) > 1 else
               Path(__file__).resolve().parent.parent / "app/res/drawable-nodpi/bg_paper.jpg")
    out.parent.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(SEED)
    blotches = sum(periodic_noise(rng, c, max(1, c * HEIGHT // WIDTH)) / i
                   for i, c in enumerate((2, 4, 8), start=1))
    blotches = (blotches - blotches.mean()) / blotches.std()
    # Darker edges, mostly left and right, as on an aged sheet.
    x = np.abs(np.linspace(-1, 1, WIDTH))[None, :]
    y = np.abs(np.linspace(-1, 1, HEIGHT))[:, None]
    edges = np.clip(x - 0.85, 0, None) / 0.15 + 0.5 * np.clip(y - 0.92, 0, None) / 0.08
    light = blotches * AMPLITUDE - edges ** 2 * 8
    # Darker channels vary more, as on real paper (blue varies most).
    rgb = BASE + light[..., None] * np.array([0.7, 1.0, 1.35])
    image = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), "RGB")
    image.save(out, quality=88, optimize=True)
    print(f"{out}: {WIDTH}x{HEIGHT}")


if __name__ == "__main__":
    main()
