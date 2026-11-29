"""
Generates the textures and JSON for Faceless's blocks and proxy items.

Run from the project folder:   python3 tools/gen_assets.py
Needs Pillow (pip install pillow). Everything it writes is regenerated each run.
"""
import json
import math
import os
import random

from PIL import Image, ImageDraw

ROOT = "src/main/resources"
A = ROOT + "/assets/faceless"
D = ROOT + "/data/faceless"
R = random.Random(1666)


# ===================================================================== helpers

def save_png(img, path):
    path = f"{A}/textures/{path}.png"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    # Hand-made art (bigger than what this script draws) is never overwritten.
    if os.path.exists(path) and not os.environ.get("OVERWRITE_ART"):
        try:
            from PIL import Image as _I
            if _I.open(path).size[0] > img.size[0]:
                return
        except Exception:
            pass
    img.save(path)


def save_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


def shade(rgb, d):
    return tuple(max(0, min(255, c + d)) for c in rgb[:3]) + ((rgb[3],) if len(rgb) == 4 else (255,))


def noise_fill(img, rgb, n, box=None):
    w, h = img.size
    x0, y0, x1, y1 = box or (0, 0, w, h)
    for y in range(y0, y1):
        for x in range(x0, x1):
            img.putpixel((x, y), shade(rgb, R.randint(-n, n)))


def new(w=16, h=16, rgb=None, n=0):  # sizes are passed explicitly (S) for the 32x32 textures
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    if rgb is not None:
        noise_fill(img, rgb, n)
    return img


# ===================================================================== block textures (32x32)

S = 32  # texture size: twice vanilla's, for finer detail


def k(v):
    """A 16-pixel design coordinate, scaled to the texture size."""
    return int(round(v * S / 16))


def wood_grain(img, base, dark, x0, y0, w, h, horizontal=True):
    """Fills a board with long wavy grain lines and the odd knot."""
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            u, v = (x, y) if horizontal else (y, x)
            wave = math.sin(u * 0.35 + v * 1.7 + R.random() * 0.4)
            c = shade(base, int(wave * 6) + R.randint(-4, 4))
            if (v * 7 + int(u * 0.15)) % 5 == 0 and R.random() < 0.7:
                c = shade(dark, R.randint(-4, 4))
            img.putpixel((x, y), c)
    if R.random() < 0.7:  # a knot
        kx, ky = x0 + R.randrange(max(1, w - 4)) + 2, y0 + R.randrange(max(1, h - 2)) + 1
        for dx in range(-2, 3):
            for dy in range(-1, 2):
                if 0 <= kx + dx < img.width and 0 <= ky + dy < img.height and abs(dx) + abs(dy) * 2 < 3:
                    img.putpixel((kx + dx, ky + dy), shade(dark, -10 + abs(dx) * 4))


