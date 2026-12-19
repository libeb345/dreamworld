"""Generates all Dreamworld textures and the simple block/item model JSONs.

Run from the project root:  python tools/generate_assets.py
Uses Pillow only.
"""
from pathlib import Path
import json
import math
import random

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src/main/resources/assets/dreamworld"
TEX_BLOCK = ASSETS / "textures/block"
TEX_ITEM = ASSETS / "textures/item"
TEX_ENTITY = ASSETS / "textures/entity"
TEX_EFFECT = ASSETS / "textures/mob_effect"
MODELS_BLOCK = ASSETS / "models/block"
MODELS_ITEM = ASSETS / "models/item"
BLOCKSTATES = ASSETS / "blockstates"

for d in (TEX_BLOCK, TEX_ITEM, TEX_ENTITY, TEX_EFFECT, MODELS_BLOCK, MODELS_ITEM, BLOCKSTATES):
    d.mkdir(parents=True, exist_ok=True)


def save(img, path):
    img.save(path)
    print("wrote", path.relative_to(ROOT))


def pixel_art(rows, palette, path, scale=1):
    h = len(rows)
    w = len(rows[0])
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in palette:
                px[x, y] = palette[ch]
    if scale != 1:
        img = img.resize((w * scale, h * scale), Image.NEAREST)
    save(img, path)
    return img


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


# --------------------------------------------------------------------------- item textures (16x16)
SNACK_ART = [
    "................",
    "......1..11.....",
    "....112222211...",
    "...223333333221.",
    "..2333333333332.",
    ".233334444333332",
    ".233344544433332",
    ".233344444433332",
    ".233334444333332",
    "..2333333333332.",
    "..2233333333221.",
    "...22233332221..",
    "....122222211...",
    ".....1111111....",
    "..1..........1..",
    "................",
]
SNACK_PALETTE = {
    "1": (138, 90, 68, 255),
    "2": (196, 141, 98, 255),
    "3": (255, 233, 190, 255),
    "4": (242, 124, 157, 255),
    "5": (255, 196, 212, 255),
}

PROOF_ART = [
    "................",
    ".......11.......",
    "...1...11...1...",
    "....11111111....",
    "...1222222221...",
    "..122333332221..",
    ".12333444433321.",
    ".12334455443321.",
    ".12334444433321.",
    ".12333444333321.",
    "..122333333221..",
    "...1222222221...",
    "....11111111....",
    "...1...11...1...",
    ".......11.......",
    "................",
]
PROOF_PALETTE = {
    "1": (138, 90, 18, 255),
    "2": (255, 212, 90, 255),
    "3": (255, 240, 168, 255),
    "4": (255, 143, 184, 255),
    "5": (255, 255, 255, 255),
}

pixel_art(SNACK_ART, SNACK_PALETTE, TEX_ITEM / "dream_snack.png")
pixel_art(PROOF_ART, PROOF_PALETTE, TEX_ITEM / "sacred_proof.png")

FUSE_ART = [
    "................",
    "......1111......",
    ".....122221.....",
    ".....1....1.....",
    ".....133331.....",
    "......3443......",
    "......3453......",
    "......3443......",
    "......3453......",
    "......3443......",
    "......3453......",
    ".....133331.....",
    ".....1....1.....",
    ".....122221.....",
    "......1111......",
    "................",
]
FUSE_PALETTE = {
    "1": (60, 52, 46, 255),
    "2": (190, 180, 158, 255),
    "3": (128, 72, 36, 255),
    "4": (214, 150, 84, 255),
    "5": (255, 224, 160, 255),
}
pixel_art(FUSE_ART, FUSE_PALETTE, TEX_ITEM / "fuse.png")


# --------------------------------------------------------------------------- block textures
def base_plate(top, bottom, seed=0, noise=6):
    rnd = random.Random(seed)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        t = y / 15.0
        c = [int(top[i] * (1 - t) + bottom[i] * t) for i in range(3)]
        for x in range(16):
            n = rnd.randint(-noise, noise)
            px[x, y] = (max(0, min(255, c[0] + n)), max(0, min(255, c[1] + n)), max(0, min(255, c[2] + n)), 255)
    return img


