#!/usr/bin/env python3
"""FreeCell / Klondike 发牌种子搜索。

## 为什么需要它

这两个游戏都是「随机发牌」，没有固定关卡。但随机发牌会发出**死局** ——
玩家打二十分钟发现怎么都赢不了，那是 bug 级体验（蜘蛛纸牌踩过同样的坑）。

所以沿用蜘蛛纸牌的口径：**只发行求解器真赢过的种子**。
本脚本用与 App 完全相同的 LCG 洗牌，逐种子跑求解器，赢了的才输出。

## LCG 必须与 Kotlin 逐位一致

`state = (state * 1103515245 + 12345) & 0x7FFFFFFF`，从末尾做 Fisher-Yates。
用 `random.Random(seed)` 是不行的：CPython 与 JVM 同种子出不同牌。

用法：
    python3 tools/card_seed_search.py freecell --count 8
    python3 tools/card_seed_search.py klondike --count 6
    python3 tools/card_seed_search.py all --count 6
"""
import sys
import time

RANKS = "A23456789TJQK"


def build_deck():
    """与 Kotlin 的 Cards.build() 一致：花色外层、点数内层。

    **牌值 = 花色 * 13 + (点数 - 1)**，所以是 0..51。
    写成 `s*13+r`（r 取 1..13）会得到 52 这种不存在的牌，
    `suit(c)` 变成 4，随后 `found[4]` 直接 IndexError。
    """
    return list(range(52))


def shuffle(seed):
    """与 Kotlin 的 Cards.shuffle() 逐位一致。"""
    d = build_deck()
    st = seed & 0x7FFFFFFF
    for i in range(len(d) - 1, 0, -1):
        st = (st * 1103515245 + 12345) & 0x7FFFFFFF
        j = st % (i + 1)
        d[i], d[j] = d[j], d[i]
    return d


def rank(c):
    return c % 13 + 1


def suit(c):
    return c // 13


def is_red(c):
    return suit(c) in (1, 3)


# ---------------------------------------------------------------- FreeCell

def fc_deal(seed):
    """标准发牌：前 4 列 7 张、后 4 列 6 张。"""
    d = shuffle(seed)
    cols = []
    k = 0
    for i in range(8):
        n = 7 if i < 4 else 6
        cols.append(tuple(d[k:k + n]))
        k += n
    return tuple(cols)


def fc_rank_ok(card, target):
    """牌 card 能不能落在 target 上（空列传 None）。"""
    if target is None:
        return True
    return rank(card) == rank(target) - 1 and is_red(card) != is_red(target)


def fc_max_move(free_cells, empty_cols, target_empty):
    """FreeCell 一次能搬几张： (空格+1) * 2^空列。

    搬到空列时要扣掉目标列自己 —— 否则会高估，产生非法移动。
    """
    e = empty_cols - (1 if target_empty else 0)
    if e < 0:
        e = 0
    return (free_cells + 1) * (2 ** e)


def fc_moves(state):
    cols, cells, found = state
    out = []
    free_cells = sum(1 for x in cells if x < 0)
    empty_cols = sum(1 for c in cols if not c)

    def push(move, ncols, ncells, nfound):
        out.append((move, (ncols, ncells, nfound)))

    # 基础牌堆：某花色下一张。
    def next_of(s):
        n = found[s]
        return None if n >= 13 else s * 13 + n

    # 1) 牌堆顶 → 基础牌堆
    for i in range(8):
        if not cols[i]:
            continue
        c = cols[i][-1]
        if next_of(suit(c)) == c:
            ncols = list(cols)
            ncols[i] = cols[i][:-1]
            nf = list(found)
            nf[suit(c)] += 1
            push(('f', i), tuple(ncols), cells, tuple(nf))

    # 2) 空格 → 基础牌堆
    for k, c in enumerate(cells):
        if c < 0:
            continue
        if next_of(suit(c)) == c:
            nc = list(cells)
            nc[k] = -1
            nf = list(found)
            nf[suit(c)] += 1
            push(('cf', k), cols, tuple(nc), tuple(nf))

    # 3) 空格 → 列
    for k, c in enumerate(cells):
        if c < 0:
            continue
        for j in range(8):
            if fc_rank_ok(c, cols[j][-1] if cols[j] else None):
                nc = list(cells)
                nc[k] = -1
                ncols = list(cols)
                ncols[j] = cols[j] + (c,)
                push(('c', k, j), tuple(ncols), tuple(nc), found)

    # 4) 列顶 → 空格
    for i in range(8):
        if not cols[i]:
            continue
        for k, c in enumerate(cells):
            if c < 0:
                nc = list(cells)
                nc[k] = cols[i][-1]
                ncols = list(cols)
                ncols[i] = cols[i][:-1]
                push(('e', i, k), tuple(ncols), tuple(nc), found)
                break

    # 5) 列 → 列（整段搬）
    for i in range(8):
        col = cols[i]
        if not col:
            continue
        # 末尾最长「降序且异色」段
        run = 1
        while run < len(col):
            a, b = col[-run - 1], col[-run]
            if rank(a) == rank(b) + 1 and is_red(a) != is_red(b):
                run += 1
            else:
                break
        for j in range(8):
            if i == j:
                continue
            target = cols[j][-1] if cols[j] else None
            limit = fc_max_move(free_cells, empty_cols, target is None)
            for take in range(1, min(run, limit) + 1):
                head = col[-take]
                if not fc_rank_ok(head, target):
                    # 段内是降序的，取更短的段头点数更大，更不可能满足；
                    # 但目标为空列时都满足，所以只在非空列时继续试
                    if target is not None:
                        continue
                ncols = list(cols)
                ncols[i] = col[:-take]
                ncols[j] = cols[j] + col[-take:]
                push(('m', i, take, j), tuple(ncols), cells, found)
    return out


