#!/usr/bin/env python3
"""生成应用图标：一个 4×4 的小网格里放两块合并中的方块。

不用 PIL 画字体数字（不同环境字体不一致），纯几何图形 —— 在任何机器上
生成的像素都一样。风格跟应用内的深色背景 + 方块配色对齐。
"""
import os
from PIL import Image, ImageDraw

S = 1024          # 主尺寸，最后缩放
BG = (22, 21, 26)         # #16151A 应用背景
BOARD = (44, 42, 51)      # #2C2A33 棋盘底
CELL_A = (237, 224, 218)  # 2 的浅色
CELL_B = (237, 194, 46)   # 2048 的金色

# 从 tools/ 退一级就是工程根，再往下才是 app/src/main/res。
# 之前写成退两级，图标全落到了 repos/app/ 下 —— 构建时找不到图标，
# 报的还是"资源未找到"，跟路径有关的报错从来不会指向真正的错处。
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..",
                   "app", "src", "main", "res")
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def rounded(draw, box, r, fill):
    draw.rounded_rectangle(box, radius=r, fill=fill)


def build(size=S):
    img = Image.new("RGB", (size, size), BG)
    d = ImageDraw.Draw(img)

    # 棋盘底板：占画面 76%，四周留白
    pad = size * 0.12
    board = (pad, pad, size - pad, size - pad)
    rounded(d, board, size * 0.09, BOARD)

    # 4×4 的格子，间隙 = 棋盘宽度 4%
    bw = board[2] - board[0]
    gap = bw * 0.045
    cell = (bw - gap * 5) / 4

    def cell_box(r, c):
        x = board[0] + gap + c * (cell + gap)
        y = board[1] + gap + r * (cell + gap)
        return (x, y, x + cell, y + cell)

    # 所有格子先铺暗色凹槽
    for r in range(4):
        for c in range(4):
            rounded(d, cell_box(r, c), cell * 0.16, (58, 56, 65))

    # 两块"正在合并"的方块：中间一行相邻两格，一浅一金。
    # 金色块稍大（视觉上像刚落定），一眼能看出是 2048 而不是别的网格游戏。
    rounded(d, cell_box(1, 1), cell * 0.16, CELL_A)

    x0, y0, x1, y1 = cell_box(1, 2)
    grow = cell * 0.06
    rounded(d, (x0 - grow, y0 - grow, x1 + grow, y1 + grow), cell * 0.16, CELL_B)

    # 金色块中间挖一个方块形状的"洞"，暗示合并成双倍
    inner = cell * 0.30
    cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
    rounded(d, (cx - inner / 2, cy - inner / 2, cx + inner / 2, cy + inner / 2),
            inner * 0.18, BG)

    return img


def main():
    master = build()
    for dpi, px in SIZES.items():
        folder = os.path.join(OUT, f"mipmap-{dpi}")
        os.makedirs(folder, exist_ok=True)
        # 高倍采样再缩小：直接画 48px 会锯齿
        small = master.resize((px, px), Image.LANCZOS)
        path = os.path.join(folder, "ic_launcher.png")
        small.save(path, "PNG", optimize=True)
        print(f"{path}  {px}x{px}  {os.path.getsize(path)} B")


if __name__ == "__main__":
    main()
