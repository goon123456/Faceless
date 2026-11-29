"""Hundreds of blood splatters, each drawn once (64x64, soft edges), picked at random for each stain.

Kinds (the counts must match BloodBlockEntity.COUNTS):
  spray  : flung across the floor, flying "up" the texture (the impact at the bottom); turned to the way it flew
  pool   : a puddle on its own
  soaked : the middle of a big pool (reaches every edge, so they join up)
  edge   : a pool's ragged edge (the pool is "up" the texture)
  corner : a pool's ragged corner (the pool is the top-left)
  wall   : flung against a wall, with drips running down
  run    : rain carrying blood down a wall (streaks top to bottom)

Writes src/main/resources/assets/faceless/textures/block/splatter/<kind>_<n>.png (the block atlas picks up everything
under textures/block/), src/main/java/com/faceless/block/SplatterMasks.java (which eighths of each design have blood
in them, so the game knows which neighbouring blocks a big splatter reaches, and how many designs there are), and a
preview sheet if given a path.
"""
import math, os, sys
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'textures', 'block', 'splatter')
MASKS = os.path.join(HERE, '..', 'src', 'main', 'java', 'com', 'faceless', 'block', 'SplatterMasks.java')
S = 64
COUNTS = {'spray': 120, 'pool': 40, 'soaked': 24, 'edge': 32, 'corner': 16, 'wall': 48, 'run': 30}

yy, xx = np.mgrid[0:S, 0:S].astype(np.float32) + 0.5


def value_noise(rng, cells):
    g = rng.random((cells + 2, cells + 2)).astype(np.float32)
    fx = xx / S * cells
    fy = yy / S * cells
    x0 = np.floor(fx).astype(int)
    y0 = np.floor(fy).astype(int)
    tx = fx - x0
    ty = fy - y0
    tx = tx * tx * (3 - 2 * tx)
    ty = ty * ty * (3 - 2 * ty)
    a = g[y0, x0] * (1 - tx) + g[y0, x0 + 1] * tx
    b = g[y0 + 1, x0] * (1 - tx) + g[y0 + 1, x0 + 1] * tx
    return a * (1 - ty) + b * ty


def blob(rng, cx, cy, r, amp, edge=1.2):
    """A disc with a wobbly edge (a few random harmonics around it)."""
    ang = np.arctan2(yy - cy, xx - cx)
    rr = np.full_like(ang, r)
    for k in range(2, 7):
        rr += r * amp / k * np.sin(k * ang + rng.random() * 6.283) * rng.random()
    d = np.hypot(xx - cx, yy - cy)
    return np.clip((rr - d) / edge + 0.5, 0, 1)


def ellipse(cx, cy, rx, ry, rot, edge=0.9):
    c, s = math.cos(rot), math.sin(rot)
    dx, dy = xx - cx, yy - cy
    u = (dx * c + dy * s) / max(rx, 0.3)
    v = (-dx * s + dy * c) / max(ry, 0.3)
    d = np.sqrt(u * u + v * v)
    return np.clip((1 - d) * min(rx, ry) / edge + 0.5, 0, 1)


def streak(x0, y0, x1, y1, w0, w1, edge=0.8):
    """A line from (x0,y0) to (x1,y1), w0 wide at the start, tapering to w1."""
    vx, vy = x1 - x0, y1 - y0
    L2 = vx * vx + vy * vy + 1e-6
    t = np.clip(((xx - x0) * vx + (yy - y0) * vy) / L2, 0, 1)
    px, py = x0 + t * vx, y0 + t * vy
    d = np.hypot(xx - px, yy - py)
    w = (w0 + (w1 - w0) * t) * 0.5
    return np.clip((w - d) / edge + 0.5, 0, 1)


def union(a, b):
    return np.maximum(a, b)


