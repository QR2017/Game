#!/usr/bin/env python3
"""
数桥题目**独立复核**器。

和 bridges_gen.py 里的求解器**不共用任何剪枝逻辑**：
这里只用最基本的「和不能超过数字」剪枝，完全不使用 gen 里那个
`reachable()` 前瞻启发式。

为什么必须另写一份：
  gen 里 22 道题 0.1 秒就出来了。如果 `reachable()` 有 bug（比如过于乐观地
  判定"还补得上"），它会把多解题误判成唯一解 —— 而用它自己验证是查不出来的。
  唯一的办法是换一套只依赖规则本身的实现重算一遍。

用法：
    python3 tools/bridges_verify.py
"""

import re
import sys

NODE_LIMIT = 5_000_000


class P:
    def __init__(self, rows, cols, islands):
        self.rows, self.cols = rows, cols
        self.islands = islands
        self.n = len(islands)
        self.cands = self._cands()

    def _clear(self, i, j):
        ar, ac, _ = self.islands[i]
        br, bc, _ = self.islands[j]
        if ar == br:
            lo, hi = min(ac, bc), max(ac, bc)
            if lo == hi:
                return False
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

    def _cands(self):
        out = []
        for i in range(self.n):
            for j in range(i + 1, self.n):
                if self._clear(i, j):
                    out.append((i, j))
        return out


def count_solutions(p, limit=2):
    """**只用基本约束**枚举解的数量。没有任何前瞻剪枝。"""
    n = p.n
    need = [x[2] for x in p.islands]
    used = [0] * n
    counts = [[0] * n for _ in range(n)]
    cands = p.cands
    found = 0
    nodes = 0

    def connected():
        seen = [False] * n
        seen[0] = True
        stack = [0]
        got = 1
        while stack:
            cur = stack.pop()
            for nxt in range(n):
                if nxt == cur or seen[nxt]:
                    continue
                if counts[min(cur, nxt)][max(cur, nxt)] > 0:
                    seen[nxt] = True
                    got += 1
                    stack.append(nxt)
        return got == n

    def dfs(k):
        nonlocal found, nodes
        if found >= limit:
            return
        nodes += 1
        if nodes > NODE_LIMIT:
            return
        if k == len(cands):
            if all(used[i] == need[i] for i in range(n)) and connected():
                found += 1
            return

        i, j = cands[k]
        lo, hi = min(i, j), max(i, j)

        # 唯一剪枝：两端加起来不能超过自己的数字
        remaining_after = len(cands) - k - 1
        for cnt in (0, 1, 2):
            ui = used[i] + cnt
            uj = used[j] + cnt
            if ui > need[i] or uj > need[j]:
                continue
            # 连"全给这个岛"都补不上 → 剪（这条也是纯算术，不含前瞻顺序假设）
            if ui + 2 * remaining_after < need[i]:
                continue
            if uj + 2 * remaining_after < need[j]:
                continue

            counts[lo][hi] = cnt
            used[i] += cnt
            used[j] += cnt
            dfs(k + 1)
            used[i] -= cnt
            used[j] -= cnt
            counts[lo][hi] = 0
            if found >= limit:
                return

    if n == 0:
        return 0
    dfs(0)
    if nodes > NODE_LIMIT:
        return -1
    return found


ISL_RE = re.compile(r"Bridges\.Puzzle\.Island\((\d+),\s*(\d+),\s*(\d+)\)")


def parse(path):
    """从生成的 Kotlin 文件里抠出全部题目。"""
    src = open(path, encoding="utf-8").read()
    puzzles = []
    # 按 "Bridges.Puzzle(" 切块，每块里找行列和岛屿
    for block in src.split("Bridges.Puzzle(")[1:]:
        head = re.match(r"\s*(\d+),\s*(\d+),", block)
        if not head:
            continue
        rows, cols = int(head.group(1)), int(head.group(2))
        isls = [(int(a), int(b), int(c)) for a, b, c in ISL_RE.findall(block)]
        if not isls:
            continue
        puzzles.append(P(rows, cols, isls))
    return puzzles


def main():
    path = "app/src/main/java/com/qr2017/game/bridges/BridgesPuzzles.kt"
    puzzles = parse(path)
    print("解析到 %d 道题" % len(puzzles))
    if not puzzles:
        print("❌ 一道都没解析出来，正则和生成格式对不上")
        return 1

    bad = 0
    for idx, p in enumerate(puzzles):
        total = sum(x[2] for x in p.islands)
        nsol = count_solutions(p, 2)
        flag = "✅" if nsol == 1 else "❌"
        if nsol != 1:
            bad += 1
        print("%s 第 %2d 题 %d×%d %2d 岛 候选桥 %2d 数字和 %3d 解数 %s"
              % (flag, idx + 1, p.rows, p.cols, p.n, len(p.cands), total,
                 "超预算" if nsol < 0 else nsol))

    print()
    if bad == 0:
        print("✅ 全部 %d 道题都恰好一个解（独立求解器复核）" % len(puzzles))
        return 0
    print("❌ 有 %d 道题不是唯一解" % bad)
    return 1


if __name__ == "__main__":
    sys.exit(main())
