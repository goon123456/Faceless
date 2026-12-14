"""Skins for the named ones (entity/NamedProxy): drawn here, pixel by pixel, from what the stories say they look
like. Standard 64x64 skin layout (classic arms). Writes
src/main/resources/assets/faceless/textures/entity/named/<key>.png, and a preview sheet if given a path."""
import os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_skins as G
from gen_skins import Skin, shade, HEAD, HAT, BODY, JACKET, RARM, LARM, RLEG, LLEG

OUT = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'textures', 'entity', 'named')
G.SKIN_TONES.update(white=(242, 242, 240), grey=(72, 72, 78), sick=(198, 206, 190), ash=(168, 164, 160))

BLACK, WHITE, RED, BLOOD = (22, 22, 24), (240, 240, 238), (190, 30, 30), (120, 14, 16)
SIDES = ('front', 'back', 'right', 'left')

def F(part, side):
    return Skin.faces(*part)[side]

def dot(s, part, side, x, y, c, noise=3):
    X, Y, _, _ = F(part, side)
    s.px(X + x, Y + y, c, noise)

def area(s, part, side, c, x=0, y=0, w=None, h=None, noise=5):
    X, Y, W, H = F(part, side)
    s.rect(X + x, Y + y, W - x if w is None else w, H - y if h is None else h, c, noise)

def face(s, c, noise=3):
    area(s, HEAD, 'front', c, noise=noise)

def eyes(s, c, y=3, h=2, w=2, xs=(1, 5)):
    for x0 in xs:
        for dy in range(h):
            for dx in range(w):
                dot(s, HEAD, 'front', x0 + dx, y + dy, c, 2)

def row(s, part, side, y, xs, c, noise=3):
    for x in xs:
        dot(s, part, side, x, y, c, noise)

def stripes(s, part, c, every=2, y0=0, y1=12, sides=SIDES):
    for side in sides:
        _, _, w, h = F(part, side)
        for y in range(y0, min(y1, h)):
            if (y - y0) % every == 0:
                row(s, part, side, y, range(w), c)

def spatter(s, part, side, n, c=BLOOD):
    _, _, w, h = F(part, side)
    for _ in range(n):
        dot(s, part, side, s.r.randrange(w), s.r.randrange(h), c, 10)

def hands(s, c):
    for arm in (RARM, LARM):
        for side in SIDES:
            row(s, arm, side, 11, range(4), c)
            row(s, arm, side, 10, range(4), c)
        area(s, arm, 'bottom', c)

def hood(s, c):
    """Up over the head, the face left showing."""
    area(s, HAT, 'top', c, noise=8)
    area(s, HAT, 'back', shade(c, 0.86), noise=8)
    for side in ('right', 'left'):
        area(s, HAT, side, shade(c, 0.92), noise=8)
    row(s, HAT, 'front', 0, range(8), c, 8)
    row(s, HAT, 'front', 1, (0, 1, 6, 7), shade(c, 0.9), 8)
    for y in range(2, 8):
        row(s, HAT, 'front', y, (0, 7), shade(c, 0.84), 8)

def smile(s, c, y=6, wide=True):
    row(s, HEAD, 'front', y, range(1, 7) if wide else range(2, 6), c)
    if wide:
        row(s, HEAD, 'front', y - 1, (0, 7), c)

def ringed(s, ring=BLACK, pupil=(150, 190, 220)):
    """Eyes with the dark all round them."""
    row(s, HEAD, 'front', 2, (1, 2, 5, 6), (70, 70, 74))
    row(s, HEAD, 'front', 3, (1, 6), ring)
    row(s, HEAD, 'front', 3, (2, 5), pupil)
    row(s, HEAD, 'front', 4, (1, 2, 5, 6), (70, 70, 74))

def base(seed, **spec):
    spec.setdefault('dirt', 8)
    s = Skin(seed)
    s.im = G.make(spec, seed)
    return s

# ---- each of them

