#!/usr/bin/env python3
"""飞行棋（中国式）几何与规则独立复核。

跟西式 Ludo 的区别（这版重做的全部理由）：

1. **跑道四色循环**：52 格按 红黄蓝绿 循环着色，四家起点正好各占一种颜色，
   所以「自己颜色格」= 进度 q ≡ 0 (mod 4)。
2. **跳跃**：停在自己颜色格上自动前进 4 格（到下一个同色格）。
3. **飞行**：停在自己颜色的**飞机格**（进度 16）上，沿虚线直飞 12 格到进度 28，
   落点仍是自己颜色，于是再跳 4 格 → 32。
4. **没有路障**：同色可叠子，异色落上去就撞回基地。
5. **没有安全格**。

几何部分（52 环 + 4×5 终点道 + 4×6×6 基地 + 3×3 中心 = 225）与上一版相同，
这部分上一版已经验证过是对的。

只依赖标准库。Kotlin 里的常量一旦改动，这里必须同步改。
"""
import random

SIZE = 15
RING = 52
HOME_LEN = 5
START_RING = 50
WIN = START_RING + HOME_LEN   # 55
STARTS = [0, 13, 26, 39]

JUMP = 4
PLANE_FROM = 16
PLANE_TO = 28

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


def rot90(p):
    r, c = p
    return (c, 14 - r)


def in_box(p, box):
    r0, c0, r1, c1 = box
    return r0 <= p[0] <= r1 and c0 <= p[1] <= c1


def check_geometry():
    assert len(PATH) == RING and len(set(PATH)) == RING
    diag = 0
    for i in range(RING):
        a, b = PATH[i], PATH[(i + 1) % RING]
        d = abs(a[0] - b[0]) + abs(a[1] - b[1])
        if d == 2:
            diag += 1
            assert i % 13 == 4, f"第 {i} 格意外对角"
        else:
            assert d == 1, f"第 {i} 格不相邻"
    assert diag == 4

    for p in PATH:
        assert not in_box(p, CENTER)
        for b in BASES:
            assert not in_box(p, b)

    for k in range(4):
        for i in range(RING):
            p = PATH[(i + 13 * k) % RING]
            q = PATH[i]
            for _ in range(k):
                q = rot90(q)
            assert p == q, f"玩家 {k} 第 {i} 格不对称"

    seen = set(PATH)
    for k in range(4):
        h = HOME[k]
        assert len(h) == HOME_LEN
        for p in h:
            assert p not in seen, f"终点道 {p} 重叠"
            seen.add(p)
            assert not in_box(p, CENTER)
            for b in BASES:
                assert not in_box(p, b)
        for i in range(1, HOME_LEN):
            a, b = h[i - 1], h[i]
            assert abs(a[0] - b[0]) + abs(a[1] - b[1]) == 1
        entry = PATH[(STARTS[k] + START_RING) % RING]
        assert abs(entry[0] - h[0][0]) + abs(entry[1] - h[0][1]) == 1
        for i in range(HOME_LEN):
            q = HOME[0][i]
            for _ in range(k):
                q = rot90(q)
            assert q == h[i], f"玩家 {k} 终点道不对称"

    # 面积
    cells = set()
    for b in BASES:
        for r in range(b[0], b[2] + 1):
            for c in range(b[1], b[3] + 1):
                cells.add((r, c))
    assert len(cells) == 144
    add = set(PATH) | {p for h in HOME for p in h}
    assert not (cells & add)
    cells |= add
    for r in range(6, 9):
        for c in range(6, 9):
            cells.add((r, c))
    assert len(cells) == 225
    return True


