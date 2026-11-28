"""Blood soaking into a torn body, spreading out from the cut: for each way he tears (waist, split, neck),
three stages drawn on the standard 64x64 player skin layout. Every texel is mapped back to where it sits
on the body, so the blood starts exactly at the cut and creeps outward from it.

Run from the project folder:  python3 tools/gen_gore_overlays.py
"""
import math, os, random
from PIL import Image

OUT = "src/main/resources/assets/faceless/textures/entity/gore"

# (name, x0, y0, z0, w, h, d, base u, v, overlay u, v): boxes in model pixels (x: their left, y: down, z: back)
BOXES = [
    ("head", -4, -8, -4, 8, 8, 8, 0, 0, 32, 0),
    ("body", -4, 0, -2, 8, 12, 4, 16, 16, 16, 32),
    ("rarm", -8, 0, -2, 4, 12, 4, 40, 16, 40, 32),
    ("larm", 4, 0, -2, 4, 12, 4, 32, 48, 48, 48),
    ("rleg", -4, 12, -2, 4, 12, 4, 0, 16, 0, 32),
    ("lleg", 0, 12, -2, 4, 12, 4, 16, 48, 0, 48),
]


def faces(x0, y0, z0, w, h, d, u, v):
    """The six faces of a box as (uv rect, 4 corner positions in uv order), exactly as ModelPart.Cube maps them."""
    mnx, mny, mnz, mxx, mxy, mxz = x0, y0, z0, x0 + w, y0 + h, z0 + d
    p = [(mnx, mny, mnz), (mxx, mny, mnz), (mxx, mxy, mnz), (mnx, mxy, mnz),
         (mnx, mny, mxz), (mxx, mny, mxz), (mxx, mxy, mxz), (mnx, mxy, mxz)]
    f4, f5, f6, f7, f8, f9 = u, u + d, u + d + w, u + d + w + w, u + d + w + d, u + d + w + d + w
    f10, f11, f12 = v, v + d, v + d + h
    spec = [((5, 4, 0, 1), f5, f10, f6, f11, "end"), ((2, 3, 7, 6), f6, f11, f7, f10, "end"),
            ((0, 4, 7, 3), f4, f11, f5, f12, "side"), ((1, 0, 3, 2), f5, f11, f6, f12, "side"),
            ((5, 1, 2, 6), f6, f11, f8, f12, "side"), ((4, 5, 6, 7), f8, f11, f9, f12, "side")]
    out = []
    for idx, u1, v1, u2, v2, kind in spec:
        # vertex 0 -> (u2, v1), 1 -> (u1, v1), 2 -> (u1, v2), 3 -> (u2, v2)
        out.append(((u1, v1, u2, v2), [p[i] for i in idx], kind))
    return out


def position(rect, corners, tu, tv):
    u1, v1, u2, v2 = rect
    s = (tu - u1) / (u2 - u1) if u2 != u1 else 0
    t = (tv - v1) / (v2 - v1) if v2 != v1 else 0
    c0, c1, c2, c3 = corners  # (u2,v1), (u1,v1), (u1,v2), (u2,v2)
    return tuple((1 - s) * (1 - t) * c1[i] + s * (1 - t) * c0[i] + (1 - s) * t * c2[i] + s * t * c3[i] for i in range(3))


def distance(cut, name, pos):
    x, y, z = pos
    if cut == "waist":
        d = abs(y - 12)
        return d + (5 if name in ("rarm", "larm") else 0)  # the arms end near the waist but weren't cut
    if cut == "neck":
        d = abs(y)
        return d + (6 if name in ("rarm", "larm") else 0)
    # split: right down the middle of the head, the body and between the legs
    d = abs(x)
    return d + (3 if name in ("rarm", "larm") else 0)


STAGE_REACH = [None, 1.6, 3.8, 6.5]  # how far (pixels) the blood has spread at each stage


def make(cut, stage):
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    r = random.Random(hash((cut, 7)) & 0xffffffff)  # the same noise for every stage, so it grows, never jumps
    noise = {}
    for (name, x0, y0, z0, w, h, d, bu, bv, ou, ov) in BOXES:
        for layer, (u, v) in enumerate(((bu, bv), (ou, ov))):
            for rect, corners, kind in faces(x0, y0, z0, w, h, d, u, v):
                u1, v1, u2, v2 = rect
                lo_u, hi_u = sorted((u1, u2))
                lo_v, hi_v = sorted((v1, v2))
                for tv in range(int(lo_v), int(hi_v)):
                    for tu in range(int(lo_u), int(hi_u)):
                        if (tu, tv) not in noise:
                            noise[(tu, tv)] = (r.random(), r.random(), r.random())
                        n1, n2, n3 = noise[(tu, tv)]
                        dist = distance(cut, name, position(rect, corners, tu + 0.5, tv + 0.5))
                        scale = {"split": 0.7, "neck": 0.55}.get(cut, 1.0)  # (a head is small: don't drown the face)
                        reach = STAGE_REACH[stage] * scale + (n1 - 0.5) * 2.4 * scale
                        if layer == 1:
                            reach -= 1.0  # the outer layer (sleeves, jacket) soaks a little behind
                        wet = dist < reach
                        if not wet and stage == 3 and n2 < 0.07:
                            wet = True  # flecks thrown everywhere once it's all over
                        if not wet:
                            continue
                        near = max(0.0, 1 - dist / max(1.0, reach))
                        c = int(70 + 55 * (1 - near) + n3 * 20)
                        a = int(170 + 80 * near + n3 * 5)
                        img.putpixel((tu, tv), (c, int(n2 * 8), int(n3 * 8), min(250, a)))
    # Running down: drips below the wet parts of the side faces (v increases downward on them).
    px = img.load()
    for (name, x0, y0, z0, w, h, d, bu, bv, ou, ov) in BOXES:
        for rect, corners, kind in faces(x0, y0, z0, w, h, d, bu, bv):
            if kind != "side" or stage < 2:
                continue
            u1, v1, u2, v2 = rect
            for tu in range(int(min(u1, u2)), int(max(u1, u2))):
                for tv in range(int(v1), int(v2)):
                    if px[tu, tv][3] > 200 and r.random() < 0.12 * (stage - 1):
                        for k in range(1, r.randint(2, 7)):
                            if tv + k < v2 and px[tu, tv + k][3] == 0:
                                px[tu, tv + k] = (r.randint(70, 110), 0, 0, 230)
    return img


def main():
    os.makedirs(OUT, exist_ok=True)
    for cut in ("waist", "split", "neck"):
        for stage in (1, 2, 3):
            make(cut, stage).save(f"{OUT}/{cut}_{stage}.png")
    print("done")


main()