def toby(n):
    s = base(n, tone='pale', hair=(96, 66, 42), style='fringe', shirt=(96, 70, 48), pattern='hoodie', pants=(60, 70, 96), shoes=(50, 40, 34))
    for arm in (RARM, LARM):
        stripes(s, arm, (150, 120, 84), 3, 0, 10)
        stripes(s, arm, (64, 84, 110), 3, 1, 10)
    hood(s, (84, 60, 40))
    for x0 in (1, 5):                                # the goggles
        for dx in (0, 1):
            dot(s, HEAD, 'front', x0 + dx, 3, (250, 150, 36), 4)
            dot(s, HEAD, 'front', x0 + dx, 4, (226, 120, 24), 4)
    row(s, HEAD, 'front', 2, (1, 2, 5, 6), (40, 36, 34))
    row(s, HEAD, 'front', 3, (0, 3, 4, 7), (40, 36, 34))
    for y in (5, 6, 7):                              # the mouth guard
        row(s, HEAD, 'front', y, range(1, 7), (104, 104, 110))
        row(s, HEAD, 'front', y, (2, 4), (30, 30, 34))
    hands(s, (36, 34, 34))
    return s

def habit(n):
    s = base(n, tone='light', hair=(56, 38, 28), style='short', shirt=(74, 40, 96), sleeves='short', pants=(52, 58, 78), shoes=(40, 36, 34), beard=True)
    row(s, HEAD, 'front', 5, (1, 2, 5, 6), (150, 110, 110))   # hasn't slept
    smile(s, WHITE, 6, wide=False)
    row(s, HEAD, 'front', 7, range(2, 6), (60, 20, 20))
    hands(s, BLOOD)
    spatter(s, BODY, 'front', 9)
    return s

def jeff(n):
    s = base(n, tone='white', hair=(20, 18, 18), style='long', shirt=(232, 232, 230), pattern='hoodie', pants=(26, 26, 30), shoes=(30, 30, 32), dirt=4)
    face(s, (244, 244, 242))
    row(s, HEAD, 'front', 0, range(8), (20, 18, 18))
    row(s, HEAD, 'front', 1, (0, 1, 2, 5, 6, 7), (20, 18, 18))
    for y in range(2, 6):
        row(s, HEAD, 'front', y, (0, 7), (20, 18, 18))
    ringed(s)
    smile(s, RED)
    row(s, HEAD, 'front', 6, (3, 4), (110, 14, 16))
    spatter(s, BODY, 'front', 14)
    spatter(s, RARM, 'front', 6)
    return s

def clockwork(n):
    s = base(n, tone='light', hair=(104, 66, 40), style='long', shirt=(84, 104, 66), pattern='hoodie', pants=(70, 76, 96), shoes=(44, 40, 38), lashes=True, eyes=(90, 70, 50))
    for dy in (0, 1):                                # the clock where her eye was
        for dx in (0, 1):
            dot(s, HEAD, 'front', 1 + dx, 3 + dy, (186, 200, 70), 3)
    dot(s, HEAD, 'front', 2, 3, (40, 40, 30))
    row(s, HEAD, 'front', 2, (1, 2), (60, 50, 30))
    row(s, HEAD, 'front', 6, range(1, 7), (120, 50, 50))      # stitched from ear to ear
    row(s, HEAD, 'front', 5, (1, 3, 5), (40, 30, 30))
    row(s, HEAD, 'front', 7, (2, 4, 6), (40, 30, 30))
    spatter(s, BODY, 'front', 5)
    return s

def alex(n):
    s = base(n, tone='light', hair=(78, 56, 38), style='short', shirt=(104, 110, 124), pattern='collar', shirt2=(60, 70, 96), pants=(58, 66, 90),
             shoes=(60, 50, 42), glasses=(28, 28, 30), eyes=(70, 80, 100), camera=True)
    row(s, HEAD, 'front', 5, (1, 2, 5, 6), (170, 130, 120))   # tired
    return s

