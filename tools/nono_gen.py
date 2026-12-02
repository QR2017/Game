#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""数织（Nonogram）题目生成器 —— 离线跑，产出 Kotlin 静态数据。

## 为什么必须离线生成

数织的谜题**不是随便编一组数字就能玩**的：clue 必须恰好对应唯一解，
否则玩家按逻辑推到一半会发现「两种画法都满足」，那谜题就废了。
判断唯一解是个搜索问题（NP 难度），手机上不能玩一次算一次。

所以跟数独、星之战一样：题目在这里生成好、这里验唯一解，
Kotlin 侧只读静态数据。

## 生成流程

1. 随机撒一个 0/1 网格（涂黑比例 40%~62%）；
2. 从网格算出每行每列的连续块长度，这就是 clue；
3. 用「行列候选集 + 传播 + 回溯」数解，**必须恰好 1 个解**才收；
4. 再过滤掉「太碎」（某行超过 5 块）和「太满/太空」的题。

跑法：`python3 tools/nono_gen.py > app/src/main/java/com/qr2017/game/nonogram/NonogramPuzzles.kt`
"""
import random
import sys

# ---------------------------------------------------------------- 求解器


def line_candidates(n, clue):
    """长度 n 的一行，满足 clue 的所有位掩码（bit i = 第 i 格涂黑）。"""
    if not clue:
        return [0]
    out = []
    k = len(clue)

    def rec(i, pos, acc):
        if i == k:
            out.append(acc)
            return
        rest = sum(clue[i:]) + (k - i - 1)
        for s in range(pos, n - rest + 1):
            rec(i + 1, s + clue[i] + 1, acc | (((1 << clue[i]) - 1) << s))

    rec(0, 0, 0)
    return out


def runs_of(bits, n):
    """位掩码 -> 连续块长度列表。"""
    out = []
    i = 0
    while i < n:
        if (bits >> i) & 1:
            j = i
            while j < n and (bits >> j) & 1:
                j += 1
            out.append(j - i)
            i = j
        else:
            i += 1
    return out


class Nono:
    """行列候选集传播 + 最小域回溯，数解到 limit 个为止。"""

    def __init__(self, rows, cols, w, h):
        self.w, self.h = w, h
        self.rc = [line_candidates(w, c) for c in rows]
        self.cc = [line_candidates(h, c) for c in cols]
        # 某一行为空 clue 时 line_candidates 返回 [0]，不会为空；
        # 但 clue 总和超过行长时也会返回空列表 —— 那是坏题，直接标死
        self.dead = any(len(x) == 0 for x in self.rc) or any(
            len(x) == 0 for x in self.cc
        )

    def _propagate(self):
        rc, cc, w, h = self.rc, self.cc, self.w, self.h
        changed = True
        while changed:
            changed = False
            for r in range(h):
                cand = rc[r]
                if not cand:
                    return False
                if len(cand) == 1:
                    m = cand[0]
                    for c in range(w):
                        b = (m >> c) & 1
                        new = [x for x in cc[c] if ((x >> r) & 1) == b]
                        if len(new) != len(cc[c]):
                            if not new:
                                return False
                            cc[c] = new
                            changed = True
                else:
                    orv = 0
                    andv = None
                    for m in cand:
                        orv |= m
                        andv = m if andv is None else (andv & m)
                    for c in range(w):
                        if (orv >> c) & 1 == 0:
                            new = [x for x in cc[c] if ((x >> r) & 1) == 0]
                            if len(new) != len(cc[c]):
                                if not new:
                                    return False
                                cc[c] = new
                                changed = True
                        elif (andv >> c) & 1 == 1:
                            new = [x for x in cc[c] if ((x >> r) & 1) == 1]
                            if len(new) != len(cc[c]):
                                if not new:
                                    return False
                                cc[c] = new
                                changed = True
            for c in range(w):
                cand = cc[c]
                if not cand:
                    return False
                if len(cand) == 1:
                    m = cand[0]
                    for r in range(h):
                        b = (m >> r) & 1
                        new = [x for x in rc[r] if ((x >> c) & 1) == b]
                        if len(new) != len(rc[r]):
                            if not new:
                                return False
                            rc[r] = new
                            changed = True
                else:
                    orv = 0
                    andv = None
                    for m in cand:
                        orv |= m
                        andv = m if andv is None else (andv & m)
                    for r in range(h):
                        if (orv >> r) & 1 == 0:
                            new = [x for x in rc[r] if ((x >> c) & 1) == 0]
                            if len(new) != len(rc[r]):
                                if not new:
                                    return False
                                rc[r] = new
                                changed = True
                        elif (andv >> r) & 1 == 1:
                            new = [x for x in rc[r] if ((x >> c) & 1) == 1]
                            if len(new) != len(rc[r]):
                                if not new:
                                    return False
                                rc[r] = new
                                changed = True
        return True

    def count(self, limit=2):
        self.cn = 0
        self.first = None
        if self.dead:
            return 0, None
        self._search([list(x) for x in self.rc], [list(x) for x in self.cc], limit)
        return self.cn, self.first

    def _search(self, rc, cc, limit):
        if self.cn >= limit:
            return
        saved_r, saved_c = self.rc, self.cc
        self.rc, self.cc = rc, cc
        ok = self._propagate()
        rc, cc = self.rc, self.cc
        if not ok:
            self.rc, self.cc = saved_r, saved_c
            return

        best = None
        bestlen = 10 ** 9
        for r in range(self.h):
            n = len(rc[r])
            if 1 < n < bestlen:
                bestlen = n
                best = ("r", r)
        for c in range(self.w):
            n = len(cc[c])
            if 1 < n < bestlen:
                bestlen = n
                best = ("c", c)

        if best is None:
            self.cn += 1
            if self.first is None:
                self.first = [rc[r][0] for r in range(self.h)]
            self.rc, self.cc = saved_r, saved_c
            return

        kind, idx = best
        cands = rc[idx] if kind == "r" else cc[idx]
        for m in cands:
            nr = [list(x) for x in rc]
            nc = [list(x) for x in cc]
            if kind == "r":
                nr[idx] = [m]
            else:
                nc[idx] = [m]
            self._search(nr, nc, limit)
            if self.cn >= limit:
                break
        self.rc, self.cc = saved_r, saved_c


def brute_force_count(rows, cols, w, h):
    """穷举数解，只给小尺寸做交叉验证（保证求解器本身没写错）。"""
    rc = [line_candidates(w, c) for c in rows]
    n = 0
    total = 1
    for x in rc:
        total *= len(x)
    for i in range(total):
        pick = []
        t = i
        for x in rc:
            pick.append(x[t % len(x)])
            t //= len(x)
        good = True
        for c in range(w):
            bits = 0
            for r in range(h):
                if (pick[r] >> c) & 1:
                    bits |= 1 << r
            if runs_of(bits, h) != cols[c]:
                good = False
                break
        if good:
            n += 1
    return n


# ---------------------------------------------------------------- 出题


def make_grid(w, h, density, rnd):
    return [1 if rnd.random() < density else 0 for _ in range(w * h)]


def clues_of(grid, w, h):
    rows = []
    for r in range(h):
        m = 0
        for c in range(w):
            if grid[r * w + c]:
                m |= 1 << c
        rows.append(runs_of(m, w))
    cols = []
    for c in range(w):
        m = 0
        for r in range(h):
            if grid[r * w + c]:
                m |= 1 << r
        cols.append(runs_of(m, h))
    return rows, cols


def looks_good(rows, cols, w, h):
    """太碎/太空的题不好玩，直接弃。"""
    for line in rows + cols:
        if len(line) > 5:
            return False
    filled = sum(sum(line) for line in rows)
    ratio = filled / float(w * h)
    if ratio < 0.35 or ratio > 0.65:
        return False
    # 不许有「整行全空」多于两行 —— 那种题一眼就看完了
    if sum(1 for line in rows if not line) > 2:
        return False
    if sum(1 for line in cols if not line) > 2:
        return False
    return True


def build(size, count, seed, want_range=(0.42, 0.62), max_tries=8000):
    rnd = random.Random(seed)
    got = []
    tries = 0
    while len(got) < count and tries < max_tries:
        tries += 1
        dens = rnd.uniform(*want_range)
        grid = make_grid(size, size, dens, rnd)
        rows, cols = clues_of(grid, size, size)
        if not looks_good(rows, cols, size, size):
            continue
        n, _ = Nono(rows, cols, size, size).count(2)
        if n != 1:
            continue
        got.append((rows, cols, grid))
    return got, tries


def kt_list(lines):
    """[[3], [1,1]] -> "listOf(listOf(3), listOf(1, 1))" """
    parts = []
    for line in lines:
        if not line:
            parts.append("listOf()")
        else:
            parts.append("listOf(" + ", ".join(str(x) for x in line) + ")")
    return "listOf(" + ", ".join(parts) + ")"


def emit(size, puzzles, out):
    name = {5: "SMALL", 10: "MEDIUM", 15: "LARGE"}[size]
    out.write("    /** %d×%d，%d 题，全部经离线求解器验证唯一解。 */\n" % (size, size, len(puzzles)))
    out.write("    val %s: List<Puzzle> = listOf(\n" % name)
    for i, (rows, cols, grid) in enumerate(puzzles):
        # 答案压缩成 "010110..." 一串：提示功能要用，但不该占几百行源码
        bits = "".join("1" if v else "0" for v in grid)
        out.write("        Puzzle(\n")
        out.write("            rows = %s,\n" % kt_list(rows))
        out.write("            cols = %s,\n" % kt_list(cols))
        out.write('            solution = "%s"\n' % bits)
        out.write("        )%s\n" % ("," if i < len(puzzles) - 1 else ""))
    out.write("    )\n\n")


def main():
    # 先自检求解器：5×5 随机 30 题，与穷举对拍
    rnd = random.Random(99)
    bad = 0
    for _ in range(30):
        grid = make_grid(5, 5, rnd.uniform(0.4, 0.6), rnd)
        rows, cols = clues_of(grid, 5, 5)
        a, _ = Nono(rows, cols, 5, 5).count(3)
        b = brute_force_count(rows, cols, 5, 5)
        if min(a, 3) != min(b, 3):
            bad += 1
    if bad:
        print("求解器与穷举不一致 %d 次，中止" % bad, file=sys.stderr)
        sys.exit(1)
    print("求解器自检通过（30 题与穷举对拍）", file=sys.stderr)

    plan = [(5, 12, 2026), (10, 12, 3031), (15, 10, 4042)]
    out = sys.stdout
    out.write("package com.qr2017.game.nonogram\n\n")
    out.write("/**\n")
    out.write(" * 数织题目。**本文件由 tools/nono_gen.py 生成，不要手改。**\n")
    out.write(" *\n")
    out.write(" * 每道题都经过离线求解器验证「恰好一个解」——\n")
    out.write(" * 数织一旦有多解，玩家按逻辑推到一半会发现两条路都通，题目就废了。\n")
    out.write(" */\n")
    out.write("object NonogramPuzzles {\n\n")
    for size, count, seed in plan:
        got, tries = build(size, count, seed)
        print("%d×%d: 出题 %d 道（试了 %d 次）" % (size, size, len(got), tries), file=sys.stderr)
        if len(got) < count:
            print("题目数量不足，中止", file=sys.stderr)
            sys.exit(1)
        emit(size, got, out)
    out.write("    val BY_SIZE: Map<Int, List<Puzzle>> = mapOf(\n")
    out.write("        5 to SMALL,\n")
    out.write("        10 to MEDIUM,\n")
    out.write("        15 to LARGE\n")
    out.write("    )\n")
    out.write("}\n")


if __name__ == "__main__":
    main()
