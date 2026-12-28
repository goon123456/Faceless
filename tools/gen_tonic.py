"""Draws the bottle of herbs and the bitter tonic: the bottle of blood's own bottle, with something else in it.

Run from the project root: python3 tools/gen_tonic.py (their 3D models are in gen_models.py)
"""
from PIL import Image

ITEMS = "src/main/resources/assets/faceless/textures/item/"
# what floats among the herbs: leaves, a yellow head, a red petal, a bit of brown cap
LEAF, LEAF_DARK, YELLOW, RED, CAP = (74, 122, 44), (52, 92, 34), (236, 198, 40), (186, 40, 34), (134, 98, 70)
HERBS = {(6, 9): LEAF, (7, 9): LEAF, (7, 10): LEAF_DARK, (9, 9): YELLOW, (10, 9): YELLOW, (10, 10): (206, 158, 28),
         (6, 12): RED, (9, 12): CAP, (10, 12): CAP, (5, 11): LEAF_DARK}


def refill(name, dark, light, bits):
    img = Image.open(ITEMS + "blood_bottle.png").convert("RGBA")
    px = img.load()
    for y in range(16):
        for x in range(16):
            r, g, b, a = px[x, y]
            if a == 0 or r < g + 40:
                continue  # (glass)
            if y < 6:  # the cork
                k = r / 255
                px[x, y] = (int(186 * k), int(136 * k), int(86 * k), a)
                continue
            k = min(1.0, max(0.0, (r - 60) / 110))
            px[x, y] = tuple(round(d + (l - d) * k) for d, l in zip(dark, light)) + (a,)
            if (x, y) in bits:
                px[x, y] = bits[(x, y)] + (a,)
    img.save(ITEMS + name + ".png")


if __name__ == "__main__":
    refill("herb_bottle", (92, 130, 108), (150, 188, 166), HERBS)
    refill("bitter_tonic", (66, 54, 18), (124, 104, 38), {})
