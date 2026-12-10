#!/usr/bin/env python3
"""飞行棋（Ludo）几何与规则独立复核。

两个用途：

1. **棋盘几何**：52 格环形路径的坐标必须「首尾相接、逐格正交相邻、
   不落在基地/中心里」，四家的起点/终点道必须严格 90° 旋转对称，
   并且 4 基地(6×6) + 52 环 + 4×5 终点道 + 中心(3×3) 正好铺满 15×15。
   这类错误眼睛看不出来 —— 画出来像那么回事，走起来会跳格。

2. **规则镜像**：用 Python 逐行复刻 Ludo.kt 的规则层，跑几千局随机对局，
   验证「一定能终局」「同色叠子、异色不共存」「捕获只在环形」等不变量。
   Kotlin 侧在本机跑不了，这里不镜像一遍就等于没验证。

只依赖标准库。Kotlin 里的常量一旦改动，这里必须同步改。
"""
import random

# ---------------- 几何 ----------------

SIZE = 15
RING = 52
HOME_LEN = 5
START_RING = 50                 # 环形上「起点之后第 50 格」是进终点道前的最后一格
WIN = START_RING + HOME_LEN     # 55：终点道末格
STARTS = [0, 13, 26, 39]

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

HOME = [
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],
]

BASES = [(0, 0, 5, 5), (0, 9, 5, 14), (9, 9, 14, 14), (9, 0, 14, 5)]
CENTER = (6, 6, 8, 8)

SAFE = sorted({(s + k) % RING for s in STARTS for k in (0, 8)})


def rot90(p):
    r, c = p
    return (c, 14 - r)


def in_box(p, box):
    r0, c0, r1, c1 = box
    return r0 <= p[0] <= r1 and c0 <= p[1] <= c1


def check_geometry():
    assert len(PATH) == RING, len(PATH)
    assert len(set(PATH)) == RING, "环形路径有重复格"

    # 四条臂在交界处对角相接 —— 真实飞行棋盘就是长这样，
    # 52 格里正好 4 处是曼哈顿距离 2，其余必须是 1。
    diag = 0
    for i in range(RING):
        a, b = PATH[i], PATH[(i + 1) % RING]
        d = abs(a[0] - b[0]) + abs(a[1] - b[1])
        if d == 2:
            diag += 1
            assert i % 13 == 4, f"第 {i} 格 {a}->{b} 出现意外的对角步"
        else:
            assert d == 1, f"第 {i} 格 {a} 与下一格 {b} 不相邻（曼哈顿距离 {d}）"
    assert diag == 4, f"对角步应恰好 4 处，实际 {diag}"

    for p in PATH:
        assert not in_box(p, CENTER), f"{p} 落在中心"
        for b in BASES:
            assert not in_box(p, b), f"{p} 落在基地 {b}"

    for k in range(4):
        for i in range(RING):
            p = PATH[(i + 13 * k) % RING]
            q = PATH[i]
            for _ in range(k):
                q = rot90(q)
            assert p == q, f"玩家 {k} 的第 {i} 格 {p} 不对称，应为 {q}"

    assert [PATH[s] for s in STARTS] == [(6, 1), (1, 8), (8, 13), (13, 6)]

    seen = set(PATH)
    for k in range(4):
        h = HOME[k]
        assert len(h) == HOME_LEN
        for p in h:
            assert p not in seen, f"玩家 {k} 终点道 {p} 与已有格重叠"
            seen.add(p)
            assert not in_box(p, CENTER), f"玩家 {k} 终点道 {p} 落在中心"
            for b in BASES:
                assert not in_box(p, b), f"玩家 {k} 终点道 {p} 落在基地 {b}"
        for i in range(1, HOME_LEN):
            a, b = h[i - 1], h[i]
            assert abs(a[0] - b[0]) + abs(a[1] - b[1]) == 1, f"玩家 {k} 终点道不连续 {a}->{b}"
        entry = PATH[(STARTS[k] + START_RING) % RING]
        assert abs(entry[0] - h[0][0]) + abs(entry[1] - h[0][1]) == 1, \
            f"玩家 {k} 终点道入口 {h[0]} 不接在 {entry} 上"
        # 四家终点道也要 90° 对称
        for i in range(HOME_LEN):
            q = HOME[0][i]
            for _ in range(k):
                q = rot90(q)
            assert q == h[i], f"玩家 {k} 终点道第 {i} 格 {h[i]} 不对称，应为 {q}"
        # 末格必须贴着中心
        last = h[-1]
        near = min(abs(last[0] - r) + abs(last[1] - c)
                   for r in range(6, 9) for c in range(6, 9))
        assert near == 1, f"玩家 {k} 终点道末格 {last} 不贴中心"

    assert len(SAFE) == 8, SAFE
    homecells = {p for h in HOME for p in h}
    assert not homecells & {PATH[i] for i in SAFE}

    # 面积守恒：基地 + 环 + 终点道 + 中心 正好铺满
    cells = set()
    for b in BASES:
        for r in range(b[0], b[2] + 1):
            for c in range(b[1], b[3] + 1):
                cells.add((r, c))
    assert len(cells) == 144
    add = set(PATH) | homecells
    assert not (cells & add), f"环/终点道与基地重叠：{sorted(cells & add)}"
    cells |= add
    for r in range(CENTER[0], CENTER[2] + 1):
        for c in range(CENTER[1], CENTER[3] + 1):
            assert (r, c) not in cells, f"中心格 {(r, c)} 已被占用"
            cells.add((r, c))
    assert len(cells) == 225, len(cells)
    return True


