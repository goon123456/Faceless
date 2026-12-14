"""Skins for the named ones (entity/NamedProxy), drawn here from what the stories say they look like.

Twice the detail of an ordinary skin (128x128, the usual layout doubled: classic arms), so a face is 16x16 and a mask
can have a shape. Nothing is speckled at random: cloth is lit from above and darker at its edges, hair is drawn in
strands, and what sits on the outer layer (hoods, masks, hair, coats) stands off the body as it would.

Writes src/main/resources/assets/faceless/textures/entity/named/<key>.png, and preview sheets if given a folder."""
import os, random, sys
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'textures', 'entity', 'named')
S = 2
PARTS = dict(HEAD=(0, 0, 8, 8, 8), HAT=(32, 0, 8, 8, 8), BODY=(16, 16, 8, 12, 4), JACKET=(16, 32, 8, 12, 4),
             RARM=(40, 16, 4, 12, 4), RSLEEVE=(40, 32, 4, 12, 4), LARM=(32, 48, 4, 12, 4), LSLEEVE=(48, 48, 4, 12, 4),
             RLEG=(0, 16, 4, 12, 4), RPANTS=(0, 32, 4, 12, 4), LLEG=(16, 48, 4, 12, 4), LPANTS=(0, 48, 4, 12, 4))
SIDES = ('front', 'left', 'back', 'right')
SIDE_K = {'top': 0.07, 'bottom': -0.28, 'front': 0.0, 'back': -0.08, 'right': -0.05, 'left': -0.05}

BLACK, WHITE = (24, 24, 28), (238, 238, 234)
BLOOD, GORE = (126, 12, 16), (176, 26, 28)
TONES = dict(pale=(238, 212, 192), light=(226, 188, 156), tan=(198, 152, 114), white=(236, 234, 228), sick=(188, 198, 182),
             grey=(74, 74, 82), ash=(156, 154, 152))

def faces(part):
    u, v, w, h, d = (n * S for n in PARTS[part])
    return {'top': (u + d, v, w, d), 'bottom': (u + d + w, v, w, d), 'right': (u, v + d, d, h), 'front': (u + d, v + d, w, h),
            'left': (u + d + w, v + d, d, h), 'back': (u + d + w + d, v + d, w, h)}

def mix(a, b, t):
    return tuple(a[i] + (b[i] - a[i]) * t for i in range(3))

def lit(c, k):
    """Lighter and a touch warmer (k above 0), or darker and a touch cooler (below)."""
    if k >= 0:
        return mix(c, (255, 246, 226), min(1.0, k))
    k = min(1.0, -k)
    return mix(tuple(v * (1 - k) for v in c[:3]), (26, 18, 52), 0.22 * k)

class Art:
    def __init__(self, seed):
        self.im = Image.new('RGBA', (64 * S, 64 * S), (0, 0, 0, 0))
        self.pix = self.im.load()
        self.r = random.Random(seed)
        self.seed = seed

    def put(self, x, y, c, a=1.0):
        c = tuple(max(0, min(255, int(round(v)))) for v in c[:3])
        if a >= 1:
            self.pix[x, y] = c + (255,)
            return
        o = self.pix[x, y]
        if o[3]:
            self.pix[x, y] = tuple(int(round(o[i] + (c[i] - o[i]) * a)) for i in range(3)) + (255,)

    def f(self, part, side):
        return Face(self, part, side)

    def box(self, part, c, grad=0.18, grain=0.02):
        for side in SIDE_K:
            self.f(part, side).cloth(c, SIDE_K[side], 0 if side in ('top', 'bottom') else grad, grain)

    def ring(self, part, y0, y1, c, a=1.0):
        """A band right round a limb (or the body, or the head)."""
        for side in SIDES:
            f = self.f(part, side)
            for y in range(y0, y1 + 1):
                for x in range(f.w):
                    f.px(x, y, lit(c, SIDE_K[side]), a)

class Face:
    def __init__(self, art, part, side):
        self.a, self.part, self.side = art, part, side
        self.x0, self.y0, self.w, self.h = faces(part)[side]

    def ok(self, x, y):
        return 0 <= x < self.w and 0 <= y < self.h

    def px(self, x, y, c, a=1.0):
        x, y = int(x), int(y)
        if self.ok(x, y):
            self.a.put(self.x0 + x, self.y0 + y, c, a)

    def get(self, x, y):
        if not self.ok(x, y):
            return None
        p = self.a.pix[self.x0 + x, self.y0 + y]
        return p[:3] if p[3] else None

    def clear(self, x, y):
        if self.ok(x, y):
            self.a.pix[self.x0 + x, self.y0 + y] = (0, 0, 0, 0)

    def rect(self, x, y, w, h, c, a=1.0):
        for j in range(h):
            for i in range(w):
                self.px(x + i, y + j, c, a)

    def hline(self, y, x0, x1, c, a=1.0):
        for x in range(x0, x1 + 1):
            self.px(x, y, c, a)

    def vline(self, x, y0, y1, c, a=1.0):
        for y in range(y0, y1 + 1):
            self.px(x, y, c, a)

    def line(self, x0, y0, x1, y1, c, a=1.0):
        n = max(abs(x1 - x0), abs(y1 - y0), 1)
        for i in range(n + 1):
            self.px(round(x0 + (x1 - x0) * i / n), round(y0 + (y1 - y0) * i / n), c, a)

    def poly(self, pts, c, a=1.0):
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            self.line(x0, y0, x1, y1, c, a)

    def ellipse(self, cx, cy, rx, ry, c, a=1.0):
        for y in range(self.h):
            for x in range(self.w):
                if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0:
                    self.px(x, y, c, a)

    def relight(self, x, y, k):
        o = self.get(x, y)
        if o:
            self.px(x, y, lit(o, k))

    def relight_rect(self, x, y, w, h, k):
        for j in range(h):
            for i in range(w):
                self.relight(x + i, y + j, k)

    def grain(self, x, y):
        h = (x * 73856093) ^ (y * 19349663) ^ (self.a.seed * 83492791) ^ (self.x0 * 9176 + self.y0 * 131)
        return ((h >> 4) & 255) / 255.0 - 0.5

    def cloth(self, c, k=0.0, grad=0.12, grain=0.02, edge=0.07, x=0, y=0, w=None, h=None):
        """Filled, lit from above, a little darker down its two edges."""
        w, h = self.w - x if w is None else w, self.h - y if h is None else h
        for j in range(h):
            for i in range(w):
                kk = k + round(grad * (0.5 - j / max(1, h - 1)) / 0.03) * 0.03 + grain * self.grain(x + i, y + j)
                if x + i in (0, self.w - 1):
                    kk -= edge
                elif x + i in (1, self.w - 2) and self.w > 8:
                    kk -= edge * 0.4
                self.px(x + i, y + j, lit(c, kk))

# ---- people

def head(a, tone, blush=True):
    a.box('HEAD', tone, grad=0.08, grain=0.012)
    f = a.f('HEAD', 'front')
    f.relight_rect(0, 14, 16, 2, -0.06)
    f.relight_rect(4, 3, 8, 2, 0.03)
    if blush:
        for x in (3, 4, 11, 12):
            f.px(x, 11, (214, 118, 108), 0.16)
    for side in ('right', 'left'):
        e = a.f('HEAD', side)
        e.rect(7, 7, 2, 4, lit(tone, -0.10))
        e.vline(7 if side == 'right' else 8, 8, 9, lit(tone, -0.26))

def eyes(a, iris, y=7, white=WHITE, lash=(44, 30, 28), brow=None, brow_y=None, bags=0.0, lashes=False, angry=False, tall=2):
    f = a.f('HEAD', 'front')
    for x0, inner in ((2, 1), (10, -1)):
        f.hline(y, x0, x0 + 3, lash)
        for r in range(tall):
            yy, k = y + 1 + r, -0.14 * r
            f.px(x0, yy, lit(white, k))
            f.px(x0 + 3, yy, lit(white, k))
            f.px(x0 + 1, yy, lit(iris, k))
            f.px(x0 + 2, yy, lit(iris, k))
        f.px(x0 + 2 if inner == 1 else x0 + 1, y + 1, lit(iris, -0.6))
        f.px(x0 + 1 if inner == 1 else x0 + 2, y + 1, lit(iris, 0.35))
        if lashes:
            f.px(x0 if inner == 1 else x0 + 3, y - 1, lash)
        if bags:
            for x in range(x0, x0 + 4):
                f.px(x, y + 1 + tall, (96, 60, 84), bags)
        if brow:
            by = (y - 3 if angry else y - 2) if brow_y is None else brow_y
            for i in range(4):
                near = i >= 2 if inner == 1 else i < 2          # the half of the brow nearer the nose
                f.px(x0 + i, by + (1 if angry and near else 0), brow)

def nose(a, tone):
    f = a.f('HEAD', 'front')
    f.px(8, 10, lit(tone, -0.12))
    f.px(7, 11, lit(tone, -0.14))
    f.px(8, 11, lit(tone, -0.22))

def mouth(a, c, y=13, x0=6, x1=9):
    f = a.f('HEAD', 'front')
    f.hline(y, x0, x1, c)
    for x in range(x0 + 1, x1):
        f.relight(x, y + 1, -0.06)

def stubble(a, c=(70, 60, 58), a_=0.3):
    f = a.f('HEAD', 'front')
    for y in range(11, 16):
        for x in range(1, 15):
            if y >= 13 or x < 4 or x > 11:
                f.px(x, y, c, a_ * (0.6 if (x + y) % 2 else 1.0))
    f.hline(12, 5, 10, c, a_ * 0.8)
    for side in ('right', 'left'):
        e = a.f('HEAD', side)
        for y in range(11, 16):
            for x in (range(9, 16) if side == 'right' else range(0, 7)):
                e.px(x, y, c, a_ * 0.8)

STR = [0.0, -0.10, 0.07, -0.04, 0.11, -0.15, 0.03, -0.07, 0.05]
FRINGE = dict(short=[5, 4, 4, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 4, 4, 5], messy=[7, 5, 6, 4, 5, 4, 6, 4, 4, 5, 4, 6, 4, 6, 5, 7],
              sweep=[8, 8, 7, 7, 6, 6, 6, 5, 5, 5, 4, 4, 3, 4, 5, 7], part=[11, 8, 6, 4, 3, 3, 2, 2, 2, 2, 3, 3, 4, 6, 8, 11],
              bangs=[7, 7, 7, 6, 7, 7, 6, 7, 7, 6, 7, 7, 6, 7, 7, 7], buzz=[3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3],
              neat=[5, 5, 4, 4, 4, 3, 3, 3, 3, 3, 3, 2, 2, 3, 4, 5], wild=[9, 6, 8, 5, 7, 4, 6, 5, 4, 7, 5, 8, 5, 7, 6, 9])

