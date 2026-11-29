"""The proxy's mask and knife: painted textures and real 3D item models.

The mask: sculpted porcelain. A brow ridge, a nose, cheekbones, a rounded chin, the sides curving
back around your face, and two almond eye holes recessed into it, black behind. No mouth. A black
cloth strap goes round the back of your head. Hairline cracks; the worn and marked versions (after
3 and 7 missions) are cracked, chipped, grimy, streaked under the eyes and carry his mark.

The knife: an old kitchen knife. A chef's blade with a chipped, stained edge and a dark wooden
handle with three rivets, held like any blade (same hand positions as a sword).

Writes textures/item/{mask,mask_worn,mask_marked,knife}.png, textures/block/mask_hanging.png and
models/item/{mask,mask_worn,mask_marked,knife}.json.  Run from the repository root:
    python3 tools/gen_mask_knife.py
"""
import json, math, os, random
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'faceless')
TEX = os.path.join(ROOT, 'textures')
MODELS = os.path.join(ROOT, 'models', 'item')
S = 64          # texture size
P = S / 16      # texels per model unit


def clamp(v):
    return max(0, min(255, int(round(v))))


# ============================================================================ the mask

# Model units. The front of the mask faces north (-z); its front plate is at z = 7, 0.75 thick.
FRONT, BACK = 7.0, 7.75
EYES = [(6.0, 8.3), (10.0, 8.3)]          # centre of each eye hole (x, y)
EYE_W, EYE_H = 2.25, 1.05                 # almond size (units)
EYE_TILT = 13                             # degrees: outer corners lower, a sad look

# Patches in the texture (model units, u/v) for the faces that aren't the front.
PATCH = {
    'edge':   (0.0, 0.0, 1.5, 1.5),       # porcelain seen edge-on, lit
    'shadow': (14.5, 0.0, 16.0, 1.5),     # porcelain in shadow (undersides)
    'inside': (0.0, 14.5, 1.5, 16.0),     # the inside of the mask
    'black':  (14.5, 14.5, 16.0, 16.0),   # behind the eye holes
    'strap':  (0.0, 6.0, 1.5, 8.0),       # black cloth
}


def front_uv(a, b):
    """The front painting is a straight-on view: u runs right-to-left over x, v top-to-bottom over y."""
    return [round(16 - b[0], 3), round(16 - b[1], 3), round(16 - a[0], 3), round(16 - a[1], 3)]


def inside_uv(a, b):
    """The inside painting, seen from behind: u runs left-to-right over x."""
    return [round(a[0], 3), round(16 - b[1], 3), round(b[0], 3), round(16 - a[1], 3)]