def draw_signal_lamp(color, path, lit=True):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # dark housing
    d.rectangle([0, 0, 15, 15], fill=(30, 28, 34, 255))
    d.rectangle([1, 1, 14, 14], fill=(46, 44, 54, 255))
    # lamp lens
    d.rectangle([3, 3, 12, 12], fill=(22, 22, 26, 255))
    if lit:
        r, g, b = color
        for y in range(3, 13):
            for x in range(3, 13):
                dist = math.hypot(x - 7.5, y - 7.5) / 5.2
                k = max(0.0, 1.0 - dist)
                k2 = k ** 0.65
                px = (
                    int(min(255, 20 + (r + 60) * k2 + 90 * (k ** 3))),
                    int(min(255, 16 + (g + 50) * k2 + 80 * (k ** 3))),
                    int(min(255, 16 + (b + 50) * k2 + 80 * (k ** 3))),
                    255,
                )
                img.putpixel((x, y), px)
        # hot center
        img.putpixel((7, 7), (255, 255, 240, 255))
        img.putpixel((8, 7), (255, 252, 230, 255))
        img.putpixel((7, 8), (255, 252, 230, 255))
    else:
        d.rectangle([4, 4, 11, 11], fill=(38, 38, 46, 255))
        d.line([5, 5, 10, 10], fill=(58, 56, 68, 255))
        d.line([10, 5, 5, 10], fill=(40, 40, 48, 255))
    # corner rivets / glass frame
    for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        img.putpixel((x, y), (110, 106, 120, 255))
    img.putpixel((2, 7), (80, 76, 90, 255))
    img.putpixel((13, 7), (80, 76, 90, 255))
    save(img, path)


draw_signal_lamp(None, TEX_BLOCK / "signal_off.png", lit=False)
draw_signal_lamp((240, 48, 48), TEX_BLOCK / "signal_red.png")
draw_signal_lamp((250, 205, 48), TEX_BLOCK / "signal_yellow.png")
draw_signal_lamp((66, 235, 96), TEX_BLOCK / "signal_green.png")

# keypad
img = base_plate((58, 62, 78), (38, 40, 52), seed=11, noise=3)
d = ImageDraw.Draw(img)
d.rectangle([1, 1, 14, 3], fill=(20, 24, 32, 255))
d.rectangle([2, 2, 12, 2], fill=(70, 220, 220, 255))  # little display
d.point((13, 2), fill=(255, 90, 90, 255))
keys = [(3, 5), (7, 5), (11, 5), (3, 8), (7, 8), (11, 8), (3, 11), (7, 11), (11, 11)]
for i, (kx, ky) in enumerate(keys):
    col = (150, 158, 180, 255) if i != 10 else (240, 200, 80, 255)
    if i == 9:
        col = (110, 220, 140, 255)
    if i == 8:
        col = (240, 110, 110, 255)
    d.rectangle([kx - 1, ky - 1, kx + 1, ky + 1], fill=col)
    d.point((kx, ky), fill=(250, 250, 255, 255))
d.rectangle([5, 14, 10, 14], fill=(24, 26, 34, 255))
save(img, TEX_BLOCK / "keypad.png")

# light switch (breaker)
img = base_plate((214, 176, 62), (150, 116, 34), seed=22, noise=4)
d = ImageDraw.Draw(img)
for i in range(-16, 16, 4):
    d.polygon([(i, 15), (i + 2, 15), (i + 7, 10), (i + 5, 10)], fill=(34, 30, 24, 255))
d.rectangle([0, 9, 15, 10], fill=(34, 30, 24, 255))
d.rectangle([4, 2, 11, 9], fill=(52, 46, 38, 255))
d.rectangle([5, 3, 10, 8], fill=(24, 22, 20, 255))
# lever knob
d.rectangle([7, 3, 8, 6], fill=(190, 190, 198, 255))
d.rectangle([6, 2, 9, 3], fill=(226, 70, 60, 255))
d.point((6, 2), fill=(255, 170, 150, 255))
save(img, TEX_BLOCK / "light_switch.png")

# recorder
img = base_plate((72, 76, 86), (44, 46, 54), seed=33, noise=4)
d = ImageDraw.Draw(img)
d.rectangle([1, 2, 14, 11], fill=(26, 28, 34, 255))
d.rectangle([2, 3, 13, 10], fill=(58, 62, 74, 255))
# cassette label
d.rectangle([4, 4, 11, 6], fill=(232, 222, 190, 255))
d.line([5, 5, 10, 5], fill=(120, 100, 80, 255))
# reels
for cx in (5, 10):
    d.ellipse([cx - 2, 6, cx + 2, 10], fill=(30, 30, 36, 255))
    d.ellipse([cx - 1, 7, cx + 1, 9], fill=(210, 210, 216, 255))
    d.point((cx, 8), fill=(30, 30, 36, 255))
# buttons + rec LED
d.rectangle([2, 12, 12, 13], fill=(30, 32, 40, 255))
for bx in (3, 5, 7, 9, 11):
    d.point((bx, 13), fill=(160, 160, 170, 255))
