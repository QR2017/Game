#!/usr/bin/env python3
"""
蜘蛛纸牌（Spider Solitaire）种子筛选器。

## 为什么需要这个

蜘蛛纸牌每局随机发牌，没有固定题目可以离线验唯一解。
但「发到一手死牌」是真实问题 —— 玩家打半小时发现怎么都赢不了，
那就是 bug 级体验。

所以：用**确定性 LCG 洗牌**（Python 与 Kotlin 必须逐张一致），
对候选种子跑求解器，**只收真的赢过的种子**，打进包体。
每局从种子表里取，保证每一手牌都有解。

## 状态模型（关键）

蜘蛛纸牌的张力全在「**暗牌**」上：
- 每列底部若干张扣着，只有最上面那张翻开；
- 把一列的明牌**全部搬走**，下面那张暗牌才翻过来；
- 所以「翻开暗牌」是最有价值的进展，而发牌是最后手段。

第一版模型把牌全当明牌，启发式当场失效 —— 5 个种子全部判死。
现在 `faceDown` 单独记，`movable_len` 只在明牌段里算。

## 求解器

随机化贪心 playout + 多次重启（eps-greedy）：
蜘蛛纸牌状态空间大，不追求最优解，只要找到一条能赢的路。
"""

import sys
import random
from collections import Counter

# ---------- 确定性洗牌 ----------

def lcg_next(state):
    """和 Kotlin 侧 `SpiderDeck.next()` 必须逐位一致。"""
    state = (state * 1103515245 + 12345) & 0x7FFFFFFF
    return state, state


def shuffled_deck(seed, suits):
    """
    按 seed 造一副 104 张的牌。

    suits=1 → 全黑桃；2 → 黑桃+红桃；4 → 四花色各两副。
    花色编号 0..3，点数 1..13（1=A，13=K）。
    """
    deck = []
    copies = 8 // suits
    for s in range(suits):
        for _ in range(copies):
            for rank in range(1, 14):
                deck.append((s, rank))
    assert len(deck) == 104, len(deck)

    st = seed & 0x7FFFFFFF
    for i in range(len(deck) - 1, 0, -1):
        st, r = lcg_next(st)
        j = r % (i + 1)
        deck[i], deck[j] = deck[j], deck[i]
    return deck


# ---------- 局面 ----------

class State:
    __slots__ = ("cols", "face_down", "stock", "done")

    def __init__(self, cols, face_down, stock, done):
        # cols[i]: 第 i 列，末尾是顶牌
        # face_down[i]: 第 i 列底部有多少张扣着
        self.cols = cols
        self.face_down = face_down
        self.stock = stock
        self.done = done

    def key(self):
        return (
            tuple(tuple(c) for c in self.cols),
            tuple(self.face_down),
            tuple(self.stock),
            self.done,
        )

    def copy(self):
        return State(
            [list(c) for c in self.cols],
            list(self.face_down),
            list(self.stock),
            self.done,
        )

    def up(self, i):
        """第 i 列的明牌段。"""
        return self.cols[i][self.face_down[i]:]


def initial_state(seed, suits):
    deck = shuffled_deck(seed, suits)
    cols = [[] for _ in range(10)]
    idx = 0
    for i in range(10):
        n = 6 if i < 4 else 5
        for _ in range(n):
            cols[i].append(deck[idx])
            idx += 1
    # 每列只翻最上面一张，其余扣着
    face_down = [len(c) - 1 for c in cols]
    stock = deck[idx:]
    return State(cols, face_down, stock, 0)


def is_run(cards):
    """同花且连续递减。"""
    for i in range(len(cards) - 1):
        if cards[i][0] != cards[i + 1][0]:
            return False
        if cards[i][1] != cards[i + 1][1] + 1:
            return False
    return True


def movable_len(st, i):
    """第 i 列末尾最长可整体搬走的同花降序串长度（只在明牌段里算）。"""
    up = st.up(i)
    if not up:
        return 0
    n = 1
    for k in range(len(up) - 2, -1, -1):
        if up[k][0] == up[k + 1][0] and up[k][1] == up[k + 1][1] + 1:
            n += 1
        else:
            break
    return n


def flip_if_needed(st, i):
    """明牌段被搬空后，把下面的暗牌翻开一张。"""
    if len(st.cols[i]) == st.face_down[i] and st.face_down[i] > 0:
        st.face_down[i] -= 1


