#!/usr/bin/env python3
"""Tạo icon Nova Browser cho Windows (PNG + ICO) từ logo gốc của repo.

Chạy từ bất kỳ đâu — đường dẫn tính theo vị trí của script này:
    repo/resources/logo.png  ->  desktop/nova-browser/assets/icon.png + icon.ico

Cách dùng:
    python desktop/nova-browser/tools/make-icon.py
    (hoặc: cd desktop/nova-browser && npm run icon)

Yêu cầu: pip install pillow
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw

TOOLS_DIR = Path(__file__).resolve().parent
APP_DIR = TOOLS_DIR.parent            # desktop/nova-browser
REPO_ROOT = APP_DIR.parent.parent     # gốc repo

SRC = REPO_ROOT / 'resources' / 'logo.png'
OUT_PNG = APP_DIR / 'assets' / 'icon.png'
OUT_ICO = APP_DIR / 'assets' / 'icon.ico'

BG = (10, 12, 19, 255)  # #0a0c13 — nền đen neon
SIZE = 512


def main():
    if not SRC.exists():
        print('Không tìm thấy logo: %s' % SRC, file=sys.stderr)
        sys.exit(1)

    OUT_PNG.parent.mkdir(parents=True, exist_ok=True)
    logo = Image.open(SRC).convert('RGBA')

    # Nền vuông tối, bo góc
    img = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([0, 0, SIZE - 1, SIZE - 1], radius=96, fill=BG)

    # Vòng hào quang mờ quanh viền
    glow = Image.new('RGBA', (SIZE, SIZE), (0, 0, 0, 0))
    gdraw = ImageDraw.Draw(glow)
    for i, alpha in enumerate((36, 22, 12)):
        gdraw.rounded_rectangle(
            [i * 6, i * 6, SIZE - 1 - i * 6, SIZE - 1 - i * 6],
            radius=96 - i * 8, outline=(34, 211, 238, alpha), width=10)
    img = Image.alpha_composite(img, glow)

    # Logo phóng vừa trong khung, giữ nguyên tỉ lệ
    pad = 72
    maxw = SIZE - pad * 2
    ratio = min(maxw / logo.width, maxw / logo.height)
    newsize = (int(logo.width * ratio), int(logo.height * ratio))
    resized = logo.resize(newsize, Image.LANCZOS)
    # Bo góc logo nhẹ cho mềm
    mask = Image.new('L', newsize, 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, newsize[0] - 1, newsize[1] - 1], radius=36, fill=255)
    resized.putalpha(Image.composite(resized.split()[3], Image.new('L', newsize, 0), mask))
    pos = ((SIZE - newsize[0]) // 2, (SIZE - newsize[1]) // 2)
    img.paste(resized, pos, resized)

    img.save(OUT_PNG)
    img.save(OUT_ICO, sizes=[(16, 16), (24, 24), (32, 32), (48, 48),
                             (64, 64), (128, 128), (256, 256)])
    print('OK icon.png', img.size)
    ico = Image.open(OUT_ICO)
    print('OK icon.ico sizes:', ico.info.get('sizes'))


if __name__ == '__main__':
    main()