d.rectangle([13, 3, 14, 4], fill=(240, 60, 52, 255))
d.point((13, 12), fill=(90, 230, 130, 255))
save(img, TEX_BLOCK / "recorder.png")

# medical record
img = base_plate((186, 224, 220), (126, 170, 170), seed=44, noise=4)
d = ImageDraw.Draw(img)
# folder edge
d.rectangle([0, 0, 15, 1], fill=(90, 130, 134, 255))
d.rectangle([1, 3, 14, 14], fill=(244, 240, 226, 255))
d.rectangle([2, 4, 13, 13], fill=(255, 252, 242, 255))
# text lines
for ly in (6, 8, 10, 12):
    d.line([4, ly, 11, ly], fill=(150, 144, 130, 255))
# red cross
d.rectangle([6, 1, 9, 2], fill=(214, 66, 62, 255))
d.rectangle([7, 0, 8, 3], fill=(214, 66, 62, 255))
# paper clip
d.rectangle([2, 3, 3, 5], fill=(120, 124, 134, 255))
save(img, TEX_BLOCK / "medical_record.png")

# claw marks
img = base_plate((50, 46, 56), (30, 28, 36), seed=55, noise=5)
d = ImageDraw.Draw(img)
# wall cracks / bricks
d.line([0, 5, 15, 5], fill=(24, 22, 30, 255))
d.line([0, 11, 15, 11], fill=(24, 22, 30, 255))
for x in (4, 11):
    d.line([x, 0, x, 5], fill=(24, 22, 30, 255))
    d.line([(x + 3) % 15, 5, (x + 3) % 15, 11], fill=(24, 22, 30, 255))
    d.line([x, 11, x, 15], fill=(24, 22, 30, 255))
# three diagonal slashes
for ox, col in ((2, (216, 200, 186, 255)), (5, (232, 218, 204, 255)), (8, (200, 182, 170, 255))):
    for k in range(9):
        x = ox + k // 2
        y = 12 - k
        if 0 <= x < 16 and 0 <= y < 16:
            img.putpixel((x, y), col)
        if 0 <= x + 1 < 16 and 0 <= y < 16:
            if img.getpixel((x + 1, y))[0] < 150:
                img.putpixel((x + 1, y), (96, 36, 38, 255))
save(img, TEX_BLOCK / "claw_marks.png")

# rusted mirror (surface <-> otherworld shifter)
img = base_plate((96, 44, 34), (58, 26, 22), seed=66, noise=4)
d = ImageDraw.Draw(img)
d.rectangle([2, 2, 13, 13], fill=(46, 58, 62, 255))
d.rectangle([3, 3, 12, 12], fill=(72, 90, 96, 255))
# pale reflection streak
d.line([4, 12, 11, 4], fill=(176, 196, 196, 255))
d.line([5, 12, 11, 5], fill=(122, 142, 146, 255))
# blood running down the glass
d.line([9, 3, 6, 9], fill=(156, 34, 28, 255))
d.point((6, 9), fill=(190, 44, 34, 255))
d.point((7, 10), fill=(126, 26, 22, 255))
# cracks
d.line([3, 7, 8, 4], fill=(28, 34, 38, 255))
d.line([8, 4, 12, 8], fill=(28, 34, 38, 255))
d.line([8, 4, 9, 10], fill=(28, 34, 38, 255))
# corner rivets
for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
    img.putpixel((x, y), (154, 112, 82, 255))
save(img, TEX_BLOCK / "mirror.png")

# fuse box (otherworld maintenance room)
img = base_plate((110, 104, 96), (66, 60, 56), seed=77, noise=4)
d = ImageDraw.Draw(img)
d.rectangle([1, 1, 14, 14], outline=(30, 28, 26, 255))
d.rectangle([3, 3, 12, 12], fill=(52, 48, 44, 255))
# warning label plate
d.rectangle([4, 4, 11, 6], fill=(214, 198, 120, 255))
d.line([5, 5, 10, 5], fill=(90, 70, 30, 255))
# empty fuse socket with two metal clips
d.rectangle([4, 8, 11, 11], fill=(22, 20, 20, 255))
d.rectangle([5, 8, 5, 11], fill=(156, 150, 142, 255))
d.rectangle([10, 8, 10, 11], fill=(156, 150, 142, 255))
# rust specks
for i in range(10):
    x = random.Random(900 + i).randint(1, 14)
    y = random.Random(950 + i).randint(1, 14)
    img.putpixel((x, y), (132, 72, 40, 255))
save(img, TEX_BLOCK / "fuse_box.png")