def mask_elements(strap=True):
    els = []

    def el(name, a, b, faces=None, rot=None, front=True, back='inside', top='edge', bottom='shadow', sides='edge'):
        f = {}
        f['north'] = {'uv': front_uv(a, b), 'texture': '#mask'} if front else {'uv': list(PATCH[sides]), 'texture': '#mask'}
        f['south'] = ({'uv': inside_uv(a, b), 'texture': '#inside'} if back == 'inside'
                      else {'uv': list(PATCH[back]), 'texture': '#mask'})
        f['up'] = {'uv': list(PATCH[top]), 'texture': '#mask'}
        f['down'] = {'uv': list(PATCH[bottom]), 'texture': '#mask'}
        f['east'] = {'uv': list(PATCH[sides]), 'texture': '#mask'}
        f['west'] = {'uv': list(PATCH[sides]), 'texture': '#mask'}
        if faces is not None:
            f = {k: v for k, v in f.items() if k in faces}
        e = {'name': name, 'from': a, 'to': b, 'faces': f}
        if rot:
            e['rotation'] = rot
        els.append(e)

    # forehead, rounded at the top
    el('forehead', [4.0, 10.2, FRONT], [12.0, 13.8, BACK])
    el('crown', [5.0, 13.8, 7.12], [11.0, 14.5, BACK])
    el('crown_top', [6.2, 14.5, 7.25], [9.8, 14.9, BACK])
    # the brow ridge, overhanging the eyes
    el('brow', [4.0, 9.3, 6.8], [12.0, 10.2, BACK], bottom='shadow')
    # the eye row: temples, two recessed sockets (the eye holes are cut out of their painting), the bridge
    el('temple_l', [3.7, 7.3, FRONT], [4.7, 9.3, BACK])
    el('socket_l', [4.7, 7.3, 7.35], [7.3, 9.3, BACK])
    el('eye_back_l', [4.7, 7.3, 7.6], [7.3, 9.3, 7.62], faces=['north'], front=False, sides='black')
    el('bridge', [7.3, 7.3, 6.85], [8.7, 9.3, BACK])
    el('socket_r', [8.7, 7.3, 7.35], [11.3, 9.3, BACK])
    el('eye_back_r', [8.7, 7.3, 7.6], [11.3, 9.3, 7.62], faces=['north'], front=False, sides='black')
    el('temple_r', [11.3, 7.3, FRONT], [12.3, 9.3, BACK])
    # cheeks, cheekbones and the nose
    el('cheeks', [4.0, 4.6, FRONT], [12.0, 7.3, BACK])
    el('cheekbone_l', [4.5, 5.9, 6.8], [6.9, 7.1, FRONT])
    el('cheekbone_r', [9.1, 5.9, 6.8], [11.5, 7.1, FRONT])
    el('nose', [7.35, 5.0, 6.45], [8.65, 9.0, FRONT])
    el('nose_tip', [7.2, 4.85, 6.35], [8.8, 5.9, 6.6])
    # no mouth: just the smooth lower face, and the chin
    el('lower', [4.6, 2.8, 7.05], [11.4, 4.6, BACK])
    el('chin', [5.6, 1.6, 7.12], [10.4, 2.8, BACK])
    el('chin_tip', [6.5, 1.0, 7.2], [9.5, 1.6, BACK])
    # the sides curve back around your face
    el('wrap_l', [2.95, 4.2, 7.15], [4.0, 13.2, 7.95], rot={'angle': 22.5, 'axis': 'y', 'origin': [4.0, 8.0, 7.5]})
    el('wrap_r', [12.0, 4.2, 7.15], [13.05, 13.2, 7.95], rot={'angle': -22.5, 'axis': 'y', 'origin': [12.0, 8.0, 7.5]})
    if not strap:
        return els
    # the strap, round the back of your head (sized for the worn placement: just outside a skin's hat layer)
    for name, a, b in (('strap_tab_l', [2.0, 9.4, 7.8], [3.3, 10.6, 8.3]),
                       ('strap_tab_r', [12.7, 9.4, 7.8], [14.0, 10.6, 8.3]),
                       ('strap_l', [1.97, 9.4, 8.3], [2.27, 10.6, 20.2]),
                       ('strap_r', [13.73, 9.4, 8.3], [14.03, 10.6, 20.2]),
                       ('strap_back', [1.97, 9.4, 20.2], [14.03, 10.6, 20.5])):
        el(name, a, b, front=False, back='strap', top='strap', bottom='strap', sides='strap')
    return els


_FRONT_RECTS = None


def in_mask(x, y):
    """Is model point (x, y) on the front of the mask? Exactly the pieces' front faces (front view)."""
    global _FRONT_RECTS
    if _FRONT_RECTS is None:
        _FRONT_RECTS = [(e['from'][0], e['from'][1], e['to'][0], e['to'][1]) for e in mask_elements()
                        if not e['name'].startswith(('strap', 'eye_back'))]
    return any(x0 <= x <= x1 and y0 <= y <= y1 for x0, y0, x1, y1 in _FRONT_RECTS)


def eye_hole(x, y):
    """Inside one of the almond eye holes? (model units)"""
    for i, (ex, ey) in enumerate(EYES):
        # outer corners lower: the left eye (x < 8) tilts one way, the right the other
        ang = math.radians(EYE_TILT if ex < 8 else -EYE_TILT)
        dx, dy = x - ex, y - ey
        rx = dx * math.cos(ang) + dy * math.sin(ang)
        ry = -dx * math.sin(ang) + dy * math.cos(ang)
        # an almond: pointed at the ends
        w = EYE_W / 2
        if abs(rx) >= w:
            continue
        h = EYE_H / 2 * (1 - (rx / w) ** 2) ** 0.8
        if abs(ry) < h:
            return True
    return False


def eye_distance(x, y):
    """Rough distance (units) to the nearest eye hole's edge (0 inside)."""
    best = 9.0
    for ex, ey in EYES:
        d = math.hypot((x - ex) / (EYE_W / 2), (y - ey) / (EYE_H / 2 + 0.25))
        best = min(best, max(0.0, (d - 1.0)) * 0.9)
    return best


