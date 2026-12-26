#!/usr/bin/env python3
"""Генератор циферблатов HryFine «как из магазина» (контейнер WF 0x03FC).

Формат снят с бесплатных магазинных циферблатов (см. docs/protocol-research.md §16.3):
шапка 26 байт, запись 0 — фон (картинка сразу после таблицы), дальше на каждую запись
4 байта смещения картинки + 16 байт тела. Картинки — PAR (вариант с палитрой и
вариант с прозрачностью).

Запуск: python3 tools/make_wf_faces.py  (нужен Pillow; шрифты DejaVu).
"""
import math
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
    """Alpha-PAR в блоках (tile+1)×(tile+1): у магазинных стрелок блок 31×31 при tile=30."""
    ts = tile + 1
    cols = (w + ts - 1) // ts
    rows = (h + ts - 1) // ts
    tiles = []
    for ty in range(rows):
        for tx in range(cols):
            line = []
            for yy in range(ts):
                for xx in range(ts):
                    x, y = tx * ts + xx, ty * ts + yy
                    if x < w and y < h:
                        p = rgba[y * w + x]
                        line.append(((p >> 24) & 255, px565(p)))
                    else:
                        line.append((0, 0))
            out = bytearray()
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


def vgrad(top, bottom):
    img = Image.new("RGB", (W, H))
    px = img.load()
    for y in range(H):
        t = y / (H - 1)
        px_row = tuple(int(top[k] + (bottom[k] - top[k]) * t) for k in range(3))
        for x in range(W):
            px[x, y] = px_row
    return img


def shift_preview(img):
    small = quantize256(img, 138, 169)
    return [img_to_rgba(small), 138, 169]


# ---------------------------------------------------------------- стрелочные
def face_analog(code, top, bottom, ring, tick, hands, ticks=True, hub=None):
    """Стрелочное лицо: фон с ободком и делениями + 3 стрелки (alpha, тайлы 31)."""
    img = vgrad(top, bottom)
    dr = ImageDraw.Draw(img)
    cx, cy = W // 2, H // 2
    dr.ellipse((cx - 112, cy - 112, cx + 112, cy + 112), outline=ring, width=2)
    if ticks:
        for k in range(12):
            a = math.radians(k * 30 - 90)
            r1, r2 = (100, 112) if k % 3 == 0 else (106, 112)
            dr.line((cx + r1 * math.cos(a), cy + r1 * math.sin(a),
                     cx + r2 * math.cos(a), cy + r2 * math.sin(a)),
                    fill=tick, width=2 if k % 3 == 0 else 1)
    if hub:
        dr.ellipse((cx - 6, cy - 6, cx + 6, cy + 6), fill=hub)
    bg = img_to_rgba(img)

    hs = [draw_hand(66, hands[0][1], 8, hands[0][0]),
          draw_hand(96, hands[1][1], 8, hands[1][0]),
          draw_hand(112, hands[2][1], 18, hands[2][0])]
    images = [par_palette(bg, W, H)]
    for h in hs:
        images.append(par_alpha_tiled(h[0], h[1], h[2]))
    pv = shift_preview(img)
    images.append(par_palette(pv[0], pv[1], pv[2]))
    recs = [(2, 0x10, 1, 120, 149, bytes(8), 0)]
    for i, (hid, h) in enumerate(((0x05, hs[0]), (0x06, hs[1]), (0x07, hs[2]))):
        recs.append((1, hid, 1, 120, 149,
                     struct.pack("<HH", h[3][0], h[3][1]) + struct.pack("<I", 900), i + 1))
    recs.append((2, 0x11, 1, 160, 192, bytes(8), 4))

    # превью со стрелками на 10:10
    prev = img.convert("RGBA")
    for h, ang in zip(hs, (305, 60, 30)):
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        im_h = Image.new("RGBA", (h[1], h[2]))
        im_h.putdata([((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >> 24) & 255) for c in h[0]])
        layer.alpha_composite(im_h, (120 - h[3][0], 149 - h[3][1]))
        layer = layer.rotate(-ang, center=(120, 149), resample=Image.BICUBIC)
        prev.alpha_composite(layer)
    return build_wf(code, recs, images), prev.convert("RGB")