def fc_solve(seed, budget=30000, seen_cap=60000):
    """有界最佳优先搜索。

    ## 为什么不用无界 DFS

    第一版是无界 DFS + 全量 `seen`，跑了 20 秒内存涨到 OOM 被内核杀掉 ——
    52 张牌的状态空间太大，`seen` 存全量状态是不可行的（容器只有 1 GiB，
    而且炸的是整个网关）。

    现在：优先队列按启发式取最好的一支，`seen` 到上限就不再扩新状态，
    节点超预算就放弃这个种子。**只会在真找到解时返回解**，
    搜不到只是跳过这个种子，不会把死局当可解发出去。
    """
    import heapq
    start = (fc_deal(seed), (-1, -1, -1, -1), (0, 0, 0, 0))
    seen = {start}
    # 启发式越小越好：已上垛越多越好、空列越少越差（空列多说明进展不大）
    def h(st):
        cols, cells, found = st
        return -(sum(found) * 4) - (26 - sum(1 for c in cols if not c)) \
            - sum(1 for c in cells if c >= 0)
    counter = 0
    heap = [(h(start), counter, start, ())]
    nodes = 0
    while heap:
        _, _, state, path = heapq.heappop(heap)
        nodes += 1
        if nodes > budget:
            return None, nodes
        if sum(state[2]) == 52:
            return path, nodes
        for move, ns in fc_moves(state):
            if ns in seen:
                continue
            if len(seen) >= seen_cap:
                continue
            seen.add(ns)
            counter += 1
            heapq.heappush(heap, (h(ns), counter, ns, path + (move,)))
    return None, nodes


# ---------------------------------------------------------------- Solitaire (Klondike)

def kl_deal(seed):
    """7 列 1..7 张，只有最后一张明牌。其余 24 张进牌堆。"""
    d = shuffle(seed)
    cols = []
    k = 0
    for i in range(7):
        n = i + 1
        cards = tuple(d[k:k + n])
        k += n
        # fd = 明牌数量为 1，所以暗牌 = n-1
        cols.append((n - 1, cards))
    stock = tuple(d[k:])
    return tuple(cols), stock, (), (0, 0, 0, 0)


def kl_next(found, s):
    n = found[s]
    return None if n >= 13 else s * 13 + n


