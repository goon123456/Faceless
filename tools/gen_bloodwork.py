"""Draws the textures for the meat hook, the blood cauldron, bottles and buckets of blood, and the sickness icons.

Run from the project root: python3 tools/gen_bloodwork.py [preview.png]
"""
import math
import os
import random
import sys

from PIL import Image

ROOT = "src/main/resources/assets/faceless/textures"


def save(img, path):
    full = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    img.save(full)
    return full


def iron(r):
    """Dark, worn iron: grey with darker pits and a few rust spots."""
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            v = 62 + int(10 * math.sin(x * 1.7 + y * 0.6)) + r.randint(-6, 6)
            c = (v, v - 1, v + 2, 255)
            if r.random() < 0.10:
                c = (v - 22, v - 23, v - 20, 255)
            if r.random() < 0.07:
                c = (104 + r.randint(-8, 8), 54 + r.randint(-6, 6), 30, 255)
            px[x, y] = c
    # a lighter worn edge along the top row of each element's strip
    for x in range(16):
        px[x, 0] = (96, 95, 98, 255)
    return img


def hook_item():
    """A short chain and a heavy hook, drawn by hand."""
    art = [
        "......LM........",
        ".....L..D.......",
        ".....M..D.......",
        "......MD........",
        "......LD........",
        "......MD........",
        ".....LMMD.......",
        "......LD.....L..",
        "......LD....LD..",
        "......MD....MD..",
        "......MD....MD..",
        "......MR....MD..",
        "......MMD..MMD..",
        ".......MRMMMD...",
        "........DDDD....",
        "................",
    ]
    colors = {"L": (150, 149, 154, 255), "M": (92, 91, 96, 255), "D": (44, 43, 47, 255), "R": (118, 60, 34, 255)}
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(art):
        for x, ch in enumerate(row):
            if ch in colors:
                px[x, y] = colors[ch]
    return img


def blood_frames(r, n=24):
    """A dark red surface, slowly moving, that loops."""
    img = Image.new("RGBA", (16, 16 * n))
    px = img.load()
    waves = [(r.uniform(0.6, 1.4), r.uniform(0.6, 1.4), r.uniform(0, 6.28), r.choice((1, 2))) for _ in range(4)]
    for f in range(n):
        t = f / n * 2 * math.pi
        for y in range(16):
            for x in range(16):
                v = 0.0
                for a, b, ph, k in waves:
                    v += math.sin((x * a + y * b) * 2 * math.pi / 16 * k / max(a, b) + ph + t * k)
                v /= len(waves)
                base = 92 + 26 * v
                red = int(max(40, min(150, base)))
                g = int(max(2, 6 + 5 * v))
                b = int(max(3, 8 + 4 * v))
                if v > 0.62:
                    red, g, b = 150, 26, 26  # a glint
                px[x, f * 16 + y] = (red, g, b, 255)
    return img


def bottle():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    glass, glass_dark, shine = (196, 214, 224, 210), (120, 140, 150, 220), (240, 248, 255, 230)
    cork, cork_dark = (150, 106, 64, 255), (104, 70, 40, 255)
    blood, blood_dark, blood_light = (120, 10, 14, 255), (78, 4, 8, 255), (170, 30, 34, 255)
    # cork
    for x in range(6, 10):
        px[x, 1] = cork
        px[x, 2] = cork_dark if x in (6, 9) else cork
    # neck
    for y in range(3, 6):
        px[6, y] = glass_dark
        px[9, y] = glass_dark
        px[7, y] = glass
        px[8, y] = glass
    # body: a rounded flask
    rows = {6: (5, 10), 7: (4, 11), 8: (3, 12), 9: (3, 12), 10: (3, 12), 11: (3, 12), 12: (3, 12), 13: (4, 11), 14: (5, 10)}
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            edge = x in (a, b) or y in (6, 14)
            if edge:
                px[x, y] = glass_dark
            elif y >= 8:
                px[x, y] = blood_dark if (x == a + 1 or y == 13) else blood
            else:
                px[x, y] = glass
    px[5, 9] = blood_light
    px[5, 10] = blood_light
    px[6, 9] = blood_light
    px[4, 7] = shine
    px[5, 7] = shine
    return img


