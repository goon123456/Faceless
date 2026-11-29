"""The raw cut on a torn body (textures/entity/gore_stump.png).

Blood on the ground and walls is drawn from the splatter designs made by tools/gen_splatters.py; the blood soaked
into torn bodies is made by tools/gen_gore_overlays.py.

Run from the project folder:  python3 tools/gen_gore_assets.py
"""
import math, random
from PIL import Image

A = "src/main/resources/assets/faceless"


def stump():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    r = random.Random(3)
    for y in range(16):
        for x in range(16):
            v = r.random()
            d = math.hypot(x - 7.5, y - 7.5)
            if d < 2.2:
                c = (226, 214, 190)  # spine
            elif v < 0.08:
                c = (210, 190, 165)  # bone
            elif v < 0.35:
                c = (150, 34, 44)    # meat
            else:
                c = (r.randint(70, 115), r.randint(0, 8), r.randint(0, 8))
            img.putpixel((x, y), (*c, 255))
    return img


def main():
    stump().save(f"{A}/textures/entity/gore_stump.png")
    print("done")


main()