# --------------------------------------------------------------------------- mob effect icon (18x18)
icon = Image.new("RGBA", (18, 18), (0, 0, 0, 0))
d = ImageDraw.Draw(icon)
d.ellipse([1, 1, 16, 16], fill=(181, 107, 154, 255))
d.ellipse([2, 2, 15, 15], fill=(245, 184, 208, 255))
d.ellipse([4, 6, 8, 10], fill=(255, 250, 252, 255))
d.ellipse([9, 5, 14, 11], fill=(255, 250, 252, 255))
d.rectangle([5, 8, 13, 11], fill=(255, 250, 252, 255))
d.arc([5, 8, 9, 13], 0, 180, fill=(190, 120, 160, 255))
d.arc([9, 8, 13, 13], 0, 180, fill=(190, 120, 160, 255))
save(icon, TEX_EFFECT / "dream_ready.png")


# --------------------------------------------------------------------------- Smiler entity texture (256x256 tiles)
def tile_gradient(size, top, bottom, seed, noise=3):
    w, h = size
    rnd = random.Random(seed)
    img = Image.new("RGBA", (w, h))
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        c = [top[i] * (1 - t) + bottom[i] * t for i in range(3)]
        for x in range(w):
            n = rnd.randint(-noise, noise)
            px[x, y] = (
                max(0, min(255, int(c[0] + n))),
                max(0, min(255, int(c[1] + n))),
                max(0, min(255, int(c[2] + n))),
                255,
            )
    return img


smiler = Image.new("RGBA", (256, 256), (245, 210, 74, 255))
# yellow body tile: 0..63 x 0..63 with a soft radial warm gradient
yellow = tile_gradient((64, 64), (250, 221, 96), (232, 186, 52), seed=101, noise=5)
d = ImageDraw.Draw(yellow)
for i in range(0, 64, 8):
    d.line([(0, i), (63, i)], fill=(244, 204, 74, 255))
smiler.paste(yellow, (0, 0))
# add subtle speckles / cloud swirl on the yellow tile
for i in range(90):
    x = random.Random(200 + i).randint(2, 61)
    y = random.Random(400 + i).randint(2, 61)
    shade = (255, 234, 142, 255) if i % 2 else (222, 174, 44, 255)
    smiler.putpixel((x, y), shade)

# black hollow eye tile
smiler.paste(tile_gradient((64, 32), (8, 7, 11), (22, 18, 27), seed=202, noise=1), (64, 0))
# mouth interior tile
smiler.paste(tile_gradient((64, 32), (50, 10, 18), (28, 6, 10), seed=203, noise=1), (128, 0))
# teeth tile
teeth_tile = tile_gradient((48, 32), (255, 247, 225), (238, 219, 178), seed=204, noise=2)
smiler.paste(teeth_tile, (192, 0))
# pink cheek tile
smiler.paste(tile_gradient((64, 32), (246, 172, 146), (232, 138, 112), seed=205, noise=2), (64, 32))
# white cloud tuft tile
smiler.paste(tile_gradient((64, 32), (250, 248, 242), (222, 226, 234), seed=206, noise=2), (128, 32))
# remaining area stays yellow
save(smiler, TEX_ENTITY / "smiler.png")


# --------------------------------------------------------------------------- blockstates / models
simple_blocks = ["keypad", "light_switch", "recorder", "medical_record", "claw_marks", "mirror", "fuse_box"]
for name in simple_blocks:
    write_json(BLOCKSTATES / f"{name}.json", {"variants": {"": {"model": f"dreamworld:block/{name}"}}})
    write_json(MODELS_BLOCK / f"{name}.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": f"dreamworld:block/{name}"},
    })
    write_json(MODELS_ITEM / f"{name}.json", {"parent": f"dreamworld:block/{name}"})

signal_variants = {0: "off", 1: "red", 2: "yellow", 3: "green"}
write_json(BLOCKSTATES / "signal_lamp.json", {
    "variants": {f"signal={k}": {"model": f"dreamworld:block/signal_{v}"} for k, v in signal_variants.items()}
})
for k, v in signal_variants.items():
    write_json(MODELS_BLOCK / f"signal_{v}.json", {
        "parent": "minecraft:block/cube_all",
        "textures": {"all": f"dreamworld:block/signal_{v}"},
    })
write_json(MODELS_ITEM / "signal_lamp.json", {"parent": "dreamworld:block/signal_off"})

for name in ("dream_snack", "sacred_proof", "fuse"):
    write_json(MODELS_ITEM / f"{name}.json", {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": f"dreamworld:item/{name}"},
    })

print("done")