def judge(n):
    s = base(n, tone='pale', hair=(232, 222, 190), style='long', shirt=(24, 24, 28), pattern='collar', shirt2=WHITE, pants=(24, 24, 28), shoes=(18, 18, 20), dirt=3)
    eyes(s, BLACK, 3, 2)
    for x in (2, 5):
        dot(s, HEAD, 'front', x, 4, WHITE)
    row(s, HEAD, 'front', 6, (3, 4), (120, 30, 40))
    for y in range(1, 5):                            # the white at her throat, and red down the front of the coat
        row(s, BODY, 'front', y, (3, 4), WHITE)
    for y in range(5, 12):
        dot(s, BODY, 'front', 3, y, (150, 24, 30))
    for leg in (RLEG, LLEG):                         # the coat goes to the knee
        for side in SIDES:
            for y in range(0, 6):
                row(s, leg, side, y, range(4), (30, 30, 34))
    return s

def runner(n):
    s = base(n, tone='tan', hair=(40, 30, 24), style='buzz', shirt=(150, 150, 146), sleeves='none', pants=(40, 44, 60), shorts=True, shoes=(150, 112, 90), dirt=40)
    for y in (3, 4):                                 # a rag tied across the eyes
        row(s, HEAD, 'front', y, range(8), (206, 200, 186), 8)
        for side in ('right', 'left', 'back'):
            row(s, HEAD, side, y, range(8), (190, 184, 170), 8)
    row(s, HEAD, 'front', 4, (1, 2, 5, 6), (80, 30, 26))
    row(s, HEAD, 'front', 6, range(2, 6), (60, 30, 30))
    area(s, BODY, 'front', WHITE, 1, 3, 6, 4)        # the number still pinned on
    row(s, BODY, 'front', 4, (2, 3, 5), BLACK)
    row(s, BODY, 'front', 5, (2, 4, 5), BLACK)
    for leg in (RLEG, LLEG):
        spatter(s, leg, 'front', 5, (150, 50, 40))
        for side in SIDES:
            row(s, leg, side, 11, range(4), (96, 66, 50))
    return s

def nathan(n):
    s = base(n, tone='pale', hair=(30, 28, 28), style='short', shirt=(30, 30, 34), pattern='hoodie', pants=(40, 42, 50), shoes=(24, 24, 26),
             hat=('hood', (28, 28, 32)))
    face(s, (200, 198, 192))
    for y in range(2, 8):
        row(s, HEAD, 'front', y, (0, 7), (28, 28, 32))
    eyes(s, BLACK, 3, 1, 2)
    row(s, HEAD, 'front', 6, range(2, 6), (120, 118, 112))
    row(s, HEAD, 'front', 5, (2, 4), (90, 88, 84))
    row(s, HEAD, 'front', 7, (3, 5), (90, 88, 84))
    hands(s, (26, 26, 28))
    return s

def xvirus(n):
    s = base(n, tone='pale', hair=(226, 226, 220), style='short', shirt=(222, 224, 216), pattern='collar', shirt2=(60, 110, 60), pants=(44, 46, 52), shoes=(30, 30, 32), dirt=30)
    for y in range(2, 8):                            # the gas mask
        row(s, HEAD, 'front', y, range(8), (50, 52, 54))
    for x0 in (1, 5):
        for dy in (0, 1):
            for dx in (0, 1):
                dot(s, HEAD, 'front', x0 + dx, 3 + dy, (120, 220, 90), 6)
    for y in (5, 6, 7):
        row(s, HEAD, 'front', y, (3, 4), (90, 92, 96))
    dot(s, HEAD, 'front', 3, 6, BLACK)
    dot(s, HEAD, 'front', 4, 6, BLACK)
    for side in ('right', 'left', 'back'):
        row(s, HEAD, side, 4, range(8), (40, 40, 42))
    spatter(s, BODY, 'front', 12, (90, 170, 70))
    spatter(s, BODY, 'back', 8, (90, 170, 70))
    hands(s, (26, 26, 28))
    return s

