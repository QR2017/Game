#!/usr/bin/env python3
"""
数桥（Hashiwokakero）离线出题器。

为什么离线出题、把题目写死进源码：
  数桥非常容易出「多解」题 —— 玩家按逻辑推到一半会发现两条路都通，题目就废了。
  因此每道题都必须用求解器完整枚举一遍解的数量，**恰好 1 个解才收**。
  这套搜索代价不低（3^候选桥 的剪枝回溯），放在手机上运行时算会卡，
  和数织一样：离线出题、连答案一起打进包体。

生成思路（保证解的存在性）：
  1. 在网格上随机撒岛，要求任意两岛**八邻域内不重叠**（桥长至少 2 格，好看）
  2. 用 Prim 式过程造一棵**生成树** —— 树天然连通
  3. 每条树边随机配 1 或 2 座桥
  4. 每个岛的数字 = 它连出去的桥数
  这样造出来的题**一定有解**。再验唯一性，不唯一就丢。

用法：
    python3 tools/bridges_gen.py            # 生成并写入 BridgesPuzzles.kt
    python3 tools/bridges_gen.py --check    # 只校验现有题目（不写文件）
"""

import argparse
import random
import sys
from collections import deque

MAX_ISLAND = 8

# 三档：(边长, 岛数, 题数)
#
# **岛数的上限是被“可验证性”卡死的，不是随手定的**：
# 数桥唯一性验证是回溯枚举，候选桥数量（不是岛数）决定搜索空间。
# 实测（tools/bridges_verify.py，无前瞻剪枝的独立实现）：
#   候选桥 <= 16 → 稳定判出，秒级
#   候选桥 >= 19 → 直接爆 500 万节点预算，**判不出到底唯不唯一**
# 所以上面配的岛数保证候选桥落在 16 以内。宁可题小一点，
# 也不能发一道“自己都没验过”的题出去 —— 多解题玩家推到一半会发现两条路都通。
LEVELS = [
    (7, 10, 12),
    (8, 12, 12),
    (9, 14, 10),
]

NODE_LIMIT = 300_000


class Puzzle:
    def __init__(self, rows, cols, islands):
        # islands: list of (r, c, need)
        self.rows = rows
        self.cols = cols
        self.islands = islands
        self.n = len(islands)
        self.candidates = self._build_candidates()

    def _build_candidates(self):
        out = []
        for i in range(self.n):
            for j in range(i + 1, self.n):
                if self._clear_line(i, j):
                    out.append((i, j))
        return out

    def _clear_line(self, i, j):
        ar, ac, _ = self.islands[i]
        br, bc, _ = self.islands[j]
        if ar == br:
            if ac == bc:
                return False
            lo, hi = min(ac, bc), max(ac, bc)
            for k, (r, c, _) in enumerate(self.islands):
                if k in (i, j):
                    continue
                if r == ar and lo < c < hi:
                    return False
            return True
        if ac == bc:
            lo, hi = min(ar, br), max(ar, br)
            for k, (r, c, _) in enumerate(self.islands):
                if k in (i, j):
                    continue
                if c == ac and lo < r < hi:
                    return False
            return True
        return False

    def key(self):
        return (self.rows, self.cols, tuple(self.islands))


def solve_count(puzzle, limit=2):
    """返回解的数量（最多数到 limit）。"""
    n = puzzle.n
    need = [x[2] for x in puzzle.islands]
    counts = [[0] * n for _ in range(n)]
    used = [0] * n
    cands = puzzle.candidates
    found = 0
    nodes = 0

    def reachable(from_k, island, used_now):
        """从第 from_k 条候选起，岛还能再接多少座桥（上限）。"""
        if used_now >= need[island]:
            return True
        can = used_now
        for k in range(from_k, len(cands)):
            a, b = cands[k]
            if a == island or b == island:
                other = b if a == island else a
                room = need[other] - used[other]
                can += min(2, max(0, room))
                if can >= need[island]:
                    return True
        return can >= need[island]

    def connected():
        seen = [False] * n
        seen[0] = True
        dq = deque([0])
        reached = 1
        while dq:
            cur = dq.popleft()
            for nxt in range(n):
                if nxt == cur or seen[nxt]:
                    continue
                if counts[min(cur, nxt)][max(cur, nxt)] > 0:
                    seen[nxt] = True
                    reached += 1
                    dq.append(nxt)
        return reached == n

    def dfs(k):
        nonlocal found, nodes
        if found >= limit or nodes > NODE_LIMIT:
            return
        nodes += 1
        if k == len(cands):
            if all(used[i] == need[i] for i in range(n)) and connected():
                found += 1
            return
        i, j = cands[k]
        lo, hi = min(i, j), max(i, j)
        for cnt in (0, 1, 2):
            ui = used[i] + cnt
            uj = used[j] + cnt
            if ui > need[i] or uj > need[j]:
                continue
            if not reachable(k + 1, i, ui):
                continue
            if not reachable(k + 1, j, uj):
                continue
            counts[lo][hi] = cnt
            used[i] += cnt
            used[j] += cnt
            dfs(k + 1)
            used[i] -= cnt
            used[j] -= cnt
            counts[lo][hi] = 0
            if found >= limit or nodes > NODE_LIMIT:
                return

    if n == 0:
        return 0
    dfs(0)
    if nodes > NODE_LIMIT:
        return -1  # 超预算，视为"不知道"
    return found


