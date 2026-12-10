#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""中国式飞行棋：规则镜像 + 几何自检。

这是**参考图逆向**出来的棋盘（用户 2026-12-10 提供实图），不是凭印象画的。
图上的硬事实（全部来自像素采样，不靠猜）：

  * 15×15 等分格，四角 6×6 基地，52 格环形跑道，四臂各 5 格归家道，中心 3×3
  * 52 格跑道里 **只有 20 格着色**（每色 5 格），其余 32 格是白底
  * 四个基地：左上黄 / 右上蓝 / 右下红 / 左下绿
  * 四条归家道整条同色：左黄 / 上蓝 / 右红 / 下绿
  * 四条贯穿虚线（飞行线）：第 6 列、第 8 列、第 6 行、第 8 行

着色规律（一一对上实测，20 格全部命中）：
  每个玩家的自己的颜色格，在自己的进度轴上恒为 q ∈ {0, 11, 12, 40, 41}
  —— 四个玩家**完全同构**，所以规则只有一套。

由此得到三条动作：
  起飞  掷 6 → 放到自己的起点（q=0），不触发跳跃
  跳跃  落在 q ∈ {0,11,40} → 走到下一个自己的颜色格（0→11, 11→12, 40→41）
  飞行  落在 q == 12 → 飞到 q == 40（图上那条贯穿棋盘的虚线）
  **连跳** 11→12→40→41 一条链走完，不会停在飞机上