def check_colors():
    """四色循环：起点颜色必须等于玩家号，且「自己颜色格」= q ≡ 0 mod 4。"""
    for k in range(4):
        assert STARTS[k] % 4 == k, f"玩家 {k} 起点颜色不对"
    # 每个玩家有 13 个自己颜色格（52/4）
    for k in range(4):
        own = [q for q in range(51) if q % 4 == 0]
        assert len(own) == 13, own
    # 飞机格与落点都是自己颜色
    assert PLANE_FROM % 4 == 0 and PLANE_TO % 4 == 0
    assert PLANE_TO - PLANE_FROM == 12
    # 飞完再跳 4 之后仍是自己颜色
    assert (PLANE_TO + JUMP) % 4 == 0
    return True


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

    def ring_cell(self, who, q):
        return (STARTS[who] + q) % RING

    def on_ring(self, cell):
        out = []
        for pl in range(4):
            for i in range(TOKENS):
                q = self.p[pl][i]
                if 0 <= q <= START_RING and (STARTS[pl] + q) % RING == cell:
                    out.append((pl, i))
        return out

    def resolve(self, who, q):
        """走到 q 后自动跳跃/飞行。返回 (最终q, 飞了吗, 跳了吗)。

        跳跃只在落点仍是环形段（<= START_RING）时发生：48 是最后一个自己颜色格，
        48+4=52 会跳过终点道第 1 格，宁可这格不跳。
        """
        if q > START_RING or q % 4 != 0:
            return q, False, False
        if q == PLANE_FROM:
            q = PLANE_TO
            if q + JUMP <= START_RING:
                q += JUMP
            return q, True, True
        if q + JUMP <= START_RING:
            return q + JUMP, False, True
        return q, False, False

    def legal(self, who, r):
        """可走的着法。没有「不能落」的格子：撞上对手整叠一起回家。"""
        out = []
        for i in range(TOKENS):
            q = self.p[who][i]
            if q == BASE:
                if r == 6:
                    out.append((i, 0))
                continue
            if q >= WIN:
                continue
            if q + r > WIN:
                continue
            out.append((i, q + r))
        return out

    def apply(self, who, i, r):
        """走一步，返回 (是否撞子, 撞的座位)。

        起飞是「摆到起点」，不触发同色跳跃。
        """
        q0 = self.p[who][i]
        if q0 == BASE:
            landed, final, flew, jumped = 0, 0, False, False
        else:
            landed = q0 + r
            final, flew, jumped = self.resolve(who, landed)
        self.p[who][i] = final
        if final > START_RING:
            return False, -1
        cell = self.ring_cell(who, final)
        foes = [x for x in self.on_ring(cell) if x[0] != who]
        if foes:
            for pl, j in foes:
                self.p[pl][j] = BASE
            return True, foes[0][0]
        return False, -1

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
            self.sixes = 0
            self.turn = (who + 1) % 4
            return False

        i, _ = self.rng.choice(mvs)
        cap, _ = self.apply(who, i, r)
        if self.finished(who):
            self.winner = who
            return True
        extra = (r == 6) or cap or (self.p[who][i] == WIN)
        if not extra:
            self.sixes = 0
            self.turn = (who + 1) % 4
        return False


def invariants(g):
    for pl in range(4):
        for q in g.p[pl]:
            assert q == BASE or 0 <= q <= WIN, q
    # 环形上不允许两家共存（撞子后必须只剩一家）
    for cell in range(RING):
        cols = {x[0] for x in g.on_ring(cell)}
        if len(cols) > 1:
            raise AssertionError(f"格子 {cell} 上多色共存：{g.on_ring(cell)}")


def selfplay(n=2000, seed=20261210):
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


def check_resolve_cases():
    g = Ludo(random.Random(1))
    # 落在普通自己颜色格：跳 4
    assert g.resolve(0, 4) == (8, False, True)
    # 落在飞机格：飞 12 + 跳 4
    assert g.resolve(0, 16) == (32, True, True)
    # 落在非自己颜色：不动
    assert g.resolve(0, 5) == (5, False, False)
    # 落在终点道：不动
    assert g.resolve(0, 52) == (52, False, False)
    # 48 跳 4 → 52 会跳过终点道第 1 格，所以不跳
    assert g.resolve(0, 48) == (48, False, False)
    # 44 跳 4 → 48，仍在环形段内，可以跳
    assert g.resolve(0, 44) == (48, False, True)
    # 52 已进终点道，不跳
    assert g.resolve(0, 52) == (52, False, False)
    print("跳跃/飞行用例通过：4→8、16→32、44→48、非同色不动")


if __name__ == "__main__":
    check_geometry()
    check_colors()
    check_resolve_cases()
    print("几何通过：52 环 + 4×5 终点道 + 4×36 基地 + 3×3 中心 = 225 格")
    print("四色循环：四家起点颜色 = 玩家号；飞机 16 → 28 → 跳 32")
    selfplay()
