"""Puddle pictures, models and block states.

A puddle block knows which of its four neighbours are also water (mask: N=1, E=2, S=4, W=8) and shows a picture to
match: open water towards the neighbours that are, a wandering shoreline on the sides that aren't. Every shoreline
meets the block's edge at the same inset, so any picture joins any other and a pool of many blocks has one unbroken,
uneven edge that doesn't follow the grid. Three different shorelines per mask; eight frames of a slow pale sheen.

  python3 tools/gen_puddles.py
"""
import json, math, os, random
from PIL import Image

A = 'src/main/resources/assets/faceless/'
FRAMES, VARIANTS, INSET, R = 8, 3, 4.0, 6.5
WATER = (58, 78, 104)
SKY = (176, 192, 212)


def wobble(rnd):
    """How far the shore strays from INSET along one side: nothing at either end, up to a few pixels between."""
    a, b, c = rnd.uniform(-3.4, 3.0), rnd.uniform(-2.2, 2.2), rnd.uniform(0, math.pi)
    return lambda t: math.sin(math.pi * t / 16) * (a * math.sin(math.pi * t / 16) + b * math.sin(3 * math.pi * t / 16 + c))


def picture(mask, variant):
    rnd = random.Random(mask * 31 + variant * 7 + 5)
    w = [wobble(rnd) for _ in range(4)]
    # a few soft glints of sky, each coming and going in its own time (none reach the block's edge, so nothing repeats in a line)
    glints = [(rnd.uniform(4, 12), rnd.uniform(4, 12), rnd.uniform(1.6, 3.2), rnd.randrange(FRAMES)) for _ in range(3)]
    out = Image.new('RGBA', (16, 16 * FRAMES))
    for y in range(16):
        for x in range(16):
            cx, cy = x + 0.5, y + 0.5
            # how far inside each open shore this pixel is (big = far out in the water)
            d = {
                'n': (cy - INSET - w[0](cx)) if not mask & 1 else 99,
                'e': (16 - cx - INSET - w[1](cy)) if not mask & 2 else 99,
                's': (16 - cy - INSET - w[2](cx)) if not mask & 4 else 99,
                'w': (cx - INSET - w[3](cy)) if not mask & 8 else 99,
            }
            depth = min(d.values())
            # where two shores meet, the corner is rounded off
            for a, b in (('n', 'e'), ('e', 's'), ('s', 'w'), ('w', 'n')):
                if d[a] < 90 and d[b] < 90:
                    ax, ay = max(0, R - d[a]), max(0, R - d[b])
                    depth = min(depth, R - math.hypot(ax, ay))
            if depth <= 0:
                continue
            edge = min(1.0, depth / 2.2)  # thin at the shore, deeper in
            for f in range(FRAMES):
                s = 0.0
                for gx, gy, gr, gf in glints:
                    pulse = 0.5 + 0.5 * math.cos((f - gf) * 2 * math.pi / FRAMES)
                    s = max(s, pulse * math.exp(-(((cx - gx) / (gr * 1.8)) ** 2 + ((cy - gy) / gr) ** 2)))
                k = 0.34 * s * edge
                col = tuple(int(WATER[i] + (SKY[i] - WATER[i]) * k) for i in range(3))
                out.putpixel((x, y + 16 * f), col + (int(70 + 95 * edge + 25 * s * edge),))
    return out


def main():
    for old in os.listdir(A + 'textures/block'):
        if old.startswith('puddle_'): os.remove(A + 'textures/block/' + old)
    for old in os.listdir(A + 'models/block'):
        if old.startswith('puddle_'): os.remove(A + 'models/block/' + old)
    variants = {}
    for mask in range(16):
        for v in range(VARIANTS):
            name = 'puddle_%d_%d' % (mask, v)
            picture(mask, v).save(A + 'textures/block/%s.png' % name)
            json.dump({'animation': {'frametime': 9, 'interpolate': True}}, open(A + 'textures/block/%s.png.mcmeta' % name, 'w'))
            json.dump({
                'ambientocclusion': False,
                'textures': {'particle': 'faceless:block/' + name, 'tex': 'faceless:block/' + name},
                'render_type': 'minecraft:translucent',
                'elements': [{'from': [0, 0.15, 0], 'to': [16, 0.15, 16], 'shade': False, 'faces': {
                    'up': {'uv': [0, 0, 16, 16], 'texture': '#tex'},
                    'down': {'uv': [0, 16, 16, 0], 'texture': '#tex'}}}],
            }, open(A + 'models/block/%s.json' % name, 'w'), indent=1)
            variants['mask=%d,variant=%d' % (mask, v)] = {'model': 'faceless:block/' + name}
    json.dump({'variants': variants}, open(A + 'blockstates/puddle.json', 'w'), indent=1)


main()
