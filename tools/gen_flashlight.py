"""Makes the flashlight: its textures and its two item models (off and on).

A worn, black aluminium tactical torch: knurled grip, rubber tail cap, a pocket clip, an orange
rubber switch on the side, a flared head with cooling fins and a crenellated steel bezel around a
recessed reflector. Switched on, the reflector glows at full brightness even in the dark.

Run from the repository root:  python3 tools/gen_flashlight.py
"""
import json, os, random
from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'faceless')
TEX = os.path.join(ROOT, 'textures', 'item')
MODELS = os.path.join(ROOT, 'models', 'item')
S = 64          # texture size; 4 texels per model unit (UV 0..16)
U = S // 16


def clamp(v):
    return max(0, min(255, int(v)))


def shade(c, f):
    return tuple(clamp(x * f) for x in c[:3]) + ((c[3],) if len(c) == 4 else (255,))


def new(fill=(0, 0, 0, 0)):
    return Image.new('RGBA', (S, S), fill)


def scratches(img, r, n, colour, box=(0, 0, S, S)):
    """Fine bright scratches where the paint has worn through."""
    px = img.load()
    x0, y0, x1, y1 = box
    for _ in range(n):
        x, y = r.randrange(x0, x1), r.randrange(y0, y1)
        dx, dy = r.choice([(1, 0), (1, 1), (0, 1), (1, -1)])
        for k in range(r.randint(2, 5)):
            if x0 <= x < x1 and y0 <= y < y1 and px[x, y][3]:
                px[x, y] = colour
            x += dx
            y += dy


def metal(r):
    """Black anodised aluminium: a faint vertical grain, worn at the edges."""
    img = new()
    px = img.load()
    base = (40, 42, 46)
    for x in range(S):
        grain = 1 + 0.06 * r.uniform(-1, 1)
        for y in range(S):
            f = grain * (1 + 0.04 * r.uniform(-1, 1))
            px[x, y] = shade(base + (255,), f)
    scratches(img, r, 40, (104, 108, 116, 255))
    return img


def grip(r):
    """Diamond knurling: a fine raised grid that catches the light on alternating diagonals."""
    img = new()
    px = img.load()
    for x in range(S):
        for y in range(S):
            a, b = (x + y) % 4, (x - y) % 4
            if a == 0 or b == 0:
                c = (60, 62, 68)          # ridge
            elif a == 1 and b == 1:
                c = (74, 77, 84)          # lit face
            else:
                c = (24, 25, 28)          # groove
            px[x, y] = shade(c + (255,), 1 + 0.05 * r.uniform(-1, 1))
    scratches(img, r, 25, (110, 114, 122, 255))
    return img


def fins(r):
    """The head's sides: cooling fins (light ridge, dark groove, every two texels)."""
    img = new()
    px = img.load()
    for y in range(S):
        c = (66, 69, 75) if y % 3 == 0 else (46, 48, 53) if y % 3 == 1 else (20, 21, 24)
        for x in range(S):
            px[x, y] = shade(c + (255,), 1 + 0.05 * r.uniform(-1, 1))
    scratches(img, r, 18, (120, 124, 132, 255))
    return img


def bezel(r):
    """The steel bezel ring. Its top is a ring with crenellations and an open centre (the reflector shows)."""
    img = new()
    px = img.load()
    c = S / 2
    for x in range(S):
        for y in range(S):
            dx, dy = x + 0.5 - c, y + 0.5 - c
            d = (dx * dx + dy * dy) ** 0.5
            # the sides (used by the side faces: whole texture) are brushed steel, darker at the top edge
            v = 150 + 18 * r.uniform(-1, 1) - (30 if y < 6 else 0)
            px[x, y] = (clamp(v * 0.92), clamp(v * 0.95), clamp(v), 255)
    return img


def bezel_top(r):
    img = new()
    px = img.load()
    c = S / 2
    for x in range(S):
        for y in range(S):
            dx, dy = x + 0.5 - c, y + 0.5 - c
            d = max(abs(dx), abs(dy)) * 0.55 + ((dx * dx + dy * dy) ** 0.5) * 0.45
            if d < 25.5:
                continue  # open: the lens sits below
            v = 160 + 22 * r.uniform(-1, 1)
            if d < 27:
                v *= 0.55  # the inner lip, in shadow
            px[x, y] = (clamp(v * 0.92), clamp(v * 0.95), clamp(v), 255)
    # crenellations: four dark notches in the rim, like a strike bezel
    for k in range(4):
        cx, cy = [(c, 2), (c, S - 3), (2, c), (S - 3, c)][k]
        for x in range(int(cx) - 4, int(cx) + 4):
            for y in range(int(cy) - 2, int(cy) + 2):
                if 0 <= x < S and 0 <= y < S and px[x, y][3]:
                    px[x, y] = (30, 31, 34, 255)
    return img