def colorize(rng, alpha, thick=None, diluted=False):
    """Blood colours: darker where it's thick, a darker ring where the edge dries first, a little wet shine."""
    n = value_noise(rng, 6) * 0.5 + value_noise(rng, 13) * 0.5
    base = np.array([132, 6, 10], np.float32) if not diluted else np.array([150, 38, 36], np.float32)
    dark = np.array([84, 2, 6], np.float32) if not diluted else np.array([118, 30, 28], np.float32)
    if thick is None:
        thick = alpha
    k = np.clip(thick * 0.65 + (n - 0.5) * 0.5, 0, 1)[..., None]
    rgb = base * (1 - k) + dark * k
    # the rim dries darker (where the coverage is only just there)
    rim = np.clip(1 - np.abs(alpha - 0.55) / 0.45, 0, 1)[..., None] * 0.35
    rgb = rgb * (1 - rim) + dark * 0.85 * rim
    a = alpha * (0.78 if diluted else 1.0)
    img = np.dstack([np.clip(rgb, 0, 255), np.clip(a * 255, 0, 255)]).astype(np.uint8)
    return Image.fromarray(img, 'RGBA')


def droplets_toward(rng, alpha, ox, oy, dir_ang, spread, n, dmin, dmax, rmax, tails=0.35):
    """Drops flung from (ox, oy) toward dir_ang: smaller the further they flew, stretched the way they went."""
    for _ in range(n):
        a = dir_ang + rng.normal(0, spread)
        d = dmin + (dmax - dmin) * rng.random() ** 0.7
        x, y = ox + math.cos(a) * d, oy + math.sin(a) * d
        r = max(0.55, rmax * (1.15 - d / dmax) * (0.45 + rng.random() * 0.7))
        alpha = union(alpha, ellipse(x, y, r * (1 + d / 45), r, a))
        if rng.random() < tails and r > 1.0:
            back = d * (0.12 + rng.random() * 0.18)
            alpha = union(alpha, streak(x, y, x - math.cos(a) * back, y - math.sin(a) * back, r * 0.9, 0.4))
    return alpha


def spray(rng):
    ox, oy = 32 + rng.normal(0, 3), 50 + rng.normal(0, 2)
    r0 = 5 + rng.random() * 6
    alpha = blob(rng, ox, oy, r0, 0.25 + rng.random() * 0.25)
    for _ in range(rng.integers(0, 3)):  # a lobe or two
        a = rng.random() * 6.283
        alpha = union(alpha, blob(rng, ox + math.cos(a) * r0 * 0.8, oy + math.sin(a) * r0 * 0.6, r0 * (0.35 + rng.random() * 0.3), 0.3))
    up = -math.pi / 2
    for _ in range(rng.integers(3, 10)):  # streaks fanning out the way it flew
        a = up + rng.normal(0, 0.55)
        L = 10 + rng.random() * 26
        x0, y0 = ox + math.cos(a) * r0 * 0.7, oy + math.sin(a) * r0 * 0.7
        x1, y1 = x0 + math.cos(a) * L, y0 + math.sin(a) * L
        alpha = union(alpha, streak(x0, y0, x1, y1, 2 + rng.random() * 3.5, 0.5))
        if rng.random() < 0.6:
            alpha = union(alpha, blob(rng, x1, y1, 1.2 + rng.random() * 1.8, 0.2))
    alpha = droplets_toward(rng, alpha, ox, oy, up, 0.7, int(rng.integers(15, 45)), r0 + 2, 44, 3.4)
    for _ in range(rng.integers(8, 30)):  # mist
        a = up + rng.normal(0, 1.0)
        d = r0 + rng.random() * 36
        alpha = union(alpha, ellipse(ox + math.cos(a) * d, oy + math.sin(a) * d, 0.6 + rng.random() * 0.6, 0.6, a))
    return colorize(rng, alpha * vignette(2.5))


def pool(rng):
    # kept well inside the picture (the game scales it up to the size of the puddle), so it never ends in a straight line
    cx, cy = 32 + rng.normal(0, 2), 32 + rng.normal(0, 2)
    r0 = 10 + rng.random() * 8
    alpha = blob(rng, cx, cy, r0, 0.15 + rng.random() * 0.2, edge=1.3)
    for _ in range(rng.integers(2, 6)):
        a = rng.random() * 6.283
        alpha = union(alpha, blob(rng, cx + math.cos(a) * r0 * 0.8, cy + math.sin(a) * r0 * 0.8, r0 * (0.25 + rng.random() * 0.28), 0.3))
    for _ in range(rng.integers(4, 14)):
        a = rng.random() * 6.283
        d = r0 * (1.1 + rng.random() * 0.4)
        alpha = union(alpha, blob(rng, cx + math.cos(a) * d, cy + math.sin(a) * d, 0.6 + rng.random() * 1.4, 0.2))
    alpha *= vignette(3)
    return colorize(rng, alpha, thick=np.clip(alpha * 1.3, 0, 1))