跑这条路要 ./tools/ludo_check.py，会把「几何 + 着色 + 规则」一次性断言完。
"""

from __future__ import annotations

import random
from collections import Counter

SIZE = 15
RING = 52
HOME_LEN = 5
START_RING = 50          # 每家走 0..50 共 51 格后进归家道（52 格环里有 1 格不经过）
WIN = START_RING + HOME_LEN   # 55
BASE = -1
TOKENS = 4
PLAYERS = 4

# 颜色 id：0 红 / 1 黄 / 2 蓝 / 3 绿
RED, YELLOW, BLUE, GREEN = 0, 1, 2, 3

# 座位 → 基地角落（BASE_ORIGIN 顺序：左上 / 右上 / 右下 / 左下）
SEAT_COLOR = [YELLOW, BLUE, RED, GREEN]

BASE_ORIGIN = [(0, 0), (0, 9), (9, 9), (9, 0)]

# 环形跑道 52 格（行, 列），顺时针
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

# 每个座位在环上的起点索引（= 该臂最外那个中格，紧贴自己的归家道外口）
STARTS = [50, 11, 24, 37]     # 黄 / 蓝 / 红 / 绿

# 归家道：从外往内 5 格
HOMES = [
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],       # 黄：左臂
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],       # 蓝：上臂
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],   # 红：右臂
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],   # 绿：下臂
]

# 自己的颜色格：所有玩家共用同一组进度值
OWN_Q = (0, 11, 12, 40, 41)
FLY_FROM = 12
FLY_TO = 40
JUMP_MAP = {0: 11, 11: 12, 40: 41}     # 落在键上 → 走到值（跳跃，不含飞行）


def ring_index(seat: int, q: int) -> int:
    return (STARTS[seat] + q) % RING


def cell_color(idx: int) -> int:
    """环上第 idx 格属于哪个颜色；-1 表示白底。"""
    for seat in range(PLAYERS):
        if (idx - STARTS[seat]) % RING in OWN_Q:
            return SEAT_COLOR[seat]
    return -1


def is_own_color(seat: int, q: int) -> bool:
    return q in OWN_Q


def resolve_landing(seat: int, landed: int) -> tuple[int, bool, bool]:
    """落在 landed 之后结算。返回 (最终进度, 是否飞行, 是否跳跃)。

    **必须连跳**，不能停在中间：
      11(跳格) → 12(飞机) → 40(落地) → 41(跳格) 是一条链。
    如果跳完停在 12 就收手，玩家会「站在飞机上却不飞」，下一轮走掉 ——
    那就是个陷阱格，实际玩起来像 bug。
    """
    if landed > START_RING:
        return landed, False, False
    cur, flew, jumped = landed, False, False
    for _ in range(8):
        if cur > START_RING or cur not in OWN_Q:
            break
        if cur == FLY_FROM:
            cur = FLY_TO
            flew = True
        elif cur in JUMP_MAP:
            cur = JUMP_MAP[cur]
            jumped = True
        else:
            break
    return cur, flew, jumped


class Game:
    def __init__(self, two_player: bool = False, seed: int | None = None):
        self.two = two_player
        self.seats = [0, 2] if two_player else [0, 1, 2, 3]
        self.rng = random.Random(seed)
        self.progress = [[BASE] * TOKENS for _ in range(PLAYERS)]
        self.turn = self.seats[0]
        self.winner = -1
        self.six_streak = 0

    # ---------- 规则 ----------

    def legal(self, who: int, r: int):
        out = []
        for i in range(TOKENS):
            q = self.progress[who][i]
            if q == BASE:
                if r == 6:
                    out.append((i, 0, 0, False, False))
                continue
            if q >= WIN:
                continue
            landed = q + r
            if landed > WIN:
                continue
            to, flew, jumped = resolve_landing(who, landed)
            if to > WIN:
                continue
            out.append((i, landed, to, flew, jumped))
        return out

    def count_on(self, seat: int, q: int) -> int:
        return sum(1 for t in range(TOKENS) if self.progress[seat][t] == q)

    def play(self, seat: int, tok: int, landed: int, to: int, r: int):
        self.progress[seat][tok] = to
        captured = 0
        if to <= START_RING:
            idx = ring_index(seat, to)
            for o in range(PLAYERS):
                if o == seat:
                    continue
                for i in range(TOKENS):
                    q = self.progress[o][i]
                    if q != BASE and q <= START_RING and ring_index(o, q) == idx:
                        self.progress[o][i] = BASE
                        captured += 1
        if all(p == WIN for p in self.progress[seat]):
            self.winner = seat
            return captured
        extra = (to == WIN) or captured > 0 or r == 6
        if not extra:
            self.six_streak = 0
            self.next_seat()
        return captured

    def next_seat(self):
        i = self.seats.index(self.turn)
        self.turn = self.seats[(i + 1) % len(self.seats)]

    def roll_and_move(self) -> bool:
        """掷一次并走一步。返回是否有人赢。"""
        seat = self.turn
        r = self.rng.randint(1, 6)
        if r == 6:
            self.six_streak += 1
            if self.six_streak >= 3:
                self.six_streak = 0
                self.next_seat()
                return False
        else:
            self.six_streak = 0
        moves = self.legal(seat, r)
        if not moves:
            self.six_streak = 0
            self.next_seat()
            return False
        mv = self.rng.choice(moves)
        self.play(seat, mv[0], mv[1], mv[2], r)
        return self.winner >= 0


# ---------------------------------------------------------------- 自检

def check_geometry():
    assert len(PATH) == RING
    assert len(set(PATH)) == RING, "环上有重复格"

    # 环格 + 基地 + 归家道 + 中心 必须正好铺满 225
    ring = set(PATH)
    base = {(r, c) for r0, c0 in BASE_ORIGIN for r in range(r0, r0 + 6) for c in range(c0, c0 + 6)}
    home = {p for lane in HOMES for p in lane}
    center = {(r, c) for r in range(6, 9) for c in range(6, 9)}
    total = ring | base | home | center
    assert len(ring & base) == 0
    assert len(ring & home) == 0
    assert len(ring & center) == 0
    assert len(base & home) == 0
    assert len(base & center) == 0
    assert len(home & center) == 0
    assert len(total) == 225, f"没铺满：{len(total)}"
    assert len(base) == 144 and len(home) == 20 and len(center) == 9

    # 相邻环格必须正交或对角相邻
    for i in range(RING):
        r0, c0 = PATH[i]
        r1, c1 = PATH[(i + 1) % RING]
        assert max(abs(r1 - r0), abs(c1 - c0)) == 1, f"环在第 {i} 格断了：{(r0, c0)}→{(r1, c1)}"

    # 起点必须紧贴自己归家道的外口（正交相邻，不能是对角）
    for seat in range(PLAYERS):
        r0, c0 = PATH[STARTS[seat]]
        ri, ci = HOMES[seat][0]
        d = abs(ri - r0) + abs(ci - c0)
        assert d == 1, f"座位 {seat} 起点和自己归家道不是正交相邻 (d={d})"

    # 走满一圈后必须正好落在归家道口外侧（正交相邻）
    for seat in range(PLAYERS):
        r0, c0 = PATH[(STARTS[seat] + START_RING) % RING]
        ri, ci = HOMES[seat][0]
        d = abs(ri - r0) + abs(ci - c0)
        assert d == 1, f"座位 {seat} 走完 {START_RING} 步后没接上归家道 (d={d})"

    # 归家道必须从外往内，末格贴住中心
    for seat in range(PLAYERS):
        lane = HOMES[seat]
        for k in range(len(lane) - 1):
            assert max(abs(lane[k + 1][0] - lane[k][0]), abs(lane[k + 1][1] - lane[k][1])) == 1
        r, c = lane[-1]
        assert 6 <= r <= 8 or 6 <= c <= 8
        assert (r in (7,) or c in (7,))


def check_colors():
    """20 格着色，每色 5 格 —— 必须和实测图完全一致。"""
    colored = [(i, cell_color(i)) for i in range(RING) if cell_color(i) >= 0]
    assert len(colored) == 20, f"着色格数 {len(colored)} != 20"
    cnt = Counter(c for _, c in colored)
    assert cnt == {RED: 5, YELLOW: 5, BLUE: 5, GREEN: 5}, cnt

    # 实测序列（按环索引），一字不差
    expect = {
        0: BLUE, 9: YELLOW, 10: YELLOW, 11: BLUE, 12: RED, 13: RED,
        22: BLUE, 23: BLUE, 24: RED, 25: GREEN, 26: GREEN,
        35: RED, 36: RED, 37: GREEN, 38: YELLOW, 39: YELLOW,
        48: GREEN, 49: GREEN, 50: YELLOW, 51: BLUE,
    }
    for i, c in expect.items():
        assert cell_color(i) == c, f"第 {i} 格颜色错了：{cell_color(i)} != {c}"
    for i in range(RING):
        if i not in expect:
            assert cell_color(i) == -1, f"第 {i} 格应该是白底"

    # 起点格必须是自己的颜色
    for seat in range(PLAYERS):
        assert cell_color(STARTS[seat]) == SEAT_COLOR[seat]


def check_rules():
    # 自己的颜色格：四个玩家同构
    for seat in range(PLAYERS):
        own = sorted((STARTS[seat] + q) % RING for q in range(START_RING + 1) if is_own_color(seat, q))
        assert sorted((i for i in range(RING) if cell_color(i) == SEAT_COLOR[seat])) == sorted(own)

    # 飞行两端必须是同色，且几何上是一条贯穿直线
    for seat in range(PLAYERS):
        a = PATH[ring_index(seat, FLY_FROM)]
        b = PATH[ring_index(seat, FLY_TO)]
        assert cell_color(ring_index(seat, FLY_FROM)) == SEAT_COLOR[seat]
        assert cell_color(ring_index(seat, FLY_TO)) == SEAT_COLOR[seat]
        # 两端必须在同一条贯穿线上（同一行或同一列），且跨 12 格以上
        assert a[0] == b[0] or a[1] == b[1], (a, b)
        span = abs(a[1] - b[1]) if a[0] == b[0] else abs(a[0] - b[0])
        assert span >= 12, (a, b, span)
        # 虚线必须穿过中心 3×3（图中四条线都是从棋盘这头贯穿到那头）
        if a[0] == b[0]:
            assert 6 <= a[0] <= 8, f"飞行线第 {a[0]} 行没穿过中心"
        else:
            assert 6 <= a[1] <= 8, f"飞行线第 {a[1]} 列没穿过中心"

    # 跳跃不得把人送进归家道
    for k, v in JUMP_MAP.items():
        assert v <= START_RING

    # 必须正好走到 WIN
    g = Game()
    g.progress[0] = [WIN - 3, WIN - 1, BASE, BASE]
    assert not [m for m in g.legal(0, 6) if m[0] == 0], "超出终点还算合法"
    assert [m for m in g.legal(0, 3) if m[0] == 0], "恰好到终点应合法"


def simulate(n=2000):
    lens, stuck = [], 0
    for s in range(n):
        g = Game(seed=s)
        turns = 0
        while g.winner < 0:
            g.roll_and_move()
            turns += 1
            if turns > 20000:
                stuck += 1
                break
        if g.winner >= 0:
            lens.append(turns)
    lens.sort()
    assert stuck == 0, f"{stuck} 局没终局"
    assert min(lens) > 10
    med = lens[len(lens) // 2]
    p90 = lens[int(len(lens) * 0.9)]
    mx = lens[-1]

    print(f"模拟 {n} 局：最短 {lens[0]} / 中位 {med} / 90% {p90} / 最长 {mx}")
    assert med < 400, f"中位 {med} 回合太长，可能规则卡死"
    return med, p90, mx


def simulate_two(n=300):
    lens = []
    for s in range(n):
        g = Game(two_player=True, seed=s)
        turns = 0
        while g.winner < 0 and turns <= 20000:
            g.roll_and_move()
            turns += 1
        if g.winner >= 0:
            assert g.winner in (0, 2)
            lens.append(turns)
    assert len(lens) == n
    lens.sort()
    print(f"双人模式 {n} 局：中位 {lens[len(lens)//2]} / 最长 {lens[-1]}")


def main():
    check_geometry()
    check_colors()
    check_rules()
    simulate()
    simulate_two()
    print("✅ 飞行棋：几何 225 格、20 格着色、跳跃/飞行边界、2000 局全部终局")


if __name__ == "__main__":
    main()
