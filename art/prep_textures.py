"""Resize the Solar System Scope texture maps for the TV and render the small 'next view' discs."""
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

Image.MAX_IMAGE_PIXELS = None
ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "art" / "src"
ASSETS = ROOT / "app/src/main/assets/bodies"
RES = ROOT / "app/src/main/res/drawable-nodpi"
BODIES = {
    "earth": "8k_earth_daymap", "moon": "8k_moon", "mars": "8k_mars", "jupiter": "8k_jupiter",
    "saturn": "8k_saturn", "uranus": "2k_uranus", "neptune": "2k_neptune", "mercury": "8k_mercury",
    "venus": "4k_venus_atmosphere", "sun": "8k_sun",
}


def disc(tex, size=192, lit=True):
    """Orthographic view of the textured sphere, lit from the upper left."""
    s = size * 2
    y, x = np.mgrid[0:s, 0:s].astype(np.float32)
    nx, ny = (x - s / 2 + 0.5) / (s * 0.46), (y - s / 2 + 0.5) / (s * 0.46)
    r2 = nx * nx + ny * ny
    nz = np.sqrt(np.clip(1 - r2, 0, 1))
    lon = np.arctan2(nx, nz) / (2 * np.pi) + 0.5
    lat = np.arcsin(np.clip(ny, -1, 1)) / np.pi + 0.5
    t = np.asarray(tex.resize((1024, 512), Image.LANCZOS), dtype=np.float32)
    rgb = t[(lat * 511).astype(int).clip(0, 511), (lon * 1023).astype(int).clip(0, 1023)]
    if lit:
        light = np.clip(-0.45 * nx - 0.5 * ny + 0.74 * nz, 0, 1)
        rgb = rgb * (0.12 + 0.98 * light)[..., None]
    alpha = np.clip((1 - np.sqrt(r2)) * s * 0.46, 0, 1)
    out = np.dstack([np.clip(rgb, 0, 255), alpha * 255]).astype(np.uint8)
    return Image.fromarray(out, "RGBA").resize((size, size), Image.LANCZOS)


for name, src in BODIES.items():
    tex = Image.open(SRC / f"{src}.jpg").convert("RGB")
    w = min(tex.width, 4096)
    tex.resize((w, w // 2), Image.LANCZOS).save(ASSETS / f"{name}.jpg", quality=88, optimize=True)
    thumb = disc(tex, lit=name != "sun")
    if name == "saturn":
        ring = Image.new("RGBA", (192 * 2, 192 * 2), (0, 0, 0, 0))
        d = ImageDraw.Draw(ring)
        for rx, a in ((180, 150), (160, 200), (140, 120)):
            d.ellipse((192 - rx, 192 - rx * 0.26, 192 + rx, 192 + rx * 0.26), outline=(214, 196, 160, a), width=9)
        ring = ring.resize((192, 192), Image.LANCZOS)
        small = thumb.resize((116, 116), Image.LANCZOS)
        back = ring.copy()
        back.alpha_composite(small, (38, 38))
        front = ring.crop((0, 96, 192, 192))
        back.alpha_composite(front, (0, 96))
        thumb = back
    thumb.save(RES / f"disc_{name}.png", optimize=True)
    print(name, w)

ring = Image.open(SRC / "8k_saturn_ring_alpha.png").convert("RGBA")
ring.resize((1024, 16), Image.LANCZOS).save(ASSETS / "saturn_ring.png", optimize=True)
print("ring", ring.size)
