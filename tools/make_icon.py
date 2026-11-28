"""Builds the adaptive launcher icon layers from the desktop Orbit icon."""
from pathlib import Path
from PIL import Image
root = Path(__file__).resolve().parents[1]
src = Image.open(root.parent / 'orbit-rust' / 'ui' / 'icon.png').convert('RGBA')
# keep the white planet, drop the blue tile
planet = Image.new('RGBA', src.size, (0, 0, 0, 0))
px, out = src.load(), planet.load()
for y in range(src.height):
    for x in range(src.width):
        r, g, b, a = px[x, y]
        white = min(r, g, b)
        if a and white > 150:
            out[x, y] = (255, 255, 255, min(a, int((white - 150) / 105 * 255)))
box = planet.getbbox()
planet = planet.crop(box)
size = 432
canvas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
w = int(size * 0.56)
h = int(planet.height * w / planet.width)
canvas.alpha_composite(planet.resize((w, h), Image.LANCZOS), ((size - w) // 2, (size - h) // 2))
res = root / 'app' / 'src' / 'main' / 'res'
canvas.save(res / 'mipmap-xxxhdpi' / 'ic_launcher_foreground.png')
print('ok', src.getpixel((40, 40)))
