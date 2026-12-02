"""Draws the Chunk Base Mod icon, pixel by pixel, from plain shapes (no image model, no external art).

A 32x32 pixel-art piece: a top-down map of a few chunks (ocean, beach, plains, forest, a river, a snowy peak)
with faint chunk borders every 4 pixels, inside a dark frame, and a red map pin. It is scaled 4x with nearest
neighbour to the 128x128 icon the mod ships. Run: python tools/icon/draw_icon.py
"""
import math
import sys
from pathlib import Path

from PIL import Image

SIZE = 32
SCALE = 4
OUT = Path(__file__).resolve().parents[2] / "fabric/src/main/resources/assets/chunkbasemod/icon.png"

DEEP_OCEAN = (43, 79, 168)
OCEAN = (63, 118, 209)
SHALLOW = (92, 152, 224)
SAND = (227, 208, 138)
PLAINS = (124, 193, 83)
PLAINS_DARK = (104, 170, 70)
FOREST = (61, 138, 58)
FOREST_DARK = (44, 108, 45)
STONE = (140, 140, 146)
SNOW = (238, 243, 247)
FRAME = (27, 31, 42)
FRAME_LIGHT = (78, 88, 110)
PIN = (226, 59, 59)
PIN_DARK = (150, 30, 36)
PIN_LIGHT = (255, 170, 160)
WHITE = (255, 255, 255)


def terrain(x: float, y: float):
    """The biome colour at map pixel (x, y), from a few hand-placed shapes."""
    coast = x + 0.55 * y + 1.6 * math.sin(y * 0.7)       # ocean on the top-left, land to the bottom-right
    if coast < 9:
        return DEEP_OCEAN
    if coast < 12:
        return OCEAN
    if coast < 13.2:
        return SHALLOW
    if coast < 14.6:
        return SAND
    river = abs(x - (13 + 3.2 * math.sin(y * 0.45)))       # a river winding down from the coast
    if river < 0.9 and y > 6:
        return OCEAN
    peak = math.hypot(x - 24.5, y - 4.5)                     # a snowy mountain in the top-right corner
    if peak < 2.6:
        return SNOW
    if peak < 4.6:
        return STONE
    forest = math.hypot((x - 20) * 0.9, y - 17)              # a forest in the bottom-right
    if forest < 6.5:
        return FOREST_DARK if (int(x) * 7 + int(y) * 3) % 5 == 0 else FOREST
    return PLAINS_DARK if (int(x) * 5 + int(y) * 11) % 9 == 0 else PLAINS


def shade(colour, factor):
    return tuple(max(0, min(255, round(c * factor))) for c in colour)


def draw() -> Image.Image:
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    px = img.load()

    # Frame: a 32x32 rounded square (corners cut by 2 pixels), dark with a lighter inner line.
    def inside_rounded(x, y, inset, radius):
        lo, hi = inset, SIZE - 1 - inset
        if not (lo <= x <= hi and lo <= y <= hi):
            return False
        cx = lo + radius if x < lo + radius else hi - radius if x > hi - radius else x
        cy = lo + radius if y < lo + radius else hi - radius if y > hi - radius else y
        return (x - cx) ** 2 + (y - cy) ** 2 <= radius ** 2 + 0.5

    for y in range(SIZE):
        for x in range(SIZE):
            if inside_rounded(x, y, 0, 3):
                px[x, y] = FRAME + (255,)
            if inside_rounded(x, y, 1, 2) and not inside_rounded(x, y, 2, 2):
                px[x, y] = FRAME_LIGHT + (255,)

    # Map: 26x26 pixels from (3, 3), chunk borders every 4 map pixels drawn slightly darker.
    for my in range(26):
        for mx in range(26):
            colour = terrain(mx, my)
            if mx % 4 == 0 or my % 4 == 0:
                colour = shade(colour, 0.86)
            px[3 + mx, 3 + my] = colour + (255,)

    # Pin: a round head with a white centre and a point, with a soft shadow on the map.
    hx, hy, r = 20, 11, 3.4
    for (sx, sy) in [(21, 20), (22, 20), (23, 20), (20, 20), (22, 21), (21, 21)]:
        r0, g0, b0, a0 = px[sx, sy]
        px[sx, sy] = shade((r0, g0, b0), 0.6) + (255,)
    for y in range(SIZE):
        for x in range(SIZE):
            d = math.hypot(x - hx, y - hy)
            in_head = d <= r
            in_point = hy < y <= hy + 8 and abs(x - hx) <= (hy + 8 - y) * 0.42
            if in_head or in_point:
                edge = (in_head and d > r - 1) or (in_point and not in_head and abs(x - hx) > (hy + 8 - y) * 0.42 - 1)
                px[x, y] = (PIN_DARK if edge else PIN) + (255,)
    for (x, y) in [(19, 10), (20, 10), (19, 11), (20, 11)]:
        px[x, y] = WHITE + (255,)
    px[18, 9] = PIN_LIGHT + (255,)
    return img


def main() -> int:
    icon = draw().resize((SIZE * SCALE, SIZE * SCALE), Image.NEAREST)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    icon.save(OUT)
    print(f"wrote {OUT} ({icon.size[0]}x{icon.size[1]})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