def paint_mask(wear=0, seed=7):
    """The front painting (64x64), plus the edge/inside/strap/black patches in the corners."""
    r = random.Random(seed)
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = img.load()
    for j in range(S):
        for i in range(S):
            # texel centre in model units (u = 16 - x, v = 16 - y)
            x = 16 - (i + 0.5) / P
            y = 16 - (j + 0.5) / P
            if not in_mask(x, y):
                continue
            if eye_hole(x, y):
                continue  # cut out: the black behind shows through
            # porcelain, lit from the upper left (from the wearer's point of view, upper right)
            nx, ny = (x - 8) / 5.0, (y - 8) / 7.0
            light = 1.0 + 0.05 * nx + 0.06 * ny - 0.10 * (nx * nx + ny * ny)
            # concave sockets: shade around the holes, darkest at the rim
            ed = eye_distance(x, y)
            if ed < 1.2:
                light -= 0.20 * (1 - ed / 1.2) ** 1.6
            # the shadow under the brow ridge
            if 9.0 < y < 9.3 and 4.2 < x < 11.8:
                light -= 0.05
            # nose bridge and cheekbones catch the light; the sides fall away
            if 7.4 < x < 8.6 and 5.2 < y < 9.2:
                light += 0.05
            for cxb in (5.7, 10.3):
                d = math.hypot(x - cxb, (y - 6.5) * 1.4)
                if d < 1.3:
                    light += 0.04 * (1 - d / 1.3)
            if abs(x - 8) > 3.9:
                light -= 0.05 * (abs(x - 8) - 3.9)
            noise = r.uniform(-0.018, 0.018)
            base = (236, 232, 224)
            px[i, j] = tuple(clamp(c * (light + noise)) for c in base) + (255,)

    d = ImageDraw.Draw(img)

    def to_px(x, y):
        return ((16 - x) * P, (16 - y) * P)

    def line(points, fill, width=1):
        d.line([to_px(*p) for p in points], fill=fill, width=width)

    # a thin dark rim round each eye hole
    for j in range(S):
        for i in range(S):
            if px[i, j][3] == 0:
                continue
            x, y = 16 - (i + 0.5) / P, 16 - (j + 0.5) / P
            if not eye_hole(x, y) and any(eye_hole(x + dx / P, y + dy / P) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                px[i, j] = (88, 84, 80, 255)
    # a slight frown: creases under the eyes drawing downward, and two short furrows between the brows
    crease = (196, 190, 182, 255)
    line([(5.0, 7.55), (5.9, 7.35), (6.9, 7.45)], crease)
    line([(11.0, 7.55), (10.1, 7.35), (9.1, 7.45)], crease)
    line([(7.55, 10.3), (7.35, 10.9)], crease)
    line([(8.45, 10.3), (8.65, 10.9)], crease)
    # nostrils, faint
    for nxp in (7.65, 8.35):
        X, Y = to_px(nxp, 5.05)
        d.point((X, Y), fill=(150, 144, 138, 255))
    # a hairline crack (porcelain is never perfect)
    crack(img, r, (9.6, 14.6), 5, 0.35, (150, 146, 140, 255))

    if wear >= 1:   # after 3 missions: cracked and chipped
        crack(img, r, (5.2, 13.9), 9, 0.45, (110, 104, 98, 255))
        crack(img, r, (11.9, 6.0), 7, 0.4, (110, 104, 98, 255))
        crack(img, r, (6.2, 2.0), 5, 0.4, (110, 104, 98, 255))
        for _ in range(6):  # chips: bare, rougher clay showing through at the edge
            cx, cy = r.uniform(3.4, 12.6), r.uniform(1.5, 14.5)
            if not in_mask(cx, cy):
                continue
            for _ in range(10):
                ix, iy = int((16 - cx) * P + r.randint(-2, 2)), int((16 - cy) * P + r.randint(-2, 2))
                if 0 <= ix < S and 0 <= iy < S and px[ix, iy][3]:
                    px[ix, iy] = (188, 172, 150, 255)
    if wear >= 2:   # after 7: grime, dark streaks running down from the eyes, his mark on the forehead
        grime = Image.new('RGBA', (S, S), (0, 0, 0, 0))
        gp = grime.load()
        for j in range(S):
            for i in range(S):
                if px[i, j][3] and r.random() < 0.5:
                    gp[i, j] = (60, 48, 36, r.randint(10, 60))
        grime = grime.filter(ImageFilter.GaussianBlur(1.2))
        img = Image.alpha_composite(img, Image.composite(grime, Image.new('RGBA', (S, S), (0, 0, 0, 0)), img.split()[3]))
        px = img.load()
        d = ImageDraw.Draw(img)
        for ex, ey in EYES:  # tears of something dark
            for k in range(2):
                x0 = ex + r.uniform(-0.6, 0.6)
                y = ey - 0.55
                while y > 2.0:
                    X, Y = int((16 - x0) * P), int((16 - y) * P)
                    if 0 <= X < S and 0 <= Y < S and px[X, Y][3]:
                        px[X, Y] = (58, 18, 14, 255) if r.random() < 0.8 else (90, 30, 22, 255)
                    y -= 1 / P
                    x0 += r.uniform(-0.08, 0.08)
                    if r.random() < 0.03:
                        break
        # his mark: a circle with a cross through it, in charcoal
        cx, cy = to_px(8.0, 12.0)
        rad = 1.55 * P
        ink = (30, 26, 24, 255)
        d.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], outline=ink, width=1)
        d.line([cx - rad * 0.7, cy - rad * 0.7, cx + rad * 0.7, cy + rad * 0.7], fill=ink, width=1)
        d.line([cx - rad * 0.7, cy + rad * 0.7, cx + rad * 0.7, cy - rad * 0.7], fill=ink, width=1)
        px = img.load()
        # keep the eye holes and the outside clear
        for j in range(S):
            for i in range(S):
                x, y = 16 - (i + 0.5) / P, 16 - (j + 0.5) / P
                if not in_mask(x, y) or eye_hole(x, y):
                    px[i, j] = (0, 0, 0, 0)

    # corner patches
    def patch(name, colour_fn):
        u0, v0, u1, v1 = PATCH[name]
        for j in range(int(v0 * P), int(v1 * P)):
            for i in range(int(u0 * P), int(u1 * P)):
                px[i, j] = colour_fn(i, j)
    edge = (214, 209, 200) if wear == 0 else (198, 190, 178) if wear == 1 else (170, 160, 146)
    patch('edge', lambda i, j: tuple(clamp(c * r.uniform(0.97, 1.02)) for c in edge) + (255,))
    patch('shadow', lambda i, j: tuple(clamp(c * 0.72 * r.uniform(0.97, 1.02)) for c in edge) + (255,))
    patch('inside', lambda i, j: (clamp(128 * r.uniform(0.95, 1.05)), clamp(122 * r.uniform(0.95, 1.05)), clamp(114 * r.uniform(0.95, 1.05)), 255))
    patch('black', lambda i, j: (8, 8, 9, 255))
    patch('strap', lambda i, j: (24, 22, 22, 255) if (i + j) % 3 else (36, 33, 32, 255))
    return img


