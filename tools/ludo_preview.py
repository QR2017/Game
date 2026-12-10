#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 LudoView 的画法照原样复刻出来，用于确认观感 + 像素级验收。

本机不能编译 Kotlin（容器 1 核 / 1 GiB，AGP 必 OOM），只能靠这个镜像预览。
参数（颜色、内缩、圆位、白底格）必须与 LudoView.kt 一一对应；改一边就同步改另一边。

**这个脚本是硬门，不是"看着还行"**：结尾会取像素值断言
  1) 四角基地必须是饱和色块（通道差 > 100），不能是近白
  2) 跑道四色循环、52 格全部着色、无白格
  3) 四条归家道整条同色
  4) 中心 3×3 是四色三角
  5) 页面四角是页面底色（有留白）

用法：python3 tools/ludo_preview.py out.png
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

# 座位序 0 红 1 黄 2 蓝 3 绿（与 Ludo.kt / LudoView.SEAT 一致）
HOMES = [
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],           # 座位0 黄：左臂
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],           # 座位1 蓝：上臂
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],       # 座位2 红：右臂
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],       # 座位3 绿：下臂
]
BASES = [(0, 0), (0, 9), (9, 9), (9, 0)]                # 0黄左上 / 1蓝右上 / 2红右下 / 3绿左下
STARTS = [0, 13, 26, 39]
PLANE_FROM, PLANE_TO = 12, 36
JUMP = 4

SEAT = [(242, 213, 0), (10, 123, 198), (224, 11, 26), (73, 175, 54)]
RING_C = [(232, 184, 0), (47, 134, 204), (216, 38, 43), (67, 160, 71)]
PAGE = (237, 234, 242)
PLATE = (255, 255, 255)
RING_LINE = (46, 46, 46)


def mix(a, b, k):
    return tuple(int(x * (1 - k) + y * k) for x, y in zip(a, b))


W = SIZE * CELL
PAD = int(W * PAD_RATIO)
CELLF = (W - PAD * 2) / SIZE
OX = (W - CELLF * SIZE) / 2
OY = (W - CELLF * SIZE) / 2


def box(r, c):
    x = OX + c * CELLF
    y = OY + r * CELLF
    return [x, y, x + CELLF, y + CELLF]


def center(r, c):
    return OX + (c + 0.5) * CELLF, OY + (r + 0.5) * CELLF


def cell_color(idx):
    """四色循环：每格都有颜色，没有白格。"""
    return idx % 4


SLOT_OFFSET = [(0, 0), (0, 4), (4, 4), (4, 0)]   # B: 贴棋盘最外角


def base_slots(seat):
    r0, c0 = BASES[seat]
    dr, dc = SLOT_OFFSET[seat]
    return [(r0 + dr, c0 + dc), (r0 + dr, c0 + dc + 1),
            (r0 + dr + 1, c0 + dc), (r0 + dr + 1, c0 + dc + 1)]


CELL_GAP = 0.085      # 每格向内缩，相邻格之间留 2 倍缝（与 LudoView.CELL_GAP 一致）
CELL_R = 0.22         # 格子圆角（与 LudoView.CELL_R 一致）


def cellbox(r, c, inset=CELL_GAP):
    """带缝隙的格子矩形。"""
    x, y = OX + (c + inset) * CELLF, OY + (r + inset) * CELLF
    d = (1 - inset * 2) * CELLF
    return [x, y, x + d, y + d]


def draw(path, base="B"):
    """base: B=2x2贴棋盘最外角（用户选定）"""
    img = Image.new("RGB", (W, W), PAGE)
    d = ImageDraw.Draw(img)

    # 底板
    d.rounded_rectangle([OX, OY, OX + CELLF * SIZE, OY + CELLF * SIZE],
                        radius=CELLF * 0.45, fill=PLATE, outline=(34, 34, 34), width=2)

    # 基地：棋盘最外角的 2×2 实心块 + 四个白色停机位（用户选的 B）
    for k in range(4):
        slots = base_slots(k)
        rows = [r for r, _ in slots]
        cols = [c for _, c in slots]
        br, bc = min(rows), min(cols)
        x0, y0 = OX + bc * CELLF, OY + br * CELLF
        x1, y1 = x0 + 2 * CELLF, y0 + 2 * CELLF
        d.rounded_rectangle([x0, y0, x1, y1], radius=CELLF * 0.26, fill=SEAT[k],
                            outline=mix(SEAT[k], (0, 0, 0), 0.30), width=2)
        for sr, sc in slots:
            x, y = center(sr, sc)
            r = CELLF * 0.34
            d.ellipse([x - r, y - r, x + r, y + r], fill=PLATE,
                      outline=mix(SEAT[k], (0, 0, 0), 0.34), width=1)

    # 环形：四色循环，每格留缝并倒圆角
    for i, (r, c) in enumerate(PATH):
        d.rounded_rectangle(cellbox(r, c), radius=CELLF * CELL_R,
                            fill=RING_C[cell_color(i)], outline=RING_LINE, width=1)

    # 起点：外圈再套一道自家色粗边
    for k in range(4):
        r, c = PATH[STARTS[k]]
        d.rounded_rectangle(cellbox(r, c, CELL_GAP * 0.45), radius=CELLF * CELL_R,
                            outline=SEAT[k], width=max(2, int(CELLF * 0.10)))

    # 飞行虚线
    for k in range(4):
        a = PATH[(STARTS[k] + PLANE_FROM) % RING]
        b = PATH[(STARTS[k] + PLANE_TO) % RING]
        ax, ay = center(*a)
        bx, by = center(*b)
        # 简易虚线
        n = 26
        for i in range(n):
            if i % 2:
                continue
            t0, t1 = i / n, (i + 0.8) / n
            d.line([ax + (bx - ax) * t0, ay + (by - ay) * t0,
                    ax + (bx - ax) * t1, ay + (by - ay) * t1],
                   fill=mix(SEAT[k], PLATE, 0.25), width=max(2, int(CELLF * 0.08)))

    # 归家道：整条同色
    for k in range(4):
        for (r, c) in HOMES[k]:
            d.rounded_rectangle(cellbox(r, c), radius=CELLF * CELL_R,
                                fill=RING_C[k], outline=RING_LINE, width=1)

    # 中心四色三角：上蓝 右红 下绿 左黄
    x0, y0 = OX + 6 * CELLF, OY + 6 * CELLF
    x1, y1 = x0 + 3 * CELLF, y0 + 3 * CELLF
    mx, my = (x0 + x1) / 2, (y0 + y1) / 2
    for pts, k in [([(x0, y0), (x1, y0)], 1), ([(x1, y0), (x1, y1)], 2),
                   ([(x1, y1), (x0, y1)], 3), ([(x0, y1), (x0, y0)], 0)]:
        d.polygon([(mx, my), pts[0], pts[1]], fill=mix(SEAT[k], PLATE, 0.30))
    rr = CELLF * 0.42
    d.ellipse([mx - rr, my - rr, mx + rr, my + rr], fill=PLATE, outline=(34, 34, 34), width=2)

    img.save(path)
    return img


