#!/usr/bin/env python3
"""Build the Embersmith adaptive-icon layers from one generated square.

Usage: python3 artwork/make-icons.py [source.jpg]

Keys the flat charcoal background out of the generated art, crops to the emblem,
and writes the five adaptive foregrounds plus the two store previews.
"""

from __future__ import annotations

import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_SOURCE = Path("/home/unfayd/Downloads/Gemini_Generated_Image_qjlsk9qjlsk9qjls.jpeg")
BACKGROUND = (0x16, 0x15, 0x11)
DENSITIES = {
    "mdpi": 108,
    "hdpi": 162,
    "xhdpi": 216,
    "xxhdpi": 324,
    "xxxhdpi": 432,
}
# Adaptive canvas is 108 dp; keep the emblem inside the 66 dp safe circle.
EMBLEM_DP = 64.0
CANVAS_DP = 108.0


def keyed(source: Image.Image) -> Image.Image:
    rgb = source.convert("RGB")
    pixels = rgb.load()
    width, height = rgb.size

    # The generated ground is a flat near-black; measure it from the border.
    border = [pixels[x, 0] for x in range(0, width, 8)]
    border += [pixels[x, height - 1] for x in range(0, width, 8)]
    border += [pixels[0, y] for y in range(0, height, 8)]
    border += [pixels[width - 1, y] for y in range(0, height, 8)]
    background = tuple(sorted(channel)[len(border) // 2] for channel in zip(*border))

    out = Image.new("RGBA", rgb.size)
    target = out.load()
    low, high = 10.0, 32.0
    for y in range(height):
        for x in range(width):
            r, g, b = pixels[x, y]
            distance = ((r - background[0]) ** 2 + (g - background[1]) ** 2 + (b - background[2]) ** 2) ** 0.5
            alpha = (distance - low) / (high - low)
            alpha = 0.0 if alpha < 0.0 else 1.0 if alpha > 1.0 else alpha
            if alpha < 0.10:
                alpha = 0.0
            target[x, y] = (r, g, b, round(alpha * 255))

    # Drop faint JPEG speckle: keep only connected pieces large enough to be artwork,
    # i.e. the ingot and the flying chip.
    seen = bytearray(width * height)
    for start_y in range(height):
        for start_x in range(width):
            index = start_y * width + start_x
            if seen[index] or target[start_x, start_y][3] == 0:
                continue
            stack = [(start_x, start_y)]
            seen[index] = 1
            piece: list[tuple[int, int]] = []
            while stack:
                x, y = stack.pop()
                piece.append((x, y))
                for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
                    if 0 <= nx < width and 0 <= ny < height and not seen[ny * width + nx]:
                        seen[ny * width + nx] = 1
                        if target[nx, ny][3] > 0:
                            stack.append((nx, ny))
            if len(piece) < 64:
                for x, y in piece:
                    r, g, b, _ = target[x, y]
                    target[x, y] = (r, g, b, 0)
    return out


def crop_to_emblem(image: Image.Image) -> Image.Image:
    alpha = image.getchannel("A")
    box = alpha.point(lambda value: 255 if value > 40 else 0).getbbox()
    if box is None:
        raise SystemExit("Nothing left after keying the background")
    return image.crop(box)


def fit(image: Image.Image, box: int) -> Image.Image:
    scale = box / max(image.size)
    size = (max(1, round(image.width * scale)), max(1, round(image.height * scale)))
    return image.resize(size, Image.LANCZOS)


def main() -> None:
    source_path = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_SOURCE
    emblem = crop_to_emblem(keyed(Image.open(source_path)))
    print(f"emblem: {emblem.width}x{emblem.height} from {source_path}")

    for density, canvas in DENSITIES.items():
        layer = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
        box = round(canvas * EMBLEM_DP / CANVAS_DP)
        art = fit(emblem, box)
        layer.alpha_composite(art, ((canvas - art.width) // 2, (canvas - art.height) // 2))
        destination = ROOT / f"app/src/main/res/drawable-{density}/ic_launcher_foreground.png"
        layer.save(destination)
        print(f"wrote {destination.relative_to(ROOT)} ({canvas}px, emblem {art.width}px)")

    for preview in (512, 1024):
        tile = Image.new("RGB", (preview, preview), BACKGROUND)
        art = fit(emblem, round(preview * EMBLEM_DP / CANVAS_DP))
        tile.paste(art, ((preview - art.width) // 2, (preview - art.height) // 2), art)
        destination = ROOT / f"artwork/embersmith-icon-{preview}.png"
        tile.save(destination)
        print(f"wrote {destination.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
