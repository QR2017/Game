#!/usr/bin/env python3
"""
数回（Slitherlink）离线出题器。

## 为什么又得离线出题

数回和数桥同一个病：**多解题是废题**。玩家画到一半发现两条路都能闭合，
这局就没意义了。所以每道题都必须用求解器完整枚举，**恰好 1 个解才收**。

## 出题思路（先造答案，再反推题面）

1. 在点阵上随机造一条**单环**（生成树的对偶 / 随机游走收边）；
2. 环经过的边就是答案；
3. 每格的四条边里有几条在环上 → 这格的数字；
4. 贪心删线索：每删一条就用求解器验一次唯一性，能删就删。
   这样出来的题**自带答案**，且线索尽量少（越好玩）。

## 求解器

标准数回求解：边的三态（未知/在环上/不在环上）+ 约束传播 + 回溯。

传播规则：
- 某格数字已达标 → 其余边全部排除；
- 某格「剩余未知边数 == 还差几条」→ 全部置为在环上；
- 某点已满 2 条在环边 → 其余边排除；
- 某点只剩 1 种凑满 2 条的方式 → 强制。

只做到这一步还不够快（大网格会卡），所以再加**回溯**：挑一条未知边试「在」
和「不在」，两支都试，数到 2 个解就停。

用法：
    python3 tools/slither_gen.py            # 生成并写入 SlitherlinkPuzzles.kt
    python3 tools/slither_gen.py --check    # 只校验现有题（不写文件）
"""

import argparse
import random
import sys

NODE_LIMIT = 2_000_000

# 三档：(宽, 高, 题数)
# 尺寸上限同样被**可验证性**卡住：格子越多，删除后的回溯空间越大。
# 实测 9×9 稳定；再往上偶尔会撞 NODE_LIMIT，撞了就丢题重来。
LEVELS = [
    (5, 5, 10),
    (7, 7, 10),
    (9, 9, 8),
]


class Puzzle:
    def __init__(self, w, h, clues, sol_edges):
        self.w = w
        self.h = h
        # clues[(r,c)] = 0..3，缺省表示无线索
        self.clues = clues
        self.sol = sol_edges  # set of ("h", r, c) / ("v", r, c)


# ---------- 边编号 ----------
# 水平边 h(r,c): 连接点 (r,c)-(r,c+1)，r in 0..h, c in 0..w-1
# 垂直边 v(r,c): 连接点 (r,c)-(r+1,c)，r in 0..h-1, c in 0..w

def h_edges(w, h):
    return [("h", r, c) for r in range(h + 1) for c in range(w)]


def v_edges(w, h):
    return [("v", r, c) for r in range(h) for c in range(w + 1)]


def all_edges(w, h):
    return h_edges(w, h) + v_edges(w, h)


def cell_edges(r, c):
    """格 (r,c) 的四条边，顺序：上 下 左 右。"""
    return [("h", r, c), ("h", r + 1, c), ("v", r, c), ("v", r, c + 1)]


def edge_dots(e):
    """一条边两端的点坐标。"""
    kind, r, c = e
    if kind == "h":
        return (r, c), (r, c + 1)
    return (r, c), (r + 1, c)


def dot_edges(r, c, w, h):
    """点 (r,c) 上接的四条边。"""
    out = []
    if c > 0:
        out.append(("h", r, c - 1))
    if c < w:
        out.append(("h", r, c))
    if r > 0:
        out.append(("v", r - 1, c))
    if r < h:
        out.append(("v", r, c))
    return out


# ---------- 造答案环 ----------