def hoodie(n):
    s = base(n, tone='light', hair=(40, 30, 26), style='short', shirt=(206, 168, 60), pattern='hoodie', pants=(60, 68, 92), shoes=(40, 36, 34))
    hood(s, (198, 160, 54))
    face(s, (18, 18, 20))                            # black cloth, and the face drawn on it in red
    row(s, HEAD, 'front', 3, (1, 2, 5, 6), RED)
    row(s, HEAD, 'front', 6, range(2, 6), RED)
    row(s, HEAD, 'front', 7, (1, 6), RED)
    hands(s, (24, 24, 26))
    return s

def cat_hunter(n):
    s = base(n, tone='tan', hair=(34, 26, 22), style='long', shirt=(30, 30, 36), pattern='raincoat', pants=(36, 36, 42), shoes=(24, 24, 26), boots=True)
    face(s, (236, 234, 228))                         # a white cat's face, cracked
    row(s, HAT, 'front', 0, (0, 1, 6, 7), (236, 234, 228))
    row(s, HAT, 'front', 1, (0, 7), (236, 234, 228))
    row(s, HEAD, 'front', 3, (1, 2, 5, 6), BLACK)
    dot(s, HEAD, 'front', 1, 4, BLACK)
    dot(s, HEAD, 'front', 6, 4, BLACK)
    row(s, HEAD, 'front', 5, (3, 4), (200, 120, 130))
    row(s, HEAD, 'front', 6, (2, 5), (90, 90, 90))
    row(s, HEAD, 'front', 5, (0, 7), (120, 120, 118))
    for x, y in ((5, 0), (5, 1), (6, 2), (4, 6), (5, 7)):     # the crack
        dot(s, HEAD, 'front', x, y, (110, 108, 104))
    for y in range(2, 8):
        row(s, HEAD, 'front', y, (0,), (34, 26, 22)) if y in (2, 7) else None
    hands(s, (160, 162, 170))                        # the claws
    for arm in (RARM, LARM):
        row(s, arm, 'front', 9, range(4), (70, 70, 76))
    return s

def eyeless_jack(n):
    s = base(n, tone='ash', hair=(30, 28, 28), style='short', shirt=(26, 26, 30), pattern='hoodie', pants=(34, 34, 40), shoes=(22, 22, 24),
             hat=('hood', (24, 24, 28)))
    face(s, (44, 56, 104))                           # the blue mask, and where the eyes aren't
    for y in range(2, 8):
        row(s, HEAD, 'front', y, (0, 7), (24, 24, 28))
    eyes(s, (8, 8, 10), 3, 2)
    for x in (1, 6):
        dot(s, HEAD, 'front', x, 5, (8, 8, 10))
    dot(s, HEAD, 'front', 1, 6, (8, 8, 10))
    hands(s, (120, 118, 116))
    return s

def jane(n):
    s = base(n, tone='white', hair=(16, 14, 16), style='long', shirt=(22, 22, 26), pants=(22, 22, 26), shoes=(16, 16, 18), dirt=3)
    face(s, (240, 240, 238))
    row(s, HEAD, 'front', 0, range(8), (16, 14, 16))
    row(s, HEAD, 'front', 1, (0, 1, 6, 7), (16, 14, 16))
    for y in range(2, 8):
        row(s, HEAD, 'front', y, (0, 7), (16, 14, 16))
    eyes(s, BLACK, 3, 2)
    row(s, HEAD, 'front', 6, (3, 4), BLACK)
    row(s, HEAD, 'front', 5, (2, 5), (40, 40, 42))
    for leg in (RLEG, LLEG):                         # the dress, to the knee
        for side in SIDES:
            for y in range(6, 10):
                row(s, leg, side, y, range(4), (54, 54, 60))
    hands(s, (240, 240, 238))
    return s

def liu(n):
    s = base(n, tone='light', hair=(84, 58, 38), style='fringe', shirt=(44, 48, 56), pattern='raincoat', pants=(58, 64, 86), shoes=(44, 40, 38), eyes=(60, 110, 70),
             neckerchief=(70, 120, 76))
    for x, y in ((0, 5), (1, 5), (2, 6), (5, 6), (6, 5), (7, 5), (5, 2), (6, 3)):   # sewn back together
        dot(s, HEAD, 'front', x, y, (150, 70, 60))
    for x, y in ((1, 4), (6, 4), (2, 7), (5, 7)):
        dot(s, HEAD, 'front', x, y, (60, 40, 36))
    for side in SIDES:                               # the scarf, striped
        row(s, BODY, side, 0, range(F(BODY, side)[2]), (70, 120, 76))
        row(s, BODY, side, 1, range(0, F(BODY, side)[2], 2), (30, 60, 40))
    return s

