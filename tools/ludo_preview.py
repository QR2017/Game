#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把 LudoView 的画法照原样复刻出来，用于确认观感 + 像素级验收。

本机不能编译 Kotlin（容器 1 核 / 1 GiB，AGP 必 OOM），只能靠这个镜像预览。
参数（颜色、内缩、圆位、白底格）必须与 LudoView.kt 一一对应；改一边就同步改另一边。

**这个脚本是硬门，不是"看着还行"**：结尾会取像素值断言
  1) 四角基地必须是饱和色块（通道差 > 100），不能是近白
  2) 跑道 20 格着色、32 格白底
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
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],       # 红：右臂
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],           # 黄：左臂
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],           # 蓝：上臂
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],       # 绿：下臂
]
BASES = [(9, 9), (0, 0), (0, 9), (9, 0)]                # 红右下 / 黄左上 / 蓝右上 / 绿左下
STARTS = [24, 50, 11, 37]
OWN_Q = {0, 11, 12, 40, 41}
FLY_FROM, FLY_TO = 12, 40

SEAT = [(224, 11, 26), (242, 213, 0), (10, 123, 198), (73, 175, 54)]
RING_C = [(224, 11, 26), (242, 213, 0), (10, 123, 198), (73, 175, 54)]
RING_DOT = [(255, 255, 255), (255, 255, 255), (255, 255, 255), (255, 255, 255)]
PAGE = (237, 234, 242)
PLATE = (255, 255, 255)
RING_EMPTY = (255, 255, 255)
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
    for seat in range(4):
        q = (idx - STARTS[seat]) % RING
        if q in OWN_Q:
            return seat
    return -1


def base_slots(seat):
    r0, c0 = BASES[seat]
    return [(r0 + 1, c0 + 1), (r0 + 1, c0 + 4), (r0 + 4, c0 + 1), (r0 + 4, c0 + 4)]