def bucket():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    metal, metal_dark, metal_light, rim = (150, 150, 156, 255), (92, 92, 98, 255), (206, 206, 212, 255), (58, 58, 62, 255)
    blood, blood_light = (124, 10, 14, 255), (168, 28, 32, 255)
    # rim (seen from a little above): an oval, full of blood
    for x in range(2, 14):
        px[x, 3] = rim
        px[x, 6] = metal_dark
    for y in (4, 5):
        px[1, y] = rim
        px[14, y] = rim
        for x in range(2, 14):
            px[x, y] = blood
    px[4, 4] = blood_light
    px[5, 4] = blood_light
    # sides, narrowing toward the bottom
    for y in range(7, 15):
        inset = (y - 7) // 3
        a, b = 2 + inset, 13 - inset
        for x in range(a, b + 1):
            px[x, y] = metal_dark if x in (a, b) else metal
        px[a + 1, y] = metal_light
    for x in range(4, 12):
        px[x, 14] = metal_dark
    # a run of blood down the side
    for y in range(7, 10):
        px[10, y] = blood
    px[10, 10] = (96, 8, 10, 255)
    return img


def effect_icon(kind):
    img = Image.new("RGBA", (18, 18), (0, 0, 0, 0))
    px = img.load()
    if kind == "craving":
        # a drop of blood
        dark, mid, light = (70, 4, 8, 255), (140, 12, 18, 255), (210, 70, 70, 255)
        for y in range(2, 17):
            for x in range(18):
                cx, cy = 9, 11
                if y < 9:
                    half = (y - 2) * 0.62
                else:
                    half = math.sqrt(max(0, 25 - (y - cy) ** 2))
                d = abs(x + 0.5 - cx)
                if d <= half:
                    edge = d > half - 1.1 or y == 16
                    px[x, y] = dark if edge else mid
        px[7, 10] = light
        px[7, 11] = light
        px[8, 9] = light
    else:
        # a cough: grey breath, flecked with red
        grey, grey_dark = (176, 172, 168, 255), (110, 106, 104, 255)
        red = (150, 14, 18, 255)
        for cx, cy, rr in ((6, 10, 4.2), (11, 8, 4.6), (12, 13, 3.4), (5, 14, 2.6)):
            for y in range(18):
                for x in range(18):
                    d = math.hypot(x + 0.5 - cx, y + 0.5 - cy)
                    if d <= rr:
                        px[x, y] = grey_dark if d > rr - 1 and px[x, y][3] == 0 else grey
        for x, y in ((8, 9), (12, 7), (10, 12), (6, 12), (13, 11)):
            px[x, y] = red
    return img


def main():
    r = random.Random(20261129)
    out = [
        save(iron(r), "block/meat_hook.png"),
        save(hook_item(), "item/meat_hook.png"),
        save(blood_frames(r), "block/blood_still.png"),
        save(bottle(), "item/blood_bottle.png"),
        save(bucket(), "item/blood_bucket.png"),
        save(effect_icon("sickness"), "mob_effect/sickness.png"),
        save(effect_icon("craving"), "mob_effect/craving.png"),
    ]
    with open(os.path.join(ROOT, "block/blood_still.png.mcmeta"), "w") as f:
        f.write('{\n  "animation": {\n    "frametime": 3,\n    "interpolate": true\n  }\n}\n')
    if len(sys.argv) > 1:
        tiles = [Image.open(p).convert("RGBA").crop((0, 0, Image.open(p).width, min(Image.open(p).height, Image.open(p).width))) for p in out]
        sheet = Image.new("RGBA", (len(tiles) * 160, 160), (40, 40, 40, 255))
        for i, t in enumerate(tiles):
            sheet.alpha_composite(t.resize((144, 144), Image.NEAREST), (i * 160 + 8, 8))
        sheet.save(sys.argv[1])
    print("\n".join(out))


if __name__ == "__main__":
    main()