def nina(n):
    s = base(n, tone='white', hair=(18, 16, 18), style='long', shirt=(128, 60, 160), pattern='hoodie', pants=(24, 24, 28), shoes=(200, 60, 120), dirt=4)
    face(s, (244, 244, 242))
    row(s, HEAD, 'front', 0, range(8), (18, 16, 18))
    row(s, HEAD, 'front', 1, (0, 1, 6, 7), (18, 16, 18))
    for y in range(2, 7):
        row(s, HEAD, 'front', y, (0, 7), (18, 16, 18))
    ringed(s)
    smile(s, RED)
    for x in (2, 3, 4, 5):                           # the bow
        dot(s, HAT, 'top', x, 6, (220, 40, 60))
    row(s, HAT, 'front', 0, (1, 2, 5, 6), (220, 40, 60))
    row(s, HAT, 'front', 0, (3, 4), (150, 20, 40))
    for leg in (RLEG, LLEG):
        stripes(s, leg, (128, 60, 160), 2, 4, 10)
    spatter(s, BODY, 'front', 8)
    return s

def kagekao(n):
    s = base(n, tone='pale', hair=(20, 18, 20), style='fringe', shirt=(26, 26, 30), pattern='hoodie', pants=(36, 36, 42), shoes=(22, 22, 24))
    area(s, HEAD, 'front', WHITE, 0, 1, 4, 7, 3)     # half one thing and half the other
    area(s, HEAD, 'front', (16, 16, 18), 4, 1, 4, 7, 3)
    row(s, HEAD, 'front', 3, (1, 2), BLACK)
    dot(s, HEAD, 'front', 1, 2, BLACK)
    row(s, HEAD, 'front', 6, (1, 2, 3), BLACK)
    dot(s, HEAD, 'front', 1, 5, BLACK)
    row(s, HEAD, 'front', 3, (5, 6), RED)
    dot(s, HEAD, 'front', 6, 4, RED)
    row(s, HEAD, 'front', 6, (4, 5, 6), RED)
    dot(s, HEAD, 'front', 6, 7, RED)
    for side in SIDES:                               # the scarf
        w = F(BODY, side)[2]
        row(s, BODY, side, 0, range(w), (150, 150, 154))
        row(s, BODY, side, 1, range(w), (60, 60, 64))
    for y in range(2, 6):
        dot(s, BODY, 'front', 6, y, (150, 150, 154) if y % 2 else (60, 60, 64))
    return s

def laughing_jack(n):
    s = base(n, tone='white', hair=(16, 16, 18), style='curly', shirt=(20, 20, 22), pants=(20, 20, 22), shoes=(16, 16, 18), dirt=3)
    face(s, (246, 246, 244))
    row(s, HEAD, 'front', 0, range(8), (16, 16, 18))
    row(s, HEAD, 'front', 1, (0, 1, 2, 5, 6, 7), (16, 16, 18))
    ringed(s, BLACK, (20, 20, 22))
    dot(s, HEAD, 'front', 3, 4, BLACK)               # the nose, striped
    dot(s, HEAD, 'front', 4, 4, WHITE)
    dot(s, HEAD, 'front', 3, 5, WHITE)
    dot(s, HEAD, 'front', 4, 5, BLACK)
    smile(s, BLACK)
    row(s, HEAD, 'front', 7, range(1, 7), BLACK)
    row(s, HEAD, 'front', 6, (2, 4, 6), WHITE)
    for arm in (RARM, LARM):                         # striped to the fingers
        stripes(s, arm, WHITE, 2, 1, 12)
        for side in SIDES:
            row(s, arm, side, 0, range(4), (90, 90, 94), 14)
    for leg in (RLEG, LLEG):
        stripes(s, leg, WHITE, 2, 5, 10)
    for y in (4, 6, 8):                              # bound round the middle
        row(s, BODY, 'front', y, range(8), (170, 170, 168))
        row(s, BODY, 'back', y, range(8), (150, 150, 148))
    hands(s, (16, 16, 18))
    return s