def draw(path):
    img = Image.new("RGB", (W, W), PAGE)
    d = ImageDraw.Draw(img)

    # 底板
    d.rounded_rectangle([OX, OY, OX + CELLF * SIZE, OY + CELLF * SIZE],
                        radius=CELLF * 0.45, fill=PLATE, outline=(34, 34, 34), width=2)

    # 基地：饱和纯色方块 + 内圈浅色 + 四个白色圆位
    for k, (r0, c0) in enumerate(BASES):
        x0, y0 = OX + c0 * CELLF, OY + r0 * CELLF
        x1, y1 = x0 + 6 * CELLF, y0 + 6 * CELLF
        d.rounded_rectangle([x0 + CELLF * 0.06, y0 + CELLF * 0.06,
                             x1 - CELLF * 0.06, y1 - CELLF * 0.06],
                            radius=CELLF * 0.30, fill=SEAT[k])
        d.rounded_rectangle([x0 + CELLF * 0.46, y0 + CELLF * 0.46,
                             x1 - CELLF * 0.46, y1 - CELLF * 0.46],
                            radius=CELLF * 0.24, fill=mix(SEAT[k], PLATE, 0.30))
        for sr, sc in base_slots(k):
            x, y = center(sr, sc)
            r = CELLF * 0.50
            d.ellipse([x - r, y - r, x + r, y + r], fill=PLATE,
                      outline=mix(SEAT[k], (0, 0, 0), 0.30), width=2)

    # 环形：32 白底 + 20 彩格
    for i, (r, c) in enumerate(PATH):
        seat = cell_color(i)
        d.rectangle(box(r, c), fill=RING_EMPTY if seat < 0 else RING_C[seat],
                    outline=RING_LINE, width=1)
        if seat >= 0:
            x, y = center(r, c)
            rr = CELLF * 0.17
            d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=RING_DOT[seat])

    # 起点：自家色粗边框
    for k in range(4):
        r, c = PATH[STARTS[k]]
        d.rectangle(box(r, c), outline=SEAT[k], width=max(2, int(CELLF * 0.12)))

    # 飞行虚线
    for k in range(4):
        a = PATH[(STARTS[k] + FLY_FROM) % RING]
        b = PATH[(STARTS[k] + FLY_TO) % RING]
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
            d.rectangle(box(r, c), fill=RING_C[k], outline=RING_LINE, width=1)
            x, y = center(r, c)
            rr = CELLF * 0.17
            d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=RING_DOT[k])

    # 中心四色三角：上蓝 右红 下绿 左黄
    x0, y0 = OX + 6 * CELLF, OY + 6 * CELLF
    x1, y1 = x0 + 3 * CELLF, y0 + 3 * CELLF
    mx, my = (x0 + x1) / 2, (y0 + y1) / 2
    for pts, k in [([(x0, y0), (x1, y0)], 2), ([(x1, y0), (x1, y1)], 0),
                   ([(x1, y1), (x0, y1)], 3), ([(x0, y1), (x0, y0)], 1)]:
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
        """格内主色：避开中心白圆点(0.17)和飞行虚线，取 4 个偏心象限里最饱和的。

        只看正中心是错的 —— 中心画了白圆点，虚线也横穿格子，
        直接采样会读到 (255,255,255) 或虚线的混色，误判成「没上色」。
        """
        best = None
        for dx, dy in ((0.28, 0.28), (0.72, 0.28), (0.28, 0.72), (0.72, 0.72)):
            c2 = at(r, c, dx, dy)
            if best is None or sat(c2) > sat(best):
                best = c2
        return best

    ok = True

    # 1) 基地必须是**饱和色块**（这是「棋盘被挤成十字」那个 bug 的回归门）
    #    采样点要落在**外圈实色环**上：内圈故意画成浅色，中心还有白圆位。
    for k, (r0, c0) in enumerate(BASES):
        # 外圈实色带是多点的，取最大饱和（避开圆角抗锯齿与内圈浅色）
        best = max(
            (at(r0 + dy, c0 + dx) for dy in (0.14, 0.20, 5.80, 5.86)
             for dx in (2.6, 3.0, 3.4)),
            key=sat,
        )
        # 真正的回归门是「**不能近白**」：0.2.43 那个 bug 是 (237,199,195)，sat 只有 42。
        # 只要明显有颜色就算过（抗锯齿会把采样往白里拉，不能拿源色卡死）。
        good = sat(best) > 60
        ok &= good
        print(f"  基地{k} 外圈={best} sat={sat(best)}（>60 即非近白）{'OK' if good else 'FAIL'}")

    # 2) 跑道 20 彩 32 白
    colored = 0
    for i, (r, c) in enumerate(PATH):
        seat = cell_color(i)
        sample = dominant(r, c)
        if seat >= 0:
            colored += 1
            good = sat(sample) > 80
            if not good:
                print(f"  ⚠ 环格 {i} 应着色但采样 {sample} 不够饱和")
            ok &= good
        else:
            good = sat(sample) < 30
            if not good:
                print(f"  ⚠ 环格 {i} 应为白底但采样 {sample}")
            ok &= good
    print(f"  环上着色格 = {colored}（必须 20）")
    assert colored == 20

    # 3) 归家道整条同色
    for k in range(4):
        cols = [sat(dominant(r, c)) for (r, c) in HOMES[k]]
        good = all(s > 80 for s in cols)
        ok &= good
        print(f"  归家道{k} 饱和度 {cols} {'OK' if good else 'FAIL'}")

    # 4) 中心四三角
    center_cols = {
        '上': at(6, 7, 0.5, 0.15), '右': at(7, 8, 0.85, 0.5),
        '下': at(8, 7, 0.5, 0.85), '左': at(7, 6, 0.15, 0.5),
    }
    for name, c in center_cols.items():
        good = sat(c) > 60
        ok &= good
        print(f"  中心{name}三角 采样={c} sat={sat(c)} {'OK' if good else 'FAIL'}")

    # 5) 页面留白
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