def lens(r, on):
    """The reflector behind the glass: silver rings around the LED; lit, a warm white glare."""
    img = new()
    px = img.load()
    c = S / 2
    for x in range(S):
        for y in range(S):
            dx, dy = x + 0.5 - c, y + 0.5 - c
            d = (dx * dx + dy * dy) ** 0.5 / (S / 2)
            if on:
                core = max(0.0, 1 - d * 1.15)
                v = 0.78 + 0.22 * core
                ring = 0.06 * ((int(d * 22) % 2) - 0.5)
                col = (255 * (v + ring), 246 * (v + ring) + 9 * core, 214 * (v + ring) + 40 * core ** 2)
            else:
                ring = 0.12 if int(d * 22) % 2 else -0.04
                v = 0.62 - 0.25 * d + ring
                col = (150 * v + 30, 154 * v + 30, 162 * v + 32)
                if d < 0.14:
                    col = (220, 214, 170) if d < 0.08 else (90, 92, 96)  # the LED and its seat
            px[x, y] = tuple(clamp(v) for v in col) + (255,)
    # a glint across the glass
    for k in range(10):
        for w in range(2):
            x, y = 16 + k + w, 12 + k // 2
            if 0 <= x < S and 0 <= y < S:
                px[x, y] = (255, 255, 250, 255) if on else (226, 230, 236, 255)
    return img