def make_loop(w, h, rng):
    """
    在 (h+1)×(w+1) 点阵上造一条单环。

    做法：随机游走 + 避免自交，直到回到起点。
    比「生成树对偶」好实现，且天然保证单环。

    失败了几次就放弃这次，返回 None（调用方重试）。
    """
    start = (rng.randrange(h), rng.randrange(w))
    path = [start]
    used_edges = set()
    used_dots = {start}
    cur = start

    steps = 0
    max_steps = (w + 1) * (h + 1) * 6

    while steps < max_steps:
        steps += 1
        r, c = cur
        # 四个方向
        cand = []
        if c + 1 <= w:
            cand.append((r, c + 1))
        if c - 1 >= 0:
            cand.append((r, c - 1))
        if r + 1 <= h:
            cand.append((r + 1, c))
        if r - 1 >= 0:
            cand.append((r - 1, c))

        rng.shuffle(cand)
        moved = False
        for nxt in cand:
            if nxt == start and len(path) >= 8:
                # 收环：但必须正好回到起点，且这条边没走过
                e = norm_edge(cur, nxt)
                if e in used_edges:
                    continue
                used_edges.add(e)
                path.append(nxt)
                return build_loop_result(path, used_edges)
            if nxt in used_dots:
                continue
            e = norm_edge(cur, nxt)
            if e in used_edges:
                continue
            # 走过去
            used_edges.add(e)
            used_dots.add(nxt)
            path.append(nxt)
            cur = nxt
            moved = True
            break
        if not moved:
            return None
    return None


def norm_edge(a, b):
    (r1, c1), (r2, c2) = a, b
    if r1 == r2:
        return ("h", r1, min(c1, c2))
    return ("v", min(r1, r2), c1)


def build_loop_result(path, used_edges):
    """
    path 的最后一个点等于起点（已加上收尾边）。
    把走过的边整理成标准边集。
    """
    edges = set()
    for i in range(len(path) - 1):
        edges.add(norm_edge(path[i], path[i + 1]))
    return edges


def clues_from(edges, w, h):
    clues = {}
    for r in range(h):
        for c in range(w):
            n = sum(1 for e in cell_edges(r, c) if e in edges)
            clues[(r, c)] = n
    return clues


# ---------- 求解器 ----------

ON, OFF, UNKNOWN = 1, 0, -1

# _close_loop_rest 的三种结论
NOT_CLOSED, DONE, DEAD = "not_closed", "done", "dead"