# ---------------------------------------------------------------- цифровые
def face_digital(code, bg_img, font_path, size, fg, frame_w=104, frame_h=108, x=64, y=87):
    """Цифровое лицо: фон + 4 полосы цифр 0..9 (свой шрифт) + превью."""
    rgb = img_to_rgba(bg_img)
    font = ImageFont.truetype(font_path, size)
    strip = draw_digit_strip(font, fg, frame_w, frame_h)
    pv = shift_preview(bg_img)
    images = [par_palette(rgb, W, H), par_alpha(strip, frame_w, frame_h * 10),
              par_palette(pv[0], pv[1], pv[2])]
    extra = bytes([1, 0, 0, 0, 0, 0, 0, 0])
    recs = [
        (2, 0x10, 1, 120, 149, bytes(8), 0),
        (4, 0x08, 10, x, y, extra, 1),
        (4, 0x09, 10, W - x, y, extra, 1),
        (4, 0x0A, 10, x, H - y, extra, 1),
        (4, 0x0B, 10, W - x, H - y, extra, 1),
        (2, 0x11, 1, 160, 192, bytes(8), 2),
    ]
    # превью с «10:09»
    prev = bg_img.convert("RGBA")
    fr = []
    for d in range(10):
        im = Image.new("RGBA", (frame_w, frame_h), (0, 0, 0, 0))
        ddr = ImageDraw.Draw(im)
        bbox = ddr.textbbox((0, 0), str(d), font=font)
        tw_, th_ = bbox[2] - bbox[0], bbox[3] - bbox[1]
        ddr.text(((frame_w - tw_) / 2 - bbox[0], (frame_h - th_) / 2 - bbox[1]), str(d), font=font, fill=fg)
        fr.append(im)
    for r, (dx, dy, dig) in enumerate(((x, y, 1), (W - x, y, 0), (x, H - y, 0), (W - x, H - y, 9))):
        prev.alpha_composite(fr[dig], (dx - frame_w // 2, dy - frame_h // 2))
    return build_wf(code, recs, images), prev.convert("RGB")


def panel(c1, c2, accent):
    img = vgrad(c1, c2)
    dr = ImageDraw.Draw(img)
    dr.rounded_rectangle((8, 8, W - 8, H - 8), radius=24, outline=accent, width=2)
    return img


def build_all():
    out = {}
    hands_white = [((245, 248, 255, 255), 12), ((180, 215, 255, 255), 8), ((255, 80, 90, 255), 3)]
    specs = [
        ("wf_arrows", "000001010000F001",
         lambda: face_analog("000001010000F001", (12, 18, 38), (38, 62, 118), (120, 170, 255),
                             (200, 225, 255), hands_white, hub=(220, 235, 255))),
        ("wf_analog_emerald", "000001010000F011",
         lambda: face_analog("000001010000F011", (6, 26, 20), (10, 66, 48), (110, 230, 170),
                             (170, 245, 210), [((235, 255, 245, 255), 12), ((150, 240, 190, 255), 8),
                                               ((255, 220, 120, 255), 3)], hub=(200, 255, 225))),
        ("wf_analog_sunset", "000001010000F012",
         lambda: face_analog("000001010000F012", (48, 18, 34), (150, 70, 30), (255, 190, 120),
                             (255, 215, 160), [((255, 248, 235, 255), 12), ((255, 205, 150, 255), 8),
                                               ((255, 90, 70, 255), 3)], hub=(255, 230, 190))),
        ("wf_analog_neon", "000001010000F013",
         lambda: face_analog("000001010000F013", (6, 4, 18), (34, 6, 48), (255, 70, 220),
                             (90, 240, 255), [((240, 250, 255, 255), 10), ((90, 240, 255, 255), 6),
                                              ((255, 70, 220, 255), 3)], hub=(90, 240, 255))),
    ]
    for name, code, fn in specs:
        data, prev = fn()
        out[name] = (data, prev, 5)

    fonts = [
        ("wf_digits", FONT_BOLD, 104, (255, 240, 250, 255), (8, 8, 20), (255, 110, 200), "panel"),
        ("wf_digits_classic", FONT_SERIF_BOLD, 100, (250, 240, 215, 255), (18, 18, 26), (200, 170, 90), "panel"),
        ("wf_digits_retro", FONT_BOLD, 96, (60, 40, 20, 255), (235, 190, 70), (120, 70, 20), "panel"),
        ("wf_digits_mint", FONT_BOLD, 108, (120, 255, 210, 255), (6, 20, 18), (60, 220, 180), "panel"),
        ("wf_digits_violet", FONT_SERIF_BOLD, 104, (245, 240, 255, 255), (28, 16, 52), (180, 150, 255), "panel"),
    ]
    for name, font, size, fg, c1, accent, _ in fonts:
        bg = panel(c1, tuple(min(255, x + 26) for x in c1), accent)
        code = {"wf_digits": "000001010000F002", "wf_digits_classic": "000001010000F021",
                "wf_digits_retro": "000001010000F022", "wf_digits_mint": "000001010000F023",
                "wf_digits_violet": "000001010000F024"}[name]
        data, prev = face_digital(code, bg, font, size, fg)
        out[name] = (data, prev, 6)
    return out


FONT_SERIF_BOLD = "/home/UserLLM/.local/chromium-libs/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf"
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




def main():
    os.makedirs(OUT_BIN, exist_ok=True)
    os.makedirs(OUT_PNG, exist_ok=True)
    faces = build_all()
    for name, (data, prev, nrec) in faces.items():
        selfcheck(data, nrec)
        with open(os.path.join(OUT_BIN, name + ".bin"), "wb") as fh:
            fh.write(data)
        prev.resize((240, 298)).save(os.path.join(OUT_PNG, name + "_preview.png"))
        print(name, len(data), "bytes")


if __name__ == "__main__":
    main()
