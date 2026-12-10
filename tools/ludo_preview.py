#!/usr/bin/env python3
"""把 LudoView 的画法照原样复刻出来，用于确认观感。

本机不能编译 Kotlin，只能靠这个镜像预览。参数（颜色、内缩、缝隙、留白）
必须与 LudoView.kt 一一对应；改一边就同步改另一边。
"""
import sys
from PIL import Image, ImageDraw

SIZE = 15
RING = 52
CELL = 44
PAD_RATIO = 0.045

PATH = [
    (6, 1), (6, 2), (6, 3), (6, 4), (6, 5),
    (5, 6), (4, 6), (3, 6), (2, 6), (1, 6), (0, 6),
    (0, 7),
    (0, 8), (1, 8), (2, 8), (3, 8), (4, 8), (5, 8),
    (6, 9), (6, 10), (6, 11), (6, 12), (6, 13), (6, 14),
    (7, 14),
    (8, 14), (8, 13), (8, 12), (8, 11), (8, 10), (8, 9),
    (9, 8), (10, 8), (11, 8), (12, 8), (13, 8), (14, 8),
    (14, 7),
    (14, 6), (13, 6), (12, 6), (11, 6), (10, 6), (9, 6),
    (8, 5), (8, 4), (8, 3), (8, 2), (8, 1), (8, 0),
    (7, 0),
    (6, 0),
]
HOMES = [
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],
]
BASES = [(0, 0), (0, 9), (9, 9), (9, 0)]
STARTS = [0, 13, 26, 39]
PLANE_FROM, PLANE_TO = 16, 28

SEAT = [(193, 57, 43), (215, 155, 6), (31, 95, 168), (44, 122, 52)]
RING_C = [(242, 169, 162), (247, 217, 138), (169, 198, 238), (168, 213, 170)]
PAGE = (237, 234, 242)
PLATE = (255, 255, 255)
PLATE_EDGE = (34, 34, 34)


def mix(a, b, k):
    return tuple(int(x * (1 - k) + y * k) for x, y in zip(a, b))


W = SIZE * CELL
PAD = int(W * PAD_RATIO)
CELLF = (W - PAD * 2) / SIZE
OX = (W - CELLF * SIZE) / 2
OY = (W - CELLF * SIZE) / 2


def box(r, c, gap=0.0):
    x = OX + c * CELLF + gap
    y = OY + r * CELLF + gap
    return [x, y, x + CELLF - gap * 2, y + CELLF - gap * 2]


def center(r, c):
    return OX + (c + 0.5) * CELLF, OY + (r + 0.5) * CELLF


def blend(a, b, k):
    return mix(a, b, k)


def draw(path):
    img = Image.new("RGB", (W, W), PAGE)
    d = ImageDraw.Draw(img)

    # 底板
    d.rounded_rectangle([OX, OY, OX + CELLF * 15, OY + CELLF * 15],
                        radius=CELLF * 0.45, fill=PLATE, outline=PLATE_EDGE, width=2)

    # 基地：四角整块彩色方块 + 四架飞机分散四角（真实飞行棋的样子）
    for k, (r0, c0) in enumerate(BASES):
        x0 = OX + (c0 + 0.18) * CELLF
        y0 = OY + (r0 + 0.18) * CELLF
        x1, y1 = x0 + 5.64 * CELLF, y0 + 5.64 * CELLF
        rr = CELLF * 0.55
        d.rounded_rectangle([x0, y0, x1, y1], radius=rr,
                            fill=blend(SEAT[k], PLATE, 0.34),
                            outline=blend(SEAT[k], (0, 0, 0), 0.22),
                            width=int(max(1.5, CELLF * 0.08)))
        for sr, sc in [(r0 + 1, c0 + 1), (r0 + 1, c0 + 4), (r0 + 4, c0 + 1), (r0 + 4, c0 + 4)]:
            x, y = center(sr, sc)
            r = CELLF * 0.46
            d.ellipse([x - r, y - r, x + r, y + r],
                      fill=blend(SEAT[k], PLATE, 0.90), outline=PLATE, width=3)

    # 环形：直角紧贴 + 细线，读成一条轨道
    for i, (r, c) in enumerate(PATH):
        d.rectangle(box(r, c), fill=RING_C[i % 4], outline=(46, 46, 46), width=1)

    # 起点
    for k in range(4):
        pr, pc = PATH[STARTS[k]]
        x, y = center(pr, pc)
        r = CELLF * 0.24
        d.ellipse([x - r, y - r, x + r, y + r], fill=SEAT[k], outline=PLATE, width=3)

    # 飞行虚线
    for k in range(4):
        ar, ac = PATH[(STARTS[k] + PLANE_FROM) % RING]
        br, bc = PATH[(STARTS[k] + PLANE_TO) % RING]
        ax, ay = center(ar, ac)
        bx, by = center(br, bc)
        n = 12
        for j in range(n):
            if j % 2:
                continue
            t0, t1 = j / n, (j + 1) / n
            d.line([ax + (bx - ax) * t0, ay + (by - ay) * t0,
                    ax + (bx - ax) * t1, ay + (by - ay) * t1],
                   fill=blend(SEAT[k], PLATE, 0.25), width=3)
        s = CELLF * 0.26
        import math
        ang = math.atan2(by - ay, bx - ax)
        cs, sn = math.cos(ang), math.sin(ang)

        def pt(dx, dy):
            return ax + dx * cs - dy * sn, ay + dx * sn + dy * cs

        d.polygon([pt(s, 0), pt(-s * 0.55, s * 0.7), pt(-s * 0.2, 0), pt(-s * 0.55, -s * 0.7)],
                  fill=SEAT[k], outline=PLATE)

    # 终点道
    for k in range(4):
        for j, (r, c) in enumerate(HOMES[k]):
            d.rectangle(box(r, c), fill=blend(SEAT[k], PLATE, 0.62 - j * 0.10),
                        outline=(46, 46, 46), width=1)

    # 中心
    x0, y0 = OX + 6 * CELLF, OY + 6 * CELLF
    x1, y1 = OX + 9 * CELLF, OY + 9 * CELLF
    mx, my = (x0 + x1) / 2, (y0 + y1) / 2
    tris = [((x0, y0), (x1, y0), 1), ((x1, y0), (x1, y1), 2),
            ((x1, y1), (x0, y1), 3), ((x0, y1), (x0, y0), 0)]
    for (a, b, seat) in tris:
        d.polygon([(mx, my), a, b], fill=blend(SEAT[seat], PLATE, 0.30))
    r = CELLF * 0.42
    d.ellipse([mx - r, my - r, mx + r, my + r], fill=PLATE, outline=PLATE_EDGE, width=2)

    # 棋子（示意：红在起点、黄蓝绿各在基地）
    def tok(pr, pc, k, dx=0.0, dy=0.0):
        x, y = center(pr, pc)
        x += dx
        y += dy
        rr = CELLF * 0.32
        d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=SEAT[k], outline=(0, 0, 0), width=2)
        d.ellipse([x - rr * 0.58, y - rr * 0.6, x - rr * 0.0, y - rr * 0.02], fill=(255, 255, 255))

    tok(PATH[STARTS[0]][0], PATH[STARTS[0]][1], 0)
    for k in (1, 2, 3):
        r0, c0 = BASES[k]
        tok(r0 + 1, c0 + 1, k)
        tok(r0 + 1, c0 + 4, k)

    img.save(path)
    print("wrote", path, img.size)


if __name__ == "__main__":
    draw(sys.argv[1] if len(sys.argv) > 1 else "ludo_new.png")