class Solver:
    """
    数回求解器，数解的数量（最多数到 limit）。

    状态：每条边 ON / OFF / UNKNOWN。
    传播到不能动为止，再挑一条 UNKNOWN 边两边都试。
    """

    def __init__(self, w, h, clues, limit=NODE_LIMIT):
        self.w = w
        self.h = h
        self.clues = clues
        self.edges = all_edges(w, h)
        self.nodes = 0
        # 预算由调用方给：出题时用紧一点的预算快速 отказа，
        # 最终复验时用大预算。写成参数而不是全局，是为了能调。
        self.limit = limit

    def count(self, limit=2):
        state = {e: UNKNOWN for e in self.edges}
        sols = [0]
        self._dfs(state, sols, limit)
        return sols[0]

    def _dfs(self, state, sols, limit):
        if sols[0] >= limit:
            return
        self.nodes += 1
        if self.nodes > self.limit:
            sols[0] = -1
            return

        st = dict(state)
        if not self._propagate(st):
            return

        forced = self._close_loop_rest(st)
        if forced is DEAD:
            return
        if forced is DONE:
            if self._is_single_loop(st):
                sols[0] += 1
            return

        pick = self._pick_edge(st)
        if pick is None:
            if self._is_single_loop(st):
                sols[0] += 1
            return

        for v in (ON, OFF):
            nxt = dict(st)
            nxt[pick] = v
            self._dfs(nxt, sols, limit)
            if sols[0] >= limit or sols[0] == -1:
                return

    def _pick_edge(self, st):
        """
        挑哪条未知边来试。

        按行号顺序挑（旧做法）会在 9×9 上把搜索量放大一个量级 ——
        开头几条边往往谁都不挨着，试出来的分支几乎全部白跑。
        改成「挑一个还剩未知边最少、且带数字的格子」里的未知边：
        先走约束最紧的地方，传播才能立刻起作用。
        """
        best = None
        best_score = 99
        for (r, c), need in self.clues.items():
            es = cell_edges(r, c)
            unknown = [e for e in es if st[e] == UNKNOWN]
            if not unknown:
                continue
            score = len(unknown)
            if score < best_score:
                best_score = score
                best = unknown[0]
                if score == 1:
                    break
        if best is not None:
            return best
        for e in self.edges:
            if st[e] == UNKNOWN:
                return e
        return None

    def _close_loop_rest(self, st):
        """
        ON 边里已经闭出一个「度数全是 2」的连通块时，剩下的未知边只能全部 OFF。

        返回 [NOT_CLOSED] 表示没闭圈、照常分叉；
        [DONE] 表示已经把所有未知边定成 OFF，调用方直接判这个完整局面；
        [DEAD] 表示这个分支已经不可能成单环解。

        ⚠ 这里**不能**像第一版那样直接当矛盾剪掉。
        那样会把「其余未知边全取 OFF」这个合法解一起剪掉，
        解数偏少 → 多解题被当成唯一解收进来，正是数桥踩过的那个坑。
        正确推导：环已闭合且顶点度数都是 2，任何未知边连上去就度数超限，
        不连则自成另一个环 —— 两种都不是单环解，所以它们只能是 OFF。
        """
        on_edges = [e for e in self.edges if st[e] == ON]
        if not on_edges:
            return NOT_CLOSED
        unknown = [e for e in self.edges if st[e] == UNKNOWN]
        if not unknown:
            return NOT_CLOSED

        deg = {}
        for e in on_edges:
            a, b = edge_dots(e)
            deg[a] = deg.get(a, 0) + 1
            deg[b] = deg.get(b, 0) + 1
        if any(d > 2 for d in deg.values()):
            return DEAD

        adj = {}
        for e in on_edges:
            a, b = edge_dots(e)
            adj.setdefault(a, []).append(b)
            adj.setdefault(b, []).append(a)

        seen = set()
        closed = False
        for start in adj:
            if start in seen:
                continue
            comp = []
            stack = [start]
            seen.add(start)
            while stack:
                cur = stack.pop()
                comp.append(cur)
                for nb in adj.get(cur, []):
                    if nb not in seen:
                        seen.add(nb)
                        stack.append(nb)
            if all(deg[p] == 2 for p in comp):
                closed = True
                break

        if not closed:
            return NOT_CLOSED

        for e in unknown:
            st[e] = OFF
        return DONE

    def _propagate(self, st):
        """返回 False 表示矛盾。"""
        changed = True
        while changed:
            changed = False
            # 规则 1/2：格的数字约束
            for r in range(self.h):
                for c in range(self.w):
                    if (r, c) not in self.clues:
                        continue
                    need = self.clues[(r, c)]
                    es = cell_edges(r, c)
                    on = sum(1 for e in es if st[e] == ON)
                    unknown = [e for e in es if st[e] == UNKNOWN]
                    if on > need:
                        return False
                    if on + len(unknown) < need:
                        return False
                    if on == need:
                        for e in unknown:
                            st[e] = OFF
                            changed = True
                    elif on + len(unknown) == need:
                        for e in unknown:
                            st[e] = ON
                            changed = True
            if not changed:
                # 规则 3/4：点的度数 ≤ 2
                for r in range(self.h + 1):
                    for c in range(self.w + 1):
                        es = dot_edges(r, c, self.w, self.h)
                        on = sum(1 for e in es if st[e] == ON)
                        unknown = [e for e in es if st[e] == UNKNOWN]
                        if on > 2:
                            return False
                        if on == 2:
                            for e in unknown:
                                st[e] = OFF
                                changed = True
                        elif on == 1:
                            # 度数只能是 0 或 2：已经有一条在环上了，就必须凑够两条
                            if not unknown:
                                return False
                            if len(unknown) == 1:
                                st[unknown[0]] = ON
                                changed = True
                        else:
                            # on == 0：度数要么 0 要么 2。只剩一条未知边时凑不出 2，
                            # 所以那条边必然不在环上。
                            # 漏了这条，稀疏局面基本推不动 —— 出题时只能靠回溯硬搜，
                            # 于是被迫保留一大堆线索（7×7 剩 36 条，等于把答案给玩家）。
                            if len(unknown) == 1:
                                st[unknown[0]] = OFF
                                changed = True
        return True

    def _is_single_loop(self, st):
        on_edges = [e for e in self.edges if st[e] == ON]
        if not on_edges:
            return False
        # 每个点度数 0 或 2
        deg = {}
        for e in on_edges:
            a, b = edge_dots(e)
            deg[a] = deg.get(a, 0) + 1
            deg[b] = deg.get(b, 0) + 1
        for d in deg.values():
            if d != 2:
                return False
        # 连通（一个环）
        adj = {}
        for e in on_edges:
            a, b = edge_dots(e)
            adj.setdefault(a, []).append(b)
            adj.setdefault(b, []).append(a)
        start = next(iter(adj))
        seen = {start}
        stack = [start]
        while stack:
            cur = stack.pop()
            for nb in adj.get(cur, []):
                if nb not in seen:
                    seen.add(nb)
                    stack.append(nb)
        return len(seen) == len(adj)