def painter(n):
    s = base(n, tone='pale', hair=(26, 22, 22), style='fringe', shirt=(46, 62, 120), pattern='collar', shirt2=WHITE, pants=(26, 26, 30), shoes=(20, 20, 22), dirt=4)
    area(s, HEAD, 'front', (240, 240, 236), 0, 2, 8, 6, 3)    # a white mask, and a smile put on it with a finger
    row(s, HEAD, 'front', 3, (2, 5), BLACK)
    row(s, HEAD, 'front', 6, range(2, 6), BLOOD)
    row(s, HEAD, 'front', 5, (1, 6), BLOOD)
    dot(s, HEAD, 'front', 2, 7, BLOOD)
    dot(s, HEAD, 'front', 5, 7, BLOOD)
    dot(s, BODY, 'front', 6, 3, (240, 210, 50))      # the badge
    dot(s, BODY, 'front', 6, 4, (240, 210, 50))
    hands(s, (20, 20, 22))
    spatter(s, BODY, 'front', 6)
    spatter(s, LARM, 'front', 4)
    return s

def scars(n):
    s = base(n, tone='light', hair=(60, 50, 44), style='buzz', shirt=(66, 66, 70), sleeves='none', pants=(84, 84, 66), shoes=(40, 34, 30), boots=True, beard=True, dirt=30)
    for x, y in ((1, 2), (2, 3), (2, 4), (3, 5), (6, 5), (6, 6), (5, 2)):
        dot(s, HEAD, 'front', x, y, (176, 100, 96))
    for arm in (RARM, LARM):                         # arms that are more scar than arm
        for side in SIDES:
            for _ in range(9):
                x, y = s.r.randrange(4), s.r.randrange(1, 11)
                dot(s, arm, side, x, y, (184, 110, 104), 8)
                dot(s, arm, side, min(3, x + 1), min(11, y + 1), (150, 84, 80), 8)
    return s

def masky(n):
    s = base(n, tone='light', hair=(52, 38, 28), style='short', shirt=(186, 150, 84), pattern='collar', shirt2=(150, 118, 62), pants=(48, 52, 66), shoes=(40, 34, 30))
    area(s, HEAD, 'front', (238, 236, 230), 0, 2, 8, 6, 3)    # the mask: brows, eyes and a mouth painted on in black
    eyes(s, BLACK, 3, 2)
    row(s, HEAD, 'front', 6, (3, 4), BLACK)
    row(s, HEAD, 'front', 2, (0, 7), (52, 38, 28))
    for y in range(1, 11):                           # the jacket's open down the front
        dot(s, BODY, 'front', 4, y, (120, 96, 52))
    hands(s, (222, 184, 150))
    return s

def deadhead(n):
    s = base(n, tone='pale', hair=(24, 24, 26), style='short', shirt=(28, 28, 32), pattern='hoodie', pants=(38, 38, 44), shoes=(22, 22, 24),
             hat=('hood', (26, 26, 30)))
    face(s, (226, 220, 200))                         # a skull
    for y in range(2, 8):
        row(s, HEAD, 'front', y, (0, 7), (26, 26, 30)) if y < 3 else None
    eyes(s, BLACK, 2, 3)
    row(s, HEAD, 'front', 5, (3, 4), BLACK)
    row(s, HEAD, 'front', 6, range(1, 7), (60, 58, 52))
    row(s, HEAD, 'front', 7, (1, 3, 5), BLACK)
    for i in range(8):                               # the chain, shoulder to hip
        dot(s, BODY, 'front', i, 1 + i, (150, 152, 160) if i % 2 else (96, 98, 106))
        dot(s, BODY, 'back', 7 - i, 1 + i, (150, 152, 160) if i % 2 else (96, 98, 106))
    hands(s, (26, 26, 28))
    return s