def vignette(margin):
    """Fades to nothing within `margin` px of the tile's edges (so a puddle never ends in a straight line)."""
    e = np.minimum(np.minimum(xx, S - xx), np.minimum(yy, S - yy))
    return np.clip(e / margin, 0, 1)


def soaked(rng):
    alpha = np.ones((S, S), np.float32)
    n = value_noise(rng, 5) * 0.6 + value_noise(rng, 11) * 0.4
    for _ in range(rng.integers(0, 4)):  # a few dry gaps, never at the edges
        alpha = np.minimum(alpha, 1 - blob(rng, 10 + rng.random() * 44, 10 + rng.random() * 44, 1 + rng.random() * 2.5, 0.3))
    return colorize(rng, alpha, thick=np.clip(0.55 + (n - 0.5) * 0.9, 0, 1))


def edge(rng):
    # the pool is at the top (y=0); its ragged edge runs across the middle
    base = 18 + rng.random() * 14
    alpha = np.zeros((S, S), np.float32)
    line = base + sum(rng.normal(0, 3) * np.sin(xx[0] / S * 6.283 * k + rng.random() * 6.283) / k for k in range(1, 6))
    alpha = np.clip((line[None, :] - yy) / 1.5 + 0.5, 0, 1).astype(np.float32)
    for _ in range(rng.integers(3, 9)):
        x = rng.random() * 64
        alpha = union(alpha, blob(rng, x, line[int(min(63, x))] + rng.random() * 3, 2 + rng.random() * 5, 0.3))
    for _ in range(rng.integers(5, 16)):
        x, y = rng.random() * 64, base + 6 + rng.random() * 26
        alpha = union(alpha, blob(rng, x, y, 0.7 + rng.random() * 1.8, 0.2))
    side = np.clip(np.minimum(xx, S - xx) / 2.5, 0, 1)
    alpha = np.where(yy < 3, alpha, alpha * np.maximum(side, (yy < base - 4).astype(np.float32)))
    return colorize(rng, alpha, thick=np.clip(alpha * (1 - yy / 64) * 1.4, 0, 1))


def corner(rng):
    r0 = 26 + rng.random() * 16
    alpha = blob(rng, 0, 0, r0, 0.2 + rng.random() * 0.2, edge=1.4)
    for _ in range(rng.integers(3, 9)):
        a = rng.random() * 1.57
        d = r0 * (1.0 + rng.random() * 0.35)
        alpha = union(alpha, blob(rng, math.cos(a) * d, math.sin(a) * d, 0.8 + rng.random() * 2.2, 0.2))
    return colorize(rng, alpha, thick=np.clip(alpha * 1.2, 0, 1))


def wall(rng):
    ox, oy = 32 + rng.normal(0, 5), 24 + rng.normal(0, 5)
    r0 = 4 + rng.random() * 6
    alpha = blob(rng, ox, oy, r0, 0.3)
    for _ in range(rng.integers(3, 8)):
        a = rng.random() * 6.283
        L = 6 + rng.random() * 18
        x0, y0 = ox + math.cos(a) * r0 * 0.7, oy + math.sin(a) * r0 * 0.7
        alpha = union(alpha, streak(x0, y0, x0 + math.cos(a) * L, y0 + math.sin(a) * L, 1.5 + rng.random() * 2.5, 0.5))
    alpha = droplets_toward(rng, alpha, ox, oy, rng.random() * 6.283, 2.5, int(rng.integers(12, 35)), r0 + 1, 30, 2.8, tails=0.2)
    # gravity: drips run down from the bigger blood, ending in a bead
    for _ in range(rng.integers(2, 7)):
        x = ox + rng.normal(0, r0 * 0.7)
        top = oy + rng.random() * r0 * 0.5
        L = 8 + rng.random() * 30
        w = 1.4 + rng.random() * 1.8
        alpha = union(alpha, streak(x, top, x + rng.normal(0, 0.6), min(62, top + L), w, w * 0.8))
        alpha = union(alpha, blob(rng, x, min(61, top + L), w * 0.9 + 0.6, 0.15))
    return colorize(rng, alpha * vignette(1.5))


