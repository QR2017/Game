#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""中国式飞行棋：规则镜像 + 几何自检。

**规则（用户明确，别再改）：**
  * 15×15 等分格，四角 6×6 基地，52 格环形跑道，四臂各 5 格归家道，中心 3×3
  * 跑道是**红黄蓝绿四色循环**：`cellColor(i) = i % 4`，**每格都有色，没有白格**
  * 四角基地：座位 0 黄左上 / 1 蓝右上 / 2 红右下 / 3 绿左下
  * 四条归家道整条同色（左黄 / 上蓝 / 右红 / 下绿）
  * 起点等距 13 格：0/13/26/39（`STARTS[k] % 4 == k`）

**动作：**
  起飞  掷 6 → 放到自己的起点（q=0），不触发跳跃
  跳跃  落在自己颜色格（q % 4 == 0）→ 往前跳 4 格
  飞行  落在飞机格（q == 12）→ 直飞 24 格到 36，再跳 4 格到 40

        跳跃/飞行都**不许扎进终点道**：48 是自己颜色格，但 48+4=52 会跳过
        终点道第 1 格，所以最后那格不跳。

跑 `python3 tools/ludo_check.py`，会把「几何 + 着色 + 规则」一次性断言完。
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

JUMP = 4
PLANE_FROM = 12
PLANE_TO = 36

# 座位序：0 黄 / 1 蓝 / 2 红 / 3 绿（与 Kotlin SEAT 同序）
YELLOW, BLUE, RED, GREEN = 0, 1, 2, 3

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

STARTS = [0, 13, 26, 39]

HOMES = [
    [(7, 1), (7, 2), (7, 3), (7, 4), (7, 5)],           # 0 黄：左臂
    [(1, 7), (2, 7), (3, 7), (4, 7), (5, 7)],           # 1 蓝：上臂
    [(7, 13), (7, 12), (7, 11), (7, 10), (7, 9)],       # 2 红：右臂
    [(13, 7), (12, 7), (11, 7), (10, 7), (9, 7)],       # 3 绿：下臂
]


def ring_index(seat: int, q: int) -> int:
    return (STARTS[seat] + q) % RING


def cell_color(idx: int) -> int:
    """四色循环：每格都有颜色，没有白格。"""
    return idx % 4


def is_own_color(seat: int, q: int) -> bool:
    return q % 4 == 0


def resolve_landing(seat: int, landed: int) -> tuple[int, bool, bool]:
    """落在 landed 之后结算。返回 (最终进度, 是否飞行, 是否跳跃)。"""
    if landed > START_RING:
        return landed, False, False
    if landed == PLANE_FROM:
        t = PLANE_TO
        if t + JUMP <= START_RING:
            t += JUMP
        return t, True, True
    if landed % 4 == 0:
        if landed + JUMP <= START_RING:
            return landed + JUMP, False, True
    return landed, False, False


class Game:
    def __init__(self, two_player: bool = False, seed: int | None = None):
        self.two = two_player
        self.seats = [0, 1] if two_player else [0, 1, 2, 3]
        self.rng = random.Random(seed)
        self.progress = [[BASE] * TOKENS for _ in range(PLAYERS)]
        self.turn = self.seats[0]
        self.winner = -1
        self.six_streak = 0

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

    for i in range(RING):
        r0, c0 = PATH[i]
        r1, c1 = PATH[(i + 1) % RING]
        d = abs(r1 - r0) + abs(c1 - c0)
        assert d in (1, 2), f"环在第 {i} 格断了：{(r0, c0)}→{(r1, c1)}"

    # 起点必须挨着自己基地，且走满 50 步正好接上归家道口
    for seat in range(PLAYERS):
        st = PATH[STARTS[seat]]
        b = BASE_ORIGIN[seat]
        bd = min(abs(st[0] - (b[0] + r)) + abs(st[1] - (b[1] + c))
                 for r in range(6) for c in range(6))
        assert bd == 1, f"座位 {seat} 起点没挨着自己基地 (d={bd})"
        en = PATH[(STARTS[seat] + START_RING) % RING]
        h = HOMES[seat][0]
        d = abs(en[0] - h[0]) + abs(en[1] - h[1])
        assert d == 1, f"座位 {seat} 走满 {START_RING} 步后没接上归家道 (d={d})"

    for seat in range(PLAYERS):
        lane = HOMES[seat]
        for k in range(len(lane) - 1):
            assert max(abs(lane[k + 1][0] - lane[k][0]), abs(lane[k + 1][1] - lane[k][1])) == 1


def check_colors():
    """四色循环：每格都有颜色，四种色各 13 格。"""
    assert all(cell_color(i) in (0, 1, 2, 3) for i in range(RING)), "出现白格"
    cnt = Counter(cell_color(i) for i in range(RING))
    assert cnt == {0: 13, 1: 13, 2: 13, 3: 13}, cnt
    for i in range(RING):
        assert cell_color(i) == i % 4
    for seat in range(PLAYERS):
        assert cell_color(STARTS[seat]) == seat, f"座位 {seat} 起点颜色不对"


def check_rules():
    # 四家同构：自己的颜色格就是进度能被 4 整除的格
    for seat in range(PLAYERS):
        own = sorted((STARTS[seat] + q) % RING for q in range(START_RING + 1) if is_own_color(seat, q))
        colored = sorted(i for i in range(RING) if cell_color(i) == seat)
        assert own == colored, f"座位 {seat} 颜色格与着色不一致"
        assert len(own) == 13

    # 飞机格与落点都必须是自己的颜色
    assert PLANE_FROM % 4 == 0 and PLANE_TO % 4 == 0
    for seat in range(PLAYERS):
        a = ring_index(seat, PLANE_FROM)
        b = ring_index(seat, PLANE_TO)
        assert cell_color(a) == seat and cell_color(b) == seat
        pa, pb = PATH[a], PATH[b]
        assert pa[0] == pb[0] or pa[1] == pb[1], "飞行线必须同列或同行"
        span = abs(pa[1] - pb[1]) if pa[0] == pb[0] else abs(pa[0] - pb[0])
        assert span == 14, f"座位 {seat} 飞行线应跨 14 格，实为 {span}"

    # 跳跃/飞行不许扎进终点道
    assert 48 + JUMP > START_RING, "48 不该再跳"
    assert resolve_landing(0, 48)[0] == 48
    assert resolve_landing(0, 44)[0] == 48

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
            assert g.winner in (0, 1)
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
    print("✅ 飞行棋：四色循环 52 格无白格、225 格几何、跳 4 / 飞 24 边界、2000 局全终局")


if __name__ == "__main__":
    main()