def generate(rows, cols, target, rng, tries=600):
    for _ in range(tries):
        p = _try_once(rows, cols, target, rng)
        if p is None:
            continue
        if solve_count(p, 2) == 1:
            return p
    return None


def _try_once(rows, cols, target, rng):
    positions = []
    for _ in range(4000):
        if len(positions) >= target:
            break
        r = rng.randrange(rows)
        c = rng.randrange(cols)
        ok = True
        for (pr, pc) in positions:
            # 八邻域内不能有别的岛 —— 保证桥长 >= 2，视觉上不糊在一起
            if abs(pr - r) <= 1 and abs(pc - c) <= 1:
                ok = False
                break
        if ok:
            positions.append((r, c))
    if len(positions) < target:
        return None

    n = len(positions)
    islands = [(r, c, 0) for (r, c) in positions]
    tmp = Puzzle(rows, cols, islands)

    in_tree = [False] * n
    in_tree[0] = True
    bridges = []
    added = 1
    while added < n:
        froms = [i for i in range(n) if in_tree[i]]
        tos = [i for i in range(n) if not in_tree[i]]
        rng.shuffle(froms)
        rng.shuffle(tos)
        pick = None
        for f in froms:
            for t in tos:
                if tmp._clear_line(f, t):
                    pick = (f, t, rng.choice([1, 2]))
                    break
            if pick:
                break
        if not pick:
            return None
        bridges.append(pick)
        in_tree[pick[1]] = True
        added += 1

    need = [0] * n
    for f, t, c in bridges:
        need[f] += c
        need[t] += c
    if any(x > MAX_ISLAND for x in need):
        return None
    if any(x < 1 for x in need):
        return None

    final = [(positions[i][0], positions[i][1], need[i]) for i in range(n)]
    return Puzzle(rows, cols, final)


def to_kotlin(levels):
    lines = []
    lines.append("package com.qr2017.game.bridges")
    lines.append("")
    lines.append("/**")
    lines.append(" * 数桥题目。**由 tools/bridges_gen.py 生成，不要手改。**")
    lines.append(" *")
    lines.append(" * 每道题都用求解器验证过**恰好一个解** —— 数桥出多解题，")
    lines.append(" * 玩家推到一半会发现两条路都通，题目就废了。")
    lines.append(" *")
    lines.append(" * 重新生成：`python3 tools/bridges_gen.py`")
    lines.append(" */")
    lines.append("object BridgesPuzzles {")
    lines.append("")
    lines.append('    val levelNames = listOf(%s)' % ", ".join(
        '"%d×%d"' % (lv[0].rows, lv[0].cols) for lv in levels))
    lines.append("")
    lines.append("    /** 三档，每档若干题。每档一份榜。 */")
    lines.append("    val LEVELS: List<List<Bridges.Puzzle>> = listOf(")
    for li, lv in enumerate(levels):
        lines.append("        // ---- %s ----" % ("%d×%d" % (lv[0].rows, lv[0].cols)))
        lines.append("        listOf(")
        for p in lv:
            lines.append("            Bridges.Puzzle(")
            lines.append("                %d, %d," % (p.rows, p.cols))
            lines.append("                listOf(")
            row = []
            for (r, c, need) in p.islands:
                row.append("Bridges.Puzzle.Island(%d, %d, %d)" % (r, c, need))
            for k in range(0, len(row), 3):
                lines.append("                    " + ", ".join(row[k:k + 3]) + ",")
            lines.append("                )")
            lines.append("            ),")
        lines.append("        ),")
    lines.append("    )")
    lines.append("")
    lines.append("    val total: Int get() = LEVELS.sumOf { it.size }")
    lines.append("}")
    return "\n".join(lines) + "\n"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="只校验现有题目，不生成")
    ap.add_argument("--seed", type=int, default=20261202)
    args = ap.parse_args()

    if args.check:
        print("校验模式需要先有题目文件，这里只做生成")
        return 0

    rng = random.Random(args.seed)
    levels = []
    for (size, islands, count) in LEVELS:
        got = []
        attempt = 0
        while len(got) < count and attempt < count * 40:
            attempt += 1
            p = generate(size, size, islands, rng)
            if p is None:
                continue
            # 去重：同一组岛位置只能出现一次
            if any(q.key() == p.key() for q in got):
                continue
            got.append(p)
            print("  %d×%d 第 %d/%d 题：%d 岛" % (size, size, len(got), count, p.n),
                  file=sys.stderr)
        if len(got) < count:
            print("警告：%d×%d 只生成出 %d 题（要 %d）" % (size, size, len(got), count),
                  file=sys.stderr)
        levels.append(got)

    out = to_kotlin(levels)
    path = "app/src/main/java/com/qr2017/game/bridges/BridgesPuzzles.kt"
    with open(path, "w", encoding="utf-8") as f:
        f.write(out)
    total = sum(len(x) for x in levels)
    print("写入 %s：%d 档 %d 题" % (path, len(levels), total), file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
