"""Textures for what keeps him off: salt (on the ground + in the hand), the warding charm (new, frayed, coming
apart), incense. Run from the repository root: python3 tools/gen_wards.py"""
import random
from PIL import Image

OUT = 'src/main/resources/assets/faceless/textures/'
random.seed(7)


def img():
    return Image.new('RGBA', (16, 16), (0, 0, 0, 0))


def shade(c, d):
    return tuple(max(0, min(255, v + d)) for v in c[:3]) + (255,)


# ---- salt poured on the ground: a loose scatter of white grains, thicker through the middle
s = img()
for y in range(16):
    for x in range(16):
        edge = min(x, 15 - x, y, 15 - y)
        chance = 0.14 + 0.11 * min(edge, 5)
        if random.random() < chance:
            s.putpixel((x, y), shade((236, 236, 232), random.randint(-26, 14)))
s.save(OUT + 'block/salt.png')

# ---- a pinch of it in the hand: a little heap
p = img()
rows = {14: (2, 13), 13: (3, 12), 12: (3, 12), 11: (4, 11), 10: (5, 10), 9: (6, 9), 8: (7, 8)}
for y, (a, b) in rows.items():
    for x in range(a, b + 1):
        d = random.randint(-14, 10) - (14 - y) * 0 - (10 if x in (a, b) or y == 14 else 0) - (x - a) * 2
        p.putpixel((x, y), shade((240, 240, 236), d))
for x, y in ((1, 14), (14, 14), (13, 12), (2, 12)):
    p.putpixel((x, y), (228, 228, 222, 255))
p.save(OUT + 'item/salt.png')

# ---- the charm: a ring of twigs bound with string, a web of thread across it, a feather hanging from it
TWIG, TWIG_D, STRING, FEATHER, FEATHER_D, BEAD = (188, 154, 100), (140, 108, 66), (236, 230, 212), (226, 222, 210), (150, 146, 136), (150, 44, 40)
RING = [(6, 1), (7, 1), (8, 1), (9, 1), (5, 2), (10, 2), (4, 3), (11, 3), (3, 4), (12, 4), (3, 5), (12, 5), (3, 6), (12, 6), (3, 7),
        (12, 7), (4, 8), (11, 8), (5, 9), (10, 9), (6, 10), (7, 10), (8, 10), (9, 10),
        (2, 5), (2, 6), (13, 5), (13, 6), (7, 0 + 11 - 11), (4, 4), (11, 4), (4, 7), (11, 7), (5, 3), (10, 3), (5, 8), (10, 8)]
WEB = [(7, 2), (8, 3), (7, 4), (8, 5), (7, 6), (8, 7), (7, 8), (8, 9), (5, 4), (6, 5), (9, 6), (10, 7), (10, 4), (9, 5), (6, 6),
       (5, 7), (4, 5), (11, 6), (6, 3), (9, 8)]
BIND = [(5, 2), (11, 3), (3, 6), (10, 9), (4, 8), (12, 5)]
FEATHER_PX = [(7, 11, STRING), (7, 12, BEAD), (7, 13, FEATHER), (8, 13, FEATHER_D), (7, 14, FEATHER), (6, 14, FEATHER_D), (8, 14, FEATHER),
              (7, 15, FEATHER_D)]
SIDE = [(4, 9, STRING), (4, 10, STRING), (4, 11, BEAD), (4, 12, FEATHER), (4, 13, FEATHER_D), (11, 9, STRING), (11, 10, STRING),
        (11, 11, BEAD), (11, 12, FEATHER), (11, 13, FEATHER_D)]
for wear in range(3):
    c = img()
    random.seed(11)
    for i, (x, y) in enumerate(RING):
        if wear == 2 and (x, y) in ((9, 1), (10, 2), (11, 3), (3, 7), (4, 8)):
            continue  # the ring has snapped
        c.putpixel((x, y), shade(TWIG if (x + y) % 3 else TWIG_D, random.randint(-8, 8)))
    for i, (x, y) in enumerate(WEB):
        if wear >= 1 and i % 3 == 0 or wear == 2 and i % 2 == 0:
            continue  # threads gone
        c.putpixel((x, y), shade(STRING, random.randint(-10, 6)))
    for x, y in BIND:
        if c.getpixel((x, y))[3]:
            c.putpixel((x, y), shade(STRING, -6))
    for x, y, col in FEATHER_PX if wear < 2 else []:
        c.putpixel((x, y), shade(col, 0))
    for i, (x, y, col) in enumerate(SIDE):
        if wear == 1 and i >= 5 or wear == 2 and (i < 5 or i > 6):
            continue
        c.putpixel((x, y), shade(col, 0))
    if wear == 2:  # the broken end hangs
        for x, y in ((11, 4), (12, 3), (13, 3)):
            c.putpixel((x, y), shade(TWIG_D, 0))
    c.putpixel((7, 0), shade((90, 90, 96), 0))  # the nail it hangs from
    c.putpixel((8, 0), shade((60, 60, 66), 0))
    # a dark edge under the ring so it reads against pale walls too
    px = c.load()
    for (x, y) in RING:
        if y + 1 < 16 and px[x, y][3] and not px[x, y + 1][3] and y >= 8:
            px[x, y + 1] = (60, 44, 26, 255)
    c.save(OUT + 'block/ward_charm_%d.png' % wear)

# ---- incense: a bundle of thin sticks tied with thread
n = img()
STICK, STICK_D, PASTE, PASTE_D = (150, 116, 70), (112, 84, 48), (96, 62, 50), (70, 44, 36)
for k, off in enumerate((0, 2, 4)):
    for i in range(12):
        x, y = 2 + off + i, 13 - i
        if 0 <= x < 16 and 0 <= y < 16:
            top = i >= 4
            n.putpixel((x, y), shade(PASTE if top else STICK, -10 * (k == 1)))
            if x + 1 < 16:
                n.putpixel((x + 1, y), shade(PASTE_D if top else STICK_D, -10 * (k == 1)))
for x, y in ((6, 11), (7, 12), (8, 13), (5, 10), (9, 14 - 1)):
    n.putpixel((x, y), (200, 60, 50, 255))
n.save(OUT + 'item/incense.png')
