"""Makes the old camcorder: its texture and its 3D item model.

A worn 90s handheld camcorder in charcoal plastic: a lens barrel with a silver ring and a dark glass
front, a viewfinder with a rubber eyecup at the back, the little LCD screen flipped out on the left,
a hand strap on the right, a microphone grille on top and a red REC light that glows in the dark.
The inventory keeps the flat drawing (textures/item/camcorder.png); everywhere else it's the model.

Run from the repository root:  python3 tools/gen_camcorder.py
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'faceless')
TEX = os.path.join(ROOT, 'textures', 'item')
MODELS = os.path.join(ROOT, 'models', 'item')
S = 64          # texture size; 4 texels per model unit (UV 0..16)
U = S // 16


def clamp(v):
    return max(0, min(255, int(v)))


def fill(px, box, colour_at):
    x0, y0, x1, y1 = box
    for y in range(y0, y1):
        for x in range(x0, x1):
            px[x, y] = colour_at(x - x0, y - y0)


def texture(r):
    img = Image.new('RGBA', (S, S), (0, 0, 0, 255))
    px = img.load()

    def plastic(base=46, wear=True, w=32, h=32):
        def at(x, y):
            v = base + r.uniform(-3, 3)
            if wear and (x in (0, w - 1) or y in (0, h - 1)) and r.random() < 0.5:
                v += 16  # rubbed paler at the edges
            if r.random() < 0.03:
                v -= 10
            return (clamp(v), clamp(v), clamp(v + 4), 255)
        return at

    # plastic body: UV 0..8 x 0..8
    fill(px, (0, 0, 32, 32), plastic())
    # right side: UV 8..16 x 0..5, the cassette door, a silver label, two screws
    fill(px, (32, 0, 64, 20), plastic(w=32, h=20))
    for x in range(36, 60):
        px[x, 3] = (26, 26, 29, 255)
        px[x, 16] = (26, 26, 29, 255)
    for y in range(3, 17):
        px[36, y] = (26, 26, 29, 255)
        px[59, y] = (26, 26, 29, 255)
    for x in range(40, 56):
        for y in range(7, 10):
            px[x, y] = (clamp(170 + (x - 40) * 2), clamp(172 + (x - 40) * 2), clamp(178 + (x - 40) * 2), 255)
    for x in (42, 45, 49, 52):
        px[x, 8] = (60, 60, 66, 255)
    for (x, y) in ((38, 5), (57, 14)):
        px[x, y] = (120, 120, 126, 255)
    # lens glass: UV 8..12 x 5..9, a black ring round dark glass with a sheen
    for y in range(20, 36):
        for x in range(32, 48):
            dx, dy = x - 39.5, y - 27.5
            d = math.sqrt(dx * dx + dy * dy)
            if d > 7.2:
                c = (18, 18, 20)
            elif d > 6.0:
                c = (70, 72, 78)
            else:
                k = d / 6.0
                c = (clamp(16 + 20 * k), clamp(22 + 18 * k), clamp(44 + 30 * k))
                if 2.0 < d < 3.2 and dx < 0 and dy < 0:
                    c = (120, 110, 160)   # the coloured sheen of the coating
            px[x, y] = c + (255,)
    for (x, y) in ((36, 24), (37, 24), (36, 25)):
        px[x, y] = (230, 232, 240, 255)
    # rubber: UV 12..16 x 5..9
    fill(px, (48, 20, 64, 36), lambda x, y: (clamp(22 + r.uniform(-3, 3)),) * 3 + (255,))
    # LCD screen: UV 0..4 x 8..12, dark with a faint reflection
    def lcd(x, y):
        if x in (0, 15) or y in (0, 15):
            return (20, 20, 22, 255)
        v = 34 + (12 if 3 < (x + y) % 16 < 6 else 0)
        return (clamp(v - 6), clamp(v + 4), clamp(v - 2), 255)
    fill(px, (0, 32, 16, 48), lcd)
    # silver: UV 4..8 x 8..10
    fill(px, (16, 32, 32, 40), lambda x, y: (clamp(150 + y * 6 + r.uniform(-4, 4)),) * 2 + (clamp(158 + y * 6),) + (255,))
    # red light: UV 4..5 x 10..11
    fill(px, (16, 40, 20, 44), lambda x, y: (255, 210, 210, 255) if (x, y) in ((1, 1), (2, 1), (1, 2)) else (225, 25, 25, 255))
    # microphone grille: UV 8..12 x 9..11, rows of holes
    fill(px, (32, 36, 48, 44), lambda x, y: (18, 18, 20, 255) if (x % 2 == 0 and y % 2 == 1) else (58, 58, 62, 255))
    # back panel: UV 12..16 x 9..13, buttons (a red record button)
    fill(px, (48, 36, 64, 52), plastic(w=16, h=16))
    for (cx, cy, col) in ((52, 40, (150, 150, 156)), (56, 40, (150, 150, 156)), (60, 40, (150, 150, 156)), (56, 47, (200, 30, 30))):
        for dy in (-1, 0):
            for dx in (-1, 0):
                px[cx + dx, cy + dy] = col + (255,)
    return img


def face(uv, tex='cam'):
    return {'uv': [round(v, 3) for v in uv], 'texture': '#' + tex}


def box(name, a, b, faces, rotation=None, glow=False):
    e = {'name': name, 'from': a, 'to': b, 'faces': faces}
    if rotation:
        e['rotation'] = rotation
    if glow:
        e['neoforge_data'] = {'block_light': 15, 'sky_light': 15}
    return e


def model():
    plastic = lambda w, h, x=0, y=0: face([x, y, x + w, y + h])
    rubber = lambda w, h: face([12, 5, 12 + min(w, 4), 5 + min(h, 4)])
    silver = face([4, 8, 8, 10])
    els = [
        # the body: lens forward (north), viewfinder at the back
        box('body', [5.5, 5, 4], [10.5, 10, 12], {
            'north': plastic(5, 5), 'south': face([12, 9, 16, 13]), 'up': plastic(5, 8, 1, 0), 'down': plastic(5, 8, 2, 0),
            'west': plastic(8, 5, 0, 2), 'east': face([8, 0, 16, 5])}),
        box('lens barrel', [6.25, 5.75, 1.5], [9.75, 9.25, 4], {
            'up': rubber(3.5, 2.5), 'down': rubber(3.5, 2.5), 'east': rubber(2.5, 3.5), 'west': rubber(2.5, 3.5)}),
        box('lens ring', [6.1, 5.6, 2.4], [9.9, 9.4, 2.9], {'up': silver, 'down': silver, 'east': silver, 'west': silver}),
        box('lens hood', [6, 5.5, 0.75], [10, 9.5, 1.5], {
            'north': face([8, 5, 12, 9]), 'up': rubber(4, 0.75), 'down': rubber(4, 0.75), 'east': rubber(0.75, 4), 'west': rubber(0.75, 4),
            'south': rubber(4, 4)}),
        box('viewfinder', [6, 10, 8.5], [8.5, 11.75, 12], {
            'north': plastic(2.5, 1.75, 4, 4), 'up': plastic(2.5, 3.5, 5, 1), 'east': plastic(3.5, 1.75, 2, 5), 'west': plastic(3.5, 1.75, 3, 6)}),
        box('eyecup', [5.75, 9.75, 12], [8.75, 12, 13.25], {
            'south': rubber(3, 2.25), 'up': rubber(3, 1.25), 'down': rubber(3, 1.25), 'east': rubber(1.25, 2.25), 'west': rubber(1.25, 2.25)}),
        box('microphone', [8.75, 10, 4.25], [10.25, 10.9, 7], {
            'north': face([8, 9, 9.5, 9.9]), 'up': face([8, 9, 9.5, 11]), 'east': plastic(2.75, 0.9, 4, 7),
            'west': plastic(2.75, 0.9, 4, 7), 'south': plastic(1.5, 0.9, 6, 7)}),
        box('rec light', [9.6, 9.35, 3.9], [10.2, 9.85, 4.0], {'north': face([4, 10, 5, 11])}, glow=True),
        box('strap', [10.5, 5.75, 5.25], [11.15, 9.25, 11], {
            'east': rubber(4, 3.5), 'up': rubber(0.65, 4), 'down': rubber(0.65, 4), 'north': rubber(0.65, 3.5), 'south': rubber(0.65, 3.5)}),
        # the little LCD screen, flipped out on the left
        box('screen', [4.65, 6.25, 4.6], [5.05, 9.5, 8.6], {
            'west': plastic(4, 3.25, 3, 3), 'east': face([0, 8, 4, 12]), 'up': plastic(4, 0.4, 2, 2), 'down': plastic(4, 0.4, 2, 2),
            'south': plastic(0.4, 3.25, 1, 1)},
            rotation={'origin': [5.05, 7.9, 4.6], 'axis': 'y', 'angle': -45}),
    ]
    return els


# How it's held and shown (the model's lens points north, -Z; its top is +Y).
DISPLAY = {
    # in a hand at your side, lens forward
    'thirdperson_righthand': {'rotation': [90, 0, 0], 'translation': [0, 1.5, 1.5], 'scale': [0.55, 0.55, 0.55]},
    'thirdperson_lefthand': {'rotation': [90, 0, 0], 'translation': [0, 1.5, 1.5], 'scale': [0.55, 0.55, 0.55]},
    # your own: low on the right, lens pointing ahead
    'firstperson_righthand': {'rotation': [0, 0, 0], 'translation': [2.2, 0.2, -0.5], 'scale': [0.36, 0.36, 0.36]},
    'firstperson_lefthand': {'rotation': [0, 0, 0], 'translation': [2.2, 0.2, -0.5], 'scale': [0.36, 0.36, 0.36]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    # in an item frame: side on (on a wall), or lying on its side (in one on the ground)
    'fixed': {'rotation': [0, -90, 0], 'translation': [0, 0, 0], 'scale': [0.75, 0.75, 0.75]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 6, 0], 'scale': [0.8, 0.8, 0.8]},
    'gui': {'rotation': [25, -135, 0], 'translation': [0, 0, 0], 'scale': [0.85, 0.85, 0.85]},
}

# Filming: held up to the eye (the arm's raised, so the camera turns back level, lens ahead, viewfinder at the eye).
FILMING = {
    'thirdperson_righthand': {'rotation': [-20, 0, 0], 'translation': [0, 3, 2], 'scale': [0.55, 0.55, 0.55]},
    'thirdperson_lefthand': {'rotation': [-20, 0, 0], 'translation': [0, 3, 2], 'scale': [0.55, 0.55, 0.55]},
}


def main():
    r = random.Random(1990)
    texture(r).save(os.path.join(TEX, 'camcorder_model.png'))
    three_d = {
        'textures': {'cam': 'faceless:item/camcorder_model', 'particle': 'faceless:item/camcorder_model'},
        'elements': model(),
        'display': DISPLAY,
    }
    with open(os.path.join(MODELS, 'camcorder_3d.json'), 'w') as f:
        json.dump(three_d, f, indent=2)
    # the flat drawing stays for the inventory
    with open(os.path.join(MODELS, 'camcorder_icon.json'), 'w') as f:
        json.dump({'parent': 'minecraft:item/generated', 'textures': {'layer0': 'faceless:item/camcorder'}}, f, indent=2)
    # held up to the eye while filming (the faceless:filming item property)
    with open(os.path.join(MODELS, 'camcorder_filming.json'), 'w') as f:
        json.dump({'parent': 'faceless:item/camcorder_3d', 'display': FILMING}, f, indent=2)
    item = {
        'loader': 'neoforge:separate_transforms',
        'gui_light': 'front',
        'base': {'parent': 'faceless:item/camcorder_3d'},
        'perspectives': {'gui': {'parent': 'faceless:item/camcorder_icon'}},
        'overrides': [{'predicate': {'faceless:filming': 1}, 'model': 'faceless:item/camcorder_filming'}],
    }
    with open(os.path.join(MODELS, 'camcorder.json'), 'w') as f:
        json.dump(item, f, indent=2)
    print('camcorder: texture, 3D model, icon')


if __name__ == '__main__':
    main()
