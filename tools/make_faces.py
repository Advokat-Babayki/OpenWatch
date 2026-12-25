#!/usr/bin/env python3
"""Готовые циферблаты HryFine: фон 240×298 и превью с образцом времени.

Часы сами рисуют блок 127×90 в точке (timeX, timeY): сверху шаги, в середине
время (117×44), снизу дата; шрифт у часов свой. Поэтому фон не содержит цифр —
только оформление и панель под блок. Превью повторяет реальный вид (шрифт
DejaVu Sans Bold, как у часов) и нужно только для галереи в приложении.
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 240, 298
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "drawable-nodpi")
FONT = "/home/UserLLM/.local/chromium-libs/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

# Реальный блок, который рисует прошивка (замерено по фото часов).
BLOCK_W, BLOCK_H = 127, 90


def rgb565(r, g, b):
    return ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)


def from565(c):
    return (((c >> 11) & 31) * 255 // 31, ((c >> 5) & 63) * 255 // 63, (c & 31) * 255 // 31)


def vgrad(top, bottom, w=W, h=H):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        col = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = col
    return img


def panel(img, tx, ty, color, alpha=170, outline=None, radius=14):
    """Панель под блок времени: (tx-6, ty-4) .. (tx+134, ty+96)."""
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    box = (tx - 6, ty - 4, tx + 134, ty + 96)
    d.rounded_rectangle(box, radius=radius, fill=color + (alpha,))
    if outline:
        d.rounded_rectangle(box, radius=radius, outline=outline + (230,), width=1)
    img.alpha_composite(layer)


def stars(d, count, rng, y_max=H):
    for _ in range(count):
        x = rng.randint(0, W - 1)
        y = rng.randint(0, y_max - 1)
        v = rng.randint(90, 255)
        r = 1 if rng.random() < 0.85 else 2
        d.ellipse((x, y, x + r, y + r), fill=(v, v, min(255, v + 20)))


def fit_font(text, max_w, max_h):
    size = max(8, int(max_h * 1.5))
    best = ImageFont.truetype(FONT, 8)
    for _ in range(40):
        f = ImageFont.truetype(FONT, size)
        b = f.getbbox(text)
        w, h = b[2] - b[0], b[3] - b[1]
        if w <= max_w and h <= max_h:
            best = f
            if w >= max_w - 2 or h >= max_h - 1:
                break
            size += 1
        else:
            size -= 1
        if size < 8:
            break
    return best


def draw_fit(d, text, x, y, max_w, max_h, color):
    f = fit_font(text, max_w, max_h)
    b = f.getbbox(text)
    d.text((x - b[0], y - b[1]), text, font=f, fill=color)


def preview(bg, layout, color):
    """Превью: фон + образец времени и виджетов в цвете циферблата."""
    img = bg.copy()
    d = ImageDraw.Draw(img)
    x, y = layout["timeX"], layout["timeY"]
    col = from565(color)
    if layout["aboveTime"]:
        draw_fit(d, "02691 Steps", x, y + 2, BLOCK_W, 18, col)
    draw_fit(d, "08:07", x + 6, y + 24, 117, 44, col)
    if layout["belowTime"]:
        draw_fit(d, "Пятница 1225", x + 2, y + 70, BLOCK_W - 2, 20, col)
    return img


# ---------------------------------------------------------------- 24 оформления

def face_night_city(rng):
    img = vgrad((10, 15, 36), (30, 46, 78)).convert("RGBA")
    d = ImageDraw.Draw(img)
    stars(d, 90, rng, y_max=190)
    d.ellipse((176, 34, 214, 72), fill=(244, 240, 214))
    d.ellipse((186, 28, 224, 66), fill=(14, 21, 46))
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
    panel(img, 56, 78, (8, 12, 26), 170, outline=(70, 90, 140))
    return img.convert("RGB")


def face_neon(rng):
    img = Image.new("RGBA", (W, H), (5, 5, 10, 255))
    d = ImageDraw.Draw(img)
    horizon = 190
    for i in range(-8, 9):
        d.line((120 + i * 14, horizon, 120 + i * 42, H), fill=(0, 190, 220), width=1)
    for k in range(1, 9):
        y = horizon + int((H - horizon) * (k / 8) ** 1.8)
        d.line((0, y, W, y), fill=(0, 150, 190), width=1)
    for r, col in ((84, (255, 60, 160)), (64, (120, 80, 255))):
        d.arc((120 - r, 96 - r, 120 + r, 96 + r), 180, 360, fill=col, width=2)
    d.line((0, horizon, W, horizon), fill=(255, 60, 160), width=2)
    panel(img, 56, 96, (4, 4, 12), 190, outline=(0, 180, 210))
    return img.convert("RGB")


def face_sunset(rng):
    img = vgrad((43, 16, 85), (255, 107, 107)).convert("RGBA")
    d = ImageDraw.Draw(img)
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
    floor = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    fd = ImageDraw.Draw(floor)
    fd.rectangle((0, 218, W, H), fill=(24, 10, 48, 255))
    for i in range(-6, 7):
        fd.line((120 + i * 16, 218, 120 + i * 46, H), fill=(255, 90, 160, 255), width=1)
    for k in range(1, 6):
        y = 218 + int((H - 218) * (k / 5) ** 1.7)
        fd.line((0, y, W, y), fill=(255, 90, 160, 255), width=1)
    img.alpha_composite(floor)
    panel(img, 56, 20, (30, 12, 60), 170, outline=(255, 120, 160))
    return img.convert("RGB")


def face_space(rng):
    img = vgrad((5, 8, 22), (14, 20, 48)).convert("RGBA")
    d = ImageDraw.Draw(img)
    stars(d, 120, rng)
    d.arc((128, 214, 252, 258), 180, 360, fill=(255, 220, 170), width=3)
    d.ellipse((152, 198, 232, 278), fill=(232, 150, 90))
    d.ellipse((152, 198, 232, 278), outline=(255, 200, 140), width=2)
    d.arc((128, 214, 252, 258), 0, 180, fill=(255, 220, 170), width=3)
    d.rectangle((34, 52, 50, 62), fill=(210, 220, 235))
    d.rectangle((24, 54, 34, 60), fill=(150, 170, 210))
    d.rectangle((50, 54, 60, 60), fill=(150, 170, 210))
    panel(img, 56, 100, (6, 10, 28), 190, outline=(90, 110, 160))
    return img.convert("RGB")


def face_minimal(rng):
    img = Image.new("RGBA", (W, H), (242, 242, 238, 255))
    d = ImageDraw.Draw(img)
    d.rectangle((10, 10, W - 11, H - 11), outline=(206, 206, 200), width=1)
    d.line((24, 40, 216, 40), fill=(28, 28, 30), width=2)
    d.line((24, 258, 216, 258), fill=(28, 28, 30), width=2)
    d.rectangle((0, 0, W - 1, 8), fill=(28, 28, 30))
    d.rectangle((0, H - 9, W - 1, H - 1), fill=(28, 28, 30))
    panel(img, 56, 100, (255, 255, 252), 235, outline=(190, 190, 184))
    return img.convert("RGB")


def face_forest(rng):
    img = vgrad((8, 48, 36), (34, 110, 80)).convert("RGBA")
    d = ImageDraw.Draw(img)
    d.polygon([(0, 190), (60, 120), (120, 190)], fill=(18, 82, 64))
    d.polygon([(80, 190), (160, 110), (240, 190)], fill=(24, 100, 78))
    d.polygon([(0, 200), (90, 150), (190, 205), (240, 180), (240, 298), (0, 298)], fill=(6, 34, 26))
    for x in (30, 62, 196, 220):
        base = 250 + (x % 17)
        for k in range(3):
            w = 16 - k * 4
            d.polygon([(x - w, base - k * 16), (x + w, base - k * 16), (x, base - k * 16 - 22)], fill=(4, 26, 20))
    panel(img, 56, 86, (4, 28, 22), 190, outline=(60, 130, 100))
    return img.convert("RGB")


def face_waves(rng):
    img = vgrad((3, 43, 68), (10, 110, 158)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for k in range(7):
        y0 = 170 + k * 20
        pts = [(x, y0 + int(7 * math.sin((x + k * 30) / 26.0))) for x in range(0, W + 1, 4)]
        d.line(pts, fill=(120 + k * 12, 200 + k * 5, 230), width=2)
    d.ellipse((186, 26, 214, 54), fill=(255, 240, 190))
    panel(img, 56, 100, (3, 32, 52), 190, outline=(90, 170, 210))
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
    panel(img, 56, 100, (2, 8, 4), 235, outline=(0, 150, 70))
    return img.convert("RGB")


def face_mountains(rng):
    img = vgrad((18, 40, 80), (120, 170, 210)).convert("RGBA")
    d = ImageDraw.Draw(img)
    d.ellipse((178, 26, 214, 62), fill=(255, 240, 200))
    d.polygon([(0, 210), (70, 120), (140, 210)], fill=(52, 74, 110))
    d.polygon([(70, 120), (52, 148), (66, 142), (78, 152), (88, 140)], fill=(235, 240, 250))
    d.polygon([(90, 215), (170, 100), (250, 215)], fill=(40, 60, 92))
    d.polygon([(170, 100), (150, 132), (166, 126), (180, 138), (192, 124)], fill=(240, 244, 252))
    d.polygon([(0, 230), (60, 190), (130, 235), (200, 195), (240, 225), (240, 298), (0, 298)], fill=(24, 40, 64))
    panel(img, 56, 90, (10, 22, 44), 190, outline=(120, 160, 210))
    return img.convert("RGB")


def face_desert(rng):
    img = vgrad((255, 170, 90), (255, 225, 170)).convert("RGBA")
    d = ImageDraw.Draw(img)
    d.ellipse((150, 40, 210, 100), fill=(255, 245, 200))
    d.pieslice((40, 190, 300, 420), 180, 360, fill=(214, 150, 86))
    d.pieslice((120, 220, 380, 440), 180, 360, fill=(190, 126, 70))
    d.pieslice((-80, 240, 200, 460), 180, 360, fill=(232, 176, 108))
    panel(img, 56, 90, (70, 35, 10), 195, outline=(255, 220, 160))
    return img.convert("RGB")


def face_ocean(rng):
    img = vgrad((4, 40, 80), (10, 110, 160)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for k in range(5):
        x = 30 + k * 46
        d.polygon([(x, 0), (x + 26, 0), (x + 70, 180), (x + 30, 180)], fill=(30, 90, 140, 90))
    for _ in range(26):
        x, y, r = rng.randint(10, W - 10), rng.randint(20, 240), rng.randint(2, 5)
        d.ellipse((x - r, y - r, x + r, y + r), outline=(150, 210, 240), width=1)
    for k in range(5):
        y0 = 230 + k * 14
        pts = [(x, y0 + int(5 * math.sin((x + k * 20) / 22.0))) for x in range(0, W + 1, 4)]
        d.line(pts, fill=(120, 200, 235), width=2)
    panel(img, 56, 100, (3, 30, 56), 190, outline=(100, 180, 220))
    return img.convert("RGB")


def face_aurora(rng):
    img = vgrad((4, 8, 26), (10, 24, 48)).convert("RGBA")
    d = ImageDraw.Draw(img)
    stars(d, 80, rng, y_max=200)
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    for k, col in enumerate([(60, 255, 170), (120, 90, 255), (60, 220, 200)]):
        pts = [(x, 60 + k * 26 + int(18 * math.sin((x + k * 40) / 34.0))) for x in range(0, W + 1, 6)]
        gd.line(pts, fill=col + (150,), width=10)
    glow = glow.filter(ImageFilter.GaussianBlur(6))
    img.alpha_composite(glow)
    d.polygon([(0, 250), (70, 220), (150, 252), (240, 226), (240, 298), (0, 298)], fill=(8, 18, 34))
    panel(img, 56, 90, (4, 10, 24), 190, outline=(90, 220, 180))
    return img.convert("RGB")


def face_sakura(rng):
    img = vgrad((255, 214, 226), (255, 240, 244)).convert("RGBA")
    d = ImageDraw.Draw(img)
    d.line([(0, 60), (70, 90), (140, 80), (200, 110), (240, 100)], fill=(90, 50, 60), width=4)
    for _ in range(40):
        x, y = rng.randint(0, W), rng.randint(0, H)
        r = rng.randint(3, 7)
        d.ellipse((x - r, y - r, x + r, y + r), fill=(255, 170, 200))
    for _ in range(14):
        x, y = rng.randint(0, W), rng.randint(0, H)
        d.ellipse((x, y, x + 5, y + 3), fill=(255, 140, 180))
    panel(img, 56, 90, (255, 250, 252), 225, outline=(230, 150, 180))
    return img.convert("RGB")


def face_winter(rng):
    img = vgrad((150, 200, 235), (235, 245, 252)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for _ in range(26):
        x, y, r = rng.randint(0, W), rng.randint(0, 250), rng.randint(2, 5)
        d.line((x - r, y, x + r, y), fill=(255, 255, 255), width=1)
        d.line((x, y - r, x, y + r), fill=(255, 255, 255), width=1)
        d.line((x - r + 1, y - r + 1, x + r - 1, y + r - 1), fill=(255, 255, 255), width=1)
        d.line((x - r + 1, y + r - 1, x + r - 1, y - r + 1), fill=(255, 255, 255), width=1)
    d.pieslice((40, 240, 300, 420), 180, 360, fill=(255, 255, 255))
    d.pieslice((-90, 250, 190, 430), 180, 360, fill=(225, 238, 250))
    panel(img, 56, 90, (245, 250, 255), 225, outline=(255, 255, 255))
    return img.convert("RGB")


def face_volcano(rng):
    img = vgrad((20, 8, 12), (70, 20, 16)).convert("RGBA")
    d = ImageDraw.Draw(img)
    d.polygon([(20, 298), (120, 140), (220, 298)], fill=(24, 14, 16))
    d.polygon([(96, 170), (120, 140), (146, 172), (132, 190), (120, 176), (108, 192)], fill=(255, 120, 40))
    for _ in range(30):
        x, y = rng.randint(80, 170), rng.randint(60, 160)
        d.ellipse((x, y, x + 2, y + 2), fill=(255, 190, 90))
    d.rectangle((0, 270, W, H), fill=(12, 6, 8))
    panel(img, 56, 60, (20, 8, 10), 190, outline=(255, 120, 50))
    return img.convert("RGB")


def face_cyber(rng):
    img = Image.new("RGBA", (W, H), (8, 4, 18, 255))
    d = ImageDraw.Draw(img)
    for i in range(0, W, 24):
        h = rng.randint(40, 150)
        d.rectangle((i, H - h, i + 20, H), fill=(16, 10, 34))
        d.rectangle((i, H - h, i + 20, H - h + 2), fill=(0, 230, 255))
        for wy in range(H - h + 8, H - 6, 12):
            if rng.random() < 0.5:
                d.rectangle((i + 4, wy, i + 8, wy + 4), fill=(255, 60, 200))
    for y in range(0, 120, 12):
        d.line((0, y, W, y), fill=(40, 20, 70), width=1)
    panel(img, 56, 100, (6, 4, 16), 200, outline=(0, 230, 255))
    return img.convert("RGB")


def face_retro(rng):
    img = Image.new("RGBA", (W, H), (6, 14, 8, 255))
    d = ImageDraw.Draw(img)
    for y in range(0, H, 4):
        d.line((0, y, W, y), fill=(10, 26, 14), width=1)
    for i in range(12):
        y = 20 + i * 22
        w = rng.randint(40, 180)
        d.rectangle((16, y, 16 + w, y + 6), fill=(30, 120, 50))
    panel(img, 56, 100, (4, 12, 6), 220, outline=(80, 220, 110))
    return img.convert("RGB")


def face_geometric(rng):
    img = Image.new("RGBA", (W, H), (16, 18, 28, 255))
    d = ImageDraw.Draw(img)
    palette = [(255, 90, 120), (255, 190, 60), (60, 200, 255), (150, 110, 255), (60, 230, 160)]
    for _ in range(18):
        x, y = rng.randint(-20, W), rng.randint(-20, H)
        s = rng.randint(30, 90)
        col = rng.choice(palette)
        if rng.random() < 0.5:
            d.polygon([(x, y), (x + s, y + s // 3), (x + s // 3, y + s)], fill=col)
        else:
            d.ellipse((x, y, x + s, y + s), outline=col, width=3)
    panel(img, 56, 100, (12, 14, 22), 210, outline=(255, 255, 255))
    return img.convert("RGB")


def face_gradient(rng):
    img = vgrad((60, 20, 120), (240, 90, 160)).convert("RGBA")
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((-60, 120, 160, 340), fill=(60, 120, 255, 150))
    gd.ellipse((120, -40, 320, 160), fill=(255, 160, 90, 130))
    glow = glow.filter(ImageFilter.GaussianBlur(28))
    img.alpha_composite(glow)
    panel(img, 56, 100, (20, 10, 40), 170, outline=(255, 200, 240))
    return img.convert("RGB")


def face_nebula(rng):
    img = vgrad((6, 4, 20), (20, 10, 40)).convert("RGBA")
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((20, 40, 200, 220), fill=(120, 60, 220, 120))
    gd.ellipse((90, 120, 260, 290), fill=(220, 70, 160, 110))
    gd.ellipse((0, 180, 140, 300), fill=(50, 120, 220, 110))
    glow = glow.filter(ImageFilter.GaussianBlur(24))
    img.alpha_composite(glow)
    d = ImageDraw.Draw(img)
    stars(d, 110, rng)
    panel(img, 56, 100, (8, 6, 24), 190, outline=(200, 150, 255))
    return img.convert("RGB")


def face_fire(rng):
    img = vgrad((10, 4, 4), (60, 14, 8)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for k in range(9):
        x = 10 + k * 26 + rng.randint(-6, 6)
        h = rng.randint(70, 150)
        d.polygon([(x - 16, H), (x, H - h), (x + 16, H)], fill=(255, 110, 30))
        d.polygon([(x - 9, H), (x, H - h * 0.65), (x + 9, H)], fill=(255, 190, 70))
    for _ in range(24):
        x, y = rng.randint(0, W), rng.randint(20, 200)
        d.ellipse((x, y, x + 2, y + 2), fill=(255, 170, 80))
    panel(img, 56, 70, (14, 6, 4), 190, outline=(255, 140, 50))
    return img.convert("RGB")


def face_ice(rng):
    img = vgrad((10, 50, 80), (120, 200, 230)).convert("RGBA")
    d = ImageDraw.Draw(img)
    for _ in range(16):
        x, y = rng.randint(0, W), rng.randint(0, H)
        s = rng.randint(20, 60)
        d.polygon([(x, y), (x + s, y + s // 2), (x + s // 2, y + s)], fill=(190, 235, 250, 120))
        d.line([(x, y), (x + s, y + s // 2), (x + s // 2, y + s), (x, y)], fill=(230, 250, 255), width=1)
    panel(img, 56, 100, (4, 26, 46), 205, outline=(180, 235, 255))
    return img.convert("RGB")


def face_pixel(rng):
    img = Image.new("RGBA", (W, H), (40, 60, 130, 255))
    d = ImageDraw.Draw(img)
    for y in range(0, 180, 4):
        t = y / 180
        col = (int(40 + 60 * t), int(60 + 80 * t), int(130 + 60 * t))
        d.rectangle((0, y, W, y + 4), fill=col)
    d.rectangle((170, 30, 200, 60), fill=(255, 230, 120))
    for cx, cy in ((30, 50), (90, 30), (140, 70)):
        d.rectangle((cx, cy, cx + 40, cy + 12), fill=(240, 244, 252))
        d.rectangle((cx + 8, cy - 8, cx + 32, cy), fill=(240, 244, 252))
    for x in range(0, W, 16):
        h = 30 + ((x * 7) % 50)
        d.rectangle((x, 200 - h, x + 16, 200), fill=(30, 90, 60))
    d.rectangle((0, 200, W, H), fill=(20, 60, 40))
    panel(img, 56, 90, (12, 20, 40), 200, outline=(255, 255, 255))
    return img.convert("RGB")


def face_rainbow(rng):
    img = Image.new("RGBA", (W, H), (12, 12, 18, 255))
    d = ImageDraw.Draw(img)
    cols = [(255, 70, 70), (255, 150, 50), (255, 230, 80), (90, 220, 110), (70, 170, 255), (150, 100, 255)]
    for i, col in enumerate(cols):
        d.polygon([(i * 30 - 60, H), (i * 30 + 20, H), (i * 30 + 140, 0), (i * 30 + 60, 0)], fill=col + (110,))
    panel(img, 56, 100, (10, 10, 16), 210, outline=(255, 255, 255))
    return img.convert("RGB")


FACES = [
    # id, название, timeX, timeY, цвет RGB, above, below, рисовалка
    ("night_city", "Ночной город", 56, 78, (255, 255, 255), 4, 1, face_night_city),
    ("neon", "Неон", 56, 96, (0, 229, 255), 4, 1, face_neon),
    ("sunset", "Закат", 56, 20, (255, 255, 255), 4, 1, face_sunset),
    ("space", "Космос", 56, 100, (255, 233, 168), 4, 1, face_space),
    ("minimal", "Минимал", 56, 100, (17, 17, 17), 4, 1, face_minimal),
    ("forest", "Лес", 56, 86, (232, 255, 232), 4, 1, face_forest),
    ("waves", "Волны", 56, 100, (255, 255, 255), 4, 1, face_waves),
    ("matrix", "Матрица", 56, 100, (0, 255, 102), 4, 1, face_matrix),
    ("mountains", "Горы", 56, 90, (255, 255, 255), 4, 1, face_mountains),
    ("desert", "Пустыня", 56, 90, (255, 243, 208), 4, 1, face_desert),
    ("ocean", "Океан", 56, 100, (255, 255, 255), 4, 1, face_ocean),
    ("aurora", "Сияние", 56, 90, (232, 255, 240), 4, 1, face_aurora),
    ("sakura", "Сакура", 56, 90, (90, 40, 60), 4, 1, face_sakura),
    ("winter", "Зима", 56, 90, (11, 42, 74), 4, 1, face_winter),
    ("volcano", "Вулкан", 56, 60, (255, 224, 176), 4, 1, face_volcano),
    ("cyber", "Киберпанк", 56, 100, (0, 240, 255), 4, 1, face_cyber),
    ("retro", "Ретро", 56, 100, (124, 255, 124), 4, 1, face_retro),
    ("geometric", "Геометрия", 56, 100, (255, 255, 255), 4, 1, face_geometric),
    ("gradient", "Градиент", 56, 100, (255, 255, 255), 4, 1, face_gradient),
    ("nebula", "Туманность", 56, 100, (255, 233, 255), 4, 1, face_nebula),
    ("fire", "Огонь", 56, 70, (255, 210, 122), 4, 1, face_fire),
    ("ice", "Лёд", 56, 100, (232, 251, 255), 4, 1, face_ice),
    ("pixel", "Пиксель", 56, 90, (255, 255, 255), 4, 1, face_pixel),
    ("rainbow", "Радуга", 56, 100, (255, 255, 255), 4, 1, face_rainbow),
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
