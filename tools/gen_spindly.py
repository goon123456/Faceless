"""Makes his spindly tree's blocks: pale, bone-white wood. A slim trunk, branches and thin twigs that join up with each
other (and the trunk) on any side, so a branch can wander out and up like a crooked finger. No leaves.

Textures, block and item models, block states, loot tables (branches and twigs drop sticks), tags and names.

Run from the repository root:  python3 tools/gen_spindly.py
"""
import json
import math
import os
import random

from PIL import Image

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources')
ASSETS = os.path.join(ROOT, 'assets', 'faceless')
DATA = os.path.join(ROOT, 'data')
S = 32
R = random.Random(1311)

BONE = (214, 208, 194)
GREY = (150, 146, 138)
DARK = (82, 78, 72)


def clamp(v):
    return max(0, min(255, int(v)))


def shade(c, d):
    return (clamp(c[0] + d), clamp(c[1] + d), clamp(c[2] + d), 255)


def bark(streaks=7, knots=2):
    """Bleached bark: off-white with grey splits running along the grain, a few dark knots."""
    img = Image.new('RGBA', (S, S))
    px = img.load()
    for y in range(S):
        for x in range(S):
            px[x, y] = shade(BONE, R.randint(-7, 5) + int(4 * math.sin(x * 0.9)))
    for _ in range(streaks):
        x = R.randrange(S)
        y0, length = R.randrange(S), R.randint(8, 26)
        for i in range(length):
            y = (y0 + i) % S
            px[x, y] = shade(GREY, R.randint(-8, 6))
            if R.random() < 0.15:
                x = (x + R.choice((-1, 1))) % S
    for _ in range(knots):
        cx, cy = R.randrange(4, S - 4), R.randrange(4, S - 4)
        for dx in range(-2, 3):
            for dy in range(-3, 4):
                d = math.hypot(dx, dy * 0.7)
                if d <= 2.2:
                    px[(cx + dx) % S, (cy + dy) % S] = shade(DARK if d < 1.2 else GREY, R.randint(-6, 6))
    for _ in range(20):  # a grey bloom here and there
        x, y = R.randrange(S), R.randrange(S)
        px[x, y] = shade((176, 178, 168), R.randint(-6, 6))
    return img


def end_grain():
    """The cut end: pale rings round a darker heart, cracked."""
    img = Image.new('RGBA', (S, S))
    px = img.load()
    c = (S - 1) / 2
    for y in range(S):
        for x in range(S):
            r = math.hypot(x - c, y - c)
            ring = int(r * 0.8) % 2 == 0
            base = (196, 188, 170) if ring else (182, 174, 156)
            if r < 3:
                base = (150, 140, 122)
            px[x, y] = shade(base, R.randint(-5, 5))
    x, y = int(c), int(c)
    for _ in range(12):
        px[x, y] = shade(DARK, 0)
        x += R.choice((0, 1))
        y += 1 if y < S - 1 else 0
    return img


def save_tex(img, name):
    path = os.path.join(ASSETS, 'textures', 'block', name + '.png')
    img.save(path)


