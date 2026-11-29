"""Original skins for the bodies in the woods (and the child with him): people who went into the
woods and didn't come back. Standard 64x64 skin layout (classic arms). Writes
src/main/resources/assets/faceless/textures/entity/skins/<name>.png and a preview sheet if asked."""
import os, random, sys
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'textures', 'entity', 'skins')

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3]) + (255,)

class Skin:
    def __init__(self, seed):
        self.im = Image.new('RGBA', (64, 64), (0, 0, 0, 0))
        self.r = random.Random(seed)
    def px(self, x, y, c, noise=7):
        n = self.r.randint(-noise, noise)
        self.im.putpixel((x, y), tuple(max(0, min(255, v + n)) for v in c[:3]) + (255,))
    def rect(self, x0, y0, w, h, c, noise=7, grad=0.0):
        for y in range(h):
            k = 1.0 - grad * (y / max(1, h - 1) - 0.5)
            for x in range(w):
                self.px(x0 + x, y0 + y, shade(c, k), noise)
    # a box's faces in the skin layout: u,v = top-left of the box's area
    @staticmethod
    def faces(u, v, w, h, d):
        return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h),
                'front': (u + d, v + d, w, h), 'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}
    def box(self, u, v, w, h, d, c, grad=0.25, noise=7):
        for name, (x, y, fw, fh) in self.faces(u, v, w, h, d).items():
            k = 1.08 if name == 'top' else 0.8 if name == 'bottom' else 0.92 if name in ('right', 'left') else 0.86 if name == 'back' else 1.0
            self.rect(x, y, fw, fh, shade(c, k), noise, grad if name not in ('top', 'bottom') else 0)

# parts: (u, v, w, h, d)
HEAD, HAT = (0, 0, 8, 8, 8), (32, 0, 8, 8, 8)
BODY, JACKET = (16, 16, 8, 12, 4), (16, 32, 8, 12, 4)
RARM, RSLEEVE = (40, 16, 4, 12, 4), (40, 32, 4, 12, 4)
LARM, LSLEEVE = (32, 48, 4, 12, 4), (48, 48, 4, 12, 4)
RLEG, RPANTS = (0, 16, 4, 12, 4), (0, 32, 4, 12, 4)
LLEG, LPANTS = (16, 48, 4, 12, 4), (0, 48, 4, 12, 4)

SKIN_TONES = {'pale': (236, 205, 180), 'light': (222, 184, 150), 'tan': (198, 152, 112), 'olive': (176, 132, 92),
              'brown': (141, 98, 66), 'dark': (96, 64, 44)}

