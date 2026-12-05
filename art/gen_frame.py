"""Draws the station lounge wall with its window cut out (transparent), as res/drawable-nodpi/frame.png."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H, S = 1920, 1080, 2
CX, CY, A, R0 = 960.0, 512.0, 470.0, 400.0   # window: stadium, outer edge of the surround
HOLE = 48.0                                   # surround + metal ring + gasket, in px
OUT = Path(__file__).resolve().parent.parent / "app/src/main/res/drawable-nodpi/frame.png"

y, x = np.mgrid[0:H * S, 0:W * S].astype(np.float32) / S
dx = np.maximum(np.abs(x - CX) - A, 0)
dist = np.sqrt(dx * dx + (y - CY) ** 2)
d = dist - R0                                  # < 0 inside the window assembly
ny = (y - CY) / np.maximum(dist, 1)            # outward normal, y part (+ = facing down)
t = -d


def smooth(a, b, v):
    u = np.clip((v - a) / (b - a), 0, 1)
    return u * u * (3 - 2 * u)


def col(*rgb):
    return np.array(rgb, dtype=np.float32)


# Wall: warm off-white, darker toward the floor and the corners, lit by a cove at the ceiling and a sconce.
v = (y / H)[..., None]
wall = col(226, 221, 212) * (1 - v) + col(186, 179, 168) * v
wall *= (1 - 0.16 * smooth(500, 1150, np.hypot(x - CX, (y - CY) * 1.5)))[..., None]
wall += np.exp(-(((x - 1960) / 250) ** 2 + ((y - 410) / 300) ** 2))[..., None] * col(70, 52, 22)
wall += np.exp(-(((x + 40) / 420) ** 2 + ((y - 20) / 150) ** 2))[..., None] * col(48, 36, 16)
wall *= (1 - 0.05 * smooth(118, 126, d) * (1 - smooth(126, 130, d)))[..., None]       # panel seam
wall *= (1 - 0.30 * np.exp(-np.maximum(d, 0) / 16) * (0.55 + 0.45 * ny))[..., None]    # contact shadow
ceil = smooth(30, 22, y)[..., None]
wall = wall * (1 - ceil) + col(242, 240, 235) * ceil
wall *= (1 - 0.22 * smooth(22, 30, y) * (1 - smooth(30, 46, y)))[..., None]

# Window assembly, outside in: moulded white surround, brushed metal ring, black gasket.
surround = col(238, 236, 231) * (1.0 - 0.13 * ny * np.cos(np.pi * np.clip(t / 30, 0, 1)) - 0.04 * ny)[..., None]
metal = col(168, 171, 176) * (0.72 + 0.38 * ny + 0.35 * np.exp(-((t - 33) / 1.6) ** 2))[..., None]
gasket = col(20, 21, 24) * np.ones_like(surround)
img = wall
for edge, layer in ((0, surround), (30, metal), (43, gasket)):
    m = smooth(edge - 0.5, edge + 0.5, t)[..., None]
    img = img * (1 - m) + layer * m

# Glass: fully clear, with a soft shadow just inside the gasket so the view sits behind the wall.
inside = smooth(HOLE - 0.5, HOLE + 0.5, t)
shade = 0.62 * np.exp(-np.maximum(t - HOLE, 0) / 20) * (0.75 - 0.25 * ny)
alpha = (1 - inside) + inside * shade
img = img * (1 - inside)[..., None]

rng = np.random.default_rng(7)
img += rng.normal(0, 1.6, img.shape[:2])[..., None] * (1 - inside)[..., None]
base = Image.fromarray(np.dstack([np.clip(img, 0, 255), alpha * 255]).astype(np.uint8), "RGBA")

# Lounge furniture, slightly out of focus: teal armchairs in the corners, a low table, a wall sconce.
furn = Image.new("RGBA", base.size, (0, 0, 0, 0))
g = ImageDraw.Draw(furn)


def rr(box, r, fill):
    g.rounded_rectangle([c * S for c in box], r * S, fill=fill)


def chair(back, arm, seat):
    rr((back[0] - 6, back[1] + 10, back[2] + 6, 1100), 46, (0, 0, 0, 60))
    rr((*back, 1100), 44, (36, 96, 103, 255))
    rr((back[0] + 10, back[1] + 8, back[2] - 10, back[1] + 60), 30, (58, 126, 131, 255))
    rr((*seat, 1100), 26, (46, 112, 118, 255))
    rr((*arm, 1100), 34, (27, 78, 86, 255))
    rr((arm[0] + 8, arm[1] + 5, arm[2] - 8, arm[1] + 26), 12, (44, 106, 113, 255))


chair(back=(-70, 888, 118), arm=(70, 978, 345), seat=(100, 1010, 330))
chair(back=(1800, 912, 1990), arm=(1430, 992, 1830), seat=(1450, 1022, 1820))
furn = furn.filter(ImageFilter.GaussianBlur(3.5 * S))
# Chairs fall into shadow toward the floor.
fa = np.asarray(furn).astype(np.float32)
fa[..., :3] *= (1.08 - 0.5 * smooth(900, 1080, y))[..., None]
furn = Image.fromarray(np.clip(fa, 0, 255).astype(np.uint8), "RGBA")
lamp = Image.new("RGBA", base.size, (0, 0, 0, 0))
ImageDraw.Draw(lamp).rounded_rectangle([c * S for c in (1900, 262, 1950, 548)], 22 * S, fill=(255, 246, 222, 255))
furn = Image.alpha_composite(furn, lamp.filter(ImageFilter.GaussianBlur(5 * S)))
glow = Image.new("RGBA", base.size, (0, 0, 0, 0))
ImageDraw.Draw(glow).rounded_rectangle([c * S for c in (1880, 230, 1960, 580)], 30 * S, fill=(255, 226, 170, 150))
furn = Image.alpha_composite(glow.filter(ImageFilter.GaussianBlur(40 * S)), furn)

# Furniture never covers the window: keep it out of the glass.
fa = np.asarray(furn).copy()
fa[..., 3] = (fa[..., 3] * (1 - inside)).astype(np.uint8)
out = Image.alpha_composite(base, Image.fromarray(fa, "RGBA")).resize((W, H), Image.LANCZOS)
out.save(OUT, optimize=True)



print(OUT, OUT.stat().st_size)