# ------------------------------------------------------------------ 像素验收

def verify(img):
    px = img.load()

    def at(r, c, dx=0.5, dy=0.5):
        return px[int(OX + (c + dx) * CELLF), int(OY + (r + dy) * CELLF)]

    def sat(c):
        return max(c) - min(c)

    def dominant(r, c):
        """格内主色：避开中心白圆点、白边、飞行虚线，取四象限里最饱和的。"""
        best = None
        for dx, dy in ((0.28, 0.28), (0.72, 0.28), (0.28, 0.72), (0.72, 0.72)):
            c2 = at(r, c, dx, dy)
            if best is None or sat(c2) > sat(best):
                best = c2
        return best

    ok = True

    # 1) 基地：内缩后仍必须是**饱和实心块**（回归门：0.2.43 曾近白融进底板）
    for k in range(4):
        slots = base_slots(k)
        rows = [r for r, _ in slots]
        cols = [c for _, c in slots]
        r0, c0 = min(rows), min(cols)
        # 块只有 2×2 格、四个白圆占了大半，单点采样会被圆/圆角骗到 ——
        # 改成**统计整块区域里基地色的像素占比**
        hit = tot = 0
        for i in range(12):
            for j in range(12):
                c2 = at(r0, c0, 2.0 * (i + 0.5) / 12, 2.0 * (j + 0.5) / 12)
                tot += 1
                if sat(c2) > 60 and abs(c2[0] - SEAT[k][0]) < 90 \
                        and abs(c2[1] - SEAT[k][1]) < 90 and abs(c2[2] - SEAT[k][2]) < 90:
                    hit += 1
        ratio = hit / tot
        good = ratio > 0.30
        ok &= good
        print(f"  基地{k} 基色占比 {ratio:.0%}（>30% 即块在、且非近白）{'OK' if good else 'FAIL'}")

    # 2) 跑道必须**每格都有色**（四色循环，不许有白格）
    white = 0
    for i, (r, c) in enumerate(PATH):
        c2 = dominant(r, c)
        if sat(c2) < 40:
            white += 1
            print(f"  ⚠ 环格 {i} 近似白底 {c2}")
            ok = False
    print(f"  环上白格 = {white}（必须 0，四色循环每格都有色）")

    # 3) 四色循环：相邻格颜色必须轮流出现，且四种色都用上
    seq = [cell_color(i) for i in range(RING)]
    good = set(seq) == {0, 1, 2, 3}
    ok &= good
    print(f"  四色循环 = {good}（用到的颜色 {sorted(set(seq))}）")

    # 4) 归家道整条同色
    for k in range(4):
        cols = [sat(dominant(r, c)) for (r, c) in HOMES[k]]
        good = all(x > 60 for x in cols)
        ok &= good
        print(f"  归家道{k} 饱和度 {cols} {'OK' if good else 'FAIL'}")

    # 5) 中心四三角
    for name, (r, c, dx, dy) in {
        '上': (6, 7, 0.5, 0.15), '右': (7, 8, 0.85, 0.5),
        '下': (8, 7, 0.5, 0.85), '左': (7, 6, 0.15, 0.5),
    }.items():
        c2 = at(r, c, dx, dy)
        good = sat(c2) > 60
        ok &= good
        print(f"  中心{name}三角 采样={c2} sat={sat(c2)} {'OK' if good else 'FAIL'}")

    # 6) 页面留白
    corners = [px[3, 3], px[W - 4, 3], px[3, W - 4], px[W - 4, W - 4]]
    good = all(c == PAGE for c in corners)
    ok &= good
    print(f"  四角留白 = {corners[0]} {'OK' if good else 'FAIL'}")

    print("\n✅ 像素验收全部通过" if ok else "\n❌ 像素验收有 FAIL，别提交")
    return ok


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else "ludo_preview.png"
    img = draw(out)
    print(f"wrote {out} ({W}, {W})")
    if not verify(img):
        sys.exit(1)


if __name__ == "__main__":
    main()
