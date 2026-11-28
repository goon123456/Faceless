"""Blood: pools (where the body was) and spatter (thrown outward), each in 4 stages of drying.
Also the bloody overlay for torn bodies and the raw cut. 64x64 textures for smooth, organic edges.

Run from the project folder:  python3 tools/gen_gore_assets.py
"""
import json, math, os, random
from PIL import Image, ImageFilter

A = "src/main/resources/assets/faceless"
S = 64

# per stage: deep colour, rim colour, shine colour (or None), opacity, how much has dried away
STAGES = [
    ((92, 2, 6), (58, 0, 3), (170, 40, 44), 0.96, 0.0),
    ((78, 4, 6), (50, 2, 3), (125, 28, 30), 0.94, 0.08),
    ((64, 16, 10), (44, 12, 8), None, 0.85, 0.3),
    ((54, 24, 16), (40, 18, 12), None, 0.65, 0.55),
]


def noise_field(r, size, scale, wrap=False):
    """Smooth value noise in 0..1 (tileable if {@code wrap})."""
    g = int(size / scale) + 3
    grid = [[r.random() for _ in range(g)] for _ in range(g)]
    if wrap:
        period = max(1, round(size / scale))
        scale = size / period
        grid = [[grid[y % period][x % period] for x in range(g)] for y in range(g)]
    out = [[0.0] * size for _ in range(size)]
    for y in range(size):
        for x in range(size):
            fx, fy = x / scale, y / scale
            ix, iy = int(fx), int(fy)
            tx, ty = fx - ix, fy - iy
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = grid[iy][ix] * (1 - tx) + grid[iy][ix + 1] * tx
            b = grid[iy + 1][ix] * (1 - tx) + grid[iy + 1][ix + 1] * tx
            out[y][x] = a * (1 - ty) + b * ty
    return out


def pool_mask(seed):
    """A thick, lumpy pool that stays inside the tile, with a few drips around it."""
    r = random.Random(seed)
    n1, n2 = noise_field(r, S, 14), noise_field(r, S, 6)
    cx, cy = S / 2 + r.uniform(-4, 4), S / 2 + r.uniform(-4, 4)
    m = [[0.0] * S for _ in range(S)]
    for y in range(S):
        for x in range(S):
            d = math.hypot(x - cx, y - cy) / (S * 0.42)
            v = 1.15 - d * 1.25 + (n1[y][x] - 0.5) * 0.9 + (n2[y][x] - 0.5) * 0.25
            m[y][x] = max(0.0, min(1.0, v * 4))
    for _ in range(14):  # drips
        a, dist = r.uniform(0, math.tau), r.uniform(S * 0.36, S * 0.46)
        x, y, rad = cx + math.cos(a) * dist, cy + math.sin(a) * dist, r.uniform(0.8, 2.2)
        for yy in range(int(y - 3), int(y + 4)):
            for xx in range(int(x - 3), int(x + 4)):
                if 1 <= xx < S - 1 and 1 <= yy < S - 1 and math.hypot(xx - x, yy - y) <= rad:
                    m[yy][xx] = 1.0
    return m


SOAK = None


def soak_noise():
    global SOAK
    if SOAK is None:
        r = random.Random(4242)
        SOAK = (noise_field(r, S, 16, True), noise_field(r, S, 8, True))
    return SOAK


def soaked_mask(seed):
    """Ground soaked right through: covers the whole tile and tiles seamlessly with its neighbours."""
    return [[1.0] * S for _ in range(S)]