def details(r):
    """Small parts: the orange rubber switch (top left), the steel clip (top right), rubber (bottom)."""
    img = new()
    px = img.load()
    for x in range(S):
        for y in range(S):
            if y < 32 and x < 32:      # switch: orange rubber, a little texture
                c = (186, 74, 30)
                if (x // 2 + y // 2) % 2 == 0:
                    c = (204, 88, 38)
            elif y < 32:               # clip: polished steel with a bright edge
                c = (150, 156, 166) if x % 8 else (210, 214, 222)
                if y % 16 == 0:
                    c = (96, 100, 108)
            else:                      # tail cap rubber: matte, almost black
                c = (30, 30, 32)
            px[x, y] = shade(c + (255,), 1 + 0.05 * r.uniform(-1, 1))
    return img


# ---------------------------------------------------------------------------- the model

def box(name, a, b, tex, faces=('north', 'south', 'east', 'west', 'up', 'down'), uv=None, glow=False, rotation=None):
    """A cuboid from a to b; each face takes a texel-accurate patch (1 model unit = 4 texels)."""
    w, h, d = b[0] - a[0], b[1] - a[1], b[2] - a[2]
    out = {}
    for f in faces:
        t = tex[f] if isinstance(tex, dict) else tex
        if uv and f in uv:
            r = uv[f]
        elif f in ('up', 'down'):
            r = [0, 0, w, d]
        elif f in ('north', 'south'):
            r = [0, 0, w, h]
        else:
            r = [0, 0, d, h]
        out[f] = {'uv': [round(v, 3) for v in r], 'texture': '#' + t}
    e = {'name': name, 'from': a, 'to': b, 'faces': out}
    if rotation:
        e['rotation'] = rotation
    if glow:
        e['neoforge_data'] = {'block_light': 15, 'sky_light': 15}
    return e


def model(on):
    c = 8
    els = []

    def ring(name, r, y0, y1, tex, faces=('north', 'south', 'east', 'west', 'up', 'down'), uv=None):
        els.append(box(name, [c - r, y0, c - r], [c + r, y1, c + r], tex, faces, uv))

    # tail: a rubber cap with a lanyard loop
    ring('tail_cap', 1.25, 0, 1.0, 'rubber', uv={f: [0, 8, 2.5, 9] for f in ('north', 'south', 'east', 'west')} | {'down': [0, 8, 2.5, 10.5], 'up': [0, 8, 2.5, 10.5]})
    els.append(box('lanyard', [c - 0.2, -0.9, c - 0.75], [c + 0.2, 0.0, c - 0.45], 'metal'))
    els.append(box('lanyard_b', [c - 0.2, -0.9, c + 0.45], [c + 0.2, 0.0, c + 0.75], 'metal'))
    els.append(box('lanyard_c', [c - 0.2, -1.2, c - 0.75], [c + 0.2, -0.9, c + 0.75], 'metal'))
    ring('tail_ring', 1.1, 1.0, 1.5, 'metal')
    # the body: knurled all the way up to the switch
    ring('grip', 1.0, 1.5, 7.5, 'grip', faces=('north', 'south', 'east', 'west'))
    # switch boot on the right side, and its button
    els.append(box('switch_boot', [c + 1.0, 4.5, c - 0.7], [c + 1.35, 6.5, c + 0.7], 'details',
                   uv={f: [0, 0, 2, 2] for f in ('north', 'south', 'east', 'west', 'up', 'down')}))
    els.append(box('switch', [c + 1.35, 5.0, c - 0.4], [c + 1.6, 6.0, c + 0.4], 'details',
                   uv={f: [1, 1, 2, 2] for f in ('north', 'south', 'east', 'west', 'up', 'down')}))
    # pocket clip on the back
    els.append(box('clip', [c - 0.5, 2.5, c - 1.2], [c + 0.5, 7.0, c - 1.0], 'details',
                   uv={f: [8, 0, 9, 4.5] for f in ('north', 'south', 'east', 'west', 'up', 'down')}))
    els.append(box('clip_tab', [c - 0.5, 7.0, c - 1.2], [c + 0.5, 7.6, c - 0.85], 'details',
                   uv={f: [8, 0, 9, 1] for f in ('north', 'south', 'east', 'west', 'up', 'down')}))
    # collar, then the head flares out in steps
    ring('collar', 1.15, 7.5, 8.25, 'metal')
    ring('flare_1', 1.5, 8.25, 9.0, 'metal')
    ring('flare_2', 1.85, 9.0, 9.75, 'metal')
    ring('head', 2.15, 9.75, 12.25, 'fins', faces=('north', 'south', 'east', 'west', 'down'))
    # the bezel: steel ring, open in the middle; the reflector sits a little below its rim
    ring('bezel', 2.35, 12.25, 13.0, {'north': 'bezel', 'south': 'bezel', 'east': 'bezel', 'west': 'bezel',
                                      'up': 'bezel_top', 'down': 'bezel'},
         uv={'up': [0, 0, 16, 16], 'down': [0, 0, 4.7, 4.7]})
    els.append(box('lens', [c - 2.05, 12.6, c - 2.05], [c + 2.05, 12.6, c + 2.05], 'lens', faces=('up',),
                   uv={'up': [0, 0, 16, 16]}, glow=on))
    return els


DISPLAY = {
    # Held in a fist, shining the way you face (the model's +Y is forward in the hand's frame).
    'thirdperson_righthand': {'rotation': [-10, 0, 0], 'translation': [0, 2.5, 0.5], 'scale': [0.6, 0.6, 0.6]},
    'thirdperson_lefthand': {'rotation': [-10, 0, 0], 'translation': [0, 2.5, 0.5], 'scale': [0.6, 0.6, 0.6]},
    # In your own hand: low and to the side, lens pointing ahead.
    'firstperson_righthand': {'rotation': [-80, 6, 0], 'translation': [2.5, 0.5, -1.5], 'scale': [0.42, 0.42, 0.42]},
    'firstperson_lefthand': {'rotation': [-80, -6, 0], 'translation': [2.5, 0.5, -1.5], 'scale': [0.42, 0.42, 0.42]},
    'gui': {'rotation': [30, 45, -45], 'translation': [0, 0, 0], 'scale': [1.05, 1.05, 1.05]},
    'ground': {'rotation': [90, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
    'fixed': {'rotation': [0, 0, -45], 'scale': [0.9, 0.9, 0.9]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 6, 0], 'scale': [0.8, 0.8, 0.8]},
}


def main():
    r = random.Random(1408)
    images = {
        'flashlight_metal': metal(r), 'flashlight_body': grip(r), 'flashlight_fins': fins(r),
        'flashlight_bezel': bezel(r), 'flashlight_bezel_top': bezel_top(r), 'flashlight_details': details(r),
        'flashlight_lens': lens(r, False), 'flashlight_lens_on': lens(r, True),
    }
    for name, img in images.items():
        img.save(os.path.join(TEX, name + '.png'))
    for on in (False, True):
        m = {
            'gui_light': 'side',
            'textures': {
                'metal': 'faceless:item/flashlight_metal', 'grip': 'faceless:item/flashlight_body',
                'fins': 'faceless:item/flashlight_fins', 'bezel': 'faceless:item/flashlight_bezel',
                'bezel_top': 'faceless:item/flashlight_bezel_top', 'details': 'faceless:item/flashlight_details',
                'rubber': 'faceless:item/flashlight_details',
                'lens': 'faceless:item/flashlight_lens_on' if on else 'faceless:item/flashlight_lens',
                'particle': 'faceless:item/flashlight_metal',
            },
            'elements': model(on),
            'display': DISPLAY,
        }
        if not on:
            m['overrides'] = None
        name = 'flashlight_on' if on else 'flashlight'
        path = os.path.join(MODELS, name + '.json')
        old = json.load(open(path)) if os.path.exists(path) else {}
        if 'overrides' in old and not on:
            m['overrides'] = old['overrides']   # keep the switch to the lit model
        if m.get('overrides') is None:
            m.pop('overrides', None)
        with open(path, 'w') as f:
            json.dump(m, f, indent=2)
    print('flashlight: %d textures, 2 models' % len(images))


if __name__ == '__main__':
    main()