# ---------------- 规则镜像 ----------------

TOKENS = 4
BASE = -1


class Ludo:
    def __init__(self, rng):
        self.rng = rng
        self.p = [[BASE] * TOKENS for _ in range(4)]
        self.turn = 0
        self.sixes = 0
        self.rolls = 0
        self.winner = -1

    def on_ring(self, cell):
        out = []
        for pl in range(4):
            for i in range(TOKENS):
                q = self.p[pl][i]
                if 0 <= q <= START_RING and (STARTS[pl] + q) % RING == cell:
                    out.append((pl, i))
        return out

    def is_block(self, cell, who):
        foes = [x for x in self.on_ring(cell) if x[0] != who]
        return len(foes) >= 2

    def can_land(self, who, np_):
        if np_ <= START_RING:
            cell = (STARTS[who] + np_) % RING
            return not self.is_block(cell, who)
        return np_ <= WIN

    def blocked_between(self, who, a, b):
        if a > START_RING:
            return False
        for q in range(a + 1, min(b, START_RING + 1)):
            cell = (STARTS[who] + q) % RING
            if self.is_block(cell, who):
                return True
        return False

    def legal(self, who, r):
        out = []
        for i in range(TOKENS):
            q = self.p[who][i]
            if q == BASE:
                if r == 6 and self.can_land(who, 0):
                    out.append((i, 0))
                continue
            if q >= WIN:
                continue
            np_ = q + r
            if np_ > WIN:
                continue
            if self.blocked_between(who, q, np_):
                continue
            if not self.can_land(who, np_):
                continue
            out.append((i, np_))
        return out

    def apply(self, who, i, np_):
        q = self.p[who][i]
        self.p[who][i] = np_
        if np_ > START_RING:
            return False
        cell = (STARTS[who] + np_) % RING
        if cell in SAFE:
            return False
        foes = [x for x in self.on_ring(cell) if x[0] != who]
        if len(foes) != 1:
            return False
        pl, j = foes[0]
        self.p[pl][j] = BASE
        return True

    def finished(self, who):
        return all(q == WIN for q in self.p[who])

    def step(self):
        who = self.turn
        r = self.rng.randint(1, 6)
        self.rolls += 1
        if r == 6:
            self.sixes += 1
            if self.sixes == 3:
                self.sixes = 0
                self.turn = (who + 1) % 4
                return False
        else:
            self.sixes = 0

        mvs = self.legal(who, r)
        if not mvs:
            # 走不动就失去回合，连 6 的计数也要清零（与 Ludo.kt 一致：
            # 不清零的话，下一个玩家掷的 6 会被算进上一个人的连击里）
            self.sixes = 0
            self.turn = (who + 1) % 4
            return False

        i, np_ = self.rng.choice(mvs)
        cap = self.apply(who, i, np_)
        if self.finished(who):
            self.winner = who
            return True

        extra = (r == 6) or cap or (np_ == WIN)
        if not extra:
            self.sixes = 0
            self.turn = (who + 1) % 4
        return False


def invariants(g):
    for pl in range(4):
        for q in g.p[pl]:
            assert q == BASE or 0 <= q <= WIN, q
    for cell in range(RING):
        if cell in SAFE:
            continue
        occ = g.on_ring(cell)
        cols = {x[0] for x in occ}
        if len(cols) > 1:
            assert len(occ) == 1, f"非安全格 {cell} 上多色共存：{occ}"


def selfplay(n=3000, seed=20261210):
    rng = random.Random(seed)
    hist = []
    for _ in range(n):
        g = Ludo(rng)
        k = 0
        while True:
            if g.step():
                break
            invariants(g)
            k += 1
            assert k < 40000, "对局没有终止"
        hist.append(g.rolls)
    hist.sort()
    print(f"随机对局 {n} 局全部终局；掷骰次数 中位 {hist[n // 2]}，"
          f"90% 分位 {hist[int(n * 0.9)]}，最长 {hist[-1]}")


if __name__ == "__main__":
    check_geometry()
    print("几何通过：52 环 + 4×5 终点道 + 4×36 基地 + 3×3 中心 = 225 格")
    print("安全格坐标：", [PATH[i] for i in SAFE])
    assert len(PATH) == 52 and WIN == 55
    selfplay()
