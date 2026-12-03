"""
Remodels the mod's items and blocks as real 3D shapes (python3 tools/gen_models.py).

Each model is a list of boxes. Every face of every box gets its own patch of a texture painted here: a material (a
base colour, grain, worn edges) and, where it matters, detail drawn on (a speaker grille, a label, page edges). The
patches are packed into one texture per model at twice the game's usual density, so small things stay crisp. Items
keep their flat picture in the inventory and become the 3D model in the hand, on the ground and in frames.
"""
import json, math, os, random
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'faceless')
D = 2  # texture pixels per model unit

def rgb(h):
    h = h.lstrip('#'); return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))

def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))

class Mat:
    def __init__(self, base, noise=10, edge=0.18, alpha=255, grain=None, speck=0.0, speck_col=None):
        self.base = rgb(base); self.noise = noise; self.edge = edge; self.alpha = alpha
        self.grain = grain; self.speck = speck; self.speck_col = rgb(speck_col) if speck_col else None

    def paint(self, img, x0, y0, w, h, rnd):
        px = img.load()
        for y in range(h):
            for x in range(w):
                c = self.base
                n = rnd.randint(-self.noise, self.noise)
                if self.grain == 'v': n += int(6 * math.sin((x + rnd.random() * 0.6) * 1.9))
                if self.grain == 'h': n += int(6 * math.sin((y + rnd.random() * 0.6) * 1.9))
                c = tuple(max(0, min(255, v + n)) for v in c)
                # worn, darker edges
                e = min(x, y, w - 1 - x, h - 1 - y)
                if e == 0 and w > 2 and h > 2: c = mix(c, (0, 0, 0), self.edge)
                if self.speck and rnd.random() < self.speck: c = self.speck_col
                px[x0 + x, y0 + y] = c + (self.alpha,)

MATS = {
    'plastic_dark': Mat('#2a2c2e', 6, 0.35), 'plastic_mid': Mat('#3d4044', 6, 0.3), 'rubber': Mat('#161616', 4, 0.2),
    'metal': Mat('#9aa0a6', 10, 0.3), 'metal_dark': Mat('#5b6066', 9, 0.3), 'brass': Mat('#b8913a', 12, 0.3),
    'steel_rust': Mat('#7d7a76', 12, 0.25, speck=0.12, speck_col='#7a3f1e'), 'red_plastic': Mat('#b3261e', 8, 0.25),
    'paper_label': Mat('#e9e2cf', 6, 0.1), 'leather': Mat('#5a3a22', 10, 0.35), 'pages': Mat('#e7dcc0', 5, 0.05, grain='h'),
    'cork': Mat('#a27b4f', 14, 0.2, speck=0.15, speck_col='#7a5634'), 'glass': Mat('#c8dccc', 6, 0.25, alpha=110),
    'blood': Mat('#5e0a0a', 8, 0.2, alpha=235), 'ink': Mat('#0d0b10', 4, 0.2, alpha=235), 'carton': Mat('#2f5f9e', 8, 0.25),
    'white': Mat('#e8e8e2', 5, 0.12), 'charcoal': Mat('#1b1b1d', 10, 0.1, speck=0.1, speck_col='#3a3a3e'),
    'incense': Mat('#7a4e33', 10, 0.1), 'incense_tip': Mat('#3a2b22', 8, 0.1), 'thread': Mat('#9c1f1f', 8, 0.2),
    'ash': Mat('#9e9a94', 10, 0.1), 'ember': Mat('#ff7a2a', 20, 0.0), 'screen': Mat('#6f8a64', 6, 0.3), 'wood': Mat('#6e4a2c', 10, 0.25, grain='v'),
    'wood_dark': Mat('#4a3020', 9, 0.25, grain='v'), 'cloth_red': Mat('#8f1d1d', 9, 0.2), 'grille': Mat('#2a2c2e', 6, 0.35),
    'bone': Mat('#d9d0bb', 8, 0.2), 'clay': Mat('#8a4b32', 10, 0.25), 'twine': Mat('#b59a6a', 10, 0.2), 'stick': Mat('#6b4c30', 12, 0.25, grain='v'),
}

# drawn-on detail: fn(draw, x0, y0, w, h)
def grille(d, x, y, w, h):
    for yy in range(y + 2, y + h - 1, 3): d.line([(x + 2, yy), (x + w - 3, yy)], fill=(12, 12, 12, 255))
