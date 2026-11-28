"""Blood stains (4 shapes x 4 stages of drying), the bloody overlay for torn bodies, and their models.

Run from the project folder:  python3 tools/gen_gore_assets.py
"""
import json, math, os, random
from PIL import Image

A = "src/main/resources/assets/faceless"
R = random.Random(13)

STAGES = [  # fresh, tacky, drying, nearly gone
    ((118, 4, 6), (176, 18, 16), 1.0, 0.0),
    ((96, 6, 6), (140, 16, 12), 1.0, 0.1),
    ((72, 16, 10), (98, 24, 14), 0.92, 0.35),
    ((56, 22, 14), (70, 28, 18), 0.75, 0.62),
]


def splat_mask(seed, size=32):
    r = random.Random(seed)
    m = [[0.0] * size for _ in range(size)]
    cx, cy = size / 2 + r.uniform(-6, 6), size / 2 + r.uniform(-6, 6)

    def disc(x, y, rad, v=1.0):
        for yy in range(int(y - rad - 1), int(y + rad + 2)):
            for xx in range(int(x - rad - 1), int(x + rad + 2)):
                if 0 <= xx < size and 0 <= yy < size and (xx - x) ** 2 + (yy - y) ** 2 <= rad * rad:
                    m[yy][xx] = max(m[yy][xx], v)

    for _ in range(12):  # the main pool, lumpy, reaching the edges so stains run together
        disc(cx + r.uniform(-9, 9), cy + r.uniform(-9, 9), r.uniform(3.0, 7.5))
    ang = r.uniform(0, math.tau)
    for _ in range(5):  # streaks thrown one way
        a = ang + r.uniform(-0.6, 0.6)
        length = r.uniform(6, 13)
        for k in range(int(length * 2)):
            t = k / 2
            disc(cx + math.cos(a) * t, cy + math.sin(a) * t, max(0.6, 2.2 - t * 0.17))
    for _ in range(30):  # droplets
        a, d = r.uniform(0, math.tau), r.uniform(8, 20)
        disc(cx + math.cos(a) * d, cy + math.sin(a) * d, r.uniform(0.4, 1.4))
    return m


def stain(shape, stage):
    dark, light, keep, erode = STAGES[stage]
    m = splat_mask(100 + shape)
    r = random.Random(shape * 10 + stage)
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    for y in range(32):
        for x in range(32):
            if m[y][x] <= 0:
                continue
            # Drying from the edges in: count empty neighbours.
            edge = sum(1 for dx in (-1, 0, 1) for dy in (-1, 0, 1)
                       if not (0 <= x + dx < 32 and 0 <= y + dy < 32) or m[y + dy][x + dx] <= 0)
            if r.random() < erode * (0.4 + edge * 0.15):
                continue
            t = r.random() * 0.35
            c = [int(dark[i] + (light[i] - dark[i]) * t) for i in range(3)]
            if stage == 0 and edge == 0 and r.random() < 0.05:
                c = [200, 40, 34]  # wet shine
            img.putpixel((x, y), (*c, int(255 * keep * (0.85 + r.random() * 0.15))))
    return img


def overlay():
    """Blood soaked into a player skin (64x64 layout), heaviest around the waist where they tore."""
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    r = random.Random(7)
    # skin regions: [x, y, w, h, weight] (weight = how bloody)
    regions = [(16, 16, 24, 16, 0.55), (16, 32, 24, 16, 0.55),    # body + jacket
               (0, 16, 16, 16, 0.45), (16, 48, 16, 16, 0.45),     # right leg, left leg
               (0, 32, 16, 16, 0.4), (0, 48, 16, 16, 0.4),        # leg overlays
               (40, 16, 16, 16, 0.35), (32, 48, 16, 16, 0.35),    # arms
               (0, 0, 32, 16, 0.18)]                             # head
    for (rx, ry, w, h, weight) in regions:
        for _ in range(int(w * h * weight / 5)):
            x, y = rx + r.randrange(w), ry + r.randrange(h)
            rad = r.choice((0, 0, 1, 1, 2))
            for dy in range(-rad, rad + 1):
                for dx in range(-rad, rad + 1):
                    if rx <= x + dx < rx + w and ry <= y + dy < ry + h and dx * dx + dy * dy <= rad * rad + 1:
                        c = r.randint(90, 150)
                        img.putpixel((x + dx, y + dy), (c, r.randint(0, 12), r.randint(0, 10), r.randint(190, 245)))
        # drips running down
        for _ in range(int(w * weight / 2)):
            x, y = rx + r.randrange(w), ry + r.randrange(h // 2)
            for k in range(r.randint(2, h)):
                if ry <= y + k < ry + h:
                    img.putpixel((x, y + k), (r.randint(80, 130), 0, 0, 230))
    return img


def stump():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    r = random.Random(3)
    for y in range(16):
        for x in range(16):
            v = r.random()
            if v < 0.12:
                c = (214, 196, 170)  # bone
            elif v < 0.3:
                c = (150, 30, 40)    # meat
            else:
                c = (r.randint(80, 130), r.randint(0, 10), r.randint(0, 10))
            img.putpixel((x, y), (*c, 255))
    return img


def main():
    os.makedirs(f"{A}/textures/block/blood", exist_ok=True)
    os.makedirs(f"{A}/models/block/blood", exist_ok=True)
    variants = {}
    for shape in range(4):
        for stage in range(4):
            name = f"blood_{shape}_{stage}"
            stain(shape, stage).save(f"{A}/textures/block/blood/{name}.png")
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
            variants[f"age={stage},shape={shape}"] = {"model": f"faceless:block/blood/{name}", "y": shape * 90}
    with open(f"{A}/blockstates/blood.json", "w") as f:
        json.dump({"variants": variants}, f, indent=2)
    os.makedirs(f"{A}/textures/entity", exist_ok=True)
    overlay().save(f"{A}/textures/entity/gore_overlay.png")
    stump().save(f"{A}/textures/entity/gore_stump.png")
    print("done")


main()
