#!/usr/bin/env python3
"""Генератор циферблатов HryFine «как из магазина» (контейнер WF 0x03FC).

Формат снят с бесплатных магазинных циферблатов (см. docs/protocol-research.md §16.3):
шапка 26 байт, запись 0 — фон (картинка сразу после таблицы), дальше на каждую запись
4 байта смещения картинки + 16 байт тела. Картинки — PAR (вариант с палитрой и
вариант с прозрачностью).

Запуск: python3 tools/make_wf_faces.py  (нужен Pillow; шрифты DejaVu).
"""
import os
import struct
import sys

from PIL import Image, ImageDraw, ImageFont

W, H = 240, 298
OUT_BIN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "wf")
OUT_PNG = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res", "drawable-nodpi")
FONT_BOLD = "/home/UserLLM/.local/chromium-libs/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_REG = "/home/UserLLM/.local/chromium-libs/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
# 10 байт шапки из магазинных лиц (назначение неизвестно; копируем как у образца 11297).
TEMPLATE_HEADER10 = bytes.fromhex("0e0864b42830c640 00fd".replace(" ", ""))


def rgb565(r, g, b):
    return ((r >> 3) << 11) | ((g >> 2) << 5) | (b >> 3)


def px565(px):
    return rgb565((px >> 16) & 255, (px >> 8) & 255, px & 255)


def _table(rows, avg=None):
    """Таблица смещений строк: (tw, avg, deltas, base_len)."""
    offs = [0]
    for r in rows:
        offs.append(offs[-1] + len(r))
    n = len(offs)
    if avg is None:
        avg = offs[-1] // n
    deltas = [offs[i] - avg * i for i in range(n)]
    lo, hi = min(deltas), max(deltas)
    if -128 <= lo and hi <= 127:
        tw = 1
    elif -32768 <= lo and hi < 32768:
        tw = 2
    elif -8388608 <= lo and hi < 8388608:
        tw = 3
    else:
        tw = 4
    return tw, avg, deltas


def par_palette(rgb, w, h):
    """Опаковая картинка PAR с палитрой (b2=1): RLE по индексам."""
    colors = sorted({px565(rgb[y * w + x]) for y in range(h) for x in range(w)})
    if len(colors) > 256:
        raise ValueError("palette image has %d colors" % len(colors))
    idx = {c: i for i, c in enumerate(colors)}
    rows = []
    for y in range(h):
        line = [idx[px565(rgb[y * w + x])] for x in range(w)]
        out = bytearray()
        x = 0
        while x < w:
            run = 1
            while x + run < w and line[x + run] == line[x] and run < 128:
                run += 1
            if run >= 3:
                out.append(run - 1)
                out.append(line[x])
                x += run
                continue
            # литерал до следующего длинного повтора или конца строки
            lit = []
            while x < w and len(lit) < 128:
                r = 1
                while x + r < w and line[x + r] == line[x] and r < 4:
                    r += 1
                if r >= 3 and lit:
                    break
                lit.append(line[x])
                x += 1
            out.append(0x80 | (len(lit) - 1))
            out.extend(lit)
        rows.append(bytes(out))
    tw, avg, deltas = _table(rows)
    out = bytearray(b"PA" + bytes([1, 0]) + struct.pack("<HH", w, h) + bytes([0, tw]) +
                    struct.pack("<H", avg) + struct.pack("<I", len(colors) - 1))
    for c in colors:
        out += struct.pack("<H", c)
    for dl in deltas:
        out += int(dl).to_bytes(tw, "little", signed=True)
    for r in rows:
        out += r
    return bytes(out)


def par_alpha(rgba, w, h):
    """Картинка PAR с прозрачностью (b3=1): серии пикселей alpha+RGB565."""
    rows = []
    for y in range(h):
        line = []
        for x in range(w):
            p = rgba[y * w + x]
            line.append(((p >> 24) & 255, px565(p)))
        out = bytearray()
        i = 0
        while i < w:
            j = i + 1
            while j < w and line[j] == line[i] and j - i < 63:
                j += 1
            a, c = line[i]
            out.append(0x80 | (j - i))
            out.append(a)
            out += struct.pack("<H", c)
            i = j
        rows.append(bytes(out))
    tw, avg, deltas = _table(rows)
    out = bytearray(b"PA" + bytes([0, 1]) + struct.pack("<HH", w, h) + bytes([0, tw]) +
                    struct.pack("<H", avg) + struct.pack("<I", 0))
    for dl in deltas:
        out += int(dl).to_bytes(tw, "little", signed=True)
    for r in rows:
        out += r
    return bytes(out)