def screen_px(d, x, y, w, h):
    d.rectangle([x + 1, y + 1, x + w - 2, y + h - 2], fill=(110, 140, 100, 255)); d.line([(x + 2, y + 2), (x + w // 2, y + 2)], fill=(60, 80, 55, 255))
def label_band(col):
    def f(d, x, y, w, h):
        d.rectangle([x, y + h // 4, x + w - 1, y + 3 * h // 4], fill=rgb(col) + (255,))
    return f
def battery_label(d, x, y, w, h):
    d.rectangle([x, y, x + w - 1, y + h - 1], fill=(28, 28, 28, 255)); d.rectangle([x, y, x + w - 1, y + h // 3], fill=(214, 170, 40, 255))
    d.text((x + w // 2 - 2, y + h // 2 - 2), '+', fill=(214, 170, 40, 255))
def flare_label(d, x, y, w, h):
    d.rectangle([x, y + h // 3, x + w - 1, y + h // 3 + 3], fill=(235, 230, 220, 255)); d.line([(x, y + h // 3 + 5), (x + w - 1, y + h // 3 + 5)], fill=(235, 230, 220, 255))
def strap(d, x, y, w, h):
    d.rectangle([x + w * 2 // 3, y, x + w * 2 // 3 + 2, y + h - 1], fill=(40, 26, 15, 255))
def cover(d, x, y, w, h):
    d.rectangle([x + 2, y + 2, x + w - 3, y + h - 3], outline=(80, 56, 34, 255)); strap(d, x, y, w, h)
def salt_label(d, x, y, w, h):
    d.rectangle([x, y + h // 3, x + w - 1, y + 2 * h // 3], fill=(232, 232, 226, 255)); d.text((x + 1, y + h // 3), 'SALT', fill=(47, 95, 158, 255))
def blood_label(d, x, y, w, h):
    d.rectangle([x + 1, y + h // 3, x + w - 2, y + 2 * h // 3], fill=(200, 188, 160, 255)); d.line([(x + 2, y + h // 2), (x + w - 3, y + h // 2)], fill=(90, 20, 20, 255))
def ptt(d, x, y, w, h):
    d.rectangle([x, y + h // 3, x + w - 1, y + h // 3 + 5], fill=(170, 90, 30, 255))
def buttons(d, x, y, w, h):
    for i in range(3): d.rectangle([x + 2 + i * 3, y + h - 5, x + 3 + i * 3, y + h - 4], fill=(90, 92, 96, 255))

class Model:
    def __init__(self, name):
        self.name = name; self.boxes = []

    def box(self, a, b, mat, rot=None, decals=None, faces=None, name=None):
        """a, b: corners (model units 0..16); rot: (axis, angle, origin); decals: {face: fn}; faces: which faces to draw"""
        self.boxes.append(dict(a=a, b=b, mat=mat, rot=rot, decals=decals or {}, faces=faces, name=name)); return self

    def build(self, kind, display=None, render_type=None, extra_tex=None):
        rnd = random.Random(self.name)
        # every face's size, in texture pixels
        patches = []
        for i, bx in enumerate(self.boxes):
            (x0, y0, z0), (x1, y1, z1) = bx['a'], bx['b']
            dims = {'north': (x1 - x0, y1 - y0), 'south': (x1 - x0, y1 - y0), 'east': (z1 - z0, y1 - y0), 'west': (z1 - z0, y1 - y0),
                    'up': (x1 - x0, z1 - z0), 'down': (x1 - x0, z1 - z0)}
            for f, (w, h) in dims.items():
                if bx['faces'] and f not in bx['faces']: continue
                patches.append((i, f, max(1, round(w * D)), max(1, round(h * D))))
        # shelf-pack them
        size = 32
        while True:
            x = y = row = 0; place = {}; ok = True
            for i, f, w, h in sorted(patches, key=lambda p: -p[3]):
                if x + w > size: x = 0; y += row; row = 0
                if y + h > size or w > size: ok = False; break
                place[(i, f)] = (x, y, w, h); x += w; row = max(row, h)
            if ok: break
            size *= 2
        img = Image.new('RGBA', (size, size), (0, 0, 0, 0)); dr = ImageDraw.Draw(img)
        elements = []
        for i, bx in enumerate(self.boxes):
            faces = {}
            for f in ['north', 'south', 'east', 'west', 'up', 'down']:
                if (i, f) not in place: continue
                px, py, w, h = place[(i, f)]
                MATS[bx['mat']].paint(img, px, py, w, h, rnd)
                if f in bx['decals']: bx['decals'][f](dr, px, py, w, h)
                if '*' in bx['decals'] and f in ('north', 'south', 'east', 'west'): bx['decals']['*'](dr, px, py, w, h)
                s = 16 / size
                faces[f] = {'uv': [round(px * s, 4), round(py * s, 4), round((px + w) * s, 4), round((py + h) * s, 4)], 'texture': '#t'}
            el = {'from': list(bx['a']), 'to': list(bx['b']), 'faces': faces}
            if bx['rot']:
                ax, ang, org = bx['rot']; el['rotation'] = {'axis': ax, 'angle': ang, 'origin': list(org)}
            if bx['name']: el['name'] = bx['name']
            elements.append(el)
        folder = 'item' if kind == 'item' else 'block'
        tex_rel = 'faceless:%s/model_%s' % (folder, self.name)
        img.save(os.path.join(ROOT, 'textures', folder, 'model_%s.png' % self.name))
        model = {'textures': {'t': tex_rel, 'particle': tex_rel}, 'elements': elements}
        if display: model['display'] = display
        if render_type: model['render_type'] = render_type
        path = os.path.join(ROOT, 'models', folder, '%s_3d.json' % self.name if kind == 'item' else '%s.json' % self.name)
        json.dump(model, open(path, 'w'), indent=1)
        return path

def held(scale=0.6, ty=3, tp_rot=(0, 90, 0), fp_scale=0.6):
    """the usual way of holding a small thing"""
    return {
        'thirdperson_righthand': {'rotation': list(tp_rot), 'translation': [0, ty, 1], 'scale': [scale] * 3},
        'thirdperson_lefthand': {'rotation': list(tp_rot), 'translation': [0, ty, 1], 'scale': [scale] * 3},
        'firstperson_righthand': {'rotation': [0, -20, 8], 'translation': [1.5, 3.2, 0], 'scale': [fp_scale] * 3},
        'firstperson_lefthand': {'rotation': [0, -20, 8], 'translation': [1.5, 3.2, 0], 'scale': [fp_scale] * 3},
        'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.5] * 3},
        'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.85] * 3},
        'head': {'rotation': [0, 0, 0], 'translation': [0, 6, 0], 'scale': [0.8] * 3},
        'gui': {'rotation': [25, 45, 0], 'translation': [0, 0, 0], 'scale': [0.8] * 3}}

def item(name, icon_tex=None):
    """the item's own model: its flat picture in the inventory, the 3D one everywhere else"""
    icon = 'faceless:item/%s_icon' % name
    json.dump({'parent': 'minecraft:item/generated', 'textures': {'layer0': icon_tex or 'faceless:item/%s' % name}},
              open(os.path.join(ROOT, 'models', 'item', '%s_icon.json' % name), 'w'), indent=1)
    path = os.path.join(ROOT, 'models', 'item', '%s.json' % name)
    old = json.load(open(path))
    m = {'loader': 'neoforge:separate_transforms', 'gui_light': 'front', 'base': {'parent': 'faceless:item/%s_3d' % name},
         'perspectives': {'gui': {'parent': icon}}}
    if 'overrides' in old: m['overrides'] = old['overrides']
    json.dump(m, open(path, 'w'), indent=1)

# ================================================================ batch: things you carry
def walkie():
    m = Model('walkie_talkie')
    m.box((6, 1, 7), (10, 10, 9.5), 'plastic_dark', decals={'north': grille, 'east': ptt}, name='body')
    m.box((6.3, 6.6, 6.7), (9.7, 9.3, 7), 'grille', decals={'north': grille}, name='speaker')
    m.box((6.6, 3.6, 6.8), (9.4, 5.6, 7), 'screen', decals={'north': screen_px}, name='screen')
    m.box((6.4, 1.6, 6.8), (9.6, 3.2, 7), 'plastic_mid', decals={'north': buttons}, name='keys')
    m.box((6.6, 10, 7.6), (7.6, 15, 8.6), 'rubber', name='antenna')
    m.box((6.5, 14.6, 7.5), (7.7, 15.4, 8.7), 'rubber', name='antenna tip')
    m.box((8.4, 10, 7.8), (9.4, 11.2, 8.8), 'metal_dark', name='knob')
    m.box((7, 3, 9.5), (9, 8, 10.2), 'plastic_mid', name='belt clip')
    m.build('item', held(0.62, 2.5))
    item('walkie_talkie')

def battery():
    m = Model('battery')
    m.box((6, 2, 6), (10, 10, 10), 'plastic_dark', decals={'*': battery_label}, name='cell')
    m.box((6, 2, 6), (10, 10, 10), 'plastic_dark', rot=('y', 45, (8, 8, 8)), decals={'*': battery_label}, name='cell (round)')
    m.box((7.2, 10, 7.2), (8.8, 10.8, 8.8), 'metal', name='terminal')
    m.box((6.4, 1.6, 6.4), (9.6, 2, 9.6), 'metal_dark', name='base')
    m.build('item', held(0.5, 2))
    item('battery')

def flare():
    m = Model('flare')
    m.box((7, 0, 7), (9, 11, 9), 'red_plastic', decals={'*': flare_label}, name='tube')
    m.box((7, 0, 7), (9, 11, 9), 'red_plastic', rot=('y', 45, (8, 8, 8)), decals={'*': flare_label}, name='tube (round)')
    m.box((6.7, 11, 6.7), (9.3, 13.5, 9.3), 'plastic_dark', name='cap')
    m.box((7.4, 13.5, 7.4), (8.6, 14, 8.6), 'brass', name='striker')
    m.box((7.3, -0.4, 7.3), (8.7, 0, 8.7), 'plastic_dark', name='foot')
    m.build('item', held(0.6, 2))
    item('flare')

def journal():
    m = Model('journal')
    m.box((4, 2, 7.2), (12, 13, 7.8), 'leather', decals={'north': cover}, name='front cover')
    m.box((4, 2, 9.4), (12, 13, 10), 'leather', name='back cover')
    m.box((4, 2, 7.8), (4.6, 13, 9.4), 'leather', name='spine')
    m.box((4.6, 2.4, 7.8), (11.6, 12.6, 9.4), 'pages', name='pages')
    m.box((9.5, 2, 7), (10.4, 13, 10.2), 'wood_dark', faces=['north', 'south', 'up', 'down', 'east', 'west'], name='strap')
    m.box((7, 0.2, 8.4), (7.6, 2.4, 8.6), 'cloth_red', name='ribbon')
    m.build('item', held(0.6, 2))
    item('journal')

def bottle(name, fill):
    m = Model(name)
    m.box((6, 1, 6), (10, 8, 10), 'glass', decals={'north': blood_label} if fill == 'blood' else {}, name='glass')
    m.box((6.5, 1.3, 6.5), (9.5, 6.5 if fill == 'blood' else 7, 9.5), fill, name='inside')
    m.box((7, 8, 7), (9, 10.5, 9), 'glass', name='neck')
    m.box((7.3, 8, 7.3), (8.7, 9.6, 8.7), fill, name='neck inside')
    m.box((6.8, 10.5, 6.8), (9.2, 12, 9.2), 'cork', name='cork')
    m.build('item', held(0.6, 2), render_type='minecraft:translucent')
    item(name)

def salt():
    m = Model('salt')
    m.box((5.5, 1, 5.5), (10.5, 10, 10.5), 'carton', decals={'*': salt_label}, name='carton')
    m.box((5.5, 1, 5.5), (10.5, 10, 10.5), 'carton', rot=('y', 45, (8, 8, 8)), decals={'*': salt_label}, name='carton (round)')
    m.box((5.5, 10, 5.5), (10.5, 10.6, 10.5), 'white', name='lid')
    m.box((9, 10.6, 7.4), (10.6, 11.2, 8.6), 'metal', name='spout')
    m.build('item', held(0.55, 2))
    item('salt')

def incense():
    m = Model('incense')
    for i, (dx, ang) in enumerate([(-1.2, -22.5), (-0.4, 0), (0.4, 0), (1.2, 22.5), (0, 0)]):
        x = 7.7 + dx
        m.box((x, 1, 7.7), (x + 0.6, 13, 8.3), 'incense', rot=('z', ang, (8, 4, 8)) if ang else None, name='stick %d' % i)
        m.box((x - 0.05, 13, 7.65), (x + 0.65, 14, 8.35), 'incense_tip', rot=('z', ang, (8, 4, 8)) if ang else None, name='tip %d' % i)
    m.box((6.6, 3.5, 6.6), (9.4, 4.6, 9.4), 'thread', name='tie')
    m.build('item', held(0.6, 2))
    item('incense')

def charcoal():
    m = Model('marking_charcoal')
    m.box((7, 0, 7.2), (9, 9, 8.8), 'charcoal', name='stick')
    m.box((7.3, 9, 7.4), (8.7, 11, 8.6), 'charcoal', rot=('z', 22.5, (8, 9, 8)), name='worn end')
    m.box((6.8, 3, 7), (9.2, 6, 9), 'paper_label', name='paper wrap')
    m.build('item', held(0.6, 2))
    item('marking_charcoal')

def meat_hook():
    m = Model('meat_hook')
    m.box((7.3, 13, 7.3), (8.7, 14.4, 8.7), 'steel_rust', name='eye top')
    m.box((6.6, 11.6, 7.5), (7.4, 13.8, 8.5), 'steel_rust', name='eye left')
    m.box((8.6, 11.6, 7.5), (9.4, 13.8, 8.5), 'steel_rust', name='eye right')
    m.box((7.5, 5, 7.5), (8.5, 11.8, 8.5), 'steel_rust', name='shank')
    m.box((7.5, 2.5, 7.5), (8.5, 5.5, 8.5), 'steel_rust', rot=('z', 45, (8, 5, 8)), name='bend')
    m.box((7.6, 1.5, 7.5), (10.4, 2.5, 8.5), 'steel_rust', name='bottom')
    m.box((10.2, 1.6, 7.55), (11, 5.5, 8.45), 'steel_rust', name='point')
    m.box((10.35, 5.3, 7.65), (10.85, 6.6, 8.35), 'metal', name='tip')
    m.build('item', held(0.7, 2))
    item('meat_hook')


# ================================================================ batch: blocks
def dial(d, x, y, w, h):
    # a tuning dial window with a needle and markings
    d.rectangle([x + 1, y + 1, x + w - 2, y + h - 2], fill=(214, 190, 128, 255))
    for i in range(x + 3, x + w - 3, 3): d.line([(i, y + 2), (i, y + 3)], fill=(60, 40, 20, 255))
    d.line([(x + w * 2 // 3, y + 1), (x + w * 2 // 3, y + h - 2)], fill=(170, 30, 20, 255))
def cloth_grille(d, x, y, w, h):
    d.rectangle([x, y, x + w - 1, y + h - 1], fill=(118, 98, 70, 255))
    for yy in range(y, y + h, 2): d.line([(x, yy), (x + w - 1, yy)], fill=(100, 82, 58, 255))
    for xx in range(x, x + w, 3): d.line([(xx, y), (xx, y + h - 1)], fill=(108, 90, 64, 255))
def wood_trim(d, x, y, w, h):
    d.rectangle([x, y, x + w - 1, y + h - 1], outline=(52, 33, 20, 255))

MATS['radio_wood'] = Mat('#7b4f2c', 9, 0.3, grain='h')
MATS['bakelite'] = Mat('#3a2a1e', 7, 0.3)
MATS['knob'] = Mat('#c9b58a', 8, 0.3)
MATS['twine_red'] = Mat('#7a1f1a', 8, 0.2)
MATS['bark'] = Mat('#4f3a29', 14, 0.25, grain='v')
MATS['skull'] = Mat('#d8cfb8', 10, 0.25, speck=0.05, speck_col='#8d826a')

def radio():
    m = Model('radio')
    m.box((1, 0, 4), (15, 9, 12), 'radio_wood', decals={'north': wood_trim, 'south': wood_trim, 'east': wood_trim, 'west': wood_trim}, name='cabinet')
    m.box((1.6, 1.2, 3.6), (8.6, 8.2, 4), 'bakelite', decals={'north': cloth_grille}, name='speaker cloth')
    m.box((9.2, 5.4, 3.6), (14.4, 8.2, 4), 'bakelite', decals={'north': dial}, name='dial window')
    m.box((9.6, 1.6, 3.2), (11.2, 3.2, 4), 'knob', name='knob left')
    m.box((12.4, 1.6, 3.2), (14, 3.2, 4), 'knob', name='knob right')
    m.box((1, 0, 4), (15, 0.6, 12), 'bakelite', faces=['up', 'north', 'south', 'east', 'west'], name='plinth')
    m.box((0.6, 9, 3.6), (15.4, 9.6, 12.4), 'bakelite', name='top lip')
    m.box((6, 9.6, 7.5), (10, 10.6, 8.5), 'bakelite', name='handle base')
    m.box((6, 10.6, 7.5), (7, 12, 8.5), 'bakelite', name='handle left')
    m.box((9, 10.6, 7.5), (10, 12, 8.5), 'bakelite', name='handle right')
    m.box((6, 12, 7.5), (10, 12.8, 8.5), 'bakelite', name='handle top')
    m.box((12.2, 9.6, 8.6), (12.8, 15.5, 9.2), 'metal', rot=('z', -22.5, (12.5, 9.6, 8.9)), name='aerial')
    m.box((12.05, 15.2, 8.45), (12.95, 15.8, 9.35), 'metal', rot=('z', -22.5, (12.5, 9.6, 8.9)), name='aerial tip')
    m.build('block')

def stick_totem():
    # crossed sticks lashed together with twine, a bird skull hung at the crossing: one of his
    m = Model('stick_totem')
    m.box((7.4, 0, 7.4), (8.6, 15, 8.6), 'stick', name='upright')
    m.box((2.5, 9, 7.5), (13.5, 10.1, 8.5), 'stick', rot=('z', 22.5, (8, 9.5, 8)), name='crossbar')
    m.box((2.5, 9, 7.5), (13.5, 10.1, 8.5), 'stick', rot=('z', -22.5, (8, 9.5, 8)), name='crossbar 2')
    m.box((7.6, 4, 3.5), (8.4, 4.8, 12.5), 'stick', rot=('x', -22.5, (8, 4.4, 8)), name='lower bar')
    m.box((7.1, 8.6, 7.1), (8.9, 11, 8.9), 'twine_red', name='lashing')
    m.box((7.15, 3.4, 7.15), (8.85, 5.2, 8.85), 'twine', name='lower lashing')
    m.box((3, 11.5, 7.7), (4, 14, 8.3), 'stick', rot=('z', 22.5, (3.5, 11.5, 8)), name='twig')
    m.box((12.2, 11.5, 7.7), (13.2, 13.5, 8.3), 'stick', rot=('z', -22.5, (12.7, 11.5, 8)), name='twig 2')
    m.box((7.85, 6.2, 6.85), (8.15, 8.6, 7.15), 'twine', name='skull string')
    m.box((7, 4.2, 6.2), (9, 6.4, 7.6), 'skull', name='skull')
    m.box((7.35, 3.6, 5.2), (8.65, 4.6, 6.4), 'skull', rot=('x', -22.5, (8, 4.6, 6.2)), name='beak')
    m.box((7.2, 0, 6.6), (8.8, 0.6, 9.4), 'bark', name='foot')
    m.build('block', render_type='minecraft:cutout')

def blood_bucket():
    m = Model('blood_bucket')
    m.box((4.5, 1, 4.5), (11.5, 9, 11.5), 'metal', name='bucket')
    m.box((4.2, 8.4, 4.2), (11.8, 9.2, 11.8), 'metal_dark', name='rim')
    m.box((5, 1, 5), (11, 8.6, 11), 'blood', faces=['up'], name='blood')
    m.box((5, 7.9, 5), (11, 8.6, 11), 'blood', faces=['up'], name='blood surface')
    m.box((4.2, 8.6, 7.6), (4.8, 13, 8.4), 'metal_dark', rot=('z', -22.5, (4.5, 8.6, 8)), name='handle left')
    m.box((11.2, 8.6, 7.6), (11.8, 13, 8.4), 'metal_dark', rot=('z', 22.5, (11.5, 8.6, 8)), name='handle right')
    m.box((6.2, 12.4, 7.6), (9.8, 13, 8.4), 'metal_dark', name='handle top')
    m.box((4.4, 2, 4.4), (5, 6, 5), 'blood', faces=['north', 'west'], name='drip')
    m.build('item', held(0.6, 2))
    item('blood_bucket')

if __name__ == '__main__':
    walkie(); battery(); flare(); journal(); bottle('blood_bottle', 'blood'); bottle('black_bottle', 'ink')
    salt(); incense(); charcoal(); meat_hook()
    radio(); stick_totem(); blood_bucket()
    # the totem in the hand is the 3D one too, its flat picture in the inventory
    json.dump({'parent': 'faceless:block/stick_totem'}, open(os.path.join(ROOT, 'models', 'item', 'stick_totem_3d.json'), 'w'))
    item('stick_totem', 'faceless:block/stick_totem')
    print('blocks done')
