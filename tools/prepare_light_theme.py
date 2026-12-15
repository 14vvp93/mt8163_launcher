#!/usr/bin/env python3
"""Create static, pixel-aligned silver theme artwork from the original dark assets."""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter


def clamp(value):
    return max(0, min(255, round(value)))


def lerp(a, b, weight):
    return a + (b - a) * weight


def recolor(source, output):
    image = Image.open(source).convert("RGBA")
    width, height = image.size
    city_mask = None
    if source.name == "dashboard.png":
        if image.size != (1280, 414):
            raise ValueError("Dashboard geometry changed; review light-theme city mask")
        city_mask = Image.new("L", image.size)
        ImageDraw.Draw(city_mask).polygon([
            (380, 150), (900, 150), (901, 282), (919, 342),
            (940, 390), (924, 409), (356, 409), (340, 390),
            (361, 342), (379, 282)
        ], fill=255)
        city_mask = city_mask.filter(ImageFilter.GaussianBlur(4))

    pixels = image.load()
    mask = city_mask.load() if city_mask else None
    for y in range(height):
        for x in range(width):
            r, g, b, a = pixels[x, y]
            if not a:
                continue
            lum = .2126 * r + .7152 * g + .0722 * b
            # Invert tonal hierarchy, not RGB: black graphite becomes pearl,
            # white labels become graphite, and chrome retains local detail.
            silver = 239 - 0.68 * lum - 46 * (lum / 255) ** 3
            nr, ng, nb = silver - 5, silver, silver + 7
            # Preserve the red neon and the red tachometer markings.
            red = min(1., max(0., (r - max(g, b) - 9) / 48))
            red *= min(1., r / 100)
            cr = max(170, min(255, r + 10))
            cg = 22 + .67 * g
            cb = 38 + .67 * b
            if mask:
                city = mask[x, y] / 255
                water = max(0., min(1., (y - 264) / 40))
                # The skyline stays in exactly the same position. Lift the
                # night scene into a cool daylight palette, keeping reflections.
                day_r = lerp(148 + .39 * lum, 92 + .58 * lum, water)
                day_g = lerp(174 + .30 * lum, 110 + .55 * lum, water)
                day_b = lerp(198 + .21 * lum, 130 + .48 * lum, water)
                nr, ng, nb = (lerp(nr, day_r, city), lerp(ng, day_g, city),
                              lerp(nb, day_b, city))
                red *= 1 - city * (1 - water)
            pixels[x, y] = (clamp(lerp(nr, cr, red)),
                            clamp(lerp(ng, cg, red)),
                            clamp(lerp(nb, cb, red)), a)

    image.save(output, format="PNG", optimize=True)


def main():
    source, output = map(Path, sys.argv[1:])
    output.mkdir(parents=True, exist_ok=True)
    files = [source / name for name in ("dashboard.png", "telemetry.png", "footer.webp")]
    files += sorted(source.glob("button_*.png"))
    files += sorted(source.glob("tile_*.png"))
    if len(files) != 17 or not all(path.is_file() for path in files):
        raise ValueError("Incomplete dark theme artwork")
    expected = {path.stem + ".png" for path in files}
    for old in output.glob("*.png"):
        if old.name not in expected:
            old.unlink()
    for path in files:
        recolor(path, output / (path.stem + ".png"))
    print(f"Generated {len(files)} static light theme assets")


if __name__ == "__main__":
    main()
