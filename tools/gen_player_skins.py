"""Original skins for the players who aren't there (see haunt/Strangers): thirty-six ordinary-looking people in six
sets of six, the kind of skins you'd see on any server. Built with the same painter as the bodies' skins
(tools/gen_skins.py). Writes src/main/resources/assets/faceless/textures/entity/players/p00.png .. p35.png, and a
preview sheet if a path is given: python3 tools/gen_player_skins.py [preview.png]"""
import os, random, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_skins as g

OUT = os.path.join(g.HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'textures', 'entity', 'players')
TONES = list(g.SKIN_TONES)
HAIR = [(30, 22, 18), (60, 36, 24), (92, 64, 40), (150, 100, 50), (210, 180, 110), (150, 40, 30), (70, 70, 72), (230, 226, 215),
        (40, 60, 150), (150, 60, 150), (40, 130, 110)]
EYES = [(70, 90, 120), (60, 42, 30), (70, 110, 70), (90, 70, 50), (60, 70, 90)]
BRIGHT = [(200, 50, 50), (50, 110, 200), (60, 160, 80), (230, 170, 40), (150, 70, 180), (40, 170, 170), (230, 110, 40), (220, 90, 150),
          (240, 240, 240), (40, 40, 46)]
MUTED = [(110, 96, 74), (74, 104, 64), (64, 78, 104), (120, 60, 60), (90, 90, 100), (60, 60, 70), (140, 116, 80)]
PANTS = [(64, 78, 104), (44, 46, 54), (110, 98, 74), (50, 50, 58), (90, 74, 50), (70, 90, 140), (40, 40, 46)]
SHOES = [(60, 45, 35), (220, 220, 225), (70, 70, 74), (200, 60, 60), (40, 40, 44), (230, 230, 230)]
STYLES = ['short', 'short', 'long', 'bun', 'buzz', 'curly', 'braids', 'fringe']

# six sets, six people each: what they all have in common, and what's left to chance
SETS = [
    ('hoodies',  dict(pattern='hoodie'), BRIGHT),
    ('stripes',  dict(pattern='stripes', sleeves='short'), BRIGHT),
    ('plaid',    dict(pattern='plaid'), BRIGHT),
    ('collars',  dict(pattern='collar'), MUTED + BRIGHT[:4]),
    ('vests',    dict(pattern='vest'), MUTED),
    ('outdoors', dict(pattern='raincoat', boots=True), BRIGHT[:6] + MUTED),
]


def specs():
    out = []
    for s, (set_name, base, colours) in enumerate(SETS):
        for i in range(6):
            r = random.Random(7000 + s * 10 + i)
            style = r.choice(STYLES)
            shirt = r.choice(colours)
            spec = dict(base, tone=r.choice(TONES), hair=r.choice(HAIR if r.random() < 0.8 else HAIR[-3:]), style=style, shirt=shirt,
                        shirt2=r.choice([c for c in BRIGHT + MUTED if c != shirt]), pants=r.choice(PANTS), shoes=r.choice(SHOES),
                        eyes=r.choice(EYES), dirt=0)
            if style in ('long', 'bun', 'braids') or r.random() < 0.15:
                spec['lashes'] = True
            if style in ('short', 'buzz') and r.random() < 0.3:
                spec['beard'] = True
            if r.random() < 0.22:
                spec['glasses'] = r.choice([(30, 30, 32), (70, 50, 40), (160, 30, 30)])
            if r.random() < 0.2:
                spec['freckles'] = True
            if r.random() < 0.3:
                spec['hat'] = (r.choice(['cap', 'beanie', 'headband']), r.choice(BRIGHT))
            if r.random() < 0.2 and set_name != 'outdoors':
                spec['shorts'] = True
            if r.random() < 0.3:
                spec['belt'] = (60, 44, 30)
            if set_name == 'outdoors' and r.random() < 0.5:
                spec['straps'], spec['pack'] = (50, 60, 42), r.choice(MUTED)
            out.append(('p%02d' % len(out), set_name, spec))
    return out


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    made = []
    for n, (name, set_name, spec) in enumerate(specs()):
        im = g.make(spec, 9000 + n)
        im.save(os.path.join(OUT, name + '.png'))
        made.append((name + ' ' + set_name, im))
    if len(sys.argv) > 1:
        g.preview(made, sys.argv[1])
    print(len(made), 'player skins')
