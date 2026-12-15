#!/usr/bin/env python3
"""Generates the beige paper background, app/res/drawable-nodpi/bg_paper.jpg.

The texture is deterministic (fixed seed): a warm base colour with faint blotches,
fine paper grain, a few fibres and slightly darker edges. The app stretches it over
the whole page, so it does not need to tile.

    python3 tools/make_paper.py [output.jpg]
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

WIDTH, HEIGHT = 800, 512
BASE = np.array([226.0, 197.0, 152.0])          # warm beige, RGB
SEED = 1215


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
                   for i, c in enumerate((4, 8, 16, 32), start=1))
    blotches = (blotches - blotches.mean()) / blotches.std()
    grain = rng.normal(0, 1, (HEIGHT, WIDTH))
    # Fibres: sparse short streaks, blurred along x.
    fibres = (rng.random((HEIGHT, WIDTH)) > 0.997).astype(float)
    fibres = np.asarray(Image.fromarray((fibres * 255).astype(np.uint8))
                        .filter(ImageFilter.BoxBlur(3)), dtype=float) / 255
    fine = periodic_noise(rng, 160, 100)
    fine = (fine - fine.mean()) / fine.std()
    # Darker edges, mostly left and right, as on an aged sheet.
    x = np.abs(np.linspace(-1, 1, WIDTH))[None, :]
    y = np.abs(np.linspace(-1, 1, HEIGHT))[:, None]
    edges = np.clip(x - 0.8, 0, None) / 0.2 + 0.5 * np.clip(y - 0.85, 0, None) / 0.15
    light = blotches * 4 + fine * 3 + grain * 3 - fibres * 25 - edges ** 2 * 14
    # Darker channels vary more, as on real paper (blue varies most).
    rgb = BASE + light[..., None] * np.array([0.7, 1.0, 1.35])
    image = Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8), "RGB")
    image.save(out, quality=88, optimize=True)
    print(f"{out}: {WIDTH}x{HEIGHT}")


if __name__ == "__main__":
    main()