def firebrand(n):
    s = base(n, tone='grey', hair=(20, 18, 18), style='bald', shirt=(86, 40, 26), pants=(40, 30, 28), shoes=(22, 20, 20), hat=('hood', (30, 24, 22)), dirt=40)
    face(s, (34, 28, 26))                            # nothing there but two pinholes
    dot(s, HEAD, 'front', 2, 3, (255, 190, 90), 0)
    dot(s, HEAD, 'front', 5, 3, (255, 190, 90), 0)
    for part in (BODY, RARM, LARM):
        for side in SIDES:
            spatter(s, part, side, 5, (230, 120, 30))
            spatter(s, part, side, 6, (24, 20, 20))
    hands(s, (24, 20, 20))
    return s

def swain(n):
    s = base(n, tone='light', hair=(36, 28, 26), style='curly', shirt=(124, 22, 34), pattern='collar', shirt2=WHITE, pants=(24, 24, 28), shoes=(18, 18, 20), dirt=4)
    area(s, HEAD, 'front', (236, 222, 180), 0, 1, 8, 7, 3)    # the laughing mask off a theatre wall
    row(s, HEAD, 'front', 2, (1, 2, 5, 6), BLACK)
    row(s, HEAD, 'front', 3, (1, 6), BLACK)
    row(s, HEAD, 'front', 5, range(1, 7), BLACK)
    row(s, HEAD, 'front', 6, range(2, 6), BLACK)
    row(s, HEAD, 'front', 4, (0, 7), (150, 130, 90))
    for y in (3, 6, 9):                              # gold buttons
        dot(s, BODY, 'front', 2, y, (226, 190, 70))
        dot(s, BODY, 'front', 5, y, (226, 190, 70))
    hands(s, WHITE)
    return s

def observer(n):
    s = base(n, tone='pale', hair=(34, 30, 30), style='short', shirt=(24, 24, 28), pattern='hoodie', pants=(36, 38, 46), shoes=(24, 24, 26), dirt=3)
    eyes(s, (236, 240, 244), 3, 2)                   # glasses with the light on them
    row(s, HEAD, 'front', 2, (1, 2, 5, 6), (30, 30, 32))
    row(s, HEAD, 'front', 3, (0, 3, 4, 7), (30, 30, 32))
    smile(s, WHITE, 6, wide=True)
    row(s, HEAD, 'front', 7, range(2, 6), (50, 20, 20))
    for x, y in ((2, 4), (3, 3), (4, 3), (5, 4), (3, 5), (4, 5), (1, 4), (6, 4)):   # the eye
        dot(s, BODY, 'front', x, y + 1, WHITE)
    dot(s, BODY, 'front', 3, 5, BLACK)
    dot(s, BODY, 'front', 4, 5, WHITE)
    return s

def cursor(n):
    s = base(n, tone='pale', hair=(40, 34, 40), style='bun', shirt=(120, 122, 130), pants=(28, 28, 34), shoes=(20, 20, 22), dirt=4)
    for x0 in (0, 5):                                # a cross where each eye was
        for i in range(3):
            dot(s, HEAD, 'front', x0 + i, 3 + i, BLACK)
            dot(s, HEAD, 'front', x0 + 2 - i, 3 + i, BLACK)
    row(s, HEAD, 'front', 7, (3, 4), (90, 50, 56))
    for x, y in ((3, 3), (3, 4), (4, 4), (3, 5), (4, 5), (5, 5), (3, 6), (4, 7)):   # the arrow
        dot(s, BODY, 'front', x, y, WHITE)
    return s