def make(spec, seed):
    s = Skin(seed)
    skin = SKIN_TONES[spec['tone']]
    hair = spec['hair']
    # ---- head (skin), then hair
    s.box(*HEAD, skin, grad=0.1, noise=4)
    f = Skin.faces(*HEAD)
    fx, fy, _, _ = f['front']
    style = spec.get('style', 'short')
    top_rows = {'short': 2, 'long': 2, 'bun': 2, 'buzz': 1, 'bald': 0, 'curly': 3, 'braids': 2, 'fringe': 3}[style]
    # top of head
    tx, ty, tw, td = f['top']
    if style != 'bald':
        s.rect(tx, ty, tw, td, hair, 9)
    # front hairline
    for y in range(top_rows):
        for x in range(8):
            if style == 'fringe' and y == 2 and x in (0, 7):
                continue
            s.px(fx + x, fy + y, shade(hair, 1.0 - 0.06 * y), 9)
    if style in ('long', 'braids', 'curly'):
        for y in range(2, 6):
            s.px(fx, fy + y, hair, 9)
            s.px(fx + 7, fy + y, hair, 9)
    # sides and back
    for side in ('right', 'left'):
        x0, y0, w, h = f[side]
        rows = {'short': 4, 'long': 8, 'bun': 4, 'buzz': 2, 'bald': 0, 'curly': 6, 'braids': 7, 'fringe': 5}[style]
        for y in range(rows):
            for x in range(w):
                if style == 'short' and y >= 3 and x < 4:
                    continue  # the ear shows
                s.px(x0 + x, y0 + y, shade(hair, 0.92 - 0.03 * y), 9)
    bx, by, bw, bh = f['back']
    back_rows = {'short': 6, 'long': 8, 'bun': 6, 'buzz': 3, 'bald': 0, 'curly': 7, 'braids': 8, 'fringe': 6}[style]
    for y in range(back_rows):
        for x in range(bw):
            s.px(bx + x, by + y, shade(hair, 0.86 - 0.03 * y), 9)
    if style == 'bun':
        hx, hy, _, _ = Skin.faces(*HAT)['back']
        for y in range(1, 4):
            for x in range(3, 6):
                s.px(hx + x, hy + y, shade(hair, 0.95), 6)
    # face: brows, eyes, nose, mouth
    eye = spec.get('eyes', (70, 90, 120))
    brow = shade(hair, 0.8) if style != 'bald' else shade(skin, 0.7)
    ey = fy + (4 if top_rows < 3 else 4)
    for x in (1, 2, 5, 6):
        s.px(fx + x, ey - 1, brow, 3)
    for x0 in (1, 5):
        s.px(fx + x0, ey, (238, 238, 238), 2)
        s.px(fx + x0 + 1, ey, eye, 4)
    if spec.get('lashes'):
        s.px(fx + 1, ey - 1, (40, 30, 30), 2)
        s.px(fx + 6, ey - 1, (40, 30, 30), 2)
    s.px(fx + 3, ey + 1, shade(skin, 0.86), 2)
    s.px(fx + 4, ey + 1, shade(skin, 0.82), 2)
    mouth = spec.get('mouth', shade(skin, 0.62))
    s.px(fx + 3, ey + 2, mouth, 2)
    s.px(fx + 4, ey + 2, mouth, 2)
    if spec.get('beard'):
        for x in range(1, 7):
            s.px(fx + x, fy + 7, shade(hair, 0.85), 8)
        for x in (1, 2, 5, 6):
            s.px(fx + x, fy + 6, shade(hair, 0.85), 8)
        s.px(fx + 2, ey + 2, shade(hair, 0.85), 6)
        s.px(fx + 5, ey + 2, shade(hair, 0.85), 6)
    if spec.get('glasses'):
        g = spec['glasses']
        hx, hy, _, _ = Skin.faces(*HAT)['front']
        for x in (0, 1, 2, 3, 4, 5, 6, 7):
            if x in (0, 3, 4, 7):
                s.px(hx + x, ey - (hy - fy) + hy - fy + (hy - hy), g, 2) if False else s.px(hx + x, hy + (ey - fy), g, 2)
        for x in (1, 2, 5, 6):
            s.px(hx + x, hy + (ey - fy) - 1, g, 2)
            s.px(hx + x, hy + (ey - fy) + 1, g, 2)
    if spec.get('freckles'):
        for x in (1, 2, 5, 6):
            if s.r.random() < 0.7:
                s.px(fx + x, ey + 1, shade(skin, 0.8), 3)
    # ---- headwear on the hat layer
    hat = spec.get('hat')
    if hat:
        kind, col = hat
        hf = Skin.faces(*HAT)
        rows = {'beanie': 3, 'cap': 2, 'headband': 0, 'hood': 2, 'ranger': 2}[kind]
        if kind == 'headband':
            for side, (x0, y0, w, h) in hf.items():
                if side in ('top', 'bottom'):
                    continue
                for x in range(w):
                    s.px(x0 + x, y0 + 2, col, 6)
        else:
            for side, (x0, y0, w, h) in hf.items():
                if side == 'bottom':
                    continue
                if side == 'top':
                    s.rect(x0, y0, w, h, col, 8)
                    continue
                for y in range(rows):
                    for x in range(w):
                        s.px(x0 + x, y0 + y, shade(col, 1.0 - 0.07 * y), 8)
            if kind == 'beanie':
                x0, y0, w, h = hf['front']
                for x in range(w):
                    s.px(x0 + x, y0 + rows - 1, shade(col, 0.78), 5)
            if kind == 'cap':
                x0, y0, w, h = hf['front']
                for x in range(w):
                    s.px(x0 + x, y0 + 2, shade(col, 0.7), 4)
            if kind == 'hood':
                for side in ('right', 'left', 'back'):
                    x0, y0, w, h = hf[side]
                    for y in range(h):
                        for x in range(w):
                            if side == 'back' or x >= (2 if side == 'right' else 0) and (side != 'left' or x < 6):
                                s.px(x0 + x, y0 + y, shade(col, 0.9 - 0.02 * y), 8)
    # ---- clothes
    shirt = spec['shirt']
    s.box(*BODY, shirt, grad=0.3)
    sleeve = spec.get('sleeves', 'long')
    for arm in (RARM, LARM):
        s.box(*arm, skin, grad=0.15, noise=4)
        af = Skin.faces(*arm)
        n = {'long': 12, 'short': 4, 'none': 0}[sleeve]
        for side, (x0, y0, w, h) in af.items():
            if side in ('top',) and n:
                s.rect(x0, y0, w, h, shirt, 7)
            if side in ('top', 'bottom'):
                continue
            for y in range(min(n, h)):
                for x in range(w):
                    s.px(x0 + x, y0 + y, shade(shirt, 0.94 - 0.012 * y), 7)
        if sleeve == 'long':
            x0, y0, w, h = af['bottom']
            s.rect(x0, y0, w, h, skin, 4)
            for side in ('front', 'back', 'right', 'left'):
                x0, y0, w, h = af[side]
                for x in range(w):
                    s.px(x0 + x, y0 + 11, shade(skin, 0.95), 4)  # hands
    pattern = spec.get('pattern')
    bf = Skin.faces(*BODY)
    if pattern == 'plaid':
        c2 = spec['shirt2']
        for side, (x0, y0, w, h) in bf.items():
            for y in range(h):
                for x in range(w):
                    if (x + 1) % 3 == 0 or (y + 1) % 3 == 0:
                        s.px(x0 + x, y0 + y, c2, 6)
        for arm in (RARM, LARM):
            for side, (x0, y0, w, h) in Skin.faces(*arm).items():
                if side in ('top', 'bottom'):
                    continue
                for y in range(11):
                    for x in range(w):
                        if (y + 1) % 3 == 0 or (x + 2) % 3 == 0:
                            s.px(x0 + x, y0 + y, c2, 6)
    if pattern == 'stripes':
        c2 = spec['shirt2']
        for side, (x0, y0, w, h) in bf.items():
            if side in ('top', 'bottom'):
                continue
            for y in range(0, h, 3):
                for x in range(w):
                    s.px(x0 + x, y0 + y, c2, 6)
    if pattern == 'hoodie':
        x0, y0, w, h = bf['front']
        for y in range(7, 10):
            for x in range(1, 7):
                s.px(x0 + x, y0 + y, shade(shirt, 0.85), 5)  # pocket
        for y in range(1, 4):  # the drawstrings
            s.px(x0 + 2, y0 + y, (226, 226, 226), 3)
            s.px(x0 + 5, y0 + y, (226, 226, 226), 3)
    if pattern == 'collar':
        x0, y0, w, h = bf['front']
        c2 = spec.get('shirt2', (240, 240, 240))
        for x in (2, 3, 4, 5):
            s.px(x0 + x, y0, c2, 3)
        s.px(x0 + 3, y0 + 1, c2, 3)
        s.px(x0 + 4, y0 + 1, c2, 3)
        for y in range(2, 11, 3):
            s.px(x0 + 4, y0 + y, shade(shirt, 0.7), 3)
    if pattern == 'vest':
        c2 = spec['shirt2']
        for side in ('front', 'back', 'right', 'left'):
            x0, y0, w, h = bf[side]
            for y in range(h):
                for x in range(w):
                    if side == 'front' and x in (3, 4) and y < 6:
                        continue
                    s.px(x0 + x, y0 + y, c2, 6)
    if pattern == 'raincoat':
        x0, y0, w, h = bf['front']
        for y in range(1, 11, 3):
            s.px(x0 + 4, y0 + y, (60, 60, 60), 2)
    if spec.get('neckerchief'):
        x0, y0, w, h = bf['front']
        c = spec['neckerchief']
        for x in range(1, 7):
            s.px(x0 + x, y0, c, 5)
        for x in range(2, 6):
            s.px(x0 + x, y0 + 1, c, 5)
        s.px(x0 + 3, y0 + 2, c, 5)
        s.px(x0 + 4, y0 + 2, c, 5)
    if spec.get('straps'):
        c = spec['straps']
        for side in ('front',):
            x0, y0, w, h = bf[side]
            for y in range(h - 2):
                s.px(x0 + 1, y0 + y, c, 5)
                s.px(x0 + 6, y0 + y, c, 5)
        # the pack itself, on the back (jacket layer)
        jf = Skin.faces(*JACKET)
        x0, y0, w, h = jf['back']
        for y in range(1, 10):
            for x in range(1, 7):
                s.px(x0 + x, y0 + y, shade(spec.get('pack', c), 1.0 - 0.03 * y), 7)
        for x in range(1, 7):
            s.px(x0 + x, y0 + 4, shade(spec.get('pack', c), 0.75), 4)
    if spec.get('camera'):
        x0, y0, w, h = bf['front']
        for y in range(0, 6):
            s.px(x0 + 1 + y, y0 + y, (40, 40, 40), 3)
        for y in range(5, 8):
            for x in range(4, 7):
                s.px(x0 + x, y0 + y, (35, 35, 38), 3)
        s.px(x0 + 5, y0 + 6, (120, 140, 160), 3)
    # legs
    pants = spec['pants']
    shorts = spec.get('shorts')
    socks = spec.get('socks')
    for leg in (RLEG, LLEG):
        s.box(*leg, pants, grad=0.2)
        lf = Skin.faces(*leg)
        for side in ('front', 'back', 'right', 'left'):
            x0, y0, w, h = lf[side]
            if shorts:
                for y in range(5, h):
                    for x in range(w):
                        s.px(x0 + x, y0 + y, shade(skin, 0.96), 4)
                if socks:
                    for y in range(7, 10):
                        for x in range(w):
                            s.px(x0 + x, y0 + y, socks, 4)
            shoe = spec.get('shoes', (60, 45, 35))
            for y in range(h - (3 if spec.get('boots') else 2), h):
                for x in range(w):
                    s.px(x0 + x, y0 + y, shade(shoe, 1.0 - 0.05 * (y - h + 3)), 5)
        x0, y0, w, h = lf['bottom']
        s.rect(x0, y0, w, h, shade(spec.get('shoes', (60, 45, 35)), 0.8), 4)
    # belt
    if spec.get('belt'):
        for side in ('front', 'back', 'right', 'left'):
            x0, y0, w, h = bf[side]
            for x in range(w):
                s.px(x0 + x, y0 + h - 1, spec['belt'], 4)
    # a little dirt: they've been out there a while
    for _ in range(spec.get('dirt', 18)):
        x, y = s.r.randrange(64), s.r.randrange(16, 64)
        p = s.im.getpixel((x, y))
        if p[3] and not (32 <= x and y < 16):
            s.im.putpixel((x, y), shade(p, 0.82))
    return s.im