def edge_mask(seed, corner):
    """The edge of a pool: solid toward the north (or the north-west corner), ragged and dripping away from it."""
    r = random.Random(seed)
    n, n2 = noise_field(r, S, 18), noise_field(r, S, 7)
    m = [[0.0] * S for _ in range(S)]
    for y in range(S):
        for x in range(S):
            if corner:
                d = math.hypot(x, y) / S
                v = 0.6 + (n[y][x] - 0.5) * 0.7 + (n2[y][x] - 0.5) * 0.25 - d
            else:
                v = 0.45 + (n[y][x] - 0.5) * 0.9 + (n2[y][x] - 0.5) * 0.3 - y / S
            m[y][x] = 1.0 if v > 0 else 0.0
    for _ in range(16):  # drips beyond the edge
        x, y = r.uniform(4, S - 4), r.uniform(S * 0.55, S - 4)
        if corner:
            x, y = r.uniform(S * 0.35, S - 4), r.uniform(S * 0.35, S - 4)
        rad = r.uniform(0.8, 2.4)
        for yy in range(int(y - 3), int(y + 4)):
            for xx in range(int(x - 3), int(x + 4)):
                if 0 <= xx < S and 0 <= yy < S and math.hypot(xx - x, yy - y) <= rad:
                    m[yy][xx] = 1.0
    return m


def spatter_mask(seed):
    """Droplets flung one way: elongated, bigger near the start, with a few long streaks."""
    r = random.Random(seed)
    m = [[0.0] * S for _ in range(S)]
    ang = -math.pi / 2 + r.uniform(-0.3, 0.3)  # flying north
    ox, oy = S / 2 - math.cos(ang) * S * 0.45, S / 2 - math.sin(ang) * S * 0.45
    for i in range(70):
        t = r.random() ** 0.7
        a = ang + r.gauss(0, 0.45)
        dist = t * S * 0.75
        x, y = ox + math.cos(a) * dist, oy + math.sin(a) * dist
        size = max(0.6, (1 - t) * 4.2 + r.uniform(-0.5, 0.8))
        stretch = 1 + t * 2.5  # drops elongate the faster they flew
        ca, sa = math.cos(a), math.sin(a)
        for yy in range(int(y - size * stretch - 2), int(y + size * stretch + 3)):
            for xx in range(int(x - size * stretch - 2), int(x + size * stretch + 3)):
                if not (1 <= xx < S - 1 and 1 <= yy < S - 1):
                    continue
                dx, dy = xx - x, yy - y
                along, across = dx * ca + dy * sa, -dx * sa + dy * ca
                if (along / stretch) ** 2 + across ** 2 <= size * size:
                    m[yy][xx] = 1.0
    return m


def paint(mask, stage, seed, seamless=False):
    deep, rim, shine, alpha, erode = STAGES[stage]
    r = random.Random(seed)
    crack = noise_field(r, S, 3)
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    # distance from the edge of the stain, roughly
    edge = [[0] * S for _ in range(S)]
    for y in range(S):
        for x in range(S):
            if mask[y][x] < 0.5:
                continue
            e = 0
            for k in range(1, 5):
                if all((seamless and not (0 <= x + dx < S and 0 <= y + dy < S))
                       or (0 <= x + dx < S and 0 <= y + dy < S and mask[y + dy][x + dx] >= 0.5)
                       for dx, dy in ((k, 0), (-k, 0), (0, k), (0, -k))):
                    e = k
                else:
                    break
            edge[y][x] = e
    for y in range(S):
        for x in range(S):
            if mask[y][x] < 0.5:
                continue
            if erode and (soak_noise()[1][y][x] if seamless else crack[y][x]) < erode * (1.1 - edge[y][x] * 0.12):
                continue  # dried away
            t = min(1.0, edge[y][x] / 4)
            c = [int(rim[i] + (deep[i] - rim[i]) * t) for i in range(3)]
            sa, sb = soak_noise()
            v = (sa[y][x] - 0.5) * 22 + (sb[y][x] - 0.5) * 10 + r.uniform(-3, 3)
            c = [max(0, min(255, int(ch + v))) for ch in c]
            if shine and edge[y][x] >= 3 and sb[y][x] > 0.86 and sa[y][x] > 0.6 and r.random() < 0.6:
                c = list(shine)  # wet shine
            img.putpixel((x, y), (*c, int(255 * alpha)))
    return img


