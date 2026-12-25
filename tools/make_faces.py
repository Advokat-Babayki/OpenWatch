#!/usr/bin/env python3
"""Готовые циферблаты HryFine: фон 240×298 и превью с образцом времени.

Часы сами рисуют время (блок 100×80 в точке timeX/timeY: сверху шаги, в середине
время, снизу дата), поэтому фон не содержит цифр — только оформление и спокойное
место под блок. Превью нужно только для галереи в приложении.
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter

W, H = 240, 298
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "drawable-nodpi")

# 3×5 пиксельный шрифт для превью (цифры и двоеточие).
GLYPHS = {
    "0": ["111", "101", "101", "101", "111"],
    "1": ["010", "110", "010", "010", "111"],
    "2": ["111", "001", "111", "100", "111"],
    "3": ["111", "001", "111", "001", "111"],
    "4": ["101", "101", "111", "001", "001"],
    "5": ["111", "100", "111", "001", "111"],
    "6": ["111", "100", "111", "101", "111"],
    "7": ["111", "001", "010", "010", "010"],
    "8": ["111", "101", "111", "101", "111"],
    "9": ["111", "101", "111", "001", "111"],
    ":": ["0", "1", "0", "1", "0"],
}


def rgb565(r, g, b):
    return ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)


def from565(c):
    return (((c >> 11) & 31) * 255 // 31, ((c >> 5) & 63) * 255 // 63, (c & 31) * 255 // 31)


def vgrad(top, bottom, h=H, w=W):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        col = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = col
    return img


def panel(img, box, color, alpha=150, radius=14, outline=None):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.rounded_rectangle(box, radius=radius, fill=color + (alpha,))
    if outline:
        d.rounded_rectangle(box, radius=radius, outline=outline + (220,), width=1)
    img.alpha_composite(layer)


def stars(d, count, rng, y_max=H, bright=(255, 255, 255)):
    for _ in range(count):
        x = rng.randint(0, W - 1)
        y = rng.randint(0, y_max - 1)
        v = rng.randint(90, 255)
        r = 1 if rng.random() < 0.85 else 2
        d.ellipse((x, y, x + r, y + r), fill=(v, v, min(255, v + 20)))


def text_px(d, text, x, y, scale, color, gap=None):
    gap = scale if gap is None else gap
    cx = x
    for ch in text:
        g = GLYPHS.get(ch)
        if g is None:
            cx += 3 * scale + gap
            continue
        for row, line in enumerate(g):
            for col, bit in enumerate(line):
                if bit == "1":
                    d.rectangle((cx + col * scale, y + row * scale,
                                 cx + col * scale + scale - 1, y + row * scale + scale - 1), fill=color)
        cx += 3 * scale + gap
    return cx


def text_width(text, scale, gap=None):
    gap = scale if gap is None else gap
    return sum((3 * scale + gap) for _ in text) - gap


def preview(bg, layout, color):
    """Превью: фон + образец времени и виджетов в цвете циферблата."""
    img = bg.copy()
    d = ImageDraw.Draw(img)
    x, y = layout["timeX"], layout["timeY"]
    col = from565(color)
    if layout["aboveTime"]:
        t = "58960"
        text_px(d, t, x + (100 - text_width(t, 2, 1)) // 2, y + 4, 2, col, 1)
    t = "10:09"
    text_px(d, t, x + (100 - text_width(t, 6, 2)) // 2, y + 25, 6, col, 2)
    if layout["belowTime"]:
        t = "0928"
        text_px(d, t, x + (100 - text_width(t, 2, 1)) // 2, y + 64, 2, col, 1)
    return img


def face_night_city(rng):
    img = vgrad((10, 15, 36), (30, 46, 78)).convert("RGBA")
    d = ImageDraw.Draw(img)
    stars(d, 90, rng, y_max=190)
    # луна
    d.ellipse((176, 34, 214, 72), fill=(244, 240, 214))
    d.ellipse((186, 28, 224, 66), fill=(14, 21, 46))
    # город
    x = -6
    while x < W:
        bw = rng.randint(16, 30)
        bh = rng.randint(34, 96)
        top = H - bh
        d.rectangle((x, top, x + bw, H), fill=(5, 7, 15))
        for wy in range(top + 6, H - 6, 9):
            for wx in range(x + 4, x + bw - 4, 7):
                if rng.random() < 0.45:
                    d.rectangle((wx, wy, wx + 2, wy + 3), fill=(255, 205, 110))
        x += bw + rng.randint(0, 4)
    panel(img, (62, 70, 178, 166), (8, 12, 26), 170, outline=(70, 90, 140))
    return img.convert("RGB")


def face_neon(rng):
    img = Image.new("RGBA", (W, H), (5, 5, 10, 255))
    d = ImageDraw.Draw(img)
    # перспективная сетка снизу
    horizon = 190
    for i in range(-8, 9):
        x0 = 120 + i * 14
        x1 = 120 + i * 42
        d.line((x0, horizon, x1, H), fill=(0, 190, 220), width=1)
    for k in range(1, 9):
        y = horizon + int((H - horizon) * (k / 8) ** 1.8)
        d.line((0, y, W, y), fill=(0, 150, 190), width=1)
    # неоновые дуги
    for r, col in ((84, (255, 60, 160)), (64, (120, 80, 255))):
        d.arc((120 - r, 96 - r, 120 + r, 96 + r), 180, 360, fill=col, width=2)
    d.line((0, horizon, W, horizon), fill=(255, 60, 160), width=2)
    panel(img, (62, 88, 178, 184), (4, 4, 12), 190, outline=(0, 180, 210))
    return img.convert("RGB")


def face_sunset(rng):
    img = vgrad((43, 16, 85), (255, 107, 107)).convert("RGBA")
    d = ImageDraw.Draw(img)
    # солнце с полосами
    for y in range(118, 218):
        t = (y - 118) / 100
        col = (int(255 - 20 * t), int(217 - 120 * t), int(61 + 40 * t))
        d.line((0, y, W, y), fill=col + (255,))
    sun = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sun)
    sd.ellipse((70, 98, 170, 198), fill=(255, 236, 150, 255))
    for k in range(6):
        y = 150 + k * 9
        sd.rectangle((60, y, 180, y + 3 + k), fill=(0, 0, 0, 0))
    img.alpha_composite(sun)
    # нижняя часть — тёмный пол с сеткой
    floor = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    fd = ImageDraw.Draw(floor)
    fd.rectangle((0, 218, W, H), fill=(24, 10, 48, 255))
    for i in range(-6, 7):
        fd.line((120 + i * 16, 218, 120 + i * 46, H), fill=(255, 90, 160, 255), width=1)
    for k in range(1, 6):
        y = 218 + int((H - 218) * (k / 5) ** 1.7)
        fd.line((0, y, W, y), fill=(255, 90, 160, 255), width=1)
    img.alpha_composite(floor)
    panel(img, (62, 20, 178, 116), (30, 12, 60), 170, outline=(255, 120, 160))
    return img.convert("RGB")


def face_space(rng):
    img = vgrad((5, 8, 22), (14, 20, 48)).convert("RGBA")
    d = ImageDraw.Draw(img)
    stars(d, 120, rng)
    # планета с кольцом: задняя половина кольца, диск, передняя половина
    d.arc((128, 214, 252, 258), 180, 360, fill=(255, 220, 170), width=3)
    d.ellipse((152, 198, 232, 278), fill=(232, 150, 90))
    d.ellipse((152, 198, 232, 278), outline=(255, 200, 140), width=2)
    d.arc((128, 214, 252, 258), 0, 180, fill=(255, 220, 170), width=3)
    # спутник
    d.rectangle((34, 52, 50, 62), fill=(210, 220, 235))
    d.rectangle((24, 54, 34, 60), fill=(150, 170, 210))
    d.rectangle((50, 54, 60, 60), fill=(150, 170, 210))
    panel(img, (62, 92, 178, 188), (6, 10, 28), 190, outline=(90, 110, 160))
    return img.convert("RGB")


def face_minimal(rng):
    img = Image.new("RGBA", (W, H), (242, 242, 238, 255))
    d = ImageDraw.Draw(img)
    d.rectangle((10, 10, W - 11, H - 11), outline=(206, 206, 200), width=1)
    d.line((24, 40, 216, 40), fill=(28, 28, 30), width=2)
    d.line((24, 258, 216, 258), fill=(28, 28, 30), width=2)
    d.rectangle((0, 0, W - 1, 8), fill=(28, 28, 30))
    d.rectangle((0, H - 9, W - 1, H - 1), fill=(28, 28, 30))
    panel(img, (62, 92, 178, 188), (255, 255, 252), 235, outline=(190, 190, 184))
    return img.convert("RGB")


def face_forest(rng):
    img = vgrad((8, 48, 36), (34, 110, 80)).convert("RGBA")
    d = ImageDraw.Draw(img)
    # горы
    d.polygon([(0, 190), (60, 120), (120, 190)], fill=(18, 82, 64))
    d.polygon([(80, 190), (160, 110), (240, 190)], fill=(24, 100, 78))
    d.polygon([(0, 200), (90, 150), (190, 205), (240, 180), (240, 298), (0, 298)], fill=(6, 34, 26))
    # ёлки
    for x in (30, 62, 196, 220):
        base = 250 + (x % 17)
        for k in range(3):
            w = 16 - k * 4
            d.polygon([(x - w, base - k * 16), (x + w, base - k * 16), (x, base - k * 16 - 22)], fill=(4, 26, 20))
    panel(img, (62, 78, 178, 174), (4, 28, 22), 190, outline=(60, 130, 100))
    return img.convert("RGB")


def face_waves(rng):
    img = vgrad((3, 43, 68), (10, 110, 158)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for k in range(7):
        y0 = 170 + k * 20
        pts = []
        for x in range(0, W + 1, 4):
            pts.append((x, y0 + int(7 * math.sin((x + k * 30) / 26.0))))
        d.line(pts, fill=(120 + k * 12, 200 + k * 5, 230), width=2)
    d.ellipse((186, 26, 214, 54), fill=(255, 240, 190))
    panel(img, (62, 92, 178, 188), (3, 32, 52), 190, outline=(90, 170, 210))
    return img.convert("RGB")


def face_matrix(rng):
    img = Image.new("RGBA", (W, H), (2, 6, 4, 255))
    d = ImageDraw.Draw(img)
    for col in range(0, W, 12):
        y = rng.randint(-40, 60)
        while y < H:
            n = rng.randint(3, 9)
            for k in range(n):
                yy = y + k * 9
                if 0 <= yy < H:
                    v = 200 - k * 20
                    d.rectangle((col + 2, yy, col + 8, yy + 5), fill=(0, max(50, v), 50 + v // 3))
            y += n * 9 + rng.randint(10, 40)
    panel(img, (62, 92, 178, 188), (2, 8, 4), 235, outline=(0, 150, 70))
    return img.convert("RGB")


FACES = [
    # id, название, timeX, timeY, цвет RGB, above, below, рисовалка
    ("night_city", "Ночной город", 70, 78, (255, 255, 255), 4, 1, face_night_city),
    ("neon", "Неон", 70, 96, (0, 229, 255), 4, 1, face_neon),
    ("sunset", "Закат", 70, 20, (255, 255, 255), 4, 1, face_sunset),
    ("space", "Космос", 70, 100, (255, 233, 168), 4, 1, face_space),
    ("minimal", "Минимал", 70, 100, (17, 17, 17), 4, 1, face_minimal),
    ("forest", "Лес", 70, 86, (232, 255, 232), 4, 1, face_forest),
    ("waves", "Волны", 70, 100, (255, 255, 255), 4, 1, face_waves),
    ("matrix", "Матрица", 70, 100, (0, 255, 102), 4, 1, face_matrix),
]


def main():
    os.makedirs(OUT, exist_ok=True)
    for fid, name, tx, ty, rgb, above, below, fn in FACES:
        rng = random.Random(fid)
        bg = fn(rng)
        assert bg.size == (W, H), (fid, bg.size)
        bg.save(os.path.join(OUT, f"face_{fid}.png"), optimize=True)
        layout = {"timeX": tx, "timeY": ty, "aboveTime": above, "belowTime": below}
        prev = preview(bg, layout, rgb565(*rgb))
        prev.save(os.path.join(OUT, f"face_{fid}_preview.png"), optimize=True)
        print(f"{fid}: time=({tx},{ty}) color=0x{rgb565(*rgb):04X} {name}")


if __name__ == "__main__":
    main()