def harvest(st):
    """把列尾的 K..A 同花整串收走。返回收了几串。"""
    got = 0
    for i in range(10):
        col = st.cols[i]
        if len(col) < 13 or st.face_down[i] > len(col) - 13:
            continue
        tail = col[-13:]
        if is_run(tail) and tail[0][1] == 13 and tail[-1][1] == 1:
            del col[-13:]
            st.done += 1
            flip_if_needed(st, i)
            got += 1
    return got


def can_move(st, src, count, dst):
    col = st.cols[src]
    up = st.up(src)
    if len(up) < count:
        return False
    seg = up[-count:]
    if not is_run(seg):
        return False
    if not st.cols[dst]:
        return True
    return st.cols[dst][-1][1] == seg[0][1] + 1


def do_move(st, src, count, dst):
    seg = st.cols[src][-count:]
    del st.cols[src][-count:]
    st.cols[dst].extend(seg)
    flip_if_needed(st, src)


def deal(st):
    """发一轮 10 张。有空格子时不允许发。"""
    if not st.stock:
        return False
    if any(not c for c in st.cols):
        return False
    for i in range(10):
        st.cols[i].append(st.stock[0])
        st.stock = st.stock[1:]
    return True


# ---------- 求解器 ----------

def _dfs_solve(seed, suits, node_budget=150_000, restarts=6):
    """
    深度优先 + 启发式排序 + 随机重启。

    为什么不用 eps-greedy playout：实测单花色连试 5 个种子、每个 100 次
    重启全部判死。playout 一旦走进死角就整条回不来，而蜘蛛纸牌的搜索树
    又深又窄 —— 「能赢的路」往往要求中途做几步看起来不划算的移动。
    DFS 能退回来，实测 3/3 秒级赢下。
    """
    for attempt in range(restarts):
        rng = random.Random(seed * 7919 + attempt)
        base = initial_state(seed, suits)
        harvest(base)
        nodes = [node_budget]
        seen = set()

        def dfs(st, depth):
            if st.done == 8:
                return True
            nodes[0] -= 1
            if nodes[0] <= 0 or depth > 300:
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
                maxn = movable_len(st, src)
                for count in ({1, maxn} if maxn > 1 else {1}):
                    seg = up[-count:]
                    for dst in range(10):
                        if dst == src or not can_move(st, src, count, dst):
                            continue
                        # 空列搬到空列 = 空转
                        if not st.cols[dst] and count == len(st.cols[src]):
                            continue
                        sc = 0.0
                        # 翻开暗牌：最有价值的进展
                        if count == len(up) and st.face_down[src] > 0:
                            sc += 6.0
                        # 同花接同花
                        if st.cols[dst] and st.cols[dst][-1][0] == seg[0][0]:
                            sc += 2.0
                        if not st.cols[dst]:
                            sc += 0.5
                        sc += rng.random()
                        mv.append((sc, src, count, dst))

            mv.sort(key=lambda x: -x[0])
            for _, src, count, dst in mv:
                nx = st.copy()
                do_move(nx, src, count, dst)
                harvest(nx)
                if dfs(nx, depth + 1):
                    return True

            # 发牌是最后手段
            if st.stock:
                nx = st.copy()
                if deal(nx):
                    harvest(nx)
                    if dfs(nx, depth + 1):
                        return True
            return False

        if dfs(base.copy(), 0):
            return True
    return False


def solve(seed, suits, **_kw):
    return _dfs_solve(seed, suits)


def main():
    suits = int(sys.argv[1]) if len(sys.argv) > 1 else 1
    want = int(sys.argv[2]) if len(sys.argv) > 2 else 10
    start = int(sys.argv[3]) if len(sys.argv) > 3 else 1
    got = []
    tried = 0
    seed = start
    while len(got) < want:
        tried += 1
        ok = solve(seed, suits)
        print(f"  seed {seed}: {'WIN' if ok else 'lost'}", flush=True)
        if ok:
            got.append(seed)
        seed += 1
        if tried > 500:
            raise SystemExit("试了 500 个种子还不够，放宽参数")
    print(f"\nsuits={suits} 试 {tried} 个种子，得到 {len(got)} 个可解种子")
    print("SEEDS =", got)


if __name__ == "__main__":
    main()
