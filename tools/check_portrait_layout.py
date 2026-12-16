"""Compare a host render against the sampled portrait layout, using Pillow.

Run from the project root after ComposeHostTest. No user screenshots or
keyboard content are used. Positions scale to the 578 px reference width.
"""
from itertools import groupby
from pathlib import Path

from PIL import Image

screen = Image.open(Path("app/build/reports/render/Reference.png")).convert("RGB")
width, height = screen.size
scale = width / 578.0
assert abs(height / scale - 473) <= 1, (width, height)


def runs(line):
    """Group each key face and label, excluding the dark gutters."""
    position = 0
    for foreground, pixels in groupby(line, key=lambda rgb: max(rgb) > 16):
        count = sum(1 for _ in pixels)
        if foreground and count > 4 * scale:
            yield position / scale, (position + count - 1) / scale
        position += count


vertical = runs(screen.getpixel((round(244 * scale), y)) for y in range(height))
bounds = [(a, b) for a, b in vertical if a > 60]
expected_rows = [(74, 140), (156, 222), (239, 305), (322, 388)]
assert len(bounds) == len(expected_rows)
for actual, expected in zip(bounds, expected_rows):
    assert all(abs(a - e) <= 2 for a, e in zip(actual, expected)), actual

expected_centers = {
    106: [31, 88, 145, 203, 260, 317, 375, 432, 489, 546],
    189: [60, 117, 174, 231, 289, 346, 403, 460, 518],
    272: [45, 117, 174, 231, 289, 346, 403, 460, 532],
    355: [45, 117, 174, 317, 460, 532],
}
for y, expected in expected_centers.items():
    # Scan above the glyphs. The black Shift and Enter strokes can otherwise
    # split the white and red key faces into separate runs.
    horizontal = runs(screen.getpixel((x, round((y - 18) * scale))) for x in range(width))
    actual = [(a + b) / 2 for a, b in horizontal]
    assert len(actual) == len(expected), (y, actual)
    assert all(abs(a - e) <= 2 for a, e in zip(actual, expected)), (y, actual)
    print("Key centers at y =", y, [round(x, 1) for x in actual])

for y in range(round(scale * 397), height):
    assert all(max(screen.getpixel((x, y))) <= 16 for x in range(width)), y
print(f"Render {width} × {height}, scaled height {height / scale:.1f} px")
print("34 key centers and 4 row bounds within 2 px. System strip clear.")

# The shared theme supplies colors for every keyboard surface. Check native
# output so a hardcoded key fill cannot silently override the selected theme.
def check_theme(name, background, regular, special, enter, ink):
    render = Image.open(Path(f"app/build/reports/render/{name}.png")).convert("RGB")
    assert render.size == screen.size

    def sample(x, y):
        return render.getpixel((round(x * scale), round(y * scale)))

    for x, y, expected in [
        (10, 436, background), (15, 106, regular), (220, 355, regular),
        (17, 355, special), (160, 337, special), (505, 355, enter),
        (77, 32, ink),
    ]:
        assert sample(x, y) == expected, (name, x, y, sample(x, y), expected)
    # The center of the spacebar must include the language label.
    assert any(sample(x, y) == ink for x in range(285, 350) for y in range(346, 365)), name


check_theme("Dark", (8, 8, 8), (37, 37, 37), (28, 28, 28), (255, 51, 51), (255, 255, 255))
check_theme("Light", (245, 245, 245), (255, 255, 255), (234, 234, 234), (230, 50, 50), (17, 17, 17))
print("Original dark and light palettes, Improve pill and spacebar label verified.")