def paint_inside(seed=11):
    """The inside of the mask: bare, slightly yellowed glaze, a seam down the middle, the eye holes cut through."""
    r = random.Random(seed)
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = img.load()
    for j in range(S):
        for i in range(S):
            x = (i + 0.5) / P            # the inside is seen from behind: u runs with x
            y = 16 - (j + 0.5) / P
            if not in_mask(x, y) or eye_hole(x, y):
                continue
            nx, ny = (x - 8) / 5.0, (y - 8) / 7.0
            light = 0.86 - 0.12 * (nx * nx + ny * ny) + r.uniform(-0.02, 0.02)
            if abs(x - 8.0) < 0.13:
                light -= 0.08          # the seam where the two halves of the mould met
            px[i, j] = (clamp(178 * light), clamp(170 * light), clamp(156 * light), 255)
    # a dark rim round the holes
    for j in range(S):
        for i in range(S):
            if px[i, j][3] == 0:
                continue
            x, y = (i + 0.5) / P, 16 - (j + 0.5) / P
            if any(eye_hole(x + dx / P, y + dy / P) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                px[i, j] = (70, 66, 60, 255)
    return img


def crack(img, r, start, steps, step, colour):
    """A thin branching crack, wandering from `start` (model units)."""
    px = img.load()
    x, y = start
    ang = r.uniform(0, 2 * math.pi)
    for _ in range(steps * 4):
        X, Y = int((16 - x) * P), int((16 - y) * P)
        if 0 <= X < S and 0 <= Y < S and px[X, Y][3] and not eye_hole(x, y):
            px[X, Y] = colour
        ang += r.uniform(-0.35, 0.35)
        x += math.cos(ang) * step / 2
        y += math.sin(ang) * step / 2
        if r.random() < 0.08 and steps > 2:
            crack(img, r, (x, y), steps // 2, step, colour)
        if not in_mask(x, y):
            break


def hanging_decal(front):
    """The mask hung on a wall: the painting with the holes black, on a nail with its strap hanging."""
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    shadow = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    sp = shadow.load()
    fp = front.load()
    for j in range(S):
        for i in range(S):
            x, y = 16 - (i + 0.5) / P, 16 - (j + 0.5) / P
            if in_mask(x, y) and i + 2 < S and j + 2 < S:
                sp[i + 2, j + 2] = (0, 0, 0, 110)
    img = Image.alpha_composite(img, shadow.filter(ImageFilter.GaussianBlur(1.0)))
    d = ImageDraw.Draw(img)
    # the strap, looped over a nail above the mask (behind it)
    d.line([(12, 26), (31, 3), (51, 26)], fill=(26, 24, 24, 255), width=2)
    ip = img.load()
    for j in range(S):
        for i in range(S):
            x, y = 16 - (i + 0.5) / P, 16 - (j + 0.5) / P
            if not in_mask(x, y):
                continue
            if eye_hole(x, y):
                ip[i, j] = (10, 10, 11, 255)
            elif fp[i, j][3] and not (i < 6 and j < 6) and not (i >= S - 6 and j < 6) and not (i < 6 and j >= S - 6) and not (i >= S - 6 and j >= S - 6):
                ip[i, j] = fp[i, j]
    d = ImageDraw.Draw(img)
    d.rectangle([30, 1, 33, 4], fill=(70, 66, 62, 255))
    d.point((31, 2), fill=(120, 116, 110, 255))
    return img


def mask_models():
    display = {
        # On your head: the eye holes right over a skin's eyes (row 4 of the face), its back just clear of
        # the hat layer, a little under the chin; the strap goes round the back of the head.
        # MaskLift (putting it on, seen by others) ends exactly here.
        'head': {'rotation': [0, 0, 0], 'translation': [0, -1.12, -7.3], 'scale': [1.22, 1.08, 1.22]},
        'gui': {'rotation': [0, 180, 0], 'scale': [0.95, 0.95, 0.95]},
        'ground': {'rotation': [0, 180, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
        'fixed': {'rotation': [0, 180, 0], 'scale': [0.95, 0.95, 0.95]},
        # Held by the strap side, its blank face outward (so when it's raised, others see the face coming up).
        'thirdperson_righthand': {'rotation': [0, 0, 0], 'translation': [0, 2, -1], 'scale': [0.55, 0.55, 0.55]},
        'thirdperson_lefthand': {'rotation': [0, 0, 0], 'translation': [0, 2, -1], 'scale': [0.55, 0.55, 0.55]},
    }
    # In your own hand (first person: no strap in your face): low at the side, its face toward you.
    # MaskView (putting it on) assumes exactly these numbers.
    held_display = {
        'firstperson_righthand': {'rotation': [-10, 160, 0], 'translation': [1.5, 1.0, -2.0], 'scale': [0.38, 0.38, 0.38]},
        'firstperson_lefthand': {'rotation': [-10, 200, 0], 'translation': [1.5, 1.0, -2.0], 'scale': [0.38, 0.38, 0.38]},
    }
    full, held = mask_elements(True), mask_elements(False)
    for name, tex in (('mask', 'mask'), ('mask_worn', 'mask_worn'), ('mask_marked', 'mask_marked')):
        textures = {'mask': f'faceless:item/{tex}', 'inside': 'faceless:item/mask_inside', 'particle': f'faceless:item/{tex}'}
        held_model = {'textures': textures, 'elements': held, 'display': held_display}
        m = {
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'faceless:item/{tex}'},
            'base': {'textures': textures, 'elements': full, 'display': display},
            'perspectives': {'firstperson_righthand': held_model, 'firstperson_lefthand': held_model},
        }
        if name == 'mask':
            # (the last matching override wins)
            m['overrides'] = [{'predicate': {'custom_model_data': 1}, 'model': 'faceless:item/mask_worn'},
                              {'predicate': {'custom_model_data': 2}, 'model': 'faceless:item/mask_marked'},
                              {'predicate': {'faceless:putting_on': 1}, 'model': 'faceless:item/mask_lifting'},
                              {'predicate': {'custom_model_data': 1, 'faceless:putting_on': 1},
                               'model': 'faceless:item/mask_worn_lifting'},
                              {'predicate': {'custom_model_data': 2, 'faceless:putting_on': 1},
                               'model': 'faceless:item/mask_marked_lifting'}]
        with open(os.path.join(MODELS, name + '.json'), 'w') as f:
            json.dump(m, f, indent=2)
        # Being put on: in third person the hand holds nothing (client/MaskLift draws the mask on its way to
        # the face); first person and the hotbar look as always.
        lifting = {
            'loader': 'neoforge:separate_transforms',
            'textures': {'particle': f'faceless:item/{tex}'},
            'base': {'textures': {'particle': f'faceless:item/{tex}'}, 'elements': []},
            'perspectives': {'firstperson_righthand': held_model, 'firstperson_lefthand': held_model,
                             'gui': {'textures': textures, 'elements': full, 'display': display}},
        }
        with open(os.path.join(MODELS, name + '_lifting.json'), 'w') as f:
            json.dump(lifting, f, indent=2)


# ============================================================================ the knife

# Built standing up (handle at the bottom, tip at the top, the flat of the blade facing north and
# south), then every piece is turned 45 degrees together, so it lies corner to corner like any
# blade. The cutting edge is on the +x side.
HANDLE = (0.4, 5.4)
SPINE = 7.2
BLADE_FROM, BLADE_TO, BELLY = 6.0, 15.9, 10.2


def edge_x(y):
    """Where the cutting edge is at height y: straight from the heel, then curving up to the point."""
    if y <= BELLY:
        return 10.0 - 0.03 * (y - BLADE_FROM)
    t = min(1.0, (y - BELLY) / (BLADE_TO - BELLY))
    top = 10.0 - 0.03 * (BELLY - BLADE_FROM)
    return 7.45 + (top - 7.45) * math.sqrt(max(0.0, 1 - t * t))


def spine_x(y):
    """The spine drops a little toward the point."""
    return SPINE + 0.25 * max(0.0, (y - 13.5) / (BLADE_TO - 13.5)) ** 2


# thin slices, so the curve of the edge is smooth (no saw teeth)
SLICE = 0.3
BLADE = []
_y = BLADE_FROM
while _y < BLADE_TO - 1e-6:
    _y1 = min(BLADE_TO, _y + SLICE)
    _mid = (_y + _y1) / 2
    BLADE.append((round(_y, 3), round(_y1, 3), round(edge_x(_mid), 3), round(spine_x(_mid), 3)))
    _y = _y1
KNIFE_PATCH = {
    'steel': (0.0, 0.0, 1.5, 1.5), 'edge': (14.5, 0.0, 16.0, 1.5),
    'wood': (0.0, 14.5, 1.5, 16.0), 'wood_end': (14.5, 14.5, 16.0, 16.0),
}


def side_uv(a, b):
    """The side painting is the knife standing up, seen from the south: u over x, v top-to-bottom over y."""
    return [round(a[0], 3), round(16 - b[1], 3), round(b[0], 3), round(16 - a[1], 3)]


def knife_elements():
    els = []
    rot = {'angle': -45, 'axis': 'z', 'origin': [8, 8, 8]}

    def el(name, a, b, top='steel', bottom='steel', west='steel', east='steel'):
        # Mirrored left-to-right (with its painting) so that, in the hand, the cutting edge faces down
        # and the straight spine up, the way you'd hold a knife.
        a, b = [round(16 - b[0], 3), a[1], a[2]], [round(16 - a[0], 3), b[1], b[2]]
        west, east = east, west
        uv = side_uv(a, b)
        mirrored = [uv[2], uv[1], uv[0], uv[3]]
        f = {
            'south': {'uv': uv, 'texture': '#knife'},
            'north': {'uv': mirrored, 'texture': '#knife'},
            'up': {'uv': list(KNIFE_PATCH[top]), 'texture': '#knife'},
            'down': {'uv': list(KNIFE_PATCH[bottom]), 'texture': '#knife'},
            'west': {'uv': list(KNIFE_PATCH[west]), 'texture': '#knife'},
            'east': {'uv': list(KNIFE_PATCH[east]), 'texture': '#knife'},
        }
        els.append({'name': name, 'from': a, 'to': b, 'rotation': rot, 'faces': f})

    # the handle: wood, a little fuller at the butt, three rivets through it
    el('butt', [6.9, 0.0, 7.3], [8.9, 0.6, 8.7], top='wood', bottom='wood_end', west='wood', east='wood')
    el('handle', [6.95, 0.6, 7.35], [8.65, HANDLE[1], 8.65], top='wood', bottom='wood', west='wood', east='wood')
    for k, ry in enumerate((1.3, 2.8, 4.3)):
        el(f'rivet{k}', [7.55, ry, 7.3], [8.05, ry + 0.5, 8.7])
    el('bolster', [6.85, HANDLE[1], 7.45], [8.75, 6.0, 8.55])
    for k, (y0, y1, ex, sx) in enumerate(BLADE):
        if ex - sx < 0.05:
            continue
        el(f'blade{k}', [sx, y0, 7.8], [ex, y1, 8.2], east='edge')
    return els


def in_blade(x, y):
    for (y0, y1, ex, sx) in BLADE:
        if y0 <= y < y1:
            return sx <= x <= ex, (x - sx) / max(0.01, ex - sx)
    return False, 0


def paint_knife(seed=3):
    r = random.Random(seed)
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = img.load()
    for j in range(S):
        for i in range(S):
            x = (i + 0.5) / P
            y = 16 - (j + 0.5) / P
            inside, t = in_blade(x, y)
            if inside:
                # steel: darker along the spine, brighter toward the edge, with a bright bevel at the edge
                v = 118 + 60 * t + r.uniform(-6, 6)
                streak = 6 * math.sin(y * 7.0 + r.uniform(-0.2, 0.2))   # brushed along the length
                v += streak * 0.5
                if t > 0.82:
                    v = 205 + r.uniform(-8, 8)          # the honed edge
                if t < 0.08:
                    v = 92                               # the spine
                px[i, j] = (clamp(v * 0.97), clamp(v * 0.99), clamp(v * 1.03), 255)
            elif 6.85 <= x <= 8.75 and HANDLE[1] <= y < 6.0:
                v = 150 + r.uniform(-10, 10) + (20 if (j % 3 == 0) else 0)
                px[i, j] = (clamp(v), clamp(v), clamp(v * 1.04), 255)   # bolster
            elif (6.95 <= x <= 8.65 and 0.6 <= y < HANDLE[1]) or (6.9 <= x <= 8.9 and 0.0 <= y < 0.6):
                # dark walnut: grain running along the handle, worn paler where the hand holds it
                grain = math.sin(x * 9.0 + math.sin(y * 1.7) * 1.5)
                v = 0.82 + 0.10 * grain + r.uniform(-0.05, 0.05)
                if 1.6 < y < 4.6 and 7.3 < x < 8.3:
                    v += 0.10
                px[i, j] = (clamp(78 * v), clamp(50 * v), clamp(34 * v), 255)
    d = ImageDraw.Draw(img)
    # rivets
    for ry in (1.3, 2.8, 4.3):
        cx, cy = 7.8 * P, (16 - ry - 0.25) * P
        d.ellipse([cx - 1.2, cy - 1.2, cx + 1.2, cy + 1.2], fill=(186, 176, 150, 255))
        d.point((cx - 0.5, cy - 0.5), fill=(232, 226, 205, 255))
    # chips in the edge: little dark notches
    for _ in range(5):
        y = r.uniform(7.0, 13.5)
        inside, t = in_blade(9.0, y)
        for (y0, y1, ex, sx) in BLADE:
            if y0 <= y < y1:
                X, Y = int((ex - 0.15) * P), int((16 - y) * P)
                for dy in range(r.randint(1, 2)):
                    if 0 <= Y + dy < S:
                        px[min(S - 1, X), Y + dy] = (64, 66, 70, 255)
                        px[min(S - 1, X - 1), Y + dy] = (96, 98, 102, 255)
    # a little rust by the bolster and along the spine (dull orange-brown, not red)
    for _ in range(10):
        x = r.uniform(SPINE, 8.2)
        y = r.uniform(6.0, 8.2) if r.random() < 0.7 else r.uniform(6, 13)
        inside, t = in_blade(x, y)
        if inside and t < 0.5:
            X, Y = int(x * P), int((16 - y) * P)
            px[X, Y] = (140, 98, 58, 255) if r.random() < 0.6 else (118, 84, 54, 255)
    # dried blood along the lower part of the edge, and a smear toward the tip
    for _ in range(28):
        y = r.uniform(9.0, 12.8)
        for (y0, y1, ex, sx) in BLADE:
            if y0 <= y < y1:
                x = ex - abs(r.gauss(0, 0.35)) - 0.1
                inside, t = in_blade(x, y)
                if inside:
                    X, Y = int(x * P), int((16 - y) * P)
                    px[X, Y] = (86, 14, 12, 255) if r.random() < 0.7 else (62, 10, 9, 255)
    # mirrored, like the model (the edge faces down in the hand)
    img = img.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    px = img.load()

    # patches for the thin faces
    def patch(name, fn):
        u0, v0, u1, v1 = KNIFE_PATCH[name]
        for jj in range(int(v0 * P), int(v1 * P)):
            for ii in range(int(u0 * P), int(u1 * P)):
                px[ii, jj] = fn()
    patch('steel', lambda: (clamp(132 + r.uniform(-8, 8)), clamp(136 + r.uniform(-8, 8)), clamp(142 + r.uniform(-8, 8)), 255))
    patch('edge', lambda: (clamp(214 + r.uniform(-8, 8)), clamp(216 + r.uniform(-8, 8)), clamp(220 + r.uniform(-8, 8)), 255))
    patch('wood', lambda: (clamp(70 * r.uniform(0.85, 1.1)), clamp(45 * r.uniform(0.85, 1.1)), clamp(30 * r.uniform(0.85, 1.1)), 255))
    patch('wood_end', lambda: (clamp(52 * r.uniform(0.9, 1.1)), clamp(34 * r.uniform(0.9, 1.1)), clamp(24 * r.uniform(0.9, 1.1)), 255))
    return img


def knife_model():
    m = {
        'textures': {'knife': 'faceless:item/knife', 'particle': 'faceless:item/knife'},
        'elements': knife_elements(),
        # The same hand positions as a vanilla blade (minecraft:item/handheld).
        'display': {
            'thirdperson_righthand': {'rotation': [0, -90, 55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
            'thirdperson_lefthand': {'rotation': [0, 90, -55], 'translation': [0, 4.0, 0.5], 'scale': [0.85, 0.85, 0.85]},
            'firstperson_righthand': {'rotation': [0, -90, 25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
            'firstperson_lefthand': {'rotation': [0, 90, -25], 'translation': [1.13, 3.2, 1.13], 'scale': [0.68, 0.68, 0.68]},
            'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5, 0.5, 0.5]},
            'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 7], 'scale': [1, 1, 1]},
            # (turned half round the blade, so the icon still shows the edge down, as before the mirroring)
            'fixed': {'rotation': [0, 0, 90], 'scale': [1, 1, 1]},
            'gui': {'rotation': [0, 180, 90], 'scale': [1, 1, 1]},
        },
    }
    with open(os.path.join(MODELS, 'knife.json'), 'w') as f:
        json.dump(m, f, indent=2)


def main():
    base = paint_mask(0)
    base.save(os.path.join(TEX, 'item', 'mask.png'))
    paint_mask(1).save(os.path.join(TEX, 'item', 'mask_worn.png'))
    paint_mask(2).save(os.path.join(TEX, 'item', 'mask_marked.png'))
    hanging_decal(base).save(os.path.join(TEX, 'block', 'mask_hanging.png'))
    paint_inside().save(os.path.join(TEX, 'item', 'mask_inside.png'))
    mask_models()
    paint_knife().save(os.path.join(TEX, 'item', 'knife.png'))
    knife_model()
    old = os.path.join(TEX, 'item', 'mask_back.png')
    if os.path.exists(old):
        os.remove(old)   # the inside is part of the mask texture now
    print('mask (3 looks), hanging mask, knife')


if __name__ == '__main__':
    main()