def run(rng):
    # rain carrying it down: thin, watery streaks the whole way down (they continue onto the block below)
    alpha = np.zeros((S, S), np.float32)
    for _ in range(rng.integers(3, 9)):
        x = 6 + rng.random() * 52
        w = 0.9 + rng.random() * 2.2
        stop = 64 if rng.random() < 0.6 else 20 + rng.random() * 40
        wob = [rng.normal(0, 0.8) for _ in range(4)]
        pts = [(x + wob[i], 16 * i) for i in range(4)] + [(x + wob[3], stop)]
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            if y0 >= stop:
                break
            alpha = union(alpha, streak(x0, y0, x1, min(y1, stop), w, w))
        if stop < 64:
            alpha = union(alpha, blob(rng, x + wob[3], stop, w + 0.7, 0.15))
    return colorize(rng, alpha * 0.85, diluted=True)


GEN = {'spray': spray, 'pool': pool, 'soaked': soaked, 'edge': edge, 'corner': corner, 'wall': wall, 'run': run}


def preview(path):
    picks = [('spray', i) for i in range(0, 120, 12)] + [('pool', i) for i in range(0, 40, 8)] + [('soaked', 0), ('soaked', 7)] \
            + [('edge', i) for i in range(0, 32, 11)] + [('corner', 0), ('corner', 9)] + [('wall', i) for i in range(0, 48, 8)] \
            + [('run', i) for i in range(0, 30, 10)]
    cols = 8
    cell = 136
    rows = (len(picks) + cols - 1) // cols
    sheet = Image.new('RGBA', (cols * cell, rows * cell), (0, 0, 0, 255))
    from PIL import ImageDraw
    d = ImageDraw.Draw(sheet)
    grass = Image.new('RGBA', (128, 128), (96, 140, 70, 255))
    stone = Image.new('RGBA', (128, 128), (122, 122, 122, 255))
    for i, (k, n) in enumerate(picks):
        im = Image.open(os.path.join(OUT, f'{k}_{n}.png')).resize((128, 128), Image.NEAREST)
        bg = (stone if k in ('wall', 'run') else grass).copy()
        bg.alpha_composite(im)
        x, y = (i % cols) * cell + 4, (i // cols) * cell + 4
        sheet.paste(bg, (x, y))
        d.text((x + 3, y + 3), f'{k} {n}', fill=(255, 255, 255, 255))
    sheet.save(path)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT):
        os.remove(os.path.join(OUT, f))
    total = 0
    masks = {}
    for k_index, (kind, count) in enumerate(COUNTS.items()):
        masks[kind] = []
        for i in range(count):
            rng = np.random.default_rng([k_index, i, 1907])
            img = GEN[kind](rng)
            img.save(os.path.join(OUT, f'{kind}_{i}.png'), optimize=True)
            a = np.asarray(img)[..., 3].reshape(8, 8, 8, 8).max(axis=(1, 3))  # [row][col] of 8x8-pixel cells
            bits = 0
            for row in range(8):
                for col in range(8):
                    if a[row, col] > 30:
                        bits |= 1 << (row * 8 + col)
            masks[kind].append(bits)
            total += 1
    with open(MASKS, 'w') as f:
        f.write('package com.faceless.block;\n\n')
        f.write('/**\n * Generated by tools/gen_splatters.py (do not edit by hand). For each splatter design (textures/block/splatter/),\n')
        f.write(' * which eighths of it have blood in them: bit {@code row * 8 + col}, row 0 at the top of the picture.\n */\n')
        f.write('final class SplatterMasks {\n    private SplatterMasks() {}\n\n')
        f.write('    static final String[] NAMES = {' + ', '.join(f'"{k}"' for k in COUNTS) + '};\n\n')
        f.write('    static final long[][] MASKS = {\n')
        for kind in COUNTS:
            vals = [f'0x{m:016X}L' for m in masks[kind]]
            f.write(f'        {{ // {kind}\n')
            for j in range(0, len(vals), 4):
                f.write('            ' + ', '.join(vals[j:j + 4]) + ',\n')
            f.write('        },\n')
        f.write('    };\n}\n')
    if len(sys.argv) > 1:
        preview(sys.argv[1])
    print('splatters:', total)