def persolus(n):
    s = base(n, tone='light', hair=(170, 170, 166), style='long', shirt=(96, 76, 56), pants=(70, 58, 46), shoes=(90, 76, 60), beard=True, belt=(150, 130, 90),
             eyes=(120, 130, 140), dirt=40)
    for y in (5, 6, 7):                              # the beard, down onto his chest
        row(s, HEAD, 'front', y, range(1, 7), (176, 176, 172), 8)
    row(s, HEAD, 'front', 6, (3, 4), (110, 80, 76))
    for y in range(0, 4):
        row(s, BODY, 'front', y, range(2 + y // 2, 6 - y // 2), (168, 168, 164), 8)
    row(s, HEAD, 'front', 2, (2, 5), (170, 130, 110))         # lined
    hood(s, (84, 66, 50))
    return s

def puppeteer(n):
    s = base(n, tone='grey', hair=(18, 18, 20), style='fringe', shirt=(28, 28, 32), pattern='raincoat', pants=(34, 34, 40), shoes=(20, 20, 22),
             hat=('beanie', (40, 40, 44)), neckerchief=(110, 110, 116), dirt=3)
    eyes(s, (255, 204, 50), 3, 1, 2)                 # gold where the eyes and mouth are
    row(s, HEAD, 'front', 4, (1, 2, 5, 6), (200, 150, 30))
    smile(s, (255, 204, 50))
    for arm in (RARM, LARM):                         # and gold thread down to the fingers
        for y in range(6, 12):
            dot(s, arm, 'front', 1, y, (240, 196, 60))
            dot(s, arm, 'front', 3, y, (240, 196, 60))
        row(s, arm, 'front', 11, range(4), (60, 60, 66))
    return s

def ann(n):
    s = base(n, tone='sick', hair=(30, 22, 24), style='long', shirt=(232, 232, 228), sleeves='short', pants=(232, 232, 228), shoes=(226, 226, 222), eyes=(190, 40, 40), dirt=6)
    for y in (5, 6, 7):                              # the mask over her mouth
        row(s, HEAD, 'front', y, range(1, 7), (206, 226, 230))
    row(s, HEAD, 'front', 6, (2, 3, 4), BLOOD)
    dot(s, HEAD, 'front', 3, 7, BLOOD)
    area(s, HAT, 'top', WHITE, 1, 1, 6, 5)           # the cap
    row(s, HAT, 'front', 0, range(1, 7), WHITE)
    row(s, HAT, 'front', 1, range(1, 7), WHITE)
    row(s, HAT, 'front', 0, (3, 4), RED)
    row(s, HAT, 'front', 1, (2, 3, 4, 5), RED)
    for x, y in ((3, 2), (4, 2), (2, 3), (3, 3), (4, 3), (5, 3), (3, 4), (4, 4)):   # the cross
        dot(s, BODY, 'front', x, y, RED)
    spatter(s, BODY, 'front', 16)
    spatter(s, BODY, 'back', 6)
    for leg in (RLEG, LLEG):                         # the dress to the knee, sewn legs under it
        for side in SIDES:
            for y in range(6, 10):
                row(s, leg, side, y, range(4), (198, 206, 190))
            row(s, leg, side, 8, (1, 3), (70, 40, 40))
        spatter(s, leg, 'front', 3)
    for arm in (RARM, LARM):
        for side in SIDES:
            row(s, arm, side, 7, (0, 2), (70, 40, 40))
    return s

ALL = dict(toby=toby, habit=habit, jeff=jeff, clockwork=clockwork, alex=alex, judge=judge, runner=runner, nathan=nathan, xvirus=xvirus,
           hoodie=hoodie, cat_hunter=cat_hunter, eyeless_jack=eyeless_jack, jane=jane, liu=liu, nina=nina, kagekao=kagekao,
           laughing_jack=laughing_jack, painter=painter, scars=scars, masky=masky, deadhead=deadhead, firebrand=firebrand, swain=swain,
           observer=observer, cursor=cursor, persolus=persolus, puppeteer=puppeteer, ann=ann)

if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    made = []
    for i, (key, draw) in enumerate(ALL.items()):
        im = draw(5000 + i).im
        im.save(os.path.join(OUT, key + '.png'))
        made.append((key, im))
    if len(sys.argv) > 1:
        G.preview(made, sys.argv[1])
    print('named skins:', len(made))