def par_alpha_tiled(rgba, w, h, tile=30):
    """Alpha-PAR с тайлами по 30 px (как у магазинных стрелок: в шапке tile=30)."""
    cols = (w + tile - 1) // tile
    rows = (h + tile - 1) // tile
    tiles = []
    for ty in range(rows):
        for tx in range(cols):
            x0, y0 = tx * tile, ty * tile
            x1, y1 = min(x0 + tile, w), min(y0 + tile, h)
            out = bytearray()
            line = []
            for y in range(y0, y1):
                for x in range(x0, x1):
                    p = rgba[y * w + x]
                    line.append(((p >> 24) & 255, px565(p)))
            i = 0
            while i < len(line):
                j = i + 1
                while j < len(line) and line[j] == line[i] and j - i < 63:
                    j += 1
                a, c = line[i]
                out.append(0x80 | (j - i))
                out.append(a)
                out += struct.pack("<H", c)
                i = j
            tiles.append(bytes(out))
    tw, avg, deltas = _table(tiles)
    out = bytearray(b"PA" + bytes([0, 1]) + struct.pack("<HH", w, h) + bytes([tile, tw]) +
                    struct.pack("<H", avg) + struct.pack("<I", 0))
    for dl in deltas:
        out += int(dl).to_bytes(tw, "little", signed=True)
    for t in tiles:
        out += t
    return bytes(out)

def build_wf(code_hex, records, images):
    """records: список (type, id, frames, x, y, extra8, image_index)."""
    code = bytes.fromhex(code_hex)
    assert len(code) == 8
    out = bytearray()
    out += b"WF" + struct.pack("<H", 0x03FC)
    out += code[:6] + code[6:8][::-1]        # последние 2 байта кода — little-endian
    out += struct.pack("<HH", W, H) + TEMPLATE_HEADER10
    # запись 0 (фон) без смещения — картинка идёт сразу за таблицей
    head_len = 26 + 16 + 20 * (len(records) - 1)
    offsets = []
    pos = head_len
    # картинки в порядке первого упоминания; фон (image 0) идёт сразу за таблицей
    order = [0] + sorted({r[6] for r in records if r[6] != 0})
    blob = {}
    for im in order:
        blob[im] = pos
        pos += len(images[im])
    for i, r in enumerate(records):
        if i > 0:
            out += struct.pack("<I", blob[r[6]])
        out += struct.pack("<BBHhh", r[0], r[1], r[2], r[3], r[4]) + r[5]
    assert len(out) == head_len
    for im in order:
        out += images[im]
    return bytes(out)


def frame_of(px, w, h, frames, i):
    """Вырезает кадр i из вертикальной полосы (px — RGBA ints)."""
    fh = h // frames
    out = []
    for y in range(fh):
        out.extend(px[(i * fh + y) * w:(i * fh + y + 1) * w])
    return out


def strip_rgba(frames_px, w, fh, frames):
    """Склеивает кадры в вертикальную полосу (RGBA ints)."""
    out = []
    for f in range(frames):
        out.extend(frames_px[f])
    return out


def quantize256(im, w, h):
    """Уменьшает картинку до w×h и сжимает до 256 цветов (палитра PAR — 1 байт на индекс)."""
    small = im.convert("RGB").resize((w, h), Image.Resampling.LANCZOS)
    return small.quantize(colors=256, method=Image.Quantize.MEDIANCUT).convert("RGB")


def img_to_rgba(im):
    im = im.convert("RGBA")
    return [((a << 24) | (r << 16) | (g << 8) | b) for (r, g, b, a) in im.getdata()]


def draw_digit_strip(font, fg, frame_w, frame_h, frames_colors=None):
    """10 кадров: цифры 0..9; возвращает (rgba полоса w×10h)."""
    frames = []
    for d in range(10):
        im = Image.new("RGBA", (frame_w, frame_h), (0, 0, 0, 0))
        dr = ImageDraw.Draw(im)
        color = (frames_colors or [fg] * 10)[d]
        bbox = dr.textbbox((0, 0), str(d), font=font)
        tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
        dr.text(((frame_w - tw) / 2 - bbox[0], (frame_h - th) / 2 - bbox[1]), str(d), font=font, fill=color)
        frames.append(img_to_rgba(im))
    return strip_rgba(frames, frame_w, frame_h, 10)