def planks(base, seam, rot=False, nails=False):
    img = new(S, S)
    rows = 4
    rh = S // rows
    for row in range(rows):
        y0 = row * rh
        cut = (row * 13 + 7) % S
        for x0, x1 in ((0, cut), (cut, S)):
            if x1 - x0 > 1:
                wood_grain(img, shade(base, R.randint(-6, 6)), shade(base, -22), x0, y0, x1 - x0, rh - 1)
        for x in range(S):  # the gap between boards
            img.putpixel((x, y0 + rh - 1), shade(seam, R.randint(-4, 4)))
        for y in range(y0, y0 + rh - 1):
            img.putpixel((cut, y), shade(seam, R.randint(-4, 4)))
        for x in range(S):  # a lighter top edge on each board
            img.putpixel((x, y0), shade(img.getpixel((x, y0)), 6))
        if nails:
            for nx in (k(1.5), S - k(1.5) - 1):
                img.putpixel((nx, y0 + rh // 2), (54, 54, 58, 255))
                img.putpixel((nx, y0 + rh // 2 - 1), (90, 90, 96, 255))
    if rot:
        for _ in range(14):  # rot, black damp and green mould
            cx, cy = R.randrange(S), R.randrange(S)
            mould = R.random() < 0.45
            rad = R.uniform(1.2, 3.2)
            for dx in range(-4, 5):
                for dy in range(-4, 5):
                    if math.hypot(dx, dy * 1.3) <= rad + R.random() * 0.8:
                        x, y = (cx + dx) % S, (cy + dy) % S
                        c = img.getpixel((x, y))
                        img.putpixel((x, y), shade((56, 72, 40), R.randint(-8, 6)) if mould else shade(c, -22))
    return img


def dead_log_side():
    img = new(S, S, (60, 58, 56), 5)
    x = 0
    while x < S:  # deep vertical cracks in the bark
        w = R.choice((1, 1, 2))
        for y in range(S):
            if R.random() < 0.9:
                for i in range(w):
                    if x + i < S:
                        img.putpixel((x + i, y), shade((30, 29, 28), R.randint(-4, 4)))
        x += w + R.randint(2, 4)
    for _ in range(10):  # ridges catch a little light
        x, y = R.randrange(S), R.randrange(S - 6)
        for i in range(R.randint(3, 6)):
            img.putpixel((x, y + i), shade((88, 85, 80), R.randint(-6, 6)))
    for _ in range(3):  # a knot hole
        cx, cy = R.randrange(3, S - 3), R.randrange(3, S - 3)
        for dx in range(-2, 3):
            for dy in range(-2, 3):
                r = math.hypot(dx, dy)
                if r <= 2.2:
                    img.putpixel((cx + dx, cy + dy), (18, 17, 16, 255) if r < 1.2 else (48, 46, 44, 255))
    return img


def dead_log_top():
    img = new(S, S, (34, 33, 32), 3)
    c = (S - 1) / 2
    for y in range(S):
        for x in range(S):
            r = math.hypot(x - c, y - c) + math.sin(math.atan2(y - c, x - c) * 5) * 0.4
            if r < S / 2 - 2.5:
                ring = int(r * 0.9) % 2 == 0
                img.putpixel((x, y), shade((100, 96, 90) if ring else (84, 80, 75), R.randint(-5, 5)))
            elif r < S / 2 - 1:
                img.putpixel((x, y), shade((44, 42, 40), R.randint(-4, 4)))
    x, y = int(c), int(c)
    for _ in range(k(7)):  # a dry crack from the heart outward
        img.putpixel((x, y), (36, 34, 32, 255))
        x += R.choice((0, 1))
        y += 1
    return img


def stone_bricks(base=(46, 46, 52), mortar=(22, 22, 26), cracked=False, marked=False):
    img = new(S, S)
    bh = S // 4
    for row in range(4):
        y0 = row * bh
        joints = (S // 2,) if row % 2 == 0 else (S // 4, 3 * S // 4)
        edges = [0, *joints, S]
        for i in range(len(edges) - 1):
            x0, x1 = edges[i], edges[i + 1]
            tone = R.randint(-6, 6)
            for y in range(y0, y0 + bh - 1):
                for x in range(x0, x1):
                    c = shade(base, tone + R.randint(-5, 5))
                    if y == y0:
                        c = shade(c, 8)  # top edge catches light
                    if y == y0 + bh - 2 or x == x1 - 2:
                        c = shade(c, -8)  # bottom/right edge in shadow
                    img.putpixel((x, y), c)
            for _ in range(3):  # pits
                img.putpixel((R.randrange(x0, x1), R.randrange(y0, y0 + bh - 1)), shade(base, -16))
        for x in range(S):
            img.putpixel((x, y0 + bh - 1), shade(mortar, R.randint(-3, 3)))
        for jx in joints:
            for y in range(y0, y0 + bh - 1):
                img.putpixel((jx - 1, y), shade(mortar, R.randint(-3, 3)))
    if cracked:
        for start in ((k(4), 0), (k(12), k(8))):
            x, y = start
            for _ in range(k(12)):
                if 0 <= x < S and 0 <= y < S:
                    img.putpixel((x, y), (14, 14, 17, 255))
                    if x + 1 < S:
                        img.putpixel((x + 1, y), shade(base, -14))
                x += R.choice((-1, 0, 1, 1))
                y += 1
    if marked:
        draw_mark(img, (196, 190, 180, 255), (S - 1) / 2, (S - 1) / 2, S * 0.33, scratch=True, width=2)
    return img


def draw_mark(img, color, cx, cy, r, scratch=False, width=1):
    """His mark: a circle with an X through it, drawn as a thick, slightly shaky stroke."""
    def dab(x, y):
        rad = width / 2
        for dx in range(-width, width + 1):
            for dy in range(-width, width + 1):
                if dx * dx + dy * dy <= rad * rad + 0.25:
                    xx, yy = int(round(x + dx)), int(round(y + dy))
                    if 0 <= xx < img.width and 0 <= yy < img.height and (not scratch or R.random() < 0.9):
                        img.putpixel((xx, yy), shade(color, R.randint(-12, 12)))

    steps = int(r * 16)
    for i in range(steps):
        t = 2 * math.pi * i / steps
        wobble = math.sin(t * 3) * 0.3
        dab(cx + (r + wobble) * math.cos(t), cy + (r + wobble) * math.sin(t))
    reach = r * 0.92
    for i in range(int(reach * 4) + 1):
        d = -reach + i * 0.5
        dab(cx + d, cy + d)  # one stroke of the X
        dab(cx + d, cy - d)                           # and the other


def wallpaper():
    img = new(S, S, (122, 124, 90), 4)
    for x in range(S):  # faded stripes
        if x % 8 in (0, 1, 2):
            for y in range(S):
                img.putpixel((x, y), shade((100, 104, 72), R.randint(-4, 4)))
    for y in range(3, S, 8):  # little faded roses
        for x in range(5, S, 8):
            for dx, dy in ((0, 0), (1, 0), (0, 1), (1, 1), (-1, 0), (0, -1)):
                img.putpixel(((x + dx) % S, (y + dy) % S), shade((150, 96, 88), R.randint(-10, 6)))
            img.putpixel((x, (y + 2) % S), (92, 110, 70, 255))
    for _ in range(4):  # torn away in places: rotten wood beneath, curled paper edges
        cx, cy = R.randrange(S), R.randrange(S)
        rx, ry = R.uniform(2.5, 5), R.uniform(3, 7)
        for dx in range(-6, 7):
            for dy in range(-8, 9):
                d = (dx / rx) ** 2 + (dy / ry) ** 2
                x, y = (cx + dx) % S, (cy + dy) % S
                if d <= 1:
                    img.putpixel((x, y), shade((72, 54, 38), R.randint(-6, 6)))
                elif d <= 1.35:
                    img.putpixel((x, y), shade((196, 190, 160), R.randint(-8, 4)))  # pale curled edge
    for x in range(S):  # damp creeping up from the floor
        for y in range(S - k(5), S):
            if R.random() < (y - (S - k(5))) / k(5) * 0.9:
                img.putpixel((x, y), shade(img.getpixel((x, y)), -24))
    return img


def boarded_window():
    img = new(S, S)
    frame = (58, 44, 32)
    for i in range(S):
        for t in range(2):
            for (x, y) in ((i, t), (i, S - 1 - t), (t, i), (S - 1 - t, i)):
                img.putpixel((x, y), shade(frame, R.randint(-6, 6) - t * 6))
    for y in range(2, S - 2):  # broken glass left in the corners
        for x in range(2, S - 2):
            if (x < k(4) and y < k(4) - (x - 2)) or (x > S - k(5) and y > S - k(5) + (S - 2 - x) // 2):
                img.putpixel((x, y), (150, 170, 176, 110))
    for y0, tilt in ((k(2), 0.0), (k(7), 0.12), (k(12), -0.06)):  # boards nailed across
        for x in range(2, S - 2):
            dy = int((x - S / 2) * tilt)
            for t in range(k(3)):
                y = y0 + dy + t
                if 2 <= y < S - 2:
                    c = shade((96, 72, 52), R.randint(-8, 8) + (8 if t == 0 else -10 if t == k(3) - 1 else 0))
                    img.putpixel((x, y), c)
        for nx in (k(2), S - k(2) - 1):
            ny = y0 + int((nx - S / 2) * tilt) + 2
            if 0 <= ny < S:
                img.putpixel((nx, ny), (44, 44, 48, 255))
    return img


def tv_screen_frames(frames=10):
    """The flickering screen alone, inset into the TV model."""
    img = new(S, S * frames)
    for f in range(frames):
        for y in range(S):
            for x in range(S):
                v = R.randint(30, 225)
                if (y + f * 3) % 11 < 2:
                    v = min(255, v + 40)  # a rolling bar
                cx, cy = (x - S / 2) / (S / 2), (y - S / 2) / (S / 2)
                v = int(v * (1 - 0.35 * (cx * cx + cy * cy)))  # curved old glass, darker at the edges
                img.putpixel((x, f * S + y), (v, v, min(255, v + 8), 255))
    return img


def tv_casing():
    img = new(S, S, (74, 52, 34), 4)
    for y in range(S):  # wood-grain veneer
        for x in range(S):
            if (y * 3 + int(math.sin(x * 0.3) * 2)) % 7 == 0:
                img.putpixel((x, y), shade((56, 38, 24), R.randint(-3, 3)))
    return img


def tv_front_panel():
    img = new(S, S, (30, 26, 24), 3)
    for x in (k(11), k(13.5)):  # knobs
        for dx in range(-1, 2):
            for dy in range(-1, 2):
                img.putpixel((x + dx, k(13.5) + dy), (130, 128, 120, 255) if dx == dy == 0 else (92, 90, 84, 255))
    for x in range(k(2), k(9)):  # speaker grille
        for y in range(k(12.5), k(15)):
            if x % 2 == 0:
                img.putpixel((x, y), (18, 16, 14, 255))
    return img


def mask_tex(size=S):
    """A blank white mask: smooth, a little uneven, two narrow black eye holes, a hint of cheekbones."""
    img = new(size, size)
    c = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            nx, ny = (x - c) / (size * 0.42), (y - size * 0.5) / (size * 0.48)
            if nx * nx + ny * ny <= 1 and not (ny > 0.55 and abs(nx) > 0.75 - (ny - 0.55)):
                lit = 1 - 0.28 * max(0, nx) - 0.12 * max(0, ny)
                base = 236 - int(10 * (nx * nx + ny * ny))
                v = int(base * lit)
                img.putpixel((x, y), (v, v - 3, v - 8, 255))
    for side in (-1, 1):  # eye holes
        ex, ey = c + side * size * 0.17, size * 0.40
        for y in range(size):
            for x in range(size):
                if ((x - ex) / (size * 0.085)) ** 2 + ((y - ey) / (size * 0.035)) ** 2 <= 1:
                    img.putpixel((x, y), (14, 12, 12, 255))
        for x in range(int(ex - size * 0.1), int(ex + size * 0.1)):  # the brow ridge shadow
            y = int(ey - size * 0.07)
            if img.getpixel((x, y))[3]:
                img.putpixel((x, y), shade(img.getpixel((x, y)), -16))
    for y in range(int(size * 0.62), int(size * 0.66)):  # a faint closed mouth line
        for x in range(int(c - size * 0.08), int(c + size * 0.08)):
            img.putpixel((x, y), shade(img.getpixel((x, y)), -14))
    return img


def mask_worn(img, wear):
    """Age a mask: 1 = cracked and chipped, 2 = also grimy, streaked under the eyes, his mark on the forehead."""
    img = img.copy()
    size = img.width
    solid = lambda x, y: 0 <= x < size and 0 <= y < size and img.getpixel((x, y))[3] > 0
    for start in ((int(size * 0.22), int(size * 0.12)), (int(size * 0.78), int(size * 0.7)), (int(size * 0.6), int(size * 0.9))):
        x, y = start
        for _ in range(int(size * 0.35)):  # cracks running in from the edge
            if solid(x, y):
                img.putpixel((x, y), (70, 66, 62, 255))
            x += R.choice((-1, 0, 1))
            y += R.choice((-1, 1, 1)) if start[1] < size / 2 else R.choice((-1, -1, 1))
    for _ in range(int(size * 0.4)):  # chips
        x, y = R.randrange(size), R.randrange(size)
        if solid(x, y):
            img.putpixel((x, y), shade(img.getpixel((x, y)), -40))
    if wear >= 2:
        for y in range(size):  # grime, heavier toward the bottom
            for x in range(size):
                if solid(x, y) and img.getpixel((x, y))[0] > 40:
                    img.putpixel((x, y), shade(img.getpixel((x, y)), -int(30 + 40 * y / size + R.randint(0, 12))))
        for side in (-1, 1):  # dark streaks running down from the eye holes
            ex = int(size / 2 + side * size * 0.17)
            for y in range(int(size * 0.44), int(size * 0.8)):
                if solid(ex, y) and R.random() < 0.85:
                    img.putpixel((ex, y), (62, 24, 20, 255))
        draw_mark(img, (40, 34, 32, 255), size / 2 - 0.5, size * 0.2, size * 0.08, width=1)  # his mark on the forehead
    return img


def hood_layer_worn(img, wear):
    img = img.copy()
    w, h = img.size
    for _ in range(26):  # tears and frayed holes
        x, y = R.randrange(w), R.randrange(32, h)
        if img.getpixel((x, y))[3] == 0:
            continue
        for dx in range(-1, 2):
            for dy in range(-2, 3):
                if R.random() < 0.55 and 0 <= x + dx < w and 0 <= y + dy < h and img.getpixel((x + dx, y + dy))[3] > 0:
                    img.putpixel((x + dx, y + dy), (0, 0, 0, 0) if R.random() < 0.5 else (14, 14, 16, 255))
    if wear >= 2:
        draw_mark(img, (206, 200, 188, 255), 64 + 7.5, 40 + 9, 5.5, width=1)  # his mark, painted on the back
    return img


def mask_hanging_tex():
    img = mask_tex()
    img.putpixel((S // 2, 0), (70, 70, 74, 255))  # the nail it hangs from
    img.putpixel((S // 2 - 1, 0), (70, 70, 74, 255))
    img.putpixel((S // 2, 1), (110, 110, 116, 255))
    return img


def pages_tex():
    img = new(S, S)
    for (x0, y0, x1, y1, tilt) in ((k(1), k(2), k(9.5), k(13), 0), (k(7), k(4), k(15), k(15.5), 1)):
        for y in range(y0, y1):
            for x in range(x0, x1):
                edge = y in (y0, y1 - 1) or x in (x0, x1 - 1)
                if not (edge and R.random() < 0.35):
                    stain = -14 if R.random() < 0.04 else 0
                    img.putpixel((x, y), shade((216, 208, 188), R.randint(-6, 6) + stain + (y - y0) // 6 * -2))
        for y in range(y0 + 3, y1 - 2, 3):  # scrawled lines
            end = x1 - 2 - R.randrange(k(3))
            for x in range(x0 + 2, end):
                if R.random() < 0.85:
                    img.putpixel((x, y + (1 if (x // 3) % 3 == 0 else 0)), (58, 50, 46, 255))
        nx = (x0 + x1) // 2
        img.putpixel((nx, y0 + 1), (64, 64, 70, 255))
        img.putpixel((nx, y0 + 2), (40, 40, 44, 255))
    return img


CHARCOAL = (18, 16, 16, 255)

# A tiny 3x5 hand-scrawled alphabet for the written warnings.
GLYPHS = {
    "A": ["010", "101", "111", "101", "101"], "D": ["110", "101", "101", "101", "110"],
    "E": ["111", "100", "110", "100", "111"], "F": ["111", "100", "110", "100", "100"],
    "H": ["101", "101", "111", "101", "101"], "K": ["101", "110", "100", "110", "101"],
    "L": ["100", "100", "100", "100", "111"], "N": ["101", "111", "111", "111", "101"],
    "O": ["111", "101", "101", "101", "111"], "S": ["111", "100", "111", "001", "111"],
    "T": ["111", "010", "010", "010", "010"], "V": ["101", "101", "101", "101", "010"],
    "W": ["101", "101", "111", "111", "101"], "Y": ["101", "101", "010", "010", "010"],
    "'": ["010", "010", "000", "000", "000"], " ": ["000", "000", "000", "000", "000"],
    "M": ["101", "111", "111", "101", "101"], "I": ["111", "010", "010", "010", "111"],
    "G": ["111", "100", "101", "101", "111"],
}


def scrawl_text(img, lines, scale=2):
    """Writes lines of capitals, centred, each letter a little crooked, like it was done in a hurry."""
    lh = 5 * scale + 3
    y0 = (S - len(lines) * lh + 3) // 2
    for li, text in enumerate(lines):
        gap = 1 if len(text) * (3 * scale + 1) - 1 <= S - 2 else 0  # squeeze long words together
        width = len(text) * (3 * scale + gap) - gap
        x = (S - width) // 2
        for ch in text:
            g = GLYPHS[ch]
            jy = R.choice((-1, 0, 0, 1))
            for gy, row in enumerate(g):
                for gx, bit in enumerate(row):
                    if bit == "1":
                        for sy in range(scale):
                            for sx in range(scale):
                                px, py = x + gx * scale + sx, y0 + li * lh + gy * scale + sy + jy
                                if 0 <= px < S and 0 <= py < S and R.random() < 0.92:
                                    img.putpixel((px, py), shade(CHARCOAL, R.randint(-6, 10)))
            x += 3 * scale + gap


def stroke(img, pts, width=2):
    """A charcoal line through a list of points, a little shaky."""
    for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
        n = int(max(abs(x1 - x0), abs(y1 - y0)) * 2) + 1
        for i in range(n):
            t = i / max(1, n - 1)
            x, y = x0 + (x1 - x0) * t + R.uniform(-0.3, 0.3), y0 + (y1 - y0) * t + R.uniform(-0.3, 0.3)
            for dx in range(width):
                for dy in range(width):
                    xx, yy = int(round(x)) + dx - width // 2, int(round(y)) + dy - width // 2
                    if 0 <= xx < S and 0 <= yy < S:
                        img.putpixel((xx, yy), shade(CHARCOAL, R.randint(-6, 10)))


def mark_design(design):
    img = new(S, S)
    c = (S - 1) / 2
    if design == "circle":
        draw_mark(img, CHARCOAL, c, c, S * 0.4, width=3)
    elif design == "tally":
        # Counting something: two full groups of five, and a third group not finished yet.
        for gi, (gx, gy, n) in enumerate(((k(1), k(1.5), 5), (k(8.5), k(1.5), 5), (k(1), k(9), 3))):
            for i in range(min(n, 4)):
                x = gx + i * k(1.6)
                stroke(img, [(x + R.uniform(-0.5, 0.5), gy), (x + R.uniform(-1, 1), gy + k(5.5))], 1)
            if n == 5:
                stroke(img, [(gx - k(0.6), gy + k(4.8)), (gx + k(5.6), gy + k(0.8))], 1)
    elif design == "figure":
        stroke(img, [(c, k(1)), (c - 1, k(3)), (c + 1, k(3)), (c, k(1))], 2)              # small blank head
        stroke(img, [(c, k(3.5)), (c, k(10))], 2)                                        # long body
        stroke(img, [(c, k(4.5)), (c - k(5), k(13))], 2)                                 # arms too long
        stroke(img, [(c, k(4.5)), (c + k(5), k(13))], 2)
        stroke(img, [(c, k(10)), (c - k(2.5), S - 1)], 2)                               # legs
        stroke(img, [(c, k(10)), (c + k(2.5), S - 1)], 2)
        for side in (-1, 1):                                                             # tendrils
            stroke(img, [(c, k(4)), (c + side * k(3), k(2)), (c + side * k(6), k(3)), (c + side * k(7), k(1))], 1)
    elif design == "eye":
        for i in range(60):
            t = 2 * math.pi * i / 60
            for (rx, ry) in ((S * 0.42, S * 0.2),):
                x, y = c + rx * math.cos(t), c + ry * math.sin(t) * (1 if math.sin(t) > 0 else 0.9)
                stroke(img, [(x, y), (x, y)], 2)
        for i in range(12):  # the pupil, scribbled out hard
            stroke(img, [(c - k(2.5) + R.uniform(-1, 1), c - k(2.5) + i * 0.4), (c + k(2.5) + R.uniform(-1, 1), c + k(2.5) - i * 0.4)], 2)
        stroke(img, [(k(2), k(2)), (S - k(2), S - k(2))], 2)  # crossed out
    elif design == "spiral":
        pts = []
        for i in range(140):
            t = i * 0.16
            r = 0.6 + t * 1.12
            pts.append((c + r * math.cos(t), c + r * math.sin(t)))
        stroke(img, pts, 2)
    elif design == "scrawl":
        x, y = k(2), k(3)
        pts = [(x, y)]
        for i in range(26):
            x = min(S - 2, max(1, x + R.uniform(-6, 7)))
            y = min(S - 2, max(1, y + R.uniform(-4, 6)))
            pts.append((x, y))
        stroke(img, pts, 2)
    else:
        words = {"no_eyes": ["NO", "EYES"], "he_sees": ["HE", "SEES"], "dont_look": ["DON'T", "LOOK"],
                 "follows": ["FOL", "LOWS"], "leave": ["LEAVE"]}[design]
        scrawl_text(img, words, scale=2)
    for _ in range(8):  # charcoal dust
        img.putpixel((R.randrange(S), R.randrange(S)), (30, 28, 28, 150))
    if design in ("no_eyes", "he_sees", "dont_look", "follows", "leave"):
        return img  # written words stay plain black charcoal
    # A faint pale scrape around every stroke, so the drawn marks still read on dark bark and stone.
    src = img.copy()
    for y in range(S):
        for x in range(S):
            if src.getpixel((x, y))[3] == 0:
                near = any(0 <= x + dx < S and 0 <= y + dy < S and src.getpixel((x + dx, y + dy))[3] > 200
                           for dx in (-1, 0, 1) for dy in (-1, 0, 1))
                if near:
                    img.putpixel((x, y), (168, 160, 148, 120))
    return img


def missing_poster():
    """A MISSING poster: aged paper, a printed heading, a faded photo of someone with no face, space for a name."""
    img = new(S, S)
    for y in range(1, S - 1):
        for x in range(1, S - 1):
            torn = (y in (1, S - 2) or x in (1, S - 2)) and R.random() < 0.3
            if not torn:
                img.putpixel((x, y), shade((224, 218, 200), R.randint(-6, 6) - (10 if R.random() < 0.03 else 0)))
    for y in range(S - 7, S - 1):  # water damage at the bottom
        for x in range(1, S - 1):
            if img.getpixel((x, y))[3] and R.random() < (y - (S - 8)) / 9:
                img.putpixel((x, y), shade(img.getpixel((x, y)), -26))
    # MISSING, printed (so not crooked), with a proper wide M and slim I's so it reads clearly.
    printed = dict(GLYPHS)
    printed["M"] = ["10001", "11011", "10101", "10001", "10001"]
    printed["I"] = ["1", "1", "1", "1", "1"]
    word = "MISSING"
    width = sum(len(printed[ch][0]) for ch in word) + len(word) - 1
    x = (S - width) // 2
    for ch in word:
        for gy, row in enumerate(printed[ch]):
            for gx, bit in enumerate(row):
                if bit == "1":
                    img.putpixel((x + gx, 3 + gy), (24, 20, 18, 255))
        x += len(printed[ch][0]) + 1
    x0, y0, x1, y1 = k(4.5), k(5.5), k(11.5), k(11.5)  # the photo
    for y in range(y0, y1):
        for x in range(x0, x1):
            img.putpixel((x, y), shade((150, 146, 138), R.randint(-8, 8)))
    cx = (x0 + x1) / 2
    for y in range(y0, y1):
        for x in range(x0, x1):
            head = ((x - cx) / 3.2) ** 2 + ((y - (y0 + 4.5)) / 3.8) ** 2 <= 1
            shoulders = y > y0 + 8 and abs(x - cx) < 2 + (y - y0 - 8) * 1.3
            if head or shoulders:
                img.putpixel((x, y), shade((70, 66, 62), R.randint(-4, 4)))
    for y in range(y0 + 2, y0 + 7):  # the face is just pale and blank
        for x in range(int(cx) - 1, int(cx) + 2):
            img.putpixel((x, y), shade((196, 192, 186), R.randint(-6, 6)))
    for x in range(x0, x1):  # photo border
        img.putpixel((x, y0), (60, 56, 52, 255))
        img.putpixel((x, y1 - 1), (60, 56, 52, 255))
    for y in range(y0, y1):
        img.putpixel((x0, y), (60, 56, 52, 255))
        img.putpixel((x1 - 1, y), (60, 56, 52, 255))
    for nx in (k(2), S - k(2) - 1):  # nails
        img.putpixel((nx, 2), (64, 64, 70, 255))
    return img


MARK_DESIGNS = ["circle", "tally", "figure", "no_eyes", "he_sees", "dont_look", "follows", "leave", "eye", "spiral", "scrawl"]


def totem_tex():
    img = new(S, S)
    stick = (86, 64, 42)

    def line(x0, y0, x1, y1, col):
        n = int(max(abs(x1 - x0), abs(y1 - y0))) + 1
        for i in range(n):
            t = i / max(1, n - 1)
            x, y = int(round(x0 + (x1 - x0) * t)), int(round(y0 + (y1 - y0) * t))
            for w in (0, 1):
                if 0 <= x + w < S and 0 <= y < S:
                    img.putpixel((x + w, y), shade(col, R.randint(-8, 6) - w * 10))

    line(S / 2 - 1, k(1), S / 2 - 1, S - 1, stick)               # spine
    line(k(2), k(5), S - k(2), k(5.5), stick)                    # arms
    line(k(3), k(4), k(1), k(8), stick)                          # hanging twigs
    line(S - k(3), k(4.5), S - k(1), k(8.5), stick)
    line(S / 2 - 1, k(10), k(3), S - 1, shade(stick, -8))        # legs
    line(S / 2, k(10), S - k(3), S - 1, shade(stick, -8))
    for (x, y) in ((S // 2 - 2, k(5)), (S // 2, k(5) + 1), (S // 2 - 1, k(5) - 1), (S // 2 - 2, k(10)), (S // 2, k(10) + 1)):
        img.putpixel((x, y), (196, 186, 156, 255))  # twine
    return img


def door_halves():
    base, seam = (68, 66, 63), (32, 31, 30)
    top, bottom = new(S, S), new(S, S)
    for img in (top, bottom):
        for i in range(4):
            wood_grain(img, shade(base, R.randint(-5, 5)), shade(base, -20), i * S // 4, 0, S // 4 - 1, S, horizontal=False)
            for y in range(S):
                img.putpixel((i * S // 4 + S // 4 - 1, y), shade(seam, R.randint(-3, 3)))
        for y in range(k(1), k(2.5)):  # cross brace
            for x in range(S):
                img.putpixel((x, y), shade((54, 52, 50), R.randint(-4, 4)))
    for y in range(k(4), k(10)):  # a small cracked window in the top half
        for x in range(k(4), k(12)):
            border = y in (k(4), k(10) - 1) or x in (k(4), k(12) - 1)
            top.putpixel((x, y), shade((40, 38, 36), 0) if border else ((0, 0, 0, 0) if (x * 3 + y) % 9 else (40, 48, 52, 190)))
    for y in range(k(1), k(3)):  # the handle
        bottom.putpixel((S - k(4), y), (124, 116, 100, 255))
        bottom.putpixel((S - k(4) + 1, y), (86, 80, 70, 255))
    return top, bottom


# ===================================================================== item textures (32x32)

def knife_tex():
    img = new(S, S)
    # The blade: a narrow clip-point, a bright edge, a darker spine and a fuller groove.
    for i in range(k(10)):
        x, y = S - 3 - i, 2 + i
        width = 3 if i > 2 else 2
        for w in range(width):
            xx = x - w
            if 0 <= xx < S:
                col = (226, 228, 234) if w == 0 else (176, 178, 186) if w == 1 else (128, 130, 138)
                img.putpixel((xx, y), col + (255,))
        if 3 < i < k(8):
            img.putpixel((x - 1, y + 1), (150, 152, 160, 255))  # fuller
    tip_x, tip_y = S - 3, 2
    img.putpixel((tip_x + 1, tip_y - 1), (240, 240, 244, 255))
    # The guard.
    gx, gy = S - 3 - k(10), 2 + k(10)
    for d in range(-3, 4):
        img.putpixel((gx + d, gy + d), (52, 52, 56, 255))
        img.putpixel((gx + d + 1, gy + d), (80, 80, 86, 255))
    # The handle, wrapped in black cloth with a pale band.
    for i in range(k(6)):
        x, y = gx - 2 - i, gy + 2 + i
        for w in range(3):
            if 0 <= x - w + 1 < S and y < S:
                wrap = (i % 3 == 0)
                img.putpixel((x - w + 1, y), (60, 54, 50, 255) if wrap else (24, 22, 22, 255) if w != 1 else (38, 34, 34, 255))
    px, py = gx - 2 - k(6), gy + 2 + k(6)
    if 0 <= px < S and py < S:
        img.putpixel((px, py - 1), (110, 110, 116, 255))  # pommel
    img.putpixel((S - 3 - k(5), 2 + k(5)), (112, 22, 20, 255))  # a dark stain near the edge
    img.putpixel((S - 3 - k(5) - 1, 2 + k(5) + 1), (88, 16, 14, 255))
    return img


def hood_item_tex():
    img = new(S, S)
    for y in range(k(1.5), S - 1):
        for x in range(k(2), S - k(2)):
            nx, ny = (x - S / 2) / (S * 0.38), (y - S * 0.42) / (S * 0.36)
            if nx * nx + ny * ny <= 1 or y > S * 0.55:
                folds = int(math.sin(x * 0.7) * 4)
                img.putpixel((x, y), shade((34, 34, 38), R.randint(-4, 4) + folds))
    for y in range(k(3.5), k(10)):  # the dark inside of the hood
        for x in range(k(4.5), k(11.5)):
            if ((x - S / 2) / (S * 0.21)) ** 2 + ((y - S * 0.42) / (S * 0.21)) ** 2 <= 1:
                img.putpixel((x, y), (6, 6, 8, 255))
    for y in range(k(10.5), k(14.5)):  # drawstrings
        img.putpixel((k(6), y), (186, 180, 170, 255))
        img.putpixel((k(10), y), (186, 180, 170, 255))
    return img


def charcoal_tex():
    img = new(S, S)
    for i in range(k(11)):
        x, y = k(3) + i, S - k(4) - i
        for w in range(3):
            if x + w < S:
                img.putpixel((x + w, y), shade((26, 24, 24), R.randint(-6, 6) + (10 if w == 0 else 0)))
    for i in range(k(3)):  # paper wrap at the end
        x, y = k(3) + i, S - k(4) - i
        for w in range(3):
            img.putpixel((x + w, y), shade((206, 196, 172), R.randint(-6, 6)))
    img.putpixel((k(3) + k(11), S - k(4) - k(11)), (80, 78, 76, 255))
    return img


def journal_tex():
    img = new(S, S)
    for y in range(k(2), S - k(1)):
        for x in range(k(3), S - k(3)):
            img.putpixel((x, y), shade((88, 60, 42), R.randint(-6, 6) - (8 if (x + y) % 9 == 0 else 0)))
    for y in range(k(2.5), S - k(1.5)):
        img.putpixel((S - k(3), y), (216, 208, 188, 255))  # page edges
        img.putpixel((S - k(3) - 1, y), (190, 182, 162, 255))
    for y in range(k(2), S - k(1)):
        for x in range(k(3), k(4)):
            img.putpixel((x, y), (48, 32, 22, 255))  # spine
    draw_mark(img, (24, 18, 14, 255), S / 2 - 0.5, S / 2 + 1, S * 0.2, width=1)
    return img


def camcorder_tex():
    img = new(S, S)
    for y in range(k(5), k(12)):  # the body
        for x in range(k(3), k(12)):
            img.putpixel((x, y), shade((44, 44, 48), R.randint(-4, 4) + (8 if y == k(5) else 0)))
    for y in range(k(6), k(11)):  # the lens barrel
        for x in range(k(12), k(15)):
            img.putpixel((x, y), shade((30, 30, 34), R.randint(-3, 3)))
    for y in range(k(6.5), k(10.5)):
        img.putpixel((k(15), y), (80, 110, 140, 255))  # glass glint
    for y in range(k(3), k(5)):  # viewfinder on top
        for x in range(k(4), k(8)):
            img.putpixel((x, y), (36, 36, 40, 255))
    img.putpixel((k(10), k(6)), (200, 30, 30, 255))  # REC light
    for y in range(k(12), k(14)):  # hand strap
        for x in range(k(4), k(11)):
            img.putpixel((x, y), (60, 50, 40, 255))
    return img


def flashlight_textures():
    body = new(S, S, (46, 46, 50), 4)
    for y in range(S):
        if y % 4 == 0:
            for x in range(S):
                body.putpixel((x, y), (28, 28, 32, 255))  # grip rings
        elif y % 4 == 1:
            for x in range(S):
                body.putpixel((x, y), shade(body.getpixel((x, y)), 10))
    for y in range(k(6), k(8)):
        for x in range(k(6), k(8)):
            body.putpixel((x, y), (156, 32, 28, 255))  # the switch
    metal = new(S, S, (150, 150, 156), 5)
    for y in range(S):
        for x in range(S):
            if (x + y) % 6 == 0:
                metal.putpixel((x, y), shade(metal.getpixel((x, y)), 14))  # brushed
    lens, lens_on = new(S, S), new(S, S)
    c = (S - 1) / 2
    for y in range(S):
        for x in range(S):
            r = math.hypot(x - c, y - c) / (S / 2)
            if r < 1:
                ring = 0.82 < r < 0.95
                lens.putpixel((x, y), (90, 90, 96, 255) if ring else shade((172, 178, 184), -int(r * 40)))
                lens_on.putpixel((x, y), (120, 116, 100, 255) if ring else shade((255, 248, 200), -int(r * 30)))
    return body, metal, lens, lens_on


def hood_armor_layer():
    """128x64 humanoid armour layout (twice vanilla's 64x32): the hoodie covers body and arms."""
    img = new(128, 64)
    cloth = (34, 34, 38)

    def box(u, v, w, h, d):
        u, v, w, h, d = u * 2, v * 2, w * 2, h * 2, d * 2
        for (x0, y0, ww, hh) in ((u + d, v, w, d), (u + d + w, v, w, d), (u, v + d, d, h),
                                 (u + d, v + d, w, h), (u + d + w, v + d, d, h), (u + 2 * d + w, v + d, w, h)):
            for y in range(y0, y0 + hh):
                for x in range(x0, x0 + ww):
                    img.putpixel((x, y), shade(cloth, R.randint(-4, 4) + int(math.sin(x * 0.8) * 3)))

    box(16, 16, 8, 12, 4)   # body
    box(40, 16, 4, 12, 4)   # arm
    for y in range(40, 64):  # zip
        img.putpixel((48, y), (18, 18, 22, 255))
        img.putpixel((47, y), (52, 52, 58, 255) if y % 2 else (18, 18, 22, 255))
    for y in range(42, 50):  # drawstrings
        img.putpixel((44, y), (186, 180, 170, 255))
        img.putpixel((51, y), (186, 180, 170, 255))
    for y in range(40, 52):  # the hood hanging down the back
        for x in range(66, 78):
            if ((x - 72) / 6) ** 2 + ((y - 40) / 12) ** 2 <= 1:
                img.putpixel((x, y), shade((22, 22, 26), R.randint(-3, 3)))
    for y in range(36, 40):  # pocket
        for x in range(42, 54):
            pass
    for x in range(88, 96):  # cuffs
        img.putpixel((x, 62), (24, 24, 28, 255))
        img.putpixel((x, 63), (24, 24, 28, 255))
    return img


def mask_view():
    """What you see wearing the mask: its dark inside, with two eye holes to look through (512x256)."""
    w, h = 512, 256
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    for y in range(h):
        for x in range(w):
            # Two soft almond-shaped eye holes, a little closer together than comfortable.
            best = 9.0
            for ex in (w * 0.38, w * 0.62):
                d = ((x - ex) / (w * 0.15)) ** 2 + ((y - h * 0.46) / (h * 0.19)) ** 2
                best = min(best, d)
            if best <= 1:
                continue  # clear
            edge = min(1.0, (best - 1) / 0.6)
            v = int(26 - 14 * min(1, best / 6))  # the inside of the mask, in shadow
            img.putpixel((x, y), (v, v - 2 if v > 2 else 0, v - 4 if v > 4 else 0, int(255 * min(0.93, 0.45 + 0.5 * edge))))
    return img


# ===================================================================== JSON helpers

BS = f"{A}/blockstates"
BM = f"{A}/models/block"
IM = f"{A}/models/item"
LANG = {}


def blockstate(name, obj):
    save_json(f"{BS}/{name}.json", obj)


def model(name, obj):
    save_json(f"{BM}/{name}.json", obj)


def item_model(name, obj):
    save_json(f"{IM}/{name}.json", obj)


def block_item(name, parent=None):
    item_model(name, {"parent": parent or f"faceless:block/{name}"})


def flat_item(name, texture=None, handheld=False):
    item_model(name, {"parent": "minecraft:item/handheld" if handheld else "minecraft:item/generated",
                      "textures": {"layer0": texture or f"faceless:item/{name}"}})


def loot_self(name):
    save_json(f"{D}/loot_table/blocks/{name}.json", {
        "type": "minecraft:block", "pools": [{"rolls": 1, "bonus_rolls": 0,
                                              "entries": [{"type": "minecraft:item", "name": f"faceless:{name}"}],
                                              "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def cube_all(name, tex=None, render=None):
    m = {"parent": "minecraft:block/cube_all", "textures": {"all": tex or f"faceless:block/{name}"}}
    if render:
        m["render_type"] = render
    model(name, m)
    blockstate(name, {"variants": {"": {"model": f"faceless:block/{name}"}}})
    block_item(name)
    loot_self(name)


def stairs(name, tex):
    for suffix, parent in (("", "stairs"), ("_inner", "inner_stairs"), ("_outer", "outer_stairs")):
        model(name + suffix, {"parent": f"minecraft:block/{parent}",
                              "textures": {"bottom": tex, "top": tex, "side": tex}})
    variants = {}
    yrot = {"east": 0, "south": 90, "west": 180, "north": 270}
    for facing in ("east", "north", "south", "west"):
        for half in ("bottom", "top"):
            for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                m = name + ("" if shape == "straight" else "_inner" if "inner" in shape else "_outer")
                y = yrot[facing]
                if half == "bottom" and shape in ("inner_left", "outer_left"):
                    y -= 90
                if half == "top" and shape in ("inner_right", "outer_right"):
                    y += 90
                v = {"model": f"faceless:block/{m}"}
                if half == "top":
                    v["x"] = 180
                y %= 360
                if y:
                    v["y"] = y
                if half == "top" or y:
                    v["uvlock"] = True
                variants[f"facing={facing},half={half},shape={shape}"] = v
    blockstate(name, {"variants": variants})
    block_item(name)
    loot_self(name)


def slab(name, tex, full_model):
    model(name, {"parent": "minecraft:block/slab", "textures": {"bottom": tex, "top": tex, "side": tex}})
    model(name + "_top", {"parent": "minecraft:block/slab_top", "textures": {"bottom": tex, "top": tex, "side": tex}})
    blockstate(name, {"variants": {
        "type=bottom": {"model": f"faceless:block/{name}"},
        "type=top": {"model": f"faceless:block/{name}_top"},
        "type=double": {"model": full_model}}})
    block_item(name)
    save_json(f"{D}/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": f"faceless:{name}", "functions": [
            {"function": "minecraft:set_count", "count": 2, "add": False,
             "conditions": [{"condition": "minecraft:block_state_property", "block": f"faceless:{name}",
                             "properties": {"type": "double"}}]},
            {"function": "minecraft:explosion_decay"}]}]}]})


def fence(name, tex):
    model(name + "_post", {"parent": "minecraft:block/fence_post", "textures": {"texture": tex}})
    model(name + "_side", {"parent": "minecraft:block/fence_side", "textures": {"texture": tex}})
    model(name + "_inventory", {"parent": "minecraft:block/fence_inventory", "textures": {"texture": tex}})
    parts = [{"apply": {"model": f"faceless:block/{name}_post"}}]
    for d, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        a = {"model": f"faceless:block/{name}_side", "uvlock": True}
        if y:
            a["y"] = y
        parts.append({"when": {d: "true"}, "apply": a})
    blockstate(name, {"multipart": parts})
    block_item(name, f"faceless:block/{name}_inventory")
    loot_self(name)


def fence_gate(name, tex):
    for s, p in (("", "template_fence_gate"), ("_open", "template_fence_gate_open"),
                 ("_wall", "template_fence_gate_wall"), ("_wall_open", "template_fence_gate_wall_open")):
        model(name + s, {"parent": f"minecraft:block/{p}", "textures": {"texture": tex}})
    variants = {}
    for facing, y in (("south", 0), ("west", 90), ("north", 180), ("east", 270)):
        for in_wall in ("false", "true"):
            for open_ in ("false", "true"):
                m = name + ("_wall" if in_wall == "true" else "") + ("_open" if open_ == "true" else "")
                v = {"model": f"faceless:block/{m}", "uvlock": True}
                if y:
                    v["y"] = y
                variants[f"facing={facing},in_wall={in_wall},open={open_}"] = v
    blockstate(name, {"variants": variants})
    block_item(name)
    loot_self(name)


def door(name, top, bottom):
    for part in ("bottom_left", "bottom_left_open", "bottom_right", "bottom_right_open",
                 "top_left", "top_left_open", "top_right", "top_right_open"):
        model(f"{name}_{part}", {"parent": f"minecraft:block/door_{part}",
                                 "textures": {"top": top, "bottom": bottom}, "render_type": "minecraft:cutout"})
    base = {"east": 0, "south": 90, "west": 180, "north": 270}
    variants = {}
    for facing in ("east", "north", "south", "west"):
        for half in ("lower", "upper"):
            for hinge in ("left", "right"):
                for open_ in ("false", "true"):
                    h = "bottom" if half == "lower" else "top"
                    y = base[facing]
                    if open_ == "true":
                        y += 90 if hinge == "left" else 270
                    m = f"{name}_{h}_{hinge}" + ("_open" if open_ == "true" else "")
                    v = {"model": f"faceless:block/{m}"}
                    if y % 360:
                        v["y"] = y % 360
                    variants[f"facing={facing},half={half},hinge={hinge},open={open_}"] = v
    blockstate(name, {"variants": variants})
    flat_item(name)
    save_json(f"{D}/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": f"faceless:{name}"}],
        "conditions": [{"condition": "minecraft:block_state_property", "block": f"faceless:{name}",
                        "properties": {"half": "lower"}}, {"condition": "minecraft:survives_explosion"}]}]})


def decal_model(name, tex):
    model(name, {"ambientocclusion": False, "textures": {"particle": tex, "tex": tex},
                 "render_type": "minecraft:cutout",
                 "elements": [{"from": [0, 0, 15.2], "to": [16, 16, 15.2], "shade": False,
                               "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#tex"},
                                         "south": {"uv": [16, 0, 0, 16], "texture": "#tex"}}}]})


def decal(name, tex, has_item=True):
    """Flat on a wall, like a ladder: facing points away from the wall."""
    model(name, {"ambientocclusion": False, "textures": {"particle": tex, "tex": tex},
                 "render_type": "minecraft:cutout",
                 "elements": [{"from": [0, 0, 15.2], "to": [16, 16, 15.2], "shade": False,
                               "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#tex"},
                                         "south": {"uv": [16, 0, 0, 16], "texture": "#tex"}}}]})
    blockstate(name, {"variants": {
        "facing=north": {"model": f"faceless:block/{name}"},
        "facing=east": {"model": f"faceless:block/{name}", "y": 90},
        "facing=south": {"model": f"faceless:block/{name}", "y": 180},
        "facing=west": {"model": f"faceless:block/{name}", "y": 270}}})
    if has_item:
        flat_item(name, tex)
        loot_self(name)


# ===================================================================== write it all

def main():
    # ---- textures
    save_png(dead_log_side(), "block/dead_log")
    save_png(dead_log_top(), "block/dead_log_top")
    save_png(planks((70, 68, 65), (36, 35, 34)), "block/dead_planks")
    save_png(planks((92, 70, 50), (46, 34, 24), rot=True), "block/rotten_planks")
    save_png(planks((84, 64, 46), (40, 30, 22), rot=True, nails=True), "block/creaky_floor")
    save_png(wallpaper(), "block/peeling_wallpaper")
    save_png(boarded_window(), "block/boarded_window")
    save_png(stone_bricks(), "block/dark_stone_bricks")
    save_png(stone_bricks(cracked=True), "block/cracked_dark_stone_bricks")
    save_png(stone_bricks(marked=True), "block/marked_stone_bricks")
    save_png(tv_screen_frames(), "block/static_tv_screen")
    with open(f"{A}/textures/block/static_tv_screen.png.mcmeta", "w") as f:
        json.dump({"animation": {"frametime": 2}}, f)
    for old in ("static_tv_front", "static_tv_side", "static_tv_back"):
        for ext in (".png", ".png.mcmeta"):
            if os.path.exists(f"{A}/textures/block/{old}{ext}"):
                os.remove(f"{A}/textures/block/{old}{ext}")
    save_png(tv_casing(), "block/static_tv_casing")
    save_png(tv_front_panel(), "block/static_tv_panel")
    save_png(mask_hanging_tex(), "block/mask_hanging")
    save_png(pages_tex(), "block/nailed_pages")
    save_png(totem_tex(), "block/stick_totem")
    top, bottom = door_halves()
    save_png(top, "block/dead_door_top")
    save_png(bottom, "block/dead_door_bottom")
    door_item = new(S, S)
    door_item.paste(top.resize((S // 2, S // 2)), (S // 4, 0))
    door_item.paste(bottom.resize((S // 2, S // 2)), (S // 4, S // 2))
    save_png(door_item, "item/dead_door")

    save_png(knife_tex(), "item/knife")
    save_png(mask_tex(), "item/mask")
    save_png(hood_item_tex(), "item/hood")
    save_png(charcoal_tex(), "item/marking_charcoal")
    save_png(journal_tex(), "item/journal")
    save_png(camcorder_tex(), "item/camcorder")
    save_png(mask_view(), "misc/mask_view")
    body, metal, lens, lens_on = flashlight_textures()
    save_png(body, "item/flashlight_body")
    save_png(metal, "item/flashlight_metal")
    save_png(lens, "item/flashlight_lens")
    save_png(lens_on, "item/flashlight_lens_on")
    hood_layer = hood_armor_layer()
    save_png(hood_layer, "models/armor/hood_layer_1")
    save_png(hood_layer_worn(hood_layer, 1), "models/armor/hood_worn_layer_1")
    save_png(hood_layer_worn(hood_layer, 2), "models/armor/hood_marked_layer_1")
    mask_img = mask_tex()
    save_png(mask_worn(mask_img, 1), "item/mask_worn")
    save_png(mask_worn(mask_img, 2), "item/mask_marked")
    hood_icon = hood_item_tex()
    save_png(mask_worn(hood_icon, 1), "item/hood_worn")
    marked_icon = mask_worn(hood_icon, 1)
    draw_mark(marked_icon, (206, 200, 188, 255), S / 2 - 0.5, S * 0.75, S * 0.12, width=1)
    save_png(marked_icon, "item/hood_marked")

    # ---- dead wood
    model("dead_log", {"parent": "minecraft:block/cube_column",
                       "textures": {"end": "faceless:block/dead_log_top", "side": "faceless:block/dead_log"}})
    model("dead_log_horizontal", {"parent": "minecraft:block/cube_column_horizontal",
                                  "textures": {"end": "faceless:block/dead_log_top", "side": "faceless:block/dead_log"}})
    blockstate("dead_log", {"variants": {
        "axis=y": {"model": "faceless:block/dead_log"},
        "axis=z": {"model": "faceless:block/dead_log_horizontal", "x": 90},
        "axis=x": {"model": "faceless:block/dead_log_horizontal", "x": 90, "y": 90}}})
    block_item("dead_log")
    loot_self("dead_log")
    cube_all("dead_planks")
    stairs("dead_stairs", "faceless:block/dead_planks")
    slab("dead_slab", "faceless:block/dead_planks", "faceless:block/dead_planks")
    fence("dead_fence", "faceless:block/dead_planks")
    fence_gate("dead_fence_gate", "faceless:block/dead_planks")
    door("dead_door", "faceless:block/dead_door_top", "faceless:block/dead_door_bottom")

    # ---- abandoned house
    cube_all("rotten_planks")
    stairs("rotten_stairs", "faceless:block/rotten_planks")
    slab("rotten_slab", "faceless:block/rotten_planks", "faceless:block/rotten_planks")
    cube_all("creaky_floor")
    cube_all("peeling_wallpaper")
    cube_all("boarded_window", render="minecraft:cutout")

    # ---- marked stone
    cube_all("dark_stone_bricks")
    cube_all("cracked_dark_stone_bricks")
    cube_all("marked_stone_bricks")
    stairs("dark_stone_brick_stairs", "faceless:block/dark_stone_bricks")
    slab("dark_stone_brick_slab", "faceless:block/dark_stone_bricks", "faceless:block/dark_stone_bricks")

    # ---- decorations
    # An old box television on stubby legs, with a curved screen set into the front and rabbit-ear antennas.
    def box_faces(tex, uv=(0, 0, 16, 16), skip=()):
        return {d: {"uv": list(uv), "texture": tex} for d in ("north", "south", "east", "west", "up", "down") if d not in skip}
    model("static_tv", {"textures": {"casing": "faceless:block/static_tv_casing", "panel": "faceless:block/static_tv_panel",
                                     "screen": "faceless:block/static_tv_screen", "particle": "faceless:block/static_tv_casing"},
                        "elements": [
                            {"name": "cabinet", "from": [1, 2, 3], "to": [15, 13, 15], "faces": box_faces("#casing", skip=("north",))
                             | {"north": {"uv": [0, 0, 16, 16], "texture": "#panel"}}},
                            {"name": "screen", "from": [2.5, 4.5, 2.6], "to": [11.5, 11.5, 3], "shade": False,
                             "faces": {"north": {"uv": [0, 0, 16, 16], "texture": "#screen"}}},
                            {"name": "bezel_top", "from": [2, 11.5, 2.4], "to": [12, 12.2, 3], "faces": box_faces("#panel", (0, 0, 4, 1))},
                            {"name": "bezel_bottom", "from": [2, 3.8, 2.4], "to": [12, 4.5, 3], "faces": box_faces("#panel", (0, 0, 4, 1))},
                            {"name": "leg_a", "from": [2, 0, 4], "to": [3, 2, 5], "faces": box_faces("#panel", (0, 0, 1, 1))},
                            {"name": "leg_b", "from": [13, 0, 4], "to": [14, 2, 5], "faces": box_faces("#panel", (0, 0, 1, 1))},
                            {"name": "leg_c", "from": [2, 0, 13], "to": [3, 2, 14], "faces": box_faces("#panel", (0, 0, 1, 1))},
                            {"name": "leg_d", "from": [13, 0, 13], "to": [14, 2, 14], "faces": box_faces("#panel", (0, 0, 1, 1))},
                            {"name": "antenna_l", "from": [7.5, 13, 9], "to": [8, 20, 9.5], "rotation": {"angle": -22.5, "axis": "z", "origin": [8, 13, 9]},
                             "faces": box_faces("#panel", (0, 0, 1, 4))},
                            {"name": "antenna_r", "from": [8, 13, 9], "to": [8.5, 20, 9.5], "rotation": {"angle": 22.5, "axis": "z", "origin": [8, 13, 9]},
                             "faces": box_faces("#panel", (0, 0, 1, 4))},
                        ]})
    blockstate("static_tv", {"variants": {
        "facing=north": {"model": "faceless:block/static_tv"},
        "facing=east": {"model": "faceless:block/static_tv", "y": 90},
        "facing=south": {"model": "faceless:block/static_tv", "y": 180},
        "facing=west": {"model": "faceless:block/static_tv", "y": 270}}})
    block_item("static_tv")
    loot_self("static_tv")
    decal("mask_hanging", "faceless:block/mask_hanging")
    decal("nailed_pages", "faceless:block/nailed_pages")
    save_png(missing_poster(), "block/missing_poster")
    decal("missing_poster", "faceless:block/missing_poster", has_item=False)
    save_json(f"{D}/loot_table/blocks/missing_poster.json", {"type": "minecraft:block", "pools": [{
        "rolls": 1, "bonus_rolls": 0, "entries": [{"type": "minecraft:item", "name": "minecraft:paper"}]}]})

    # His mark: one model per design, on any of four walls.
    for old in ("his_mark",):
        for f in (f"{A}/textures/block/{old}.png", f"{BM}/{old}.json"):
            if os.path.exists(f):
                os.remove(f)
    variants = {}
    for design in MARK_DESIGNS:
        save_png(mark_design(design), f"block/mark/{design}")
        decal_model(f"his_mark_{design}", f"faceless:block/mark/{design}")
        for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            v = {"model": f"faceless:block/his_mark_{design}"}
            if y:
                v["y"] = y
            variants[f"design={design},facing={facing}"] = v
    blockstate("his_mark", {"variants": variants})
    model("stick_totem", {"parent": "minecraft:block/cross", "textures": {"cross": "faceless:block/stick_totem"},
                          "render_type": "minecraft:cutout"})
    blockstate("stick_totem", {"variants": {
        "hanging=false": {"model": "faceless:block/stick_totem"},
        "hanging=true": {"model": "faceless:block/stick_totem", "x": 180}}})
    flat_item("stick_totem", "faceless:block/stick_totem")
    loot_self("stick_totem")

    # ---- items
    flat_item("knife", handheld=True)
    # A real mask with some depth: a broad front plate (forehead to chin) and two cheek pieces that wrap back.
    mask_faces = lambda uv: {"north": {"uv": uv, "texture": "#mask"}, "south": {"uv": [uv[2], uv[1], uv[0], uv[3]], "texture": "#mask"},
                             "east": {"uv": [0, 0, 1, 16], "texture": "#back"}, "west": {"uv": [0, 0, 1, 16], "texture": "#back"},
                             "up": {"uv": [0, 0, 16, 1], "texture": "#back"}, "down": {"uv": [0, 0, 16, 1], "texture": "#back"}}
    item_model("mask", {
        "textures": {"mask": "faceless:item/mask", "back": "faceless:item/mask_back", "particle": "faceless:item/mask"},
        "elements": [
            {"name": "face", "from": [3, 1, 7.5], "to": [13, 15, 8.5], "faces": mask_faces([3, 0, 13, 16])},
            {"name": "cheek_l", "from": [1.2, 2, 8], "to": [3.2, 13, 9], "rotation": {"angle": 45, "axis": "y", "origin": [3, 8, 8]},
             "faces": mask_faces([0, 2, 3, 14])},
            {"name": "cheek_r", "from": [12.8, 2, 8], "to": [14.8, 13, 9], "rotation": {"angle": -45, "axis": "y", "origin": [13, 8, 8]},
             "faces": mask_faces([13, 2, 16, 14])},
        ],
        "display": {
            # On the head: covering the whole face, from above the brows to below the chin.
            "head": {"rotation": [0, 0, 0], "translation": [0, -4.2, -8.6], "scale": [1.22, 1.22, 1.22]},
            "gui": {"rotation": [0, 180, 0], "scale": [1, 1, 1]},
            "ground": {"rotation": [0, 180, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            "fixed": {"rotation": [0, 180, 0], "scale": [1, 1, 1]},
            "thirdperson_righthand": {"rotation": [0, 180, 0], "translation": [0, 2, -1], "scale": [0.6, 0.6, 0.6]},
            "thirdperson_lefthand": {"rotation": [0, 180, 0], "translation": [0, 2, -1], "scale": [0.6, 0.6, 0.6]},
            "firstperson_righthand": {"rotation": [0, 160, 0], "translation": [1, 3, 1], "scale": [0.7, 0.7, 0.7]},
            "firstperson_lefthand": {"rotation": [0, 200, 0], "translation": [1, 3, 1], "scale": [0.7, 0.7, 0.7]},
        }})
    base_mask = json.load(open(f"{IM}/mask.json"))
    for look, tex in (("mask_worn", "faceless:item/mask_worn"), ("mask_marked", "faceless:item/mask_marked")):
        variant = json.loads(json.dumps(base_mask))
        variant["textures"]["mask"] = tex
        variant["textures"]["particle"] = tex
        item_model(look, variant)
    base_mask["overrides"] = [{"predicate": {"custom_model_data": 1}, "model": "faceless:item/mask_worn"},
                              {"predicate": {"custom_model_data": 2}, "model": "faceless:item/mask_marked"}]
    item_model("mask", base_mask)
    back = new(S, S, (200, 196, 188), 6)
    save_png(back, "item/mask_back")
    flat_item("hood_worn")
    flat_item("hood_marked")
    item_model("hood", {"parent": "minecraft:item/generated", "textures": {"layer0": "faceless:item/hood"},
                        "overrides": [{"predicate": {"custom_model_data": 1}, "model": "faceless:item/hood_worn"},
                                      {"predicate": {"custom_model_data": 2}, "model": "faceless:item/hood_marked"}]})
    flat_item("marking_charcoal", handheld=True)
    flat_item("journal")
    # (the camcorder's 3D model: tools/gen_camcorder.py)

    # The flashlight: a real little torch, with a glowing lens when it's on.
    def flashlight(lens_tex):
        return {
            "textures": {"body": "faceless:item/flashlight_body", "metal": "faceless:item/flashlight_metal",
                         "lens": lens_tex, "particle": "faceless:item/flashlight_body"},
            "elements": [
                {"name": "handle", "from": [7, 0, 7], "to": [9, 9, 9],
                 "faces": {d: {"uv": [0, 0, 4, 16], "texture": "#body"} for d in ("north", "south", "east", "west")}
                 | {"down": {"uv": [0, 0, 4, 4], "texture": "#metal"}}},
                {"name": "neck", "from": [6.5, 9, 6.5], "to": [9.5, 10.5, 9.5],
                 "faces": {d: {"uv": [0, 0, 6, 3], "texture": "#metal"} for d in ("north", "south", "east", "west", "down")}},
                {"name": "head", "from": [6, 10.5, 6], "to": [10, 13, 10],
                 "faces": {d: {"uv": [0, 0, 8, 5], "texture": "#metal"} for d in ("north", "south", "east", "west", "down")}},
                {"name": "lens", "from": [6.25, 13, 6.25], "to": [9.75, 13.01, 9.75], "shade": False,
                 "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#lens"}}},
                {"name": "switch", "from": [9, 6, 7.5], "to": [9.5, 7.5, 8.5],
                 "faces": {d: {"uv": [6, 6, 8, 8], "texture": "#body"} for d in ("north", "south", "east", "west", "up")}},
            ],
            "display": {
                "thirdperson_righthand": {"rotation": [75, 0, 0], "translation": [0, 2.5, 1], "scale": [0.8, 0.8, 0.8]},
                "thirdperson_lefthand": {"rotation": [75, 0, 0], "translation": [0, 2.5, 1], "scale": [0.8, 0.8, 0.8]},
                "firstperson_righthand": {"rotation": [-80, 0, 0], "translation": [1, 3, -2], "scale": [0.9, 0.9, 0.9]},
                "firstperson_lefthand": {"rotation": [-80, 0, 0], "translation": [1, 3, -2], "scale": [0.9, 0.9, 0.9]},
                "gui": {"rotation": [30, 45, -45], "translation": [0, -0.5, 0], "scale": [1.1, 1.1, 1.1]},
                "ground": {"rotation": [90, 0, 0], "translation": [0, 2, 0], "scale": [0.6, 0.6, 0.6]},
                "fixed": {"rotation": [0, 0, -45], "scale": [1, 1, 1]},
            },
        }

    on = flashlight("faceless:item/flashlight_lens_on")
    item_model("flashlight_on", on)
    off = flashlight("faceless:item/flashlight_lens")
    off["overrides"] = [{"predicate": {"custom_model_data": 1}, "model": "faceless:item/flashlight_on"}]
    item_model("flashlight", off)

    # ---- tags (which tool breaks what, and what counts as wood / fences / doors)
    def tag(path, values):
        save_json(f"{ROOT}/data/minecraft/tags/{path}.json", {"replace": False, "values": [f"faceless:{v}" for v in values]})

    axe = ["dead_log", "dead_planks", "dead_stairs", "dead_slab", "dead_fence", "dead_fence_gate", "dead_door",
           "rotten_planks", "rotten_stairs", "rotten_slab", "creaky_floor", "peeling_wallpaper", "boarded_window"]
    pick = ["dark_stone_bricks", "cracked_dark_stone_bricks", "marked_stone_bricks", "dark_stone_brick_stairs",
            "dark_stone_brick_slab", "static_tv"]
    tag("block/mineable/axe", axe)
    tag("block/mineable/pickaxe", pick)
    tag("block/logs", ["dead_log"])
    tag("block/planks", ["dead_planks", "rotten_planks"])
    tag("block/wooden_stairs", ["dead_stairs", "rotten_stairs"])
    tag("block/wooden_slabs", ["dead_slab", "rotten_slab"])
    tag("block/stairs", ["dark_stone_brick_stairs"])
    tag("block/slabs", ["dark_stone_brick_slab"])
    tag("block/wooden_fences", ["dead_fence"])
    tag("block/fence_gates", ["dead_fence_gate"])
    tag("block/wooden_doors", ["dead_door"])
    tag("item/logs", ["dead_log"])
    tag("item/planks", ["dead_planks", "rotten_planks"])
    tag("item/wooden_stairs", ["dead_stairs", "rotten_stairs"])
    tag("item/wooden_slabs", ["dead_slab", "rotten_slab"])
    tag("item/wooden_fences", ["dead_fence"])
    tag("item/fence_gates", ["dead_fence_gate"])
    tag("item/wooden_doors", ["dead_door"])
    tag("item/swords", ["knife"])

    # ---- crafting
    def shaped(name, pattern, key, result, count=1):
        save_json(f"{D}/recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "building",
                                                "pattern": pattern, "key": {k: ({"tag": v[1:]} if v.startswith("#") else {"item": v})
                                                                            for k, v in key.items()},
                                                "result": {"id": result, "count": count}})

    def shapeless(name, items, result, count=1):
        save_json(f"{D}/recipe/{name}.json", {"type": "minecraft:crafting_shapeless", "category": "building",
                                                "ingredients": [({"tag": v[1:]} if v.startswith("#") else {"item": v}) for v in items],
                                                "result": {"id": result, "count": count}})

    shapeless("dead_log", ["#minecraft:logs_that_burn", "minecraft:bone_meal"], "faceless:dead_log")
    shapeless("dead_planks", ["faceless:dead_log"], "faceless:dead_planks", 4)
    shaped("dead_stairs", ["#  ", "## ", "###"], {"#": "faceless:dead_planks"}, "faceless:dead_stairs", 4)
    shaped("dead_slab", ["###"], {"#": "faceless:dead_planks"}, "faceless:dead_slab", 6)
    shaped("dead_fence", ["#s#", "#s#"], {"#": "faceless:dead_planks", "s": "minecraft:stick"}, "faceless:dead_fence", 3)
    shaped("dead_fence_gate", ["s#s", "s#s"], {"#": "faceless:dead_planks", "s": "minecraft:stick"}, "faceless:dead_fence_gate")
    shaped("dead_door", ["##", "##", "##"], {"#": "faceless:dead_planks"}, "faceless:dead_door", 3)
    shaped("rotten_planks", ["###", "#f#", "###"], {"#": "#minecraft:planks", "f": "minecraft:rotten_flesh"}, "faceless:rotten_planks", 8)
    shaped("rotten_stairs", ["#  ", "## ", "###"], {"#": "faceless:rotten_planks"}, "faceless:rotten_stairs", 4)
    shaped("rotten_slab", ["###"], {"#": "faceless:rotten_planks"}, "faceless:rotten_slab", 6)
    shaped("creaky_floor", ["##", "##"], {"#": "faceless:rotten_planks"}, "faceless:creaky_floor", 4)
    shaped("peeling_wallpaper", ["ppp", "p#p", "ppp"], {"p": "minecraft:paper", "#": "faceless:rotten_planks"}, "faceless:peeling_wallpaper", 4)
    shaped("boarded_window", ["s#s", "s s", "s#s"], {"s": "minecraft:stick", "#": "faceless:rotten_planks"}, "faceless:boarded_window", 2)
    shaped("dark_stone_bricks", ["###", "#c#", "###"], {"#": "minecraft:stone_bricks", "c": "minecraft:charcoal"}, "faceless:dark_stone_bricks", 8)
    shapeless("cracked_dark_stone_bricks", ["faceless:dark_stone_bricks", "minecraft:gravel"], "faceless:cracked_dark_stone_bricks")
    shapeless("marked_stone_bricks", ["faceless:dark_stone_bricks", "faceless:marking_charcoal"], "faceless:marked_stone_bricks")
    shaped("dark_stone_brick_stairs", ["#  ", "## ", "###"], {"#": "faceless:dark_stone_bricks"}, "faceless:dark_stone_brick_stairs", 4)
    shaped("dark_stone_brick_slab", ["###"], {"#": "faceless:dark_stone_bricks"}, "faceless:dark_stone_brick_slab", 6)
    shaped("static_tv", ["###", "#g#", "#r#"], {"#": "faceless:dead_planks", "g": "minecraft:glass_pane", "r": "minecraft:redstone"}, "faceless:static_tv")
    shapeless("mask_hanging", ["faceless:mask", "minecraft:iron_nugget"], "faceless:mask_hanging")
    shapeless("nailed_pages", ["minecraft:paper", "minecraft:paper", "minecraft:paper", "minecraft:iron_nugget"], "faceless:nailed_pages")
    shaped("stick_totem", [" s ", "sts", "s s"], {"s": "minecraft:stick", "t": "minecraft:string"}, "faceless:stick_totem", 2)
    shaped("knife", [" i", "s "], {"i": "minecraft:iron_ingot", "s": "minecraft:stick"}, "faceless:knife")
    shaped("mask", ["bbb", "b b", " b "], {"b": "minecraft:bone_meal"}, "faceless:mask")
    shaped("hood", ["w w", "www", "www"], {"w": "minecraft:black_wool"}, "faceless:hood")
    shapeless("marking_charcoal", ["minecraft:charcoal", "minecraft:stick"], "faceless:marking_charcoal")
    shapeless("journal", ["minecraft:book", "faceless:marking_charcoal"], "faceless:journal")
    shaped("camcorder", ["iii", "rgl", "iii"], {"i": "minecraft:iron_ingot", "r": "minecraft:redstone", "g": "minecraft:glass_pane",
                                                "l": "minecraft:black_dye"}, "faceless:camcorder")
    # Newer, more detailed versions of some of the above live in their own scripts: run them last
    # so they win (the flashlight; the mask, hanging mask and knife).
    import importlib.util
    for script in ("gen_flashlight", "gen_mask_knife"):
        spec = importlib.util.spec_from_file_location(script, os.path.join(os.path.dirname(os.path.abspath(__file__)), script + ".py"))
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        module.main()
    print("Assets written.")


if __name__ == "__main__":
    main()