def kl_moves(state):
    cols, stock, waste, found = state
    out = []

    def emit(move, ncols=None, nstock=None, nwaste=None, nfound=None):
        out.append((move, (
            cols if ncols is None else ncols,
            stock if nstock is None else nstock,
            waste if nwaste is None else nwaste,
            found if nfound is None else nfound,
        )))

    # 摸牌 / 重洗
    if stock:
        emit(('d',), nstock=stock[:-1], nwaste=waste + (stock[-1],))
    elif waste:
        emit(('r',), nstock=tuple(reversed(waste)), nwaste=())

    # 明牌数（含刚翻开的）
    def faceup(col):
        fd, cards = col
        return cards[fd:]

    def col_take(col, take):
        """从列顶拿走 take 张明牌，并在需要时翻一张。"""
        fd, cards = col
        rest = cards[:-take] if take else cards
        nfd = fd
        if len(rest) == fd and fd > 0 and take:
            nfd = fd - 1
        return (nfd, rest)

    # 废牌堆 → 基础
    if waste:
        c = waste[-1]
        if kl_next(found, suit(c)) == c:
            nf = list(found)
            nf[suit(c)] += 1
            emit(('wf',), nwaste=waste[:-1], nfound=tuple(nf))

    # 废牌堆 → 列
    if waste:
        c = waste[-1]
        for j in range(7):
            fd, cards = cols[j]
            target = cards[-1] if cards else None
            if target is None or (rank(c) == rank(target) - 1 and is_red(c) != is_red(target)):
                nc = list(cols)
                nc[j] = (fd, cards + (c,))
                emit(('w', j), ncols=tuple(nc), nwaste=waste[:-1])

    for i in range(7):
        fd, cards = cols[i]
        up = cards[fd:]
        if not up:
            continue
        # 列 → 基础
        c = up[-1]
        if kl_next(found, suit(c)) == c:
            nf = list(found)
            nf[suit(c)] += 1
            nc = list(cols)
            nc[i] = col_take(cols[i], 1)
            emit(('cf', i), ncols=tuple(nc), nfound=tuple(nf))

        # 列 → 列（整段）
        # 段内必须是「降序 + 异色」
        for take in range(1, len(up) + 1):
            head = up[-take]
            # 校验这段本身是否合法
            ok = True
            for t in range(1, take):
                if not (rank(up[-take + t - 1]) == rank(up[-take + t]) + 1
                        and is_red(up[-take + t - 1]) != is_red(up[-take + t])):
                    ok = False
                    break
            if not ok:
                break
            for j in range(7):
                if i == j:
                    continue
                fd2, cards2 = cols[j]
                target = cards2[-1] if cards2 else None
                if target is None or (rank(head) == rank(target) - 1 and is_red(head) != is_red(target)):
                    nc = list(cols)
                    nc[i] = col_take(cols[i], take)
                    nc[j] = (fd2, cards2 + up[-take:])
                    emit(('m', i, take, j), ncols=tuple(nc))
    return out


def kl_solve(seed, budget=30000, seen_cap=60000):
    """同 fc_solve：有界最佳优先，内存可控。"""
    import heapq
    cols, stock, waste, found = kl_deal(seed)
    start = (cols, stock, waste, found)
    seen = {start}
    def h(st):
        cols, stock, waste, found = st
        return -(sum(found) * 4)
    counter = 0
    heap = [(h(start), counter, start, ())]
    nodes = 0
    while heap:
        _, _, state, path = heapq.heappop(heap)
        nodes += 1
        if nodes > budget:
            return None, nodes
        if sum(state[3]) == 52:
            return path, nodes
        for move, ns in kl_moves(state):
            if ns in seen:
                continue
            if len(seen) >= seen_cap:
                continue
            seen.add(ns)
            counter += 1
            heapq.heappush(heap, (h(ns), counter, ns, path + (move,)))
    return None, nodes


# ---------------------------------------------------------------- main

def search(name, solver, count, budget, max_tries=400, seed0=1):
    found = []
    t0 = time.time()
    s = seed0
    tries = 0
    while len(found) < count and tries < max_tries:
        tries += 1
        sol, nodes = solver(s, budget)
        if sol is not None:
            found.append(s)
            print(f"  ✓ {name} seed {s} （{len(sol)} 步，{nodes} 节点）", flush=True)
        s += 1
        if s > seed0 + max_tries:
            break
    print(f"{name}: 共 {len(found)} 个可解种子，用时 {time.time()-t0:.1f}s", flush=True)
    return found


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else 'all'
    count = 8
    for i, a in enumerate(sys.argv):
        if a == '--count' and i + 1 < len(sys.argv):
            count = int(sys.argv[i + 1])

    if mode in ('freecell', 'all'):
        print('== FreeCell ==', flush=True)
        seeds = search('freecell', fc_solve, count, 30000)
        print('Kotlin:', 'intArrayOf(' + ', '.join(map(str, seeds)) + ')', flush=True)

    if mode in ('klondike', 'all'):
        print('== Klondike ==', flush=True)
        seeds = search('klondike', kl_solve, count, 30000, seed0=1)
        print('Kotlin:', 'intArrayOf(' + ', '.join(map(str, seeds)) + ')', flush=True)


if __name__ == '__main__':
    main()