SPECS = {
    'hiker': dict(tone='light', hair=(92, 64, 40), style='short', shirt=(168, 40, 38), shirt2=(40, 26, 26), pattern='plaid',
                  pants=(64, 78, 104), boots=True, shoes=(84, 60, 40), straps=(50, 60, 42), pack=(70, 96, 56),
                  hat=('beanie', (52, 74, 60)), eyes=(70, 110, 70)),
    'camper': dict(tone='tan', hair=(40, 28, 22), style='short', shirt=(74, 104, 64), pattern='hoodie', pants=(110, 98, 74),
                   shoes=(70, 70, 74), eyes=(60, 42, 30)),
    'scout': dict(tone='light', hair=(176, 120, 60), style='fringe', shirt=(176, 160, 110), pattern='collar', shirt2=(196, 180, 130),
                  neckerchief=(176, 60, 40), pants=(120, 104, 70), shorts=True, socks=(110, 120, 80), shoes=(70, 50, 36),
                  sleeves='short', freckles=True, eyes=(80, 110, 150), belt=(70, 50, 30)),
    'jogger': dict(tone='brown', hair=(30, 22, 18), style='buzz', shirt=(130, 134, 140), pattern='hoodie', pants=(44, 46, 54),
                   shoes=(220, 220, 225), hat=('headband', (200, 60, 60)), eyes=(50, 34, 24)),
    'photographer': dict(tone='pale', hair=(210, 180, 110), style='long', shirt=(70, 100, 150), pattern='collar', shirt2=(230, 230, 225),
                         pants=(50, 50, 58), camera=True, glasses=(30, 30, 32), eyes=(70, 100, 140), lashes=True),
    'ranger': dict(tone='olive', hair=(54, 40, 30), style='short', shirt=(104, 112, 72), pattern='collar', shirt2=(124, 132, 88),
                   pants=(84, 90, 60), boots=True, shoes=(60, 44, 30), hat=('ranger', (140, 116, 80)), belt=(60, 44, 30),
                   eyes=(60, 80, 50), beard=True),
    'student': dict(tone='light', hair=(60, 36, 24), style='bun', shirt=(150, 40, 56), pattern='vest', shirt2=(60, 60, 80),
                    pants=(60, 60, 70), glasses=(70, 50, 40), eyes=(90, 70, 50), lashes=True),
    'fisher': dict(tone='tan', hair=(70, 70, 72), style='short', shirt=(226, 190, 40), pattern='raincoat', pants=(60, 70, 90),
                   boots=True, shoes=(40, 70, 50), hat=('cap', (40, 60, 110)), beard=True, eyes=(60, 70, 90)),
    'artist': dict(tone='dark', hair=(28, 20, 18), style='curly', shirt=(220, 120, 40), pattern='hoodie', pants=(76, 60, 90),
                   shoes=(230, 230, 230), eyes=(46, 30, 22), lashes=True),
    'woodsman': dict(tone='light', hair=(120, 60, 30), style='short', shirt=(40, 70, 120), shirt2=(20, 30, 50), pattern='plaid',
                     pants=(90, 74, 50), boots=True, shoes=(50, 36, 26), beard=True, hat=('cap', (180, 60, 40)), eyes=(70, 90, 110)),
    'kid': dict(tone='brown', hair=(30, 22, 18), style='short', shirt=(220, 220, 230), pattern='stripes', shirt2=(60, 110, 190),
                pants=(70, 90, 140), shorts=True, shoes=(200, 60, 60), sleeves='short', eyes=(50, 34, 24)),
    'runaway': dict(tone='pale', hair=(150, 40, 30), style='braids', shirt=(120, 80, 150), pattern='hoodie', pants=(50, 54, 70),
                    shoes=(90, 70, 60), freckles=True, eyes=(70, 120, 90), lashes=True, straps=(60, 50, 40), pack=(150, 120, 80)),
}