def write(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w') as f:
        json.dump(obj, f, indent=2)
        f.write('\n')


def faces(tex, w, h, d, skip=()):
    """Faces for a box w x h x d (model units), texels to scale."""
    out = {}
    for f in ('north', 'south', 'east', 'west', 'up', 'down'):
        if f in skip:
            continue
        if f in ('up', 'down'):
            uv = [0, 0, w, d]
        elif f in ('north', 'south'):
            uv = [0, 0, w, h]
        else:
            uv = [0, 0, d, h]
        out[f] = {'uv': uv, 'texture': '#' + (tex if isinstance(tex, str) else tex[f])}
    return out


def main():
    save_tex(bark(), 'spindly_bark')
    save_tex(bark(streaks=4, knots=1), 'spindly_twig')
    save_tex(end_grain(), 'spindly_end')
    block_models = os.path.join(ASSETS, 'models', 'block')
    textures = {'bark': 'faceless:block/spindly_bark', 'end': 'faceless:block/spindly_end', 'particle': 'faceless:block/spindly_bark'}
    # the trunk: slim (12 of 16 wide), end grain top and bottom
    write(os.path.join(block_models, 'spindly_trunk.json'), {
        'textures': textures,
        'elements': [{'from': [2, 0, 2], 'to': [14, 16, 14],
                      'faces': {'north': {'uv': [2, 0, 14, 16], 'texture': '#bark'}, 'south': {'uv': [2, 0, 14, 16], 'texture': '#bark'},
                                'east': {'uv': [2, 0, 14, 16], 'texture': '#bark'}, 'west': {'uv': [2, 0, 14, 16], 'texture': '#bark'},
                                'up': {'uv': [2, 2, 14, 14], 'texture': '#end', 'cullface': 'up'},
                                'down': {'uv': [2, 2, 14, 14], 'texture': '#end', 'cullface': 'down'}}}]})
    write(os.path.join(ASSETS, 'blockstates', 'spindly_trunk.json'), {'variants': {
        'axis=y': {'model': 'faceless:block/spindly_trunk'},
        'axis=z': {'model': 'faceless:block/spindly_trunk', 'x': 90},
        'axis=x': {'model': 'faceless:block/spindly_trunk', 'x': 90, 'y': 90}}})
    write(os.path.join(ASSETS, 'models', 'item', 'spindly_trunk.json'), {'parent': 'faceless:block/spindly_trunk'})
    # branches and twigs: a knot in the middle and an arm to each side it joins. The arm runs to the edge of its block,
    # and then a little past it, a hair thinner, into whatever it joins: so it meets the slim trunk, and where two arms
    # meet (each reaching into the other's block) no two faces ever lie in the same place and flicker
    for name, half, tex in (('spindly_branch', 2.0, 'spindly_bark'), ('spindly_twig', 1.0, 'spindly_twig')):
        t = {'bark': 'faceless:block/' + tex, 'particle': 'faceless:block/' + tex}
        lo, hi = 8 - half, 8 + half
        write(os.path.join(block_models, name + '_core.json'), {
            'textures': t, 'elements': [{'from': [lo, lo, lo], 'to': [hi, hi, hi], 'faces': faces('bark', 2 * half, 2 * half, 2 * half)}]})
        e = 0.05
        write(os.path.join(block_models, name + '_arm.json'), {
            'textures': t, 'elements': [
                {'from': [lo + e, lo + e, 0], 'to': [hi - e, hi - e, lo],
                 'faces': faces('bark', 2 * half - 2 * e, 2 * half - 2 * e, lo, skip=('north', 'south'))},
                {'from': [lo + 2 * e, lo + 2 * e, -2], 'to': [hi - 2 * e, hi - 2 * e, 0],
                 'faces': faces('bark', 2 * half - 4 * e, 2 * half - 4 * e, 2, skip=('south',))}]})
        # where it grows out of something thicker (a branch from the trunk, a twig from a branch) its arm flares,
        # wider and wider in short steps to where it goes in, the way wood grows out of wood: no sudden step
        # (a smooth curve in one-sixteenth steps: widest where it goes in, easing down to the branch's own width)
        wide, until = (4.5, 6) if half > 1.5 else (1.85, 6)
        flare = []
        for z in range(-2, until):
            k = (until - (z + 0.5)) / (until + 2)
            flare.append((round(half + 0.08 + (wide - half - 0.08) * k * k, 3), z, z + 1))
        els = []
        for k, (h, z0, z1) in enumerate(flare):
            z1 = min(z1, lo)
            if z1 <= z0:
                continue
            els.append({'from': [8 - h, 8 - h, z0], 'to': [8 + h, 8 + h, z1],
                        'faces': faces('bark', 2 * h, 2 * h, z1 - z0, skip=('north',) if k == 0 else ())})
        if flare[-1][2] < lo:
            els.append({'from': [lo + e, lo + e, flare[-1][2]], 'to': [hi - e, hi - e, lo],
                        'faces': faces('bark', 2 * half - 2 * e, 2 * half - 2 * e, lo - flare[-1][2], skip=('north', 'south'))})
        write(os.path.join(block_models, name + '_root.json'), {'textures': t, 'elements': els})
        sides = ('north', 'east', 'south', 'west', 'up', 'down')
        parts = [{'apply': {'model': 'faceless:block/%s_core' % name}}]
        for d, rot in (('north', {}), ('east', {'y': 90}), ('south', {'y': 180}), ('west', {'y': 270}), ('up', {'x': 270}), ('down', {'x': 90})):
            others = '|'.join(['none'] + [o for o in sides if o != d])
            parts.append({'when': {d: 'true', 'root': others}, 'apply': dict({'model': 'faceless:block/%s_arm' % name}, **rot)})
            parts.append({'when': {d: 'true', 'root': d}, 'apply': dict({'model': 'faceless:block/%s_root' % name, 'uvlock': False}, **rot)})
        write(os.path.join(ASSETS, 'blockstates', name + '.json'), {'multipart': parts})
        # in the inventory: a little crooked stick of it
        write(os.path.join(ASSETS, 'models', 'item', name + '.json'), {
            'parent': 'minecraft:block/block', 'textures': t,
            'elements': [{'from': [lo, 0, lo], 'to': [hi, 16, hi], 'faces': faces('bark', 2 * half, 16, 2 * half)},
                         {'from': [hi, 9, lo + 0.05], 'to': [15, 9 + 2 * half - 0.1, hi - 0.05], 'faces': faces('bark', 15 - hi, 2 * half, 2 * half)}],
            'display': {'gui': {'rotation': [30, 225, 0], 'scale': [0.625, 0.625, 0.625]},
                        'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
                        'firstperson_righthand': {'rotation': [0, 45, 0], 'scale': [0.4, 0.4, 0.4]},
                        'ground': {'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]}}})

    # what they drop: the trunk itself; branches a stick or two; twigs sometimes a stick
    def table(entries):
        return {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'bonus_rolls': 0, 'entries': entries,
                                                       'conditions': [{'condition': 'minecraft:survives_explosion'}]}]}
    loot = os.path.join(DATA, 'faceless', 'loot_table', 'blocks')
    write(os.path.join(loot, 'spindly_trunk.json'), table([{'type': 'minecraft:item', 'name': 'faceless:spindly_trunk'}]))
    write(os.path.join(loot, 'spindly_branch.json'), table([{'type': 'minecraft:item', 'name': 'minecraft:stick', 'functions': [
        {'function': 'minecraft:set_count', 'count': {'type': 'minecraft:uniform', 'min': 1, 'max': 2}}]}]))
    write(os.path.join(loot, 'spindly_twig.json'), {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'bonus_rolls': 0, 'entries': [
        {'type': 'minecraft:item', 'name': 'minecraft:stick'}], 'conditions': [{'condition': 'minecraft:survives_explosion'},
                                                                              {'condition': 'minecraft:random_chance', 'chance': 0.5}]}]})

    def add_tag(path, values):
        obj = json.load(open(path)) if os.path.exists(path) else {'replace': False, 'values': []}
        for v in values:
            if v not in obj['values']:
                obj['values'].append(v)
        write(path, obj)
    add_tag(os.path.join(DATA, 'minecraft', 'tags', 'block', 'mineable', 'axe.json'),
            ['faceless:spindly_trunk', 'faceless:spindly_branch', 'faceless:spindly_twig'])
    add_tag(os.path.join(DATA, 'minecraft', 'tags', 'block', 'logs.json'), ['faceless:spindly_trunk'])
    add_tag(os.path.join(DATA, 'minecraft', 'tags', 'item', 'logs.json'), ['faceless:spindly_trunk'])

    lang_path = os.path.join(ASSETS, 'lang', 'en_us.json')
    lang = json.load(open(lang_path))
    lang.update({'block.faceless.spindly_trunk': 'Spindly Trunk', 'block.faceless.spindly_branch': 'Spindly Branch',
                 'block.faceless.spindly_twig': 'Spindly Twig'})
    with open(lang_path, 'w') as f:
        json.dump(lang, f, indent=2, ensure_ascii=False)
        f.write('\n')
    print('spindly: textures, models, states, loot, tags, names')


if __name__ == '__main__':
    main()
