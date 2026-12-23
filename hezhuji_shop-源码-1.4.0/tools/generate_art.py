from pathlib import Path
from PIL import Image, ImageDraw
import json
import random

ROOT = Path(__file__).resolve().parents[1]
SPRITES = ROOT / "src/main/resources/assets/hezhuji_shop/textures/gui/sprites"
ITEMS = ROOT / "src/main/resources/assets/hezhuji_shop/textures/item"
SPRITES.mkdir(parents=True, exist_ok=True)
ITEMS.mkdir(parents=True, exist_ok=True)
random.seed(20261223)


def panel(name, base, dark, mid, light, accent, border=10, size=48):
    image = Image.new("RGBA", (size, size), base + (255,))
    d = ImageDraw.Draw(image)
    d.rectangle((0, 0, size - 1, size - 1), outline=dark + (255,), width=2)
    d.rectangle((3, 3, size - 4, size - 4), outline=mid + (255,), width=2)
    d.rectangle((6, 6, size - 7, size - 7), outline=light + (255,), width=1)
    d.rectangle((8, 8, size - 9, size - 9), fill=base + (255,))
    for y in range(12, size - 10, 9):
        shade = tuple(max(0, c - random.randint(2, 8)) for c in base)
        d.line((10, y, size - 11, y), fill=shade + (110,), width=1)
    for x, y, sx, sy in [(2, 2, 1, 1), (size-3, 2, -1, 1), (2, size-3, 1, -1), (size-3, size-3, -1, -1)]:
        d.line((x, y, x + sx * 5, y), fill=accent + (255,), width=1)
        d.line((x, y, x, y + sy * 5), fill=accent + (255,), width=1)
        d.point((x + sx * 2, y + sy * 2), fill=light + (255,))
    image.save(SPRITES / f"{name}.png")
    meta = {"gui": {"scaling": {"type": "nine_slice", "width": size, "height": size,
                                  "border": {"left": border, "right": border, "top": border, "bottom": border},
                                  "stretch_inner": False}}}
    (SPRITES / f"{name}.png.mcmeta").write_text(json.dumps(meta, indent=2), encoding="utf-8")


panel("panel", (104, 101, 80), (45, 52, 42), (79, 87, 65), (151, 137, 99), (105, 121, 77))
panel("button", (92, 99, 72), (47, 54, 42), (111, 113, 77), (159, 142, 91), (175, 148, 73), border=8, size=32)
panel("button_active", (116, 113, 72), (63, 64, 43), (144, 126, 71), (190, 158, 79), (213, 179, 86), border=8, size=32)
panel("card", (80, 84, 65), (48, 54, 43), (91, 98, 71), (130, 120, 85), (119, 127, 77), border=8, size=32)
panel("card_active", (105, 104, 69), (58, 60, 42), (128, 116, 66), (174, 147, 73), (202, 170, 81), border=8, size=32)

slot = Image.new("RGBA", (24, 24), (62, 65, 52, 255))
d = ImageDraw.Draw(slot)
d.rectangle((0, 0, 23, 23), outline=(42, 48, 39, 255), width=2)
d.rectangle((3, 3, 20, 20), outline=(135, 124, 88, 255), width=1)
d.rectangle((5, 5, 18, 18), fill=(77, 80, 62, 255))
d.line((5, 5, 18, 5), fill=(151, 136, 94, 255))
d.line((5, 5, 5, 18), fill=(127, 125, 87, 255))
d.line((5, 18, 18, 18), fill=(48, 53, 42, 255))
d.line((18, 5, 18, 18), fill=(48, 53, 42, 255))
slot.save(SPRITES / "slot.png")
(SPRITES / "slot.png.mcmeta").write_text(json.dumps({"gui": {"scaling": {"type": "nine_slice", "width": 24, "height": 24,
    "border": {"left": 6, "right": 6, "top": 6, "bottom": 6}, "stretch_inner": False}}}, indent=2), encoding="utf-8")

coin = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
d = ImageDraw.Draw(coin)
d.ellipse((2, 0, 13, 15), fill=(111, 75, 26, 255))
d.ellipse((3, 1, 12, 14), fill=(205, 158, 53, 255))
d.ellipse((5, 2, 10, 13), fill=(232, 193, 84, 255))
d.line((5, 3, 5, 11), fill=(255, 230, 137, 255))
d.line((10, 4, 10, 12), fill=(165, 116, 36, 255))
d.line((7, 4, 7, 12), fill=(146, 108, 38, 255))
d.line((5, 6, 9, 4), fill=(255, 224, 123, 255))
d.line((6, 9, 10, 7), fill=(255, 224, 123, 255))
d.point((4, 2), fill=(255, 244, 175, 255))
coin.save(ITEMS / "mario_coin.png")
print("Generated nine-slice GUI sprites and 16x16 shared coin icon")