def preview(skins, path):
    """Front and back views of each skin, side by side, scaled up."""
    S = 6
    cells = []
    for name, im in skins:
        view = Image.new('RGBA', (16 * 2 + 4, 32), (0, 0, 0, 0))
        def paste(src_box, dst, flip=False):
            x, y, w, h = src_box
            part = im.crop((x, y, x + w, y + h))
            if flip:
                part = part.transpose(Image.FLIP_LEFT_RIGHT)
            view.alpha_composite(part, dst)
        for ox, side in ((0, 'front'), (20, 'back')):
            parts = [(HEAD, HAT, (ox + 4, 0)), (BODY, JACKET, (ox + 4, 8)),
                     (RARM, RSLEEVE, (ox + (0 if side == 'front' else 12), 8)), (LARM, LSLEEVE, (ox + (12 if side == 'front' else 0), 8)),
                     (RLEG, RPANTS, (ox + (4 if side == 'front' else 8), 20)), (LLEG, LPANTS, (ox + (8 if side == 'front' else 4), 20))]
            for base, over, dst in parts:
                paste(Skin.faces(*base)[side], dst)
                paste(Skin.faces(*over)[side], dst)
        cells.append((name, view.resize((view.width * S, view.height * S), Image.NEAREST)))
    from PIL import ImageDraw
    cw, ch = cells[0][1].width + 30, cells[0][1].height + 40
    cols = 4
    sheet = Image.new('RGBA', (cols * cw + 20, ((len(cells) + cols - 1) // cols) * ch + 20), (58, 78, 52, 255))
    d = ImageDraw.Draw(sheet)
    for i, (name, view) in enumerate(cells):
        x, y = 10 + (i % cols) * cw, 10 + (i // cols) * ch
        sheet.alpha_composite(view, (x + 15, y + 6))
        d.text((x + 15, y + view.height + 12), f"{i + 1}. {name}", fill=(240, 240, 230, 255))
    sheet.save(path)

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    made = []
    for i, (name, spec) in enumerate(SPECS.items()):
        im = make(spec, 1000 + i)
        im.save(os.path.join(OUT, name + '.png'))
        made.append((name, im))
    if len(sys.argv) > 1:
        preview(made, sys.argv[1])
    print('skins:', ', '.join(n for n, _ in made))