def draw_hand(length, thick, tail, color_hex, tip=None):
    """Стрелка, лежащая на 3 часа, с осью у левого края. Возвращает (rgba,w,h,pivot)."""
    w = length + tail
    h = thick + 4
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    cy = h // 2
    dr.rounded_rectangle((tail, cy - thick // 2, tail + length, cy + thick // 2),
                         radius=max(1, thick // 2), fill=color_hex)
    if tip:
        dr.ellipse((tail - thick, cy - thick // 2, tail + thick // 2, cy + thick // 2), fill=tip)
    return img_to_rgba(im), w, h, (tail, cy)


# ---------------------------------------------------------------- лицо 1: стрелки
def face_arrows():
    img = Image.new("RGB", (W, H))
    px = img.load()
    for y in range(H):
        for x in range(W):
            t = y / (H - 1)
            px[x, y] = (int(12 + 26 * t), int(18 + 44 * t), int(38 + 80 * t))
    dr = ImageDraw.Draw(img)
    cx, cy = W // 2, H // 2
    dr.ellipse((cx - 112, cy - 112, cx + 112, cy + 112), outline=(120, 170, 255), width=2)
    for k in range(12):
        import math
        a = math.radians(k * 30 - 90)
        r1, r2 = (100, 112) if k % 3 == 0 else (106, 112)
        dr.line((cx + r1 * math.cos(a), cy + r1 * math.sin(a),
                 cx + r2 * math.cos(a), cy + r2 * math.sin(a)), fill=(200, 225, 255), width=2 if k % 3 == 0 else 1)
    bg = img_to_rgba(img)

    hour = draw_hand(66, 12, 8, (245, 248, 255, 255))
    minute = draw_hand(96, 8, 8, (180, 215, 255, 255))
    second = draw_hand(112, 3, 18, (255, 80, 90, 255))

    cnt = 1  # счётчик экземпляров для каждого изображения
    images = [par_palette(bg, W, H),
              par_alpha_tiled(hour[0], hour[1], hour[2]),
              par_alpha_tiled(minute[0], minute[1], minute[2]),
              par_alpha_tiled(second[0], second[1], second[2]),
              par_palette(img_to_rgba(quantize256(img, 138, 169)), 138, 169)]
    recs = [
        (2, 0x10, 1, 120, 149, bytes(8), 0),
        (1, 0x05, 1, 120, 149, struct.pack("<HH", hour[3][0], hour[3][1]) + struct.pack("<I", 900), 1),
        (1, 0x06, 1, 120, 149, struct.pack("<HH", minute[3][0], minute[3][1]) + struct.pack("<I", 900), 2),
        (1, 0x07, 1, 120, 149, struct.pack("<HH", second[3][0], second[3][1]) + struct.pack("<I", 900), 3),
        (2, 0x11, 1, 160, 192, bytes(8), 4),
    ]
    return build_wf("000001010000F001", recs, images), img


# ---------------------------------------------------------------- лицо 2: цифры
def face_digits():
    img = Image.new("RGB", (W, H), (8, 8, 20))
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle((8, 8, W - 8, H - 8), radius=24, outline=(255, 110, 200), width=2)
    rgb = img_to_rgba(img)

    font = ImageFont.truetype(FONT_BOLD, 104)
    strip = draw_digit_strip(font, (255, 240, 250, 255), 104, 108)
    strip_px = strip
    images = [par_palette(rgb, W, H),
              par_alpha(strip_px, 104, 1080),
              par_palette(img_to_rgba(quantize256(img, 138, 169)), 138, 169)]
    extra = bytes([1, 0, 0, 0, 0, 0, 0, 0])
    recs = [
        (2, 0x10, 1, 120, 149, bytes(8), 0),
        (4, 0x08, 10, 64, 87, extra, 1),
        (4, 0x09, 10, 176, 87, extra, 1),
        (4, 0x0A, 10, 64, 211, extra, 1),
        (4, 0x0B, 10, 176, 211, extra, 1),
        (2, 0x11, 1, 160, 192, bytes(8), 2),
    ]
    return build_wf("000001010000F002", recs, images), img


def selfcheck(data, n_records):
    """Дешёвая проверка контейнера: шапка, число записей, картинка фона на месте."""
    assert data[:2] == b"WF" and struct.unpack_from("<H", data, 2)[0] == 0x03FC
    assert struct.unpack_from("<HH", data, 12) == (W, H)
    assert data[26] == 2 and data[27] == 0x10          # запись 0 — фон
    table_end = 26 + 16 + 20 * (n_records - 1)
    assert data[table_end:table_end + 2] == b"PA", "фон должен лежать сразу за таблицей"
    for i in range(1, n_records):
        body = 26 + 16 + 20 * (i - 1) + 4
        off = struct.unpack_from("<I", data, body - 4)[0]
        assert off < len(data), "смещение картинки вне файла"
    assert len(data) <= 53248, "файл больше лимита часов (53248 байт)"


FACES = {"wf_arrows": face_arrows, "wf_digits": face_digits}


def main():
    os.makedirs(OUT_BIN, exist_ok=True)
    os.makedirs(OUT_PNG, exist_ok=True)
    for name, fn in FACES.items():
        data, preview = fn()
        n_records = 5 if name == "wf_arrows" else 6
        selfcheck(data, n_records)
        with open(os.path.join(OUT_BIN, name + ".bin"), "wb") as fh:
            fh.write(data)
        preview.resize((240, 298)).save(os.path.join(OUT_PNG, name + "_preview.png"))
        print(name, len(data), "bytes")


if __name__ == "__main__":
    main()