def overlay():
    """Blood soaked into a player skin (64x64 layout), heaviest around the waist where they tore."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    r = random.Random(7)
    regions = [(16, 16, 24, 16, 0.6, True), (16, 32, 24, 16, 0.6, True),
               (0, 16, 16, 16, 0.5, False), (16, 48, 16, 16, 0.5, False),
               (0, 32, 16, 16, 0.45, False), (0, 48, 16, 16, 0.45, False),
               (40, 16, 16, 16, 0.4, True), (32, 48, 16, 16, 0.4, True),
               (0, 0, 32, 16, 0.2, True)]
    for (rx, ry, w, h, weight, upper) in regions:
        for y in range(ry, ry + h):
            # soaked from the cut: bottom of the upper body, top of the legs
            near_cut = (y - ry) / h if upper else 1 - (y - ry) / h
            for x in range(rx, rx + w):
                if r.random() < weight * (0.25 + near_cut * 1.1):
                    c = r.randint(70, 120)
                    img.putpixel((x, y), (c, r.randint(0, 6), r.randint(0, 6), r.randint(200, 250)))
        for _ in range(int(w * weight)):  # drips running down
            x, y = rx + r.randrange(w), ry + r.randrange(max(1, h // 2))
            for k in range(r.randint(2, h)):
                if ry <= y + k < ry + h:
                    img.putpixel((x, y + k), (r.randint(70, 110), 0, 0, 235))
    return img


def stump():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    r = random.Random(3)
    for y in range(16):
        for x in range(16):
            v = r.random()
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 2.2:
                c = (226, 214, 190)  # spine
            elif v < 0.08:
                c = (210, 190, 165)  # bone
            elif v < 0.35:
                c = (150, 34, 44)    # meat
            else:
                c = (r.randint(70, 115), r.randint(0, 8), r.randint(0, 8))
            img.putpixel((x, y), (*c, 255))
    return img


def main():
    os.makedirs(f"{A}/textures/block/blood", exist_ok=True)
    os.makedirs(f"{A}/models/block/blood", exist_ok=True)
    for f in os.listdir(f"{A}/textures/block/blood"):
        os.remove(f"{A}/textures/block/blood/{f}")
    variants = {}
    facings = ["north", "east", "south", "west"]
    for shape in range(6):
        # 0: pool edge, 1: pool corner, 2-3: spray, 4-5: soaked ground (the middle of a big pool)
        mask = (edge_mask(50, False) if shape == 0 else edge_mask(51, True) if shape == 1
                else spatter_mask(80 + shape) if shape < 4 else soaked_mask(90 + shape))
        for stage in range(4):
            name = f"blood_{shape}_{stage}"
            paint(mask, stage, shape * 7 + stage, seamless=shape >= 4).save(f"{A}/textures/block/blood/{name}.png")
            model = {
                "ambientocclusion": False,
                "render_type": "minecraft:cutout",
                "textures": {"particle": f"faceless:block/blood/{name}", "tex": f"faceless:block/blood/{name}"},
                "elements": [{"from": [0, 0.05, 0], "to": [16, 0.05, 16], "shade": False,
                              "faces": {"up": {"uv": [0, 0, 16, 16], "texture": "#tex"},
                                        "down": {"uv": [0, 16, 16, 0], "texture": "#tex"}}}],
            }
            with open(f"{A}/models/block/blood/{name}.json", "w") as f:
                json.dump(model, f, indent=2)
            for k, facing in enumerate(facings):
                # soaked tiles never rotate, so they join up seamlessly
                variants[f"age={stage},facing={facing},shape={shape}"] = {
                    "model": f"faceless:block/blood/{name}", "y": 0 if shape >= 4 else k * 90}
    with open(f"{A}/blockstates/blood.json", "w") as f:
        json.dump({"variants": variants}, f, indent=2)
    # (the blood soaked into torn bodies is made by tools/gen_gore_overlays.py)
    stump().save(f"{A}/textures/entity/gore_stump.png")
    print("done")


main()
