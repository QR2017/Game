#!/usr/bin/env python3
"""
蜘蛛纸牌可解种子搜索（后台跑，增量写结果）。

对每个花色档位，从 seed=1 往上扫，用 DFS 求解器判定这手牌能不能赢。
**只把真的赢过的种子写进结果** —— 打进包体后每局从这张表里取，
保证玩家拿到的每一手牌都解得开。

用法：
    python3 tools/spider_seed_search.py            # 扫 2 花色和 4 花色
    python3 tools/spider_seed_search.py 4 20       # 只扫 4 花色，凑 20 个
结果写 .openclaw/tmp/spider_seeds.json（增量，可随时中断）。
"""
import json
import os
import random
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import spider_seeds as S

OUT = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    ".openclaw/tmp/spider_seeds.json",
)


def _load():
    try:
        with open(OUT, encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {"1": [], "2": [], "4": []}


def _save(d):
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(d, f, indent=1)


def dfs_win(seed, suits, budget=300_000, restarts=4):
    """
    DFS + 启发式排序 + 随机重启。

    playout（eps-greedy）在同难度上实测远不如 DFS：
    蜘蛛纸牌的搜索树又深又窄，「能赢的路」常要求中途走几步看似不划算的棋，
    贪心走出去就回不来了。
    """
    for attempt in range(restarts):
        rng = random.Random(seed * 104729 + attempt)
        base = S.initial_state(seed, suits)
        S.harvest(base)
        budget_box = [budget]
        seen = set()

        def dfs(st, depth):
            if st.done == 8:
                return True
            budget_box[0] -= 1
            if budget_box[0] <= 0 or depth > 400:
                return False
            k = st.key()
            if k in seen:
                return False
            seen.add(k)

            mv = []
            for src in range(10):
                up = st.up(src)
                if not up:
                    continue
                maxn = S.movable_len(st, src)
                for count in range(1, maxn + 1):
                    seg = up[-count:]
                    head = seg[0]
                    for dst in range(10):
                        if dst == src or not S.can_move(st, src, count, dst):
                            continue
                        if not st.cols[dst] and count == len(st.cols[src]):
                            continue
                        sc = 0.0
                        # 翻开暗牌：蜘蛛纸牌里最有价值的进展
                        if count == len(up) and st.face_down[src] > 0:
                            sc += 8.0
                        # 同花接同花
                        if st.cols[dst] and st.cols[dst][-1][0] == head[0]:
                            sc += 3.0
                        # 搬走后整列清空
                        if count == len(st.cols[src]):
                            sc += 2.5
                        if not st.cols[dst]:
                            sc += 1.0
                        if count == maxn:
                            sc += 1.0
                        sc += rng.random() * 0.9
                        mv.append((sc, src, count, dst))

            mv.sort(key=lambda x: -x[0])
            for _, src, count, dst in mv:
                nx = st.copy()
                S.do_move(nx, src, count, dst)
                S.harvest(nx)
                if dfs(nx, depth + 1):
                    return True

            # 发牌是最后手段
            if st.stock:
                nx = st.copy()
                if S.deal(nx):
                    S.harvest(nx)
                    if dfs(nx, depth + 1):
                        return True
            return False

        if dfs(base.copy(), 0):
            return True
    return False


def search(suits, want, budget, restarts, start=1):
    d = _load()
    key = str(suits)
    got = list(d.get(key, []))
    seed = start
    t0 = time.time()
    while len(got) < want:
        if seed in got:
            seed += 1
            continue
        ok = dfs_win(seed, suits, budget, restarts)
        mark = "WIN " if ok else "    "
        print(
            f"[{suits}s] seed={seed} {mark}have={len(got)}/{want} "
            f"elapsed={time.time()-t0:.0f}s",
            flush=True,
        )
        if ok:
            got.append(seed)
            d[key] = got
            _save(d)
        seed += 1
    print(f"[{suits}s] done: {got}", flush=True)
    return got


if __name__ == "__main__":
    if len(sys.argv) > 1:
        suits = int(sys.argv[1])
        want = int(sys.argv[2]) if len(sys.argv) > 2 else 20
        search(suits, want, 400_000, 5)
    else:
        search(2, 24, 400_000, 5)
        search(4, 20, 600_000, 6)