def strand(c, x, y, seed=0, curl=False):
    k = STR[(x * 5 + (y // 2 * 3 if curl else 0) + seed) % len(STR)] - 0.008 * y
    if 2 <= y <= 3:
        k += 0.09
    return lit(c, k)

def hair(a, c, fringe='short', side=7, back=10, volume=True, curtains=False, seed=0, curl=False, down=0, thin=1.0):
    """Hair: on the head, and (shorter by a row) on the layer over it, so it has some thickness."""
    fr = FRINGE[fringe] if isinstance(fringe, str) else fringe
    for layer, cut in ((('HEAD', 0), ('HAT', 1)) if volume else (('HEAD', 0),)):
        t = a.f(layer, 'top')
        for y in range(16):
            for x in range(16):
                t.px(x, y, lit(strand(c, x, 6, seed, curl), 0.05 + (0.07 if 5 <= y <= 7 else 0)), thin)
        f = a.f(layer, 'front')
        for x in range(16):
            n = fr[x] - cut
            if curtains and (x < 2 or x > 13):
                n = 16 - cut * 2
            for y in range(max(0, min(16, n))):
                f.px(x, y, lit(strand(c, x, y, seed, curl), -0.14 if y == n - 1 else 0), thin)
            if layer == 'HEAD' and 0 < n < 16:
                f.relight(x, n, -0.10)
        for sd in ('right', 'left'):
            e = a.f(layer, sd)
            for x in range(16):
                fx = x if sd == 'left' else 15 - x            # 0 at the front of the head, 15 at the back
                n = side - cut
                if side < 12 and fx < 7:
                    n = min(n, (8 if fx >= 5 else 6) - cut)    # the ear shows, with a bit of sideburn in front of it
                if fx == 0:
                    n = max(n, min(16, fr[0 if sd == 'right' else 15] - cut))
                for y in range(max(0, min(16, n))):
                    e.px(x, y, lit(strand(c, x + 17, y, seed, curl), -0.14 if y == n - 1 else -0.03), thin)
        b = a.f(layer, 'back')
        for x in range(16):
            n = back - cut + (1 if (x * 7 + seed) % 3 == 0 else 0)
            for y in range(max(0, min(16, n))):
                b.px(x, y, lit(strand(c, x + 40, y, seed, curl), -0.14 if y == n - 1 else -0.05), thin)
    if down:
        b = a.f('JACKET', 'back')
        for x in range(2, 14):
            n = down - (2 if x in (2, 13) else 1 if x in (3, 12) else 0) - (1 if (x * 5 + seed) % 3 == 0 else 0)
            for y in range(n):
                b.px(x, y, lit(strand(c, x + 40, y + 16, seed, curl), -0.16 if y == n - 1 else -0.08))

def hood(a, c, rim=3, shadow=True):
    """Up over the head; the face left showing, in its shade."""
    for layer, k in (('HEAD', 0.0), ('HAT', 0.02)):
        for side in ('top', 'back', 'right', 'left'):
            a.f(layer, side).cloth(c, SIDE_K[side] + k, 0.10 if side != 'top' else 0, 0.02)
    a.f('HAT', 'top').vline(8, 0, 15, lit(c, -0.10))
    b = a.f('HAT', 'back')
    b.vline(8, 0, 15, lit(c, -0.14))
    b.relight_rect(0, 13, 16, 3, -0.06)
    f = a.f('HAT', 'front')
    for y in range(16):
        for x in range(16):
            e = min(x, 15 - x)
            if y < rim or e < 2:
                inner = (y == rim - 1 and e >= 2) or (e == 1 and y >= rim)
                f.px(x, y, lit(c, 0.05 - 0.008 * y - (0.14 if inner else 0)))
    if shadow:
        h = a.f('HEAD', 'front')
        h.relight_rect(2, rim, 12, 1, -0.16)
        h.relight_rect(2, rim + 1, 12, 1, -0.08)
        for y in range(rim, 16):
            h.relight(2, y, -0.10)
            h.relight(13, y, -0.10)

def mask(a, c, x0=2, y0=3, x1=13, y1=15, chin=True):
    """Something worn over the face (on the outer layer, so it stands off it). Returns the face to draw its features on."""
    f = a.f('HAT', 'front')
    w, h = x1 - x0, y1 - y0
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            i, j = x - x0, y - y0
            if (i in (0, w) and j == 0) or (chin and ((j == h and (i < 2 or i > w - 2)) or (j == h - 1 and i in (0, w)))):
                continue
            rim = i in (0, w) or j in (0, h) or (chin and j >= h - 1 and (i < 3 or i > w - 3))
            k = 0.05 - 0.10 * (j / h) - (0.10 if rim else 0) + (0.04 if 2 <= i <= w // 2 and j < h // 2 else 0)
            f.px(x, y, lit(c, k))
    return f

def torso(a, c, grain=0.02):
    a.box('BODY', c, grad=0.20, grain=grain)
    f = a.f('BODY', 'front')
    f.relight_rect(3, 2, 10, 4, 0.03)
    for x, y, n in ((2, 15, 3), (11, 16, 3), (5, 19, 2)):
        for i in range(n):
            f.relight(x + i, y + i // 2, -0.07)
    b = a.f('BODY', 'back')
    for y in range(3, 19):
        b.relight(7, y, -0.04)
        b.relight(8, y, -0.04)

def neck(a, tone, w=4, deep=2, v=False):
    f = a.f('BODY', 'front')
    for y in range(deep):
        ww = max(2, w - 2 * y) if v else w
        for x in range(8 - ww // 2, 8 + ww // 2):
            f.px(x, y, lit(tone, -0.10 - 0.04 * y))

def arms(a, c=None, tone=None, hand=None, length=20, cuff=None, grain=0.02, fingers=True):
    """Arms: bare, or in a sleeve to {@code length} (20 is the wrist), with what's on the hand if anything is."""
    for part in ('RARM', 'LARM'):
        a.box(part, tone or c, grad=0.10, grain=0.012 if tone else grain)
        if c and length:
            a.f(part, 'top').cloth(c, SIDE_K['top'], 0, grain)
            for side in SIDES:
                f = a.f(part, side)
                f.cloth(c, SIDE_K[side], 0.12, grain, h=length)
                f.relight_rect(0, 0, f.w, 2, 0.04)
                if length > 12:
                    f.relight_rect(1, 10, f.w - 2, 1, -0.07)
                    f.relight_rect(2, 12, f.w - 3, 1, -0.05)
                if cuff:
                    f.cloth(cuff, SIDE_K[side] - 0.02, 0, grain, y=length - 2, h=2)
                elif tone or hand:
                    f.relight_rect(0, length - 1, f.w, 1, -0.10)
        if hand:
            for side in SIDES:
                a.f(part, side).cloth(hand, SIDE_K[side], 0.05, 0.012, y=20, h=4)
            a.f(part, 'bottom').cloth(hand, SIDE_K['bottom'], 0, 0.012)
        if fingers:
            for side in ('front', 'back'):
                f = a.f(part, side)
                for x in (2, 4, 6):
                    f.relight(x, 23, -0.12)
                    f.relight(x, 22, -0.06)

def legs(a, c, shoe=(44, 38, 34), sole=None, boot=0, tone=None, shorts=0, grain=0.02, laces=None):
    for part in ('RLEG', 'LLEG'):
        a.box(part, c, grad=0.10, grain=grain)
        top = 20 - boot
        for side in SIDES:
            f = a.f(part, side)
            f.relight_rect(1, 10, f.w - 2, 1, -0.06)
            f.relight_rect(2, 12, f.w - 4, 1, -0.04)
            if shorts and tone:
                f.cloth(tone, SIDE_K[side], 0.08, 0.012, y=shorts, h=24 - shorts)
                f.relight_rect(0, shorts, f.w, 1, -0.12)
            else:
                f.relight_rect(0, top - 1, f.w, 1, -0.10)
            if shoe:
                f.cloth(shoe, SIDE_K[side], 0.10, 0.015, y=top, h=24 - top)
                f.hline(23, 0, f.w - 1, lit(sole or shoe, -0.35 if not sole else SIDE_K[side]))
        if shoe:
            f = a.f(part, 'front')
            f.relight_rect(1, 21, 6, 1, 0.08)
            if laces:
                f.hline(top, 2, 5, laces)
                f.px(3, top + 1, laces)
            a.f(part, 'bottom').cloth(lit(sole or shoe, -0.2), 0, 0, 0.01)
    a.f('RLEG', 'front').relight_rect(7, 0, 1, 24, -0.07)
    a.f('LLEG', 'front').relight_rect(0, 0, 1, 24, -0.07)

def hoodie(a, c, pocket=True, strings=True, zipper=False, hood_down=False):
    torso(a, c)
    f = a.f('BODY', 'front')
    f.hline(0, 3, 12, lit(c, 0.09))
    f.hline(1, 4, 11, lit(c, -0.12))
    if zipper:
        f.vline(8, 2, 23, (156, 158, 166))
        f.vline(7, 2, 23, lit(c, -0.16))
    if strings:
        for x in (6, 10):
            f.vline(x, 2, 7, (226, 224, 216))
            f.px(x, 8, (150, 150, 152))
    if pocket:
        for y in range(14, 20):
            i = (y - 14) // 3
            f.hline(y, 4 - i, 11 + i, lit(c, -0.05))
            f.px(4 - i - 1, y, lit(c, -0.2))
            f.px(11 + i + 1, y, lit(c, -0.2))
        f.hline(13, 4, 11, lit(c, -0.2))
    for side in SIDES:
        g = a.f('BODY', side)
        for x in range(g.w):
            g.px(x, 22, lit(c, SIDE_K[side] - (0.13 if x % 2 else 0.04)))
            g.px(x, 23, lit(c, SIDE_K[side] - (0.18 if x % 2 else 0.09)))
    if hood_down:
        b = a.f('JACKET', 'back')
        for y in range(0, 7):
            for x in range(2 + y // 3, 14 - y // 3):
                b.px(x, y, lit(c, -0.04 - 0.02 * y - (0.12 if y == 6 or x in (2 + y // 3, 13 - y // 3) else 0)))

def blood(f, x, y, r, rng, drips=2, c=BLOOD):
    f.ellipse(x, y, r, r * 0.8, c)
    f.ellipse(x - r * 0.25, y - r * 0.25, max(0.6, r * 0.45), max(0.6, r * 0.4), GORE if c == BLOOD else lit(c, 0.2))
    for _ in range(drips):
        dx, n = rng.randint(-int(r), int(r)), rng.randint(2, 6)
        for i in range(n):
            f.px(x + dx, y + int(r * 0.6) + i, c if i < n - 1 else lit(c, -0.25))
    for _ in range(int(r * 2)):
        f.px(x + rng.randint(-int(r) - 3, int(r) + 3), y + rng.randint(-int(r) - 2, int(r) + 2), c)

def smile_cut(f, c=GORE, deep=(70, 8, 12)):
    """Cut from the corners of the mouth up to the cheekbones."""
    pts = [(1, 9), (2, 11), (4, 12), (6, 13), (9, 13), (11, 12), (13, 11), (14, 9)]
    f.poly(pts, c)
    f.hline(13, 5, 10, deep)
    for x, y in ((2, 10), (13, 10), (3, 12), (12, 12)):
        f.px(x, y, deep)

def dark_sockets(f, c=(20, 18, 22), a_=0.75):
    for cx in (3.5, 11.5):
        f.ellipse(cx, 8.2, 2.9, 2.4, c, a_)

DIGITS = {'2': ('111', '001', '111', '100', '111'), '7': ('111', '001', '010', '010', '010')}

def finish(a):
    for side in ('front', 'back'):
        f = a.f('BODY', side)
        f.relight_rect(0, 0, 16, 1, -0.12)
        f.relight_rect(0, 1, 16, 1, -0.06)
    for part, inner in (('RARM', 'left'), ('LARM', 'right'), ('RLEG', 'left'), ('LLEG', 'right')):
        f = a.f(part, inner)
        f.relight_rect(0, 0, f.w, f.h, -0.10)
    for part in ('RARM', 'LARM'):
        for side in ('front', 'back'):
            f = a.f(part, side)
            x = (7 if part == 'RARM' else 0) if side == 'front' else (0 if part == 'RARM' else 7)
            f.relight_rect(x, 0, 1, 24, -0.05)
    for part in ('RLEG', 'LLEG'):
        for side in SIDES:
            a.f(part, side).relight_rect(0, 0, 8, 1, -0.08)
    return a

# ---- each of them

def toby(n):
    a = Art(n)
    tone, hoodc, jeans = TONES['pale'], (58, 78, 96), (60, 72, 100)
    head(a, tone)
    hair(a, (98, 68, 44), 'messy', volume=False, seed=2)
    eyes(a, (70, 60, 50), brow=(80, 56, 38))
    hood(a, hoodc)
    g = a.f('HAT', 'front')                                   # the goggles: orange glass in a dark frame, on a strap
    for side in ('right', 'left', 'back'):
        a.f('HAT', side).rect(0, 6, 16, 3, (36, 34, 36))
    g.rect(1, 5, 14, 6, (40, 38, 40))
    for x0 in (2, 9):
        for j in range(4):
            for i in range(5):
                g.px(x0 + i, 6 + j, lit((244, 150, 34), 0.25 - 0.09 * j - 0.03 * i))
        g.px(x0 + 1, 6, (255, 232, 170))
        g.px(x0 + 2, 6, (255, 214, 130))
    g.vline(7, 6, 9, (40, 38, 40))
    g.vline(8, 6, 9, (40, 38, 40))
    for y in range(11, 16):                                   # the mouth guard, striped
        for x in range(2, 14):
            g.px(x, y, lit((112, 114, 122), 0.06 - 0.03 * (y - 11)) if y > 11 else (70, 72, 78))
    for x in (4, 6, 9, 11):
        g.vline(x, 12, 15, (30, 30, 34))
    for side in ('right', 'left'):
        a.f('HAT', side).rect(0 if side == 'left' else 10, 12, 6, 2, (70, 72, 78))
    hoodie(a, (112, 86, 60), zipper=False)
    arms(a, (112, 86, 60), tone, cuff=(86, 64, 44))
    for part in ('RARM', 'LARM'):                             # the sleeves, striped
        for y0, c in ((4, (178, 148, 104)), (7, (70, 92, 112)), (11, (178, 148, 104)), (14, (70, 92, 112))):
            a.ring(part, y0, y0 + 1, c)
        for side in SIDES:                                    # hands bound up
            f = a.f(part, side)
            f.cloth((214, 206, 188), SIDE_K[side], 0.04, 0.01, y=20, h=4)
            f.hline(21, 0, f.w - 1, (170, 160, 142))
            f.px(1, 22, (150, 60, 50))
    legs(a, jeans, (52, 44, 40), laces=(200, 196, 186))
    return a

def habit(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (58, 40, 30), 'messy', side=7, back=10, seed=1)
    eyes(a, (96, 70, 44), brow=(50, 34, 26), bags=0.5, angry=True)
    nose(a, tone)
    stubble(a)
    f = a.f('HEAD', 'front')                                  # too many teeth
    f.rect(3, 12, 10, 3, (60, 16, 20))
    f.rect(4, 12, 8, 2, (236, 232, 214))
    for x in (5, 7, 9, 11):
        f.vline(x, 12, 13, (150, 140, 124))
    f.hline(14, 4, 11, (90, 24, 28))
    shirt = (76, 44, 104)
    torso(a, shirt)
    neck(a, tone, 6, 2, v=True)
    arms(a, shirt, tone, length=8)
    for part in ('RARM', 'LARM'):                             # up to the wrists in it
        for side in SIDES:
            g = a.f(part, side)
            for x in range(g.w):
                top = 18 - a.r.choice((0, 0, 1, 1, 2, 4, 6))
                for y in range(top, 24):
                    g.px(x, y, lit(BLOOD if y > top else GORE, SIDE_K[side] + 0.10 - 0.025 * (y - 15)))
            for _ in range(3):
                g.px(a.r.randrange(g.w), a.r.randrange(9, 14), BLOOD)
    b = a.f('BODY', 'front')
    blood(b, 5, 9, 2.4, a.r, 3)
    blood(b, 11, 15, 1.6, a.r, 2)
    legs(a, (54, 60, 82), (40, 36, 36), laces=(180, 176, 168))
    return a

def jeff(n):
    a = Art(n)
    tone = TONES['white']
    head(a, tone, blush=False)
    f = a.f('HEAD', 'front')
    dark_sockets(f)
    for x0 in (2, 10):                                        # eyes that don't shut
        f.rect(x0, 7, 4, 3, (244, 244, 240))
        f.rect(x0 + 1, 8, 2, 2, (150, 190, 214))
        f.px(x0 + 2 if x0 == 2 else x0 + 1, 8, (12, 12, 14))
        f.px(x0 + 2 if x0 == 2 else x0 + 1, 9, (40, 60, 80))
    nose(a, tone)
    smile_cut(f)
    hair(a, (22, 20, 22), [10, 7, 5, 4, 4, 3, 3, 3, 3, 3, 3, 4, 4, 5, 7, 10], side=14, back=16, seed=3, down=5, curtains=True)
    hoodie(a, (234, 232, 226), hood_down=True)
    arms(a, (234, 232, 226), tone, cuff=(210, 208, 202))
    b = a.f('BODY', 'front')
    blood(b, 5, 6, 2.6, a.r, 3)
    blood(b, 11, 12, 2.0, a.r, 2)
    blood(b, 6, 18, 1.4, a.r, 1)
    blood(a.f('RARM', 'front'), 3, 15, 1.8, a.r, 2)
    blood(a.f('LARM', 'front'), 4, 8, 1.2, a.r, 1)
    legs(a, (30, 30, 36), (28, 28, 32), sole=(226, 226, 222), laces=(226, 226, 222))
    for part in ('RLEG', 'LLEG'):
        a.f(part, 'front').rect(1, 22, 6, 1, (226, 226, 222))
    return a

def clockwork(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    eyes(a, (70, 130, 70), brow=(86, 56, 36), lashes=True)
    f = a.f('HEAD', 'front')
    for y in range(5, 12):                                    # the clock where her eye was
        for x in range(8, 15):
            d = (x - 11) ** 2 + (y - 8) ** 2
            if d <= 2:
                f.px(x, y, (206, 236, 176))
            elif d <= 5:
                f.px(x, y, lit((150, 112, 50), 0.2 - 0.08 * (y - 6)))
            elif d <= 9 and (x + y) % 2:
                f.px(x, y, (120, 50, 50), 0.55)
    for x, y in ((11, 8), (11, 7), (12, 8)):
        f.px(x, y, (30, 26, 20))
    nose(a, tone)
    f.hline(13, 5, 10, (140, 60, 64))                         # sewn at the corners of her mouth
    for x, y in ((4, 12), (3, 12), (2, 11), (11, 12), (12, 12), (13, 11)):
        f.px(x, y, (150, 76, 76))
    for x, y in ((3, 11), (3, 13), (12, 11), (12, 13)):
        f.px(x, y, (60, 38, 38))
    hair(a, (112, 70, 42), [9, 8, 7, 6, 5, 5, 4, 4, 3, 3, 3, 3, 3, 3, 4, 6], side=16, back=16, seed=4, down=8)
    top = (204, 200, 190)
    torso(a, top)
    neck(a, tone, 6, 2, v=True)
    jac = (84, 106, 64)
    for side in SIDES:                                        # the jacket, open
        j = a.f('JACKET', side)
        j.cloth(jac, SIDE_K[side], 0.14, 0.02)
    j = a.f('JACKET', 'front')
    for y in range(24):
        for x in range(5, 11):
            if abs(x - 7.5) < 3.2 - y * 0.03:
                j.clear(x, y)
    for y in range(24):
        j.relight(4, y, -0.14)
        j.relight(11, y, -0.14)
    for y in range(0, 5):
        j.px(4 - y // 2, y, lit(jac, 0.10))
        j.px(11 + y // 2, y, lit(jac, 0.10))
    a.f('JACKET', 'top').cloth(jac, SIDE_K['top'], 0, 0.02)
    arms(a, jac, tone, cuff=(66, 84, 50))
    blood(a.f('BODY', 'front'), 8, 12, 1.6, a.r, 2)
    legs(a, (72, 80, 104), (74, 50, 36), boot=3)
    k = a.f('RLEG', 'front')                                  # torn at the knee
    k.rect(2, 9, 4, 3, lit(tone, -0.08))
    k.hline(8, 1, 6, (190, 196, 210))
    k.hline(12, 2, 5, (190, 196, 210))
    return a

def alex(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (82, 58, 40), 'neat', side=7, back=10, seed=5)
    eyes(a, (70, 84, 104), brow=(66, 46, 32), bags=0.35)
    nose(a, tone)
    mouth(a, lit(tone, -0.38))
    stubble(a, (90, 74, 66), 0.18)
    g = a.f('HAT', 'front')                                   # glasses
    for x0 in (1, 9):
        g.hline(6, x0, x0 + 5, (26, 26, 30))
        g.hline(10, x0, x0 + 5, (26, 26, 30))
        g.vline(x0, 6, 10, (26, 26, 30))
        g.vline(x0 + 5, 6, 10, (26, 26, 30))
    g.hline(7, 7, 8, (26, 26, 30))
    for side in ('right', 'left'):
        a.f('HAT', side).hline(7, 6 if side == 'right' else 0, 15 if side == 'right' else 9, (26, 26, 30))
    shirt, jac = (206, 204, 196), (70, 80, 76)
    torso(a, jac)
    f = a.f('BODY', 'front')
    for y in range(0, 24):                                    # the jacket open over a shirt
        w = 3 if y < 10 else 2
        for x in range(8 - w, 8 + w):
            f.px(x, y, lit(shirt, 0.04 - 0.012 * y))
        f.px(8 - w - 1, y, lit(jac, -0.2))
        f.px(8 + w, y, lit(jac, -0.2))
    neck(a, tone, 4, 2, v=True)
    for y in range(0, 4):
        f.px(5 - y // 2, y, lit(jac, 0.12))
        f.px(10 + y // 2, y, lit(jac, 0.12))
    f.rect(11, 8, 3, 3, lit(jac, -0.10))
    f.hline(8, 11, 13, lit(jac, -0.22))
    for i in range(14):                                       # the camera's strap
        f.px(3 + i * 10 // 14, 1 + i, (30, 30, 32))
    arms(a, jac, tone, cuff=lit(jac, -0.12))
    legs(a, (60, 68, 92), (62, 50, 42), laces=(170, 164, 150))
    return a

def judge(n):
    a = Art(n)
    tone = TONES['pale']
    head(a, tone, blush=False)
    f = a.f('HEAD', 'front')
    for x0 in (2, 10):                                        # black eyes with a white point in each
        f.rect(x0, 7, 4, 3, (10, 10, 12))
        f.px(x0 + 2 if x0 == 2 else x0 + 1, 8, (250, 250, 250))
        f.hline(6, x0, x0 + 3, (60, 50, 50))
        f.px(x0 if x0 == 2 else x0 + 3, 5, (60, 50, 50))
    f.hline(4, 2, 5, (196, 186, 150))
    f.hline(4, 10, 13, (196, 186, 150))
    nose(a, tone)
    mouth(a, (120, 26, 40), x0=6, x1=9)
    hair(a, (234, 226, 196), 'part', side=16, back=16, seed=6, down=12, curtains=True)
    robe = (44, 44, 54)
    torso(a, robe)
    f = a.f('BODY', 'front')
    for y in range(0, 8):                                     # the white at her throat
        w = 3 - y // 3
        for x in range(8 - w, 8 + w):
            f.px(x, y, lit(WHITE, 0.0 - 0.03 * y - (0.10 if (x + y) % 2 else 0)))
    f.px(7, 1, (160, 24, 36))
    f.px(8, 1, (160, 24, 36))
    for y in range(9, 24, 4):
        f.px(8, y, (212, 176, 70))
    for y in range(8, 24):
        f.relight(7, y, -0.12)
    a.ring('BODY', 16, 17, (60, 18, 26))
    f.rect(7, 16, 2, 2, (212, 176, 70))
    arms(a, robe, tone, hand=(30, 30, 34), cuff=(60, 18, 26))
    legs(a, (30, 30, 36), (20, 20, 24), boot=5)
    for part in ('RPANTS', 'LPANTS'):                         # the robe, to the knee
        for side in SIDES:
            p = a.f(part, side)
            p.cloth(robe, SIDE_K[side] - 0.02, 0.10, 0.02, h=13)
            for x in range(0, p.w, 3):
                for y in range(1, 13):
                    p.relight(x, y, -0.08)
            p.relight_rect(0, 12, p.w, 1, -0.12)
    return a

def runner(n):
    a = Art(n)
    tone = TONES['tan']
    head(a, tone)
    hair(a, (44, 34, 28), 'buzz', side=5, back=7, volume=False, seed=7, thin=0.55)
    nose(a, tone)
    f = a.f('HEAD', 'front')
    f.rect(6, 12, 4, 2, (60, 26, 26))                         # mouth open, dry
    f.hline(12, 6, 9, (200, 190, 170))
    rag = (204, 196, 178)
    for side in SIDES:                                        # a rag tied over the eyes
        g = a.f('HAT', side)
        g.cloth(rag, SIDE_K[side], 0.06, 0.03, y=6, h=4)
        g.hline(6, 0, 15, lit(rag, -0.16))
        g.hline(9, 0, 15, lit(rag, -0.2))
    g = a.f('HAT', 'front')
    for x0 in (3, 11):
        g.ellipse(x0 + 0.5, 8, 1.8, 1.3, (110, 40, 34))
        g.vline(x0, 9, 9, (110, 40, 34))
        f.vline(x0, 10, 11 + (x0 == 3), (120, 44, 38))
    b = a.f('HAT', 'back')
    b.rect(7, 6, 3, 4, lit(rag, -0.2))
    b.vline(6, 10, 13, lit(rag, -0.1))
    b.vline(10, 10, 14, lit(rag, -0.14))
    vest = (176, 178, 172)
    torso(a, tone, grain=0.012)
    for side in SIDES:
        v = a.f('BODY', side)
        v.cloth(vest, SIDE_K[side], 0.14, 0.02)
    v = a.f('BODY', 'front')
    for y in range(0, 5):                                     # cut low at the neck and the arms
        for x in range(5 - y // 2 + y, 11 + y // 2 - y):
            pass
    for y in range(0, 4):
        for x in range(5 + y, 11 - y):
            v.px(x, y, lit(tone, -0.06 - 0.03 * y))
        v.px(0, y, lit(tone, -0.1))
        v.px(15, y, lit(tone, -0.1))
    v.rect(3, 8, 10, 8, (236, 234, 226))                      # the number, still pinned on
    v.hline(8, 3, 12, (190, 188, 180))
    v.hline(15, 3, 12, (190, 188, 180))
    for i, d in enumerate('27'):
        for r, bits in enumerate(DIGITS[d]):
            for c_, bit in enumerate(bits):
                if bit == '1':
                    v.px(4 + i * 5 + c_, 9 + r, (24, 24, 28))
    for x, y in ((3, 8), (12, 8), (3, 15), (12, 15)):
        v.px(x, y, (150, 150, 156))
    blood(v, 11, 19, 1.3, a.r, 1, (110, 50, 40))
    arms(a, None, tone)
    for part in ('RARM', 'LARM'):
        g = a.f(part, 'front')
        for x, y, l in ((1, 6, 4), (4, 13, 3), (2, 17, 3)):
            g.line(x, y, x + l, y + 1, (160, 70, 60))
    legs(a, (40, 46, 66), None, tone=tone, shorts=9)
    for part in ('RLEG', 'LLEG'):
        for side in SIDES:
            g = a.f(part, side)
            g.relight_rect(0, 20, g.w, 4, -0.22)
            for x in range(g.w):
                g.px(x, 23, (70, 50, 40))
        g = a.f(part, 'front')
        g.line(2, 12, 5, 14, (160, 70, 60))
        g.line(4, 16, 5, 18, (150, 64, 54))
        for x in (1, 3, 5):
            g.relight(x, 23, -0.2)
        a.f(part, 'right' if part == 'RLEG' else 'left').vline(4, 0, 8, (226, 226, 220))
    return a

def nathan(n):
    a = Art(n)
    tone, hd = TONES['pale'], (48, 48, 58)
    head(a, tone)
    hood(a, hd)
    m = mask(a, (206, 204, 198))                              # a blank face with two holes cut in it
    for x0 in (4, 9):
        m.rect(x0, 7, 3, 2, (14, 14, 16))
        m.hline(9, x0, x0 + 2, (150, 148, 142))
    m.hline(12, 5, 10, (96, 94, 90))
    for x in (5, 7, 9):
        m.px(x, 11, (120, 118, 112))
        m.px(x + 1, 13, (120, 118, 112))
    m.poly([(3, 4), (4, 5), (4, 6), (5, 6)], (130, 128, 124))
    hoodie(a, hd, zipper=True, strings=False)
    arms(a, hd, tone, hand=(22, 22, 26))
    a.ring('LARM', 5, 6, (214, 212, 206))
    legs(a, (44, 46, 56), (26, 26, 30), boot=3)
    return a

def xvirus(n):
    a = Art(n)
    tone = TONES['pale']
    head(a, tone)
    hair(a, (230, 230, 226), 'messy', side=7, back=10, seed=9)
    rub = (52, 54, 60)
    g = mask(a, rub, 1, 4, 14, 15, chin=False)                # the gas mask
    for side in ('right', 'left', 'back'):
        s = a.f('HAT', side)
        s.rect(0, 6, 16, 2, (38, 40, 44))
        s.rect(0, 12, 16, 2, (38, 40, 44))
    for cx in (4.5, 11.5):
        g.ellipse(cx, 8, 2.6, 2.6, (28, 30, 32))
        g.ellipse(cx, 8, 1.8, 1.8, (96, 214, 84))
        g.px(int(cx - 0.5), 7, (214, 255, 196))
        g.px(int(cx + 0.5), 9, (50, 150, 52))
    g.ellipse(8, 13, 2.6, 2.2, (110, 112, 120))
    g.ellipse(8, 13, 1.6, 1.3, (60, 62, 68))
    g.hline(13, 7, 9, (140, 142, 150))
    coat = (224, 226, 218)
    torso(a, (44, 70, 72))
    for side in SIDES:
        a.f('JACKET', side).cloth(coat, SIDE_K[side], 0.14, 0.02)
    a.f('JACKET', 'top').cloth(coat, SIDE_K['top'], 0, 0.02)
    j = a.f('JACKET', 'front')
    for y in range(0, 24):
        w = max(1, 3 - y // 5)
        for x in range(8 - w, 8 + w):
            j.clear(x, y)
        j.relight(8 - w - 1, y, -0.12)
        j.relight(8 + w, y, -0.12)
    for y in range(0, 6):
        j.px(4 - y // 3, y, lit(coat, 0.10))
        j.px(11 + y // 3, y, lit(coat, 0.10))
    j.rect(11, 9, 3, 4, lit(coat, -0.06))
    j.hline(9, 11, 13, lit(coat, -0.2))
    j.px(12, 8, (40, 90, 190))
    j.px(13, 8, (190, 40, 40))
    for x, y, r in ((4, 13, 2.2), (12, 18, 1.5), (5, 4, 1.2)):
        blood(j, x, y, r, a.r, 2, (86, 170, 66))
    blood(a.f('JACKET', 'back'), 9, 10, 2.4, a.r, 3, (86, 170, 66))
    arms(a, coat, tone, hand=(26, 26, 30), cuff=lit(coat, -0.1))
    a.ring('RARM', 6, 8, (86, 170, 66))
    legs(a, (46, 48, 56), (28, 28, 32), boot=4)
    for part in ('RPANTS', 'LPANTS'):
        for side in SIDES:
            if (part == 'RPANTS' and side == 'left') or (part == 'LPANTS' and side == 'right'):
                continue
            p = a.f(part, side)
            p.cloth(coat, SIDE_K[side] - 0.03, 0.08, 0.02, h=9)
            p.relight_rect(0, 8, p.w, 1, -0.14)
    blood(a.f('RPANTS', 'front'), 3, 4, 1.4, a.r, 2, (86, 170, 66))
    return a

def hoodie_(n):
    a = Art(n)
    tone, c = TONES['light'], (206, 166, 56)
    head(a, tone)
    hood(a, c, shadow=False)
    f = a.f('HEAD', 'front')                                  # black cloth, and a face sewn on it in red
    f.cloth((20, 20, 24), 0, 0.08, 0.03)
    f.relight_rect(2, 3, 12, 2, -0.3)
    red = (196, 30, 34)
    for x0 in (3, 10):
        f.rect(x0, 7, 3, 2, red)
        f.px(x0 + 1, 7, (236, 80, 70))
    f.poly([(4, 14), (5, 13), (7, 12), (8, 12), (10, 13), (11, 14)], red)
    for x in (5, 7, 9, 11):
        f.px(x, 11 if 6 < x < 10 else 12, (120, 16, 20))
    hoodie(a, c)
    arms(a, c, tone, hand=(24, 24, 28), cuff=lit(c, -0.14))
    legs(a, (60, 70, 96), (40, 36, 36), laces=(190, 186, 176))
    return a

def cat_hunter(n):
    a = Art(n)
    tone = TONES['tan']
    head(a, tone)
    hair(a, (40, 30, 26), 'part', side=16, back=16, seed=11, down=10, curl=True, curtains=True)
    f = a.f('HEAD', 'front')
    f.line(10, 13, 13, 15, lit(tone, 0.2))                    # old scars, where the mask has broken away
    f.px(12, 13, lit(tone, -0.3))
    m = mask(a, (238, 236, 228), 2, 2, 13, 14)                # a white cat's face
    for x, y in ((2, 2), (3, 2), (2, 1), (13, 2), (12, 2), (13, 1)):
        m.px(x, y, (238, 236, 228))
    t = a.f('HAT', 'top')
    for x in (2, 3, 12, 13):
        t.px(x, 15, (238, 236, 228))
        t.px(x, 14, (214, 212, 204))
    m.px(2, 2, (226, 160, 170))
    m.px(13, 2, (226, 160, 170))
    for x0, d in ((3, 1), (9, -1)):                           # slanted eyes
        m.hline(6, x0 + (1 if d == 1 else 0), x0 + (3 if d == 1 else 2), (12, 12, 14))
        m.hline(7, x0, x0 + 3, (12, 12, 14))
        m.hline(8, x0 + (0 if d == 1 else 1), x0 + (2 if d == 1 else 3), (12, 12, 14))
        m.px(x0 + 1, 7, (214, 196, 60))
        m.px(x0 + 2, 7, (214, 196, 60))
    m.px(7, 10, (214, 120, 132))
    m.px(8, 10, (214, 120, 132))
    m.poly([(5, 12), (6, 13), (7, 12), (7, 11)], (30, 30, 32))
    m.poly([(10, 12), (9, 13), (8, 12), (8, 11)], (30, 30, 32))
    for y in (10, 12):
        m.hline(y, 3, 4, (150, 148, 144))
        m.hline(y, 11, 12, (150, 148, 144))
    m.poly([(9, 2), (10, 4), (9, 5), (11, 7)], (120, 118, 114))        # cracked
    for x, y in ((11, 13), (12, 13), (12, 12), (13, 12), (12, 14), (11, 14), (13, 11), (10, 14)):
        m.clear(x, y)
    coat = (54, 52, 66)
    torso(a, coat)
    f = a.f('BODY', 'front')
    f.vline(8, 2, 23, lit(coat, -0.2))
    for y in range(4, 22, 4):
        f.px(6, y, (120, 122, 130))
    for y in range(0, 4):
        f.px(5 - y // 2, y, lit(coat, 0.14))
        f.px(10 + y // 2, y, lit(coat, 0.14))
    a.ring('BODY', 15, 16, (70, 50, 36))
    f.rect(7, 15, 2, 2, (170, 172, 180))
    arms(a, coat, tone, cuff=(70, 50, 36), fingers=False)
    steel = (168, 172, 184)
    for part in ('RARM', 'LARM'):                             # the claws
        for side in SIDES:
            g = a.f(part, side)
            g.cloth((60, 62, 70), SIDE_K[side], 0.04, 0.01, y=19, h=2)
            for x in range(g.w):
                g.vline(x, 21, 23, lit(steel, (0.2 if x % 2 == 0 else -0.3) + SIDE_K[side]))
        a.f(part, 'bottom').cloth(steel, -0.1, 0, 0.01)
    legs(a, (38, 38, 46), (24, 24, 28), boot=5)
    for part in ('RPANTS', 'LPANTS'):
        for side in SIDES:
            if (part == 'RPANTS' and side == 'left') or (part == 'LPANTS' and side == 'right'):
                continue
            p = a.f(part, side)
            p.cloth(coat, SIDE_K[side] - 0.03, 0.08, 0.02, h=8)
            p.relight_rect(0, 7, p.w, 1, -0.16)
    return a

def eyeless_jack(n):
    a = Art(n)
    tone, hd = TONES['ash'], (44, 44, 54)
    head(a, tone, blush=False)
    hood(a, hd)
    m = mask(a, (44, 58, 112))                                # the blue mask, and where the eyes aren't
    tar = (8, 8, 10)
    for cx in (5, 10.5):
        m.ellipse(cx, 8, 1.9, 1.7, tar)
    for x, n_ in ((4, 4), (5, 6), (10, 5), (11, 3)):
        m.vline(x, 9, 9 + n_, tar)
        m.px(x, 9 + n_ + 1, (20, 22, 40))
    m.relight_rect(4, 4, 3, 1, 0.12)
    hoodie(a, hd)
    arms(a, hd, tone, cuff=lit(hd, 0.06))
    legs(a, (36, 36, 44), (22, 22, 26), boot=2)
    return a

def jane(n):
    a = Art(n)
    tone = TONES['white']
    head(a, tone, blush=False)
    m = mask(a, (244, 244, 240), 2, 3, 13, 15)                # a white face with black eyes and black lips
    for x0, d in ((3, 1), (9, -1)):
        m.hline(6, x0, x0 + 3, (14, 14, 16))
        m.rect(x0, 7, 4, 2, (14, 14, 16))
        m.px(x0 if d == 1 else x0 + 3, 5, (14, 14, 16))
        m.px(x0 + 1, 7, (70, 70, 78))
    m.hline(12, 6, 9, (14, 14, 16))
    m.hline(13, 7, 8, (14, 14, 16))
    m.px(5, 11, (14, 14, 16))
    m.px(10, 11, (14, 14, 16))
    hair(a, (18, 16, 20), 'bangs', side=16, back=16, seed=13, down=14, volume=False)
    for sd in ('right', 'left', 'back', 'top'):               # and over the edges of it
        a.f('HAT', sd).cloth((18, 16, 20), SIDE_K[sd] + 0.03, 0.05, 0.03)
    h = a.f('HAT', 'front')
    for x in range(16):
        for y in range(0, 3 + (x % 3 == 0)):
            h.px(x, y, strand((18, 16, 20), x, y, 13))
    for y in range(16):
        h.px(0, y, strand((18, 16, 20), 0, y, 13))
        h.px(1, y, strand((18, 16, 20), 1, y, 13))
        h.px(14, y, strand((18, 16, 20), 14, y, 13))
        h.px(15, y, strand((18, 16, 20), 15, y, 13))
    dress = (48, 44, 58)
    torso(a, dress)
    neck(a, tone, 8, 3, v=True)
    f = a.f('BODY', 'front')
    f.poly([(3, 0), (5, 2), (7, 3)], (110, 108, 120))
    f.poly([(12, 0), (10, 2), (8, 3)], (110, 108, 120))
    a.ring('BODY', 13, 14, (92, 16, 30))
    arms(a, dress, tone, hand=(24, 22, 28))
    legs(a, (40, 38, 46), (18, 18, 22))
    for part in ('RPANTS', 'LPANTS'):                         # the skirt of it
        for side in SIDES:
            p = a.f(part, side)
            p.cloth(dress, SIDE_K[side] - 0.02, 0.10, 0.02, h=11)
            for x in range(1, p.w, 2):
                for y in range(1, 11):
                    p.relight(x, y, -0.07)
            p.hline(10, 0, p.w - 1, (110, 108, 120))
    return a

def liu(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (88, 60, 40), 'messy', side=8, back=11, seed=14)
    eyes(a, (60, 130, 76), brow=(70, 46, 30))
    nose(a, tone)
    mouth(a, lit(tone, -0.4))
    f = a.f('HEAD', 'front')
    scar, st = (206, 138, 126), lit(tone, -0.42)             # cut to pieces once, and sewn back together
    f.poly([(0, 10), (1, 11), (3, 12), (4, 13)], scar)
    f.poly([(15, 10), (14, 11), (12, 12), (11, 13)], scar)
    for x, y in ((1, 10), (2, 13), (14, 10), (13, 13)):
        f.px(x, y, st)
    f.poly([(11, 3), (12, 5), (12, 6)], scar)
    f.px(13, 4, st)
    f.px(11, 5, st)
    jac = (54, 60, 74)
    hoodie(a, jac, zipper=True, strings=False, pocket=False)
    arms(a, jac, tone, cuff=lit(jac, -0.14))
    sc1, sc2 = (70, 122, 78), (30, 60, 42)
    for side in SIDES:                                        # the scarf
        j = a.f('JACKET', side)
        for y in range(0, 4):
            for x in range(j.w):
                j.px(x, y, lit(sc1 if (x // 2) % 2 == 0 else sc2, SIDE_K[side] + 0.04 - 0.03 * y))
    j = a.f('JACKET', 'front')
    for y in range(4, 14):
        for x in range(10, 13):
            j.px(x, y, lit(sc1 if (y // 2) % 2 == 0 else sc2, -0.02 * (y - 4) - (0.1 if x == 10 else 0)))
    for x in (10, 12):
        j.px(x, 14, sc2)
    legs(a, (60, 66, 90), (46, 42, 42), laces=(190, 186, 176))
    return a

def nina(n):
    a = Art(n)
    tone = TONES['white']
    head(a, tone, blush=False)
    f = a.f('HEAD', 'front')
    dark_sockets(f, a_=0.7)
    for x0 in (2, 10):
        f.rect(x0, 7, 4, 3, (244, 244, 240))
        f.rect(x0 + 1, 8, 2, 2, (150, 90, 190))
        f.px(x0 + 2 if x0 == 2 else x0 + 1, 8, (12, 12, 14))
        f.px(x0 if x0 == 2 else x0 + 3, 6, (14, 14, 16))
    nose(a, tone)
    smile_cut(f)
    hair(a, (20, 18, 24), [9, 6, 5, 4, 4, 3, 3, 3, 3, 3, 4, 4, 5, 5, 6, 9], side=16, back=16, seed=15, down=12, curtains=True)
    bow = (226, 40, 96)
    h = a.f('HAT', 'front')                                   # the bow
    for x, y in ((9, 1), (10, 0), (10, 1), (10, 2), (11, 1), (12, 1), (13, 0), (13, 1), (13, 2), (14, 1)):
        h.px(x, y, bow if x != 11 and x != 12 else lit(bow, -0.3))
    h.px(10, 0, lit(bow, 0.3))
    t = a.f('HAT', 'top')
    t.rect(9, 12, 2, 4, bow)
    t.rect(13, 12, 2, 4, bow)
    t.rect(11, 13, 2, 2, lit(bow, -0.3))
    c = (138, 62, 172)
    hoodie(a, c, hood_down=False)
    arms(a, c, tone, cuff=lit(c, -0.16))
    blood(a.f('BODY', 'front'), 5, 8, 2.0, a.r, 2)
    blood(a.f('BODY', 'front'), 12, 17, 1.3, a.r, 1)
    legs(a, (26, 24, 32), (214, 52, 110), sole=(236, 236, 232), laces=(236, 236, 232))
    for part in ('RLEG', 'LLEG'):                             # striped to the thigh
        for y0 in range(7, 19, 4):
            a.ring(part, y0, y0 + 1, c)
    for part in ('RPANTS', 'LPANTS'):                         # and a short pleated skirt
        for side in SIDES:
            p = a.f(part, side)
            p.cloth((30, 28, 38), SIDE_K[side], 0.08, 0.02, h=6)
            for x in range(1, p.w, 2):
                for y in range(0, 6):
                    p.relight(x, y, -0.12)
            p.hline(5, 0, p.w - 1, lit(c, -0.1))
    return a

def kagekao(n):
    a = Art(n)
    tone, hd = TONES['pale'], (48, 48, 58)
    head(a, tone)
    hair(a, (22, 20, 24), 'wild', side=9, back=12, seed=16)
    m = mask(a, WHITE, 2, 3, 13, 15)                          # half one thing and half the other
    for y in range(3, 16):
        for x in range(8, 14):
            if m.get(x, y):
                m.px(x, y, lit((22, 22, 26), 0.08 - 0.006 * y))
    red = (206, 30, 36)
    m.poly([(3, 8), (4, 7), (5, 7), (6, 8)], (16, 16, 18))    # laughing
    m.poly([(3, 12), (4, 13), (6, 13), (7, 12)], (16, 16, 18))
    m.px(4, 12, (16, 16, 18))
    m.poly([(9, 7), (10, 8), (11, 8), (12, 7)], red)          # and not
    m.poly([(8, 13), (9, 12), (11, 12), (12, 13)], red)
    m.px(11, 9, red)
    m.vline(11, 10, 10, (120, 16, 20))
    hoodie(a, hd)
    arms(a, hd, tone, cuff=lit(hd, 0.05))
    for part in ('RARM', 'LARM'):                             # gloves with the fingers out
        a.ring(part, 20, 21, (20, 20, 24))
    for side in SIDES:                                        # the scarf
        j = a.f('JACKET', side)
        for y in range(0, 4):
            for x in range(j.w):
                j.px(x, y, lit((170, 170, 176) if (x // 2) % 2 == 0 else (56, 56, 62), SIDE_K[side] + 0.04 - 0.03 * y))
    j = a.f('JACKET', 'back')
    for y in range(4, 13):
        for x in range(4, 7):
            j.px(x, y, lit((170, 170, 176) if (y // 2) % 2 == 0 else (56, 56, 62), -0.1))
    legs(a, (40, 40, 48), (22, 22, 26), boot=2)
    return a

def laughing_jack(n):
    a = Art(n)
    tone = (244, 244, 240)
    head(a, tone, blush=False)
    f = a.f('HEAD', 'front')
    for cx in (3.5, 11.5):
        f.ellipse(cx, 7.8, 2.3, 2.1, (12, 12, 14))
    for x0 in (2, 10):
        f.rect(x0 + 1, 7, 2, 2, (236, 240, 244))
        f.px(x0 + 2 if x0 == 2 else x0 + 1, 8, (10, 10, 12))
    h = a.f('HAT', 'front')                                   # the nose: a striped cone
    for y in (8, 9, 10):
        for x in (7, 8):
            h.px(x, y, (14, 14, 16) if y % 2 == 0 else (240, 240, 236))
    ink = (12, 12, 14)
    f.hline(11, 2, 13, ink)                                   # all teeth, and every one a point
    f.px(1, 10, ink)
    f.px(14, 10, ink)
    f.hline(12, 2, 13, ink)
    f.hline(12, 3, 12, (238, 236, 226))
    for x in range(3, 13):
        f.px(x, 13, (226, 222, 210) if x % 2 else ink)
    f.hline(14, 3, 12, ink)
    f.px(2, 13, ink)
    f.px(13, 13, ink)
    hair(a, (16, 16, 20), [8, 6, 5, 4, 4, 3, 3, 2, 2, 3, 3, 4, 4, 5, 6, 8], side=11, back=14, seed=17)
    coat = (24, 24, 30)
    torso(a, coat)
    for y0 in (6, 10, 14, 18):                                # bound round the middle
        a.ring('BODY', y0, y0 + 1, (196, 194, 186))
        a.f('BODY', 'front').hline(y0 + 1, 0, 15, (150, 148, 142))
    f = a.f('BODY', 'front')
    f.px(4, 7, (120, 16, 20))
    f.px(11, 15, (120, 16, 20))
    neck(a, tone, 4, 2)
    arms(a, coat, tone, hand=(16, 16, 20), fingers=False)
    for part in ('RARM', 'LARM'):                             # striped to the fingers
        for y0 in range(4, 20, 4):
            a.ring(part, y0, y0 + 1, (236, 236, 232))
        for side in SIDES:                                    # feathers at the shoulder
            s = a.f('RSLEEVE' if part == 'RARM' else 'LSLEEVE', side)
            for x in range(s.w):
                n_ = 3 + (x * 3 + (2 if part == 'RARM' else 0)) % 3
                for y in range(n_):
                    s.px(x, y, lit((40, 40, 48), 0.25 - 0.1 * y) if (x + y) % 2 else (16, 16, 20))
        a.f('RSLEEVE' if part == 'RARM' else 'LSLEEVE', 'top').cloth((34, 34, 42), 0.1, 0, 0.06)
        for side in ('front', 'back'):                        # fingers that end in points
            g = a.f(part, side)
            for x in (1, 3, 5, 7):
                g.px(x, 23, (70, 70, 78))
    legs(a, coat, (14, 14, 18), boot=3)
    for part in ('RLEG', 'LLEG'):
        for y0 in range(8, 20, 4):
            a.ring(part, y0, y0 + 1, (236, 236, 232))
    return a

def painter(n):
    a = Art(n)
    tone = TONES['pale']
    head(a, tone)
    hair(a, (28, 24, 26), 'sweep', side=8, back=11, seed=18)
    m = mask(a, (244, 242, 236), 2, 4, 13, 15)                # a white mask, and a smile put on it with a finger
    for x0 in (4, 10):
        m.rect(x0, 7, 2, 3, (16, 16, 18))
    m.poly([(3, 11), (4, 12), (6, 13), (9, 13), (11, 12), (12, 11)], BLOOD)
    m.hline(13, 6, 9, GORE)
    for x, n_ in ((4, 2), (7, 3), (11, 2)):
        m.vline(x, 13, 13 + n_ - 1, BLOOD)
    jac = (46, 66, 128)
    torso(a, jac)
    f = a.f('BODY', 'front')
    for y in range(0, 9):                                     # shirt, collar and tie
        w = 3 - y // 3
        for x in range(8 - w, 8 + w):
            f.px(x, y, lit(WHITE, -0.02 * y))
    f.vline(7, 1, 8, (24, 24, 28))
    f.vline(8, 1, 8, (40, 40, 46))
    for y in range(0, 9):
        f.px(8 - (3 - y // 3) - 1, y, lit(jac, 0.14))
        f.px(8 + (3 - y // 3), y, lit(jac, 0.14))
    for y in (11, 15, 19):
        f.px(7, y, (204, 176, 80))
    f.vline(8, 9, 23, lit(jac, -0.18))
    f.rect(11, 4, 2, 2, (244, 212, 50))                       # the badge
    f.px(11, 4, (40, 40, 30))
    f.px(12, 4, (40, 40, 30))
    arms(a, jac, tone, hand=(22, 22, 26), cuff=lit(jac, -0.14))
    blood(f, 4, 14, 1.8, a.r, 2)
    blood(a.f('RARM', 'front'), 4, 16, 1.6, a.r, 2)
    for side in ('front', 'back'):
        a.f('RARM', side).rect(1, 21, 6, 3, lit(BLOOD, 0.05))
    legs(a, (28, 28, 34), (20, 20, 24))
    return a

def scars(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (64, 54, 48), 'buzz', side=5, back=7, volume=False, seed=19, thin=0.6)
    eyes(a, (90, 80, 70), brow=(54, 44, 40), angry=True)
    nose(a, tone)
    mouth(a, lit(tone, -0.42), x0=5, x1=10)
    stubble(a, (70, 60, 56), 0.34)
    f = a.f('HEAD', 'front')
    sc, sd = lit(tone, 0.26), (158, 86, 82)
    f.poly([(3, 3), (4, 6), (4, 10), (5, 12)], sc)
    f.px(5, 6, sd)
    f.px(3, 10, sd)
    f.poly([(11, 11), (13, 13)], sc)
    vest = (62, 62, 68)
    torso(a, tone, grain=0.012)
    for side in SIDES:
        a.f('BODY', side).cloth(vest, SIDE_K[side], 0.14, 0.02)
    f = a.f('BODY', 'front')
    for y in range(0, 4):
        for x in range(5 + y, 11 - y):
            f.px(x, y, lit(tone, -0.06 - 0.03 * y))
        f.px(0, y, lit(tone, -0.1))
        f.px(15, y, lit(tone, -0.1))
    arms(a, None, tone)
    for part in ('RARM', 'LARM'):                             # arms that are more scar than arm
        for side in SIDES:
            g = a.f(part, side)
            for i in range(3):
                x, y = a.r.randrange(0, max(1, g.w - 4)), 2 + i * 6 + a.r.randrange(0, 3)
                dx, dy = a.r.choice(((5, 1), (4, 2), (5, -1), (3, 3)))
                g.line(x, y + 1, x + dx, y + dy + 1, lit(tone, -0.16))
                g.line(x, y, x + dx, y + dy, lit(tone, 0.30))
    legs(a, (88, 88, 68), (44, 38, 34), boot=4)
    for part in ('RLEG', 'LLEG'):                             # pockets on the thigh
        g = a.f(part, 'right' if part == 'RLEG' else 'left')
        g.rect(2, 6, 5, 5, lit((88, 88, 68), -0.10))
        g.hline(6, 2, 6, lit((88, 88, 68), -0.24))
        g.hline(8, 2, 6, lit((88, 88, 68), -0.2))
    a.ring('BODY', 22, 23, (40, 32, 28))
    a.f('BODY', 'front').rect(7, 22, 2, 2, (170, 160, 120))
    return a

def masky(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (56, 40, 30), 'short', side=9, back=11, seed=20)
    m = mask(a, (240, 238, 232), 2, 3, 13, 15)                # the mask: brows, eyes and lips painted on in black
    ink = (16, 16, 18)
    m.poly([(3, 6), (4, 5), (6, 5)], ink)
    m.poly([(12, 6), (11, 5), (9, 5)], ink)
    for x0 in (3, 9):
        m.rect(x0, 7, 4, 2, ink)
        m.hline(9, x0 + 1, x0 + 2, ink)
        m.px(x0 + 1, 7, (60, 60, 66))
    m.px(7, 10, (200, 198, 190))
    m.px(8, 10, (190, 188, 180))
    m.hline(12, 6, 9, ink)
    m.hline(13, 7, 8, ink)
    jac = (192, 154, 86)
    torso(a, (44, 44, 50))
    for side in SIDES:
        a.f('JACKET', side).cloth(jac, SIDE_K[side], 0.14, 0.02)
    a.f('JACKET', 'top').cloth(jac, SIDE_K['top'], 0, 0.02)
    j = a.f('JACKET', 'front')
    for y in range(0, 24):                                    # open down the front
        w = 2 if y < 16 else 1
        for x in range(8 - w, 8 + w):
            j.clear(x, y)
        j.relight(8 - w - 1, y, -0.14)
        j.relight(8 + w, y, -0.14)
    for y in range(0, 5):                                     # the collar
        j.px(5 - y // 2, y, lit(jac, 0.12))
        j.px(4 - y // 2, y, lit(jac, 0.08))
        j.px(10 + y // 2, y, lit(jac, 0.12))
        j.px(11 + y // 2, y, lit(jac, 0.08))
    for x0 in (1, 11):                                        # chest pockets
        j.rect(x0, 7, 4, 4, lit(jac, -0.07))
        j.hline(7, x0, x0 + 3, lit(jac, -0.22))
        j.px(x0 + 1, 8, (120, 100, 60))
    for x in range(16):
        j.relight(x, 22, -0.10)
        j.relight(x, 23, -0.14)
    neck(a, tone, 4, 2, v=True)
    arms(a, jac, tone, cuff=lit(jac, -0.16))
    legs(a, (50, 54, 70), (64, 46, 34), boot=3)
    return a

def deadhead(n):
    a = Art(n)
    tone, hd = TONES['pale'], (48, 48, 58)
    head(a, tone)
    hood(a, hd)
    bone = (230, 222, 198)
    m = mask(a, bone, 2, 3, 13, 15)                           # a skull
    ink = (14, 14, 16)
    for cx in (4.6, 10.4):
        m.ellipse(cx, 7.5, 2.0, 2.0, ink)
    m.px(7, 10, ink)
    m.px(8, 10, ink)
    m.px(7, 9, ink)
    m.px(8, 9, ink)
    m.px(7, 11, (90, 84, 70))
    m.px(8, 11, (90, 84, 70))
    m.hline(13, 4, 11, ink)
    for x in range(4, 12):
        m.px(x, 12, bone if x % 2 == 0 else (150, 144, 124))
        m.px(x, 14, lit(bone, -0.12) if x % 2 == 0 else (120, 114, 98))
    m.relight_rect(3, 10, 2, 2, -0.14)                        # under the cheekbones
    m.relight_rect(11, 10, 2, 2, -0.14)
    m.poly([(6, 3), (6, 4), (5, 5)], (150, 144, 124))
    hoodie(a, hd)
    arms(a, hd, tone, hand=(22, 22, 26))
    lk, dk = (176, 180, 190), (92, 96, 108)
    j = a.f('JACKET', 'front')                                # the chain, shoulder to hip
    for i in range(16):
        y = 2 + i
        j.px(i, y, lk if i % 2 == 0 else dk)
        j.px(i, y + 1, dk if i % 2 == 0 else lk)
    j = a.f('JACKET', 'back')
    for i in range(16):
        y = 17 - i
        j.px(i, y, lk if i % 2 == 0 else dk)
        j.px(i, y + 1, dk if i % 2 == 0 else lk)
    for side in SIDES:                                        # and round and round one arm
        s = a.f('RSLEEVE', side)
        for y0 in (11, 14, 17):
            for x in range(s.w):
                s.px(x, y0 + (x // 3), lk if x % 2 == 0 else dk)
    legs(a, (42, 42, 50), (24, 24, 28), boot=4)
    for part in ('RLEG', 'LLEG'):
        g = a.f(part, 'right' if part == 'RLEG' else 'left')
        g.rect(2, 6, 5, 5, lit((42, 42, 50), -0.12))
        g.hline(6, 2, 6, lit((42, 42, 50), -0.3))
    return a

def firebrand(n):
    a = Art(n)
    char, cloak = (22, 18, 18), (34, 26, 24)
    head(a, char, blush=False)
    hood(a, cloak, rim=4, shadow=False)
    f = a.f('HEAD', 'front')
    f.cloth((14, 11, 11), 0, 0.02, 0.03)                      # nothing there but two pinholes
    for cx in (5, 10):
        for dx, dy, al in ((0, 0, 1.0), (-1, 0, 0.55), (1, 0, 0.55), (0, -1, 0.55), (0, 1, 0.55), (-1, -1, 0.2), (1, 1, 0.2), (-1, 1, 0.2), (1, -1, 0.2)):
            f.px(cx + dx, 8 + dy, (255, 150, 40) if (dx, dy) != (0, 0) else (255, 244, 200), al)
    coat = (88, 40, 28)
    torso(a, coat)
    ember, hot = (236, 110, 30), (255, 214, 120)
    def scorch(g, rows):
        for x in range(g.w):
            top = g.h - rows + a.r.randint(0, rows // 2)
            for y in range(top, g.h):
                g.px(x, y, lit(char, 0.05 - 0.01 * (y - top)))
            g.px(x, top, hot if a.r.random() < 0.35 else ember)
            if a.r.random() < 0.5:
                g.px(x, top - 1, ember, 0.6)
    def cracks(g, k):
        for i in range(k):
            x, y = a.r.randrange(1, g.w - 1), a.r.randrange(2, g.h - 6)
            pts = [(x, y)]
            for _ in range(a.r.randint(2, 4)):
                x, y = x + a.r.choice((-1, 0, 1)), y + 1
                pts.append((x, y))
            g.poly(pts, ember)
            g.px(*pts[len(pts) // 2], hot)
    for side in SIDES:
        g = a.f('BODY', side)
        cracks(g, 3 if side in ('front', 'back') else 1)
    arms(a, coat, char, hand=char, fingers=False)
    for part in ('RARM', 'LARM'):
        for side in SIDES:
            g = a.f(part, side)
            cracks(g, 1)
            scorch(g, 9)
        for side in ('front', 'back'):
            g = a.f(part, side)
            for x in (1, 3, 5):
                g.px(x, 23, ember)
    legs(a, (42, 30, 28), (20, 17, 17), boot=4)
    for part in ('RPANTS', 'LPANTS'):                         # the coat's burnt away at the hem
        for side in SIDES:
            p = a.f(part, side)
            p.cloth(coat, SIDE_K[side] - 0.04, 0.10, 0.02, h=12)
            for x in range(p.w):
                end = a.r.randint(7, 11)
                for y in range(end + 1, 12):
                    p.clear(x, y)
                p.px(x, end, hot if a.r.random() < 0.35 else ember)
                for y in range(max(0, end - a.r.randint(2, 4)), end):
                    p.px(x, y, lit(char, 0.04))
    return a

def swain(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    hair(a, (40, 30, 28), 'wild', side=10, back=12, seed=23, curl=True)
    gold, ivory = (206, 168, 74), (240, 228, 190)
    m = mask(a, ivory, 2, 3, 13, 15)                          # the laughing mask off a theatre wall
    ink = (18, 16, 16)
    for x0, d in ((3, 1), (9, -1)):                           # eyes shut up with laughing
        m.poly([(x0, 8), (x0 + 1, 7), (x0 + 2, 7), (x0 + 3, 8)], ink)
        m.hline(5, x0 + (0 if d == 1 else 1), x0 + (2 if d == 1 else 3), gold)
        m.px(x0 + (3 if d == 1 else 0), 4, gold)
    for y, x0, x1 in ((10, 3, 12), (11, 3, 12), (12, 4, 11), (13, 5, 10), (14, 6, 9)):
        m.hline(y, x0, x1, ink)
    m.hline(10, 4, 11, (236, 230, 214))
    m.px(2, 9, gold)
    m.px(13, 9, gold)
    m.poly([(2, 10), (3, 12), (4, 13), (5, 14)], gold)
    m.poly([(13, 10), (12, 12), (11, 13), (10, 14)], gold)
    m.px(4, 10, (226, 150, 140))
    m.px(11, 10, (226, 150, 140))
    coat = (126, 24, 40)
    torso(a, coat)
    f = a.f('BODY', 'front')
    for y in range(0, 7):                                     # the cravat
        w = 3 - y // 3
        for x in range(8 - w, 8 + w):
            f.px(x, y, lit(WHITE, -0.03 * y - (0.10 if (x + y) % 2 else 0)))
    for y in range(0, 7):
        f.px(8 - (3 - y // 3) - 1, y, lit(coat, 0.16))
        f.px(8 + (3 - y // 3), y, lit(coat, 0.16))
    for y in (9, 13, 17, 21):                                 # two rows of gold buttons
        f.px(5, y, gold)
        f.px(10, y, gold)
        f.px(5, y + 1, lit(gold, -0.3))
        f.px(10, y + 1, lit(gold, -0.3))
    f.vline(8, 7, 23, lit(coat, -0.2))
    arms(a, coat, tone, hand=WHITE, cuff=gold)
    for part in ('RSLEEVE', 'LSLEEVE'):                       # gold at the shoulder
        a.f(part, 'top').cloth(gold, 0.08, 0, 0.03)
        for side in SIDES:
            s = a.f(part, side)
            s.hline(0, 0, s.w - 1, gold)
            for x in range(0, s.w, 2):
                s.px(x, 1, lit(gold, -0.2))
    legs(a, (26, 26, 32), (18, 18, 22))
    for part in ('RLEG', 'LLEG'):
        a.f(part, 'right' if part == 'RLEG' else 'left').vline(4, 0, 19, lit(coat, -0.05))
    for part in ('RPANTS', 'LPANTS'):                         # tails
        p = a.f(part, 'back')
        for y in range(0, 12):
            for x in range(y // 4, 8 - y // 6):
                p.px(x if part == 'LPANTS' else 7 - x, y, lit(coat, -0.10 - 0.012 * y))
    return a

def observer(n):
    a = Art(n)
    tone = TONES['pale']
    head(a, tone, blush=False)
    hair(a, (36, 32, 34), 'neat', side=7, back=10, seed=24)
    f = a.f('HEAD', 'front')
    f.hline(5, 2, 5, (36, 32, 34))
    f.hline(5, 10, 13, (36, 32, 34))
    nose(a, tone)
    f.rect(3, 12, 10, 3, (50, 14, 18))                        # the grin
    f.rect(4, 12, 8, 2, (240, 238, 228))
    for x in (5, 7, 9, 11):
        f.vline(x, 12, 13, (160, 154, 140))
    f.px(2, 11, (50, 14, 18))
    f.px(13, 11, (50, 14, 18))
    g = a.f('HAT', 'front')                                   # glasses, with the light on them
    for x0 in (1, 9):
        g.rect(x0, 6, 6, 5, (22, 22, 26))
        for j in range(3):
            for i in range(4):
                g.px(x0 + 1 + i, 7 + j, lit((196, 222, 236), 0.5 - 0.16 * (i + j)))
    g.hline(7, 7, 8, (22, 22, 26))
    for side in ('right', 'left'):
        a.f('HAT', side).hline(7, 6 if side == 'right' else 0, 15 if side == 'right' else 9, (22, 22, 26))
    hd = (44, 44, 54)
    hoodie(a, hd, pocket=False, strings=False, zipper=True, hood_down=True)
    j = a.f('BODY', 'front')                                  # the eye
    eye = (232, 232, 228)
    j.poly([(3, 11), (5, 9), (7, 8), (8, 8), (10, 9), (12, 11)], eye)
    j.poly([(3, 11), (5, 13), (7, 14), (8, 14), (10, 13), (12, 11)], eye)
    j.rect(7, 10, 2, 3, eye)
    j.px(7, 11, (22, 22, 26))
    j.px(8, 11, (22, 22, 26))
    arms(a, hd, tone, cuff=lit(hd, 0.06))
    legs(a, (52, 54, 64), (30, 30, 34), laces=(200, 198, 190))
    return a

def cursor(n):
    a = Art(n)
    tone = TONES['pale']
    head(a, tone)
    hc = (46, 36, 52)
    hair(a, hc, 'bangs', side=9, back=9, seed=25)
    b = a.f('HAT', 'back')                                    # pinned up at the back
    b.ellipse(7.5, 4, 3.4, 3.0, lit(hc, 0.06))
    b.ellipse(7.5, 4, 1.6, 1.4, lit(hc, -0.14))
    f = a.f('HEAD', 'front')
    ink = (14, 12, 14)
    for x0 in (2, 10):                                        # a cross where each eye was
        for i in range(4):
            f.px(x0 + i, 8 + i - 1, ink)
            f.px(x0 + 3 - i, 8 + i - 1, ink)
        f.vline(x0 + 1, 11, 12, (120, 30, 36), 0.7)
    nose(a, tone)
    mouth(a, (130, 60, 70), x0=7, x1=8)
    sw = (128, 130, 142)
    torso(a, sw)
    for side in SIDES:                                        # a roll neck, ribbed
        g = a.f('BODY', side)
        for x in range(g.w):
            for y in range(0, 3):
                g.px(x, y, lit(sw, SIDE_K[side] + (0.10 if x % 2 else -0.04)))
            for y in range(21, 24):
                g.px(x, y, lit(sw, SIDE_K[side] - (0.14 if x % 2 else 0.04)))
    j = a.f('BODY', 'front')                                  # the pointer
    arrow = ['1......', '11.....', '111....', '1111...', '11111..', '111111.', '1111...', '1..11..', '...11..']
    for r, bits in enumerate(arrow):
        for c_, bit in enumerate(bits):
            if bit == '1':
                j.px(5 + c_, 6 + r, WHITE)
    for r, bits in enumerate(arrow):
        for c_, bit in enumerate(bits):
            if bit == '1':
                for dx, dy in ((1, 0), (0, 1), (-1, 0), (0, -1)):
                    if j.get(5 + c_ + dx, 6 + r + dy) != tuple(int(v) for v in WHITE):
                        j.px(5 + c_ + dx, 6 + r + dy, (30, 30, 36))
    arms(a, sw, tone, cuff=lit(sw, -0.14))
    legs(a, (44, 42, 54), (26, 24, 30), boot=6)
    for part in ('RPANTS', 'LPANTS'):
        for side in SIDES:
            p = a.f(part, side)
            p.cloth((30, 28, 36), SIDE_K[side], 0.08, 0.02, h=8)
            p.relight_rect(0, 7, p.w, 1, -0.2)
    return a

def persolus(n):
    a = Art(n)
    tone = TONES['light']
    head(a, tone)
    grey = (178, 178, 172)
    hair(a, grey, 'part', side=16, back=16, volume=False, seed=26)
    eyes(a, (120, 132, 144), brow=grey, bags=0.4)
    nose(a, tone)
    f = a.f('HEAD', 'front')
    for x, y in ((3, 5), (4, 5), (11, 5), (12, 5), (1, 9), (14, 9)):   # lined
        f.relight(x, y, -0.14)
    cloak = (96, 76, 54)
    hood(a, cloak, rim=3)
    h = a.f('HAT', 'front')                                   # the beard, down onto his chest
    for y in range(11, 16):
        for x in range(3 - (y > 12), 13 + (y > 12)):
            h.px(x, y, strand(grey, x, y - 8, 26))
    h.hline(11, 6, 9, lit(grey, -0.2))
    h.hline(12, 6, 9, (120, 84, 80))
    torso(a, cloak)
    j = a.f('JACKET', 'front')
    for y in range(0, 10):
        w = 5 - y // 2
        for x in range(8 - w, 8 + w):
            j.px(x, y, lit(strand(grey, x, y + 4, 26), -0.16 if y == 9 or x in (8 - w, 8 + w - 1) else 0))
    b = a.f('BODY', 'front')
    for x0, y0 in ((2, 12), (11, 17)):                        # patched
        b.rect(x0, y0, 3, 3, lit(cloak, 0.12))
        for i in range(3):
            b.px(x0 + i, y0 - 1 if i % 2 else y0 + 3, (50, 40, 30))
    rope = (176, 152, 104)
    a.ring('BODY', 14, 15, rope)
    for side in SIDES:
        g = a.f('BODY', side)
        for x in range(0, g.w, 2):
            g.px(x, 14, lit(rope, -0.25))
            g.px(x + 1, 15, lit(rope, -0.25))
    b.vline(5, 16, 21, rope)
    b.px(5, 22, lit(rope, -0.3))
    arms(a, cloak, tone, cuff=lit(cloak, -0.2))
    for part in ('RARM', 'LARM'):
        for side in SIDES:
            g = a.f(part, side)
            g.cloth((200, 190, 166), SIDE_K[side], 0.03, 0.02, y=20, h=2)
            g.hline(21, 0, g.w - 1, (150, 140, 120))
    legs(a, (74, 60, 46), (96, 78, 58), boot=0)
    for part in ('RLEG', 'LLEG'):
        for side in SIDES:
            g = a.f(part, side)
            g.hline(20, 0, g.w - 1, (200, 190, 166))
            g.hline(22, 0, g.w - 1, (60, 48, 36))
    for part in ('RPANTS', 'LPANTS'):                         # the robe, ragged at the hem
        for side in SIDES:
            if (part == 'RPANTS' and side == 'left') or (part == 'LPANTS' and side == 'right'):
                continue
            p = a.f(part, side)
            for x in range(p.w):
                n_ = 15 + (x * 5 + p.x0) % 4
                for y in range(n_):
                    p.px(x, y, lit(cloak, SIDE_K[side] - 0.04 - 0.008 * y - (0.14 if y == n_ - 1 else 0) - (0.06 if x % 3 == 0 else 0)))
    return a

def puppeteer(n):
    a = Art(n)
    tone = TONES['grey']
    head(a, tone, blush=False)
    hair(a, (20, 20, 24), 'messy', side=9, back=11, volume=False, seed=27)
    f = a.f('HEAD', 'front')
    gold, glow = (255, 206, 60), (255, 244, 190)
    for x0 in (2, 10):                                        # gold where the eyes and the mouth are
        f.rect(x0, 7, 4, 2, gold)
        f.hline(7, x0 + 1, x0 + 2, glow)
        f.hline(9, x0, x0 + 3, gold, 0.35)
        f.hline(6, x0, x0 + 3, gold, 0.25)
    f.poly([(3, 11), (4, 12), (6, 13), (9, 13), (11, 12), (12, 11)], gold)
    f.hline(13, 7, 8, glow)
    cap = (56, 56, 64)
    for side in ('top', 'back', 'right', 'left', 'front'):    # a knitted cap
        g = a.f('HAT', side)
        if side == 'top':
            g.cloth(cap, 0.06, 0, 0.03)
            continue
        for y in range(0, 6):
            for x in range(16):
                g.px(x, y, lit(cap, SIDE_K[side] + (0.10 if y >= 4 and x % 2 else 0.0) - (0.08 if y >= 4 and x % 2 == 0 else 0) - 0.01 * y))
    coat = (46, 46, 60)
    torso(a, coat)
    b = a.f('BODY', 'front')
    b.vline(8, 4, 23, lit(coat, -0.22))
    for y in (7, 12, 17):
        b.px(6, y, (90, 90, 100))
    arms(a, coat, tone, cuff=lit(coat, 0.08))
    sc = (124, 124, 134)
    for side in SIDES:                                        # the scarf
        j = a.f('JACKET', side)
        for y in range(0, 4):
            for x in range(j.w):
                j.px(x, y, lit(sc, SIDE_K[side] + 0.05 - 0.035 * y - (0.08 if x % 3 == 0 else 0)))
    j = a.f('JACKET', 'front')
    for y in range(4, 15):
        for x in range(3, 6):
            j.px(x, y, lit(sc, -0.02 * (y - 4) - (0.1 if x == 5 else 0)))
    for x in (3, 5):
        j.px(x, 15, sc)
    for part, sl in (('RARM', 'RSLEEVE'), ('LARM', 'LSLEEVE')):   # gold thread, from the fingers up
        for side in ('front', 'back', 'right' if part == 'RARM' else 'left'):
            g = a.f(part, side)
            for x in (1, 3, 5):
                g.px(x, 23, glow)
                g.px(x, 22, gold)
            s = a.f(sl, side)
            for x, top in ((1, 8), (4, 3), (6, 12)):
                for y in range(top, 22):
                    if x < s.w:
                        s.px(x + ((y // 5) % 2 if x < s.w - 1 else 0), y, gold if y % 3 else glow)
    legs(a, (36, 36, 44), (20, 20, 24), boot=3)
    for part in ('RPANTS', 'LPANTS'):
        for side in SIDES:
            if (part == 'RPANTS' and side == 'left') or (part == 'LPANTS' and side == 'right'):
                continue
            p = a.f(part, side)
            p.cloth(coat, SIDE_K[side] - 0.03, 0.08, 0.02, h=12)
            p.relight_rect(0, 11, p.w, 1, -0.2)
    return a

def ann(n):
    a = Art(n)
    tone = TONES['sick']
    head(a, tone, blush=False)
    f = a.f('HEAD', 'front')
    dark_sockets(f, (60, 40, 60), 0.5)
    eyes(a, (200, 36, 40), brow=(40, 28, 30), lashes=True)
    hair(a, (64, 24, 28), 'part', side=16, back=16, seed=28, down=10, curtains=True)
    g = a.f('HAT', 'front')
    for y in range(10, 16):                                   # the mask over her mouth
        for x in range(2, 14):
            if y == 15 and x in (2, 13):
                continue
            g.px(x, y, lit((204, 226, 232), 0.06 - 0.03 * (y - 10) - (0.10 if y in (12, 14) else 0)))
    blood(g, 7, 13, 1.7, a.r, 1)
    for side in ('right', 'left'):
        a.f('HAT', side).hline(11, 10 if side == 'right' else 0, 15 if side == 'right' else 5, (204, 226, 232))
    capc = (240, 240, 236)
    t = a.f('HAT', 'top')                                     # the cap
    t.cloth(capc, 0.05, 0, 0.01, x=1, y=4, w=14, h=12)
    for x in range(1, 15):
        for y in range(0, 4):
            g.px(x, y, lit(capc, 0.04 - 0.04 * y - (0.14 if y == 3 else 0)))
    for side in ('right', 'left'):
        e = a.f('HAT', side)
        for x in (range(4, 16) if side == 'right' else range(0, 12)):
            for y in range(0, 3):
                e.px(x, y, lit(capc, -0.05 - 0.04 * y - (0.14 if y == 2 else 0)))
    red = (200, 30, 36)
    g.rect(7, 0, 2, 3, red)
    g.hline(1, 6, 9, red)
    dress = (236, 236, 230)
    torso(a, dress)
    neck(a, tone, 6, 3, v=True)
    b = a.f('BODY', 'front')
    for y in range(0, 4):                                     # collar
        b.px(4 - y // 2, y, lit(dress, -0.16))
        b.px(11 + y // 2, y, lit(dress, -0.16))
    b.vline(8, 4, 23, lit(dress, -0.16))
    for y in (6, 10, 14, 18):
        b.px(7, y, (170, 172, 176))
    b.rect(10, 6, 4, 4, lit(dress, -0.05))                    # the pocket, with the cross on it
    b.hline(6, 10, 13, lit(dress, -0.2))
    b.vline(12, 7, 9, red)
    b.hline(8, 11, 13, red)
    a.ring('BODY', 14, 15, lit(dress, -0.14))
    blood(b, 4, 10, 2.6, a.r, 4)
    blood(b, 6, 19, 2.0, a.r, 3)
    blood(a.f('BODY', 'back'), 10, 8, 1.8, a.r, 2)
    arms(a, dress, tone, length=7, cuff=lit(dress, -0.12))
    for part in ('RARM', 'LARM'):                             # sewn on at the elbow; red to the wrist
        a.ring(part, 12, 12, (110, 60, 70))
        for side in SIDES:
            g = a.f(part, side)
            for x in range(0, g.w, 2):
                g.px(x, 11, (60, 36, 40))
                g.px(x, 13, (60, 36, 40))
            for y in range(18, 24):
                for x in range(g.w):
                    if y >= 21 or (x * 3 + y) % 3 == 0:
                        g.px(x, y, lit(BLOOD, SIDE_K[side] + 0.08))
    legs(a, (226, 226, 220), (232, 232, 228), sole=(180, 180, 176))
    for part in ('RLEG', 'LLEG'):
        blood(a.f(part, 'front'), 3 if part == 'RLEG' else 5, 13, 1.2, a.r, 2)
        a.f(part, 'front').rect(2, 21, 3, 2, BLOOD)
    for part in ('RPANTS', 'LPANTS'):                         # the dress, to the knee
        for side in SIDES:
            p = a.f(part, side)
            p.cloth(dress, SIDE_K[side] - 0.03, 0.08, 0.015, h=10)
            p.relight_rect(0, 9, p.w, 1, -0.16)
    blood(a.f('RPANTS', 'front'), 4, 4, 2.0, a.r, 3)
    blood(a.f('LPANTS', 'front'), 2, 6, 1.3, a.r, 2)
    return a

ALL = dict(toby=toby, habit=habit, jeff=jeff, clockwork=clockwork, alex=alex, judge=judge, runner=runner, nathan=nathan, xvirus=xvirus,
           hoodie=hoodie_, cat_hunter=cat_hunter, eyeless_jack=eyeless_jack, jane=jane, liu=liu, nina=nina, kagekao=kagekao,
           laughing_jack=laughing_jack, painter=painter, scars=scars, masky=masky, deadhead=deadhead, firebrand=firebrand, swain=swain,
           observer=observer, cursor=cursor, persolus=persolus, puppeteer=puppeteer, ann=ann)

# ---- looking at them

def view(im, side):
    """One of them seen from the front, the back or their right, the outer layer over the inner."""
    W = 16 * S
    out = Image.new('RGBA', (W if side != 'right' else 8 * S, 32 * S), (0, 0, 0, 0))
    def paste(part, face, at):
        x, y, w, h = faces(part)[face]
        out.alpha_composite(im.crop((x, y, x + w, y + h)), at)
    if side == 'right':
        for base, over, at in (('LLEG', 'LPANTS', (0, 20 * S)), ('RLEG', 'RPANTS', (0, 20 * S)), ('BODY', 'JACKET', (0, 8 * S)),
                               ('RARM', 'RSLEEVE', (0, 8 * S)), ('HEAD', 'HAT', (0, 0))):
            paste(base, 'right', at)
            paste(over, 'right', at)
        return out
    f = side == 'front'
    for base, over, at in (('HEAD', 'HAT', (4 * S, 0)), ('BODY', 'JACKET', (4 * S, 8 * S)),
                           ('RARM', 'RSLEEVE', ((0 if f else 12) * S, 8 * S)), ('LARM', 'LSLEEVE', ((12 if f else 0) * S, 8 * S)),
                           ('RLEG', 'RPANTS', ((4 if f else 8) * S, 20 * S)), ('LLEG', 'LPANTS', ((8 if f else 4) * S, 20 * S))):
        paste(base, side, at)
        paste(over, side, at)
    return out

def sheet(made, path, zoom=5, cols=5, names=None):
    cw, ch = (16 + 8 + 16) * S * zoom + 60, 32 * S * zoom + 46
    rows = (len(made) + cols - 1) // cols
    im = Image.new('RGBA', (cols * cw + 20, rows * ch + 20), (58, 70, 60, 255))
    d = ImageDraw.Draw(im)
    for i, (key, skin) in enumerate(made):
        x, y = 10 + (i % cols) * cw + 10, 10 + (i // cols) * ch + 6
        for side in ('front', 'right', 'back'):
            v = view(skin, side)
            v = v.resize((v.width * zoom, v.height * zoom), Image.NEAREST)
            im.alpha_composite(v, (x, y))
            x += v.width + 14
        d.text((10 + (i % cols) * cw + 12, y + 32 * S * zoom + 8), (names or {}).get(key, key), fill=(240, 240, 230, 255))
    im.save(path)

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    made = []
    for i, (key, draw) in enumerate(ALL.items()):
        im = finish(draw(5000 + i)).im
        im.save(os.path.join(OUT, key + '.png'))
        made.append((key, im))
    if len(sys.argv) > 1:
        os.makedirs(sys.argv[1], exist_ok=True)
        for i in range(0, len(made), 5):
            sheet(made[i:i + 5], os.path.join(sys.argv[1], 'named_%d.png' % (i // 5 + 1)))
    print('named skins:', len(made))