def verify_loop(edges, w, h):
    """答案环自检：单环 + 每个点度数 0/2。"""
    if not edges:
        return False
    deg = {}
    for e in edges:
        a, b = edge_dots(e)
        deg[a] = deg.get(a, 0) + 1
        deg[b] = deg.get(b, 0) + 1
    if any(d != 2 for d in deg.values()):
        return False
    adj = {}
    for e in edges:
        a, b = edge_dots(e)
        adj.setdefault(a, []).append(b)
        adj.setdefault(b, []).append(a)
    start = next(iter(adj))
    seen = {start}
    stack = [start]
    while stack:
        cur = stack.pop()
        for nb in adj.get(cur, []):
            if nb not in seen:
                seen.add(nb)
                stack.append(nb)
    return len(seen) == len(adj)


# ---------- 出题 ----------

def _unique(w, h, clues, node_limit=200_000):
    """
    是否恰好一个解。

    **超预算一律当「不唯一」**（保守）：宁可多留几条线索，
    也不能把一道自己没验完的题收进来。
    这是踩过的坑 —— 数桥第一版拿「超预算」当「唯一」，
    结果 10 道废题混进包里，玩家推到一半发现两条路都通。
    """
    s = Solver(w, h, clues, limit=node_limit)
    n = s.count(2)
    return n == 1


def make_puzzle(w, h, rng, min_clues):
    """
    造一道题：先造环，再**批量**删线索，保持唯一解。

    为什么不逐条删：每次删都要跑一遍完整枚举，而稀疏局面正是最慢的。
    逐条删一道 5×5 要 26 秒；批量删（一次试一批，不唯一就减半）
    只要十几次求解，快一个数量级。
    """
    for _attempt in range(400):
        edges = make_loop(w, h, rng)
        if edges is None:
            continue
        if not verify_loop(edges, w, h):
            continue
        clues = clues_from(edges, w, h)

        # 至少要有两种数字，全 2 太无聊
        if len(set(clues.values())) < 2:
            continue

        cur = dict(clues)
        # 批量：一次试删 batch 条，成则保留、败则减半，直到 batch==0
        batch = max(1, len(cur) // 6)
        while batch >= 1 and len(cur) > min_clues:
            keys = [k for k in cur if cur[k] is not None]
            rng.shuffle(keys)
            trial_keys = keys[:batch]
            if not trial_keys:
                break
            trial = {k: v for k, v in cur.items() if k not in trial_keys}
            if len(trial) >= min_clues and _unique(w, h, trial):
                cur = trial
            else:
                batch //= 2

        if len(cur) > (w * h * 8 // 10):
            continue
        if not _unique(w, h, cur):
            continue
        return Puzzle(w, h, cur, edges)
    return None


def gen_level(w, h, count, seeds):
    rng = random.Random(seeds)
    out = []
    min_clues = max(3, w * h // 5)
    tries = 0
    while len(out) < count and tries < 3000:
        tries += 1
        p = make_puzzle(w, h, rng, min_clues)
        if p is None:
            continue
        # 去重：线索布局完全一样就丢
        sig = (p.w, p.h, tuple(sorted(p.clues.items())))
        if any((q.w, q.h, tuple(sorted(q.clues.items()))) == sig for q in out):
            continue
        out.append(p)
        print(f"  {w}×{h} 第 {len(out)}/{count} 道，线索 {len(p.clues)} 条", file=sys.stderr)
    if len(out) < count:
        raise SystemExit(f"只造出 {len(out)}/{count} 道，放宽参数或加大 tries")
    return out


# ---------- 写 Kotlin ----------

def kotlin_str(p):
    """一道题的 Kotlin 字面量。"""
    clue_parts = []
    for (r, c), v in sorted(p.clues.items()):
        clue_parts.append(f"Slitherlink.Clue({r}, {c}, {v})")
    clues = ", ".join(clue_parts)

    # 答案环也一起写进去。不是给游戏用的（游戏只要题面），
    # 是给测试用的：只有拿真实答案跑一遍 isSolved()，
    # 才能证明「判定逻辑和出题器的解定义一致」——
    # 否则两边各写一套，谁也不知道哪个对。
    def edge_idx(e):
        kind, r, c = e
        if kind == "h":
            return r * p.w + c
        return (p.h + 1) * p.w + r * (p.w + 1) + c

    sol = sorted(edge_idx(e) for e in p.sol)
    sol_str = ", ".join(str(i) for i in sol)
    return (
        f"            Slitherlink.Puzzle(\n"
        f"                {p.w}, {p.h},\n"
        f"                listOf({clues}),\n"
        f"                listOf({sol_str})\n"
        f"            )"
    )


def write_kotlin(levels, path):
    lines = []
    lines.append("package com.qr2017.game.slither")
    lines.append("")
    lines.append("/**")
    lines.append(" * 数回题目。**由 tools/slither_gen.py 生成，不要手改。**")
    lines.append(" *")
    lines.append(" * 每道题都用求解器枚举过，**恰好一个解**才收 —— 数回出多解题，")
    lines.append(" * 玩家画到一半会发现两种连法都能闭合，题目就废了。")
    lines.append(" *")
    lines.append(" * 重新生成：`python3 tools/slither_gen.py`")
    lines.append(" */")
    lines.append("object SlitherlinkPuzzles {")
    lines.append("")
    lines.append("    val levelNames = listOf(" + ", ".join(f'"{w}×{h}"' for w, h, _ in LEVELS) + ")")
    lines.append("")
    lines.append("    /** 三档，每档若干题。每档一份榜。 */")
    lines.append("    val LEVELS: List<List<Slitherlink.Puzzle>> = listOf(")
    for i, puzs in enumerate(levels):
        lines.append(f"        // ---- {LEVELS[i][0]}×{LEVELS[i][1]} ----")
        lines.append("        listOf(")
        lines.append(",\n".join(kotlin_str(p) for p in puzs))
        lines.append("        )" + ("," if i < len(levels) - 1 else ""))
    lines.append("    )")
    lines.append("}")
    open(path, "w", encoding="utf-8").write("\n".join(lines) + "\n")


# ---------- 校验现有题（--check） ----------

def check_existing(path):
    """
    从 Kotlin 源码里把题抠出来重新验一遍。

    这不是重复劳动：手改过、生成器改过、Kotlin 那边改过，
    任何一个环节把题写错，都在这里露出来。
    """
    import re
    src = open(path, encoding="utf-8").read()
    # 不能用正则抠 Puzzle(...)：参数里套着 listOf(Clue(...))，
    # 字符类 `[^)]*` 会在第一个 Clue 的右括号处截断，
    # 结果是「一道题都没解析出来」，而旧版把 0 当成通过打了绿勾。
    # 所以改成括号配对扫描。
    blocks = _puzzle_blocks(src)
    if not blocks:
        print("❌ 一道题都没解析出来（源码格式和生成器对不上？）", file=sys.stderr)
        return 1

    n_ok = 0
    for body in blocks:
        parsed = _parse_puzzle_args(body)
        if parsed is None:
            print(f"❌ 有题目的参数解析不了：{body[:80]}…", file=sys.stderr)
            return 1
        w, h, clues, sol = parsed
        if not clues:
            print(f"❌ {w}×{h} 一道题都没解析出线索", file=sys.stderr)
            return 1

        s = Solver(w, h, clues)
        n = s.count(2)
        if n != 1:
            print(f"❌ {w}×{h} 有 {n} 个解（线索 {len(clues)} 条）", file=sys.stderr)
            return 1

        # 顺便验答案环：给的那组边必须真的是这道题的解。
        # 只验「解唯一」不够 —— 答案环写错（比如生成器改过编号）时，
        # 唯一解还是那一个，但源码里的答案已经不是它了，
        # 测试就会拿错的答案去跑，把「判定写错」和「答案写错」混在一起。
        if sol and not _solve_matches(w, h, clues, sol):
            print(f"❌ {w}×{h} 附带的答案环解不出这道题", file=sys.stderr)
            return 1
        n_ok += 1

    print(f"✅ {n_ok} 道题全部恰好一解，且答案环自洽")
    return 0


def _puzzle_blocks(src):
    """把所有 `Slitherlink.Puzzle(` 后面括号内的内容切出来。"""
    out = []
    key = "Slitherlink.Puzzle("
    i = 0
    while True:
        j = src.find(key, i)
        if j < 0:
            break
        start = j + len(key)
        depth = 1
        k = start
        while k < len(src) and depth > 0:
            if src[k] == "(":
                depth += 1
            elif src[k] == ")":
                depth -= 1
            k += 1
        out.append(src[start:k - 1])
        i = k
    return out


def _parse_puzzle_args(body):
    """把 `w, h, listOf(Clue(...)), listOf(边号)` 拆出来。"""
    import re
    m = re.match(r"\s*(\d+)\s*,\s*(\d+)\s*,\s*listOf\(", body)
    if not m:
        return None
    w, h = int(m.group(1)), int(m.group(2))
    pos = m.end()

    # 第一段 listOf(...) 是线索
    clues_txt, pos = _take_list(body, pos)
    clues = {}
    for cm in re.finditer(r"Clue\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)\s*\)", clues_txt):
        clues[(int(cm.group(1)), int(cm.group(2)))] = int(cm.group(3))

    # 第二段（可选）是答案环
    sol = []
    rest = body[pos:]
    m2 = re.search(r"listOf\(", rest)
    if m2:
        sol_txt, _ = _take_list(rest, m2.end())
        sol = [int(x) for x in re.findall(r"\d+", sol_txt)]
    return w, h, clues, sol


def _take_list(s, pos):
    """从 `pos` 开始（已经越过 `listOf(`）取到配对的右括号。"""
    depth = 1
    k = pos
    while k < len(s) and depth > 0:
        if s[k] == "(":
            depth += 1
        elif s[k] == ")":
            depth -= 1
        k += 1
    return s[pos:k - 1], k


def _solve_matches(w, h, clues, sol_edges):
    """给定边集是不是这道题的合法解（单环 + 线索满足）。"""
    edges = {e for e in all_edges(w, h)}
    chosen = set()
    for i in sol_edges:
        if i < 0 or i >= len(all_edges(w, h)):
            return False
        chosen.add(all_edges(w, h)[i])
    if not verify_loop(chosen, w, h):
        return False
    for (r, c), need in clues.items():
        if sum(1 for e in cell_edges(r, c) if e in chosen) != need:
            return False
    return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--out", default=None)
    args = ap.parse_args()

    import os
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out = args.out or os.path.join(
        root, "app/src/main/java/com/qr2017/game/slither/SlitherlinkPuzzles.kt"
    )

    if args.check:
        raise SystemExit(check_existing(out))

    levels = []
    for idx, (w, h, n) in enumerate(LEVELS):
        print(f"生成 {w}×{h} × {n} 道…", file=sys.stderr)
        levels.append(gen_level(w, h, n, 20261202 + idx))
    write_kotlin(levels, out)
    print(f"已写入 {out}", file=sys.stderr)
    for puzs in levels:
        for p in puzs:
            s = Solver(p.w, p.h, p.clues)
            assert s.count(2) == 1
    print("✅ 全部题目复验恰好一解", file=sys.stderr)


if __name__ == "__main__":
    main()
