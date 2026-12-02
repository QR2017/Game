# -*- coding: utf-8 -*-
"""反向生成推箱子关卡：从「已解」倒着拉箱子走出一局，天生保证可解。

为什么不正向随机撒箱子再 BFS 验证：
正向撒出来的盘面绝大多数无解或很平庸，得跑成百上千次 BFS 才能凑出一关，
大一点的盘面直接卡死（11x12 打 200 次会跑到天荒地老，实测跑不完）。

反向生成只有一个方向是真解：从「箱子全在目标上」开始，
把人随便走 + 随机「拉」箱子（正向就是推），走 N 步后停下的局面
**一定可解**（把这条路径反过来就是解）。不需要先验证。

为了保证不像凑数：
- 目标点不贴墙（贴墙只能沿墙推，一点偏差就死）
- 反向拉的次数 ≥ 箱子数（至少每个箱子都动过）
- 生成后再用正向 BFS 求真实最少步数，用来分档
"""
import random
import sys
from collections import deque

DIRS = [(-1, 0), (1, 0), (0, -1), (0, 1)]


def neighbors(p, walls, boxes, rows, cols):
    r, c = p
    out = []
    for dr, dc in DIRS:
        q = (r + dr, c + dc)
        if q in walls or q in boxes:
            continue
        if not (0 <= q[0] < rows and 0 <= q[1] < cols):
            continue
        out.append(q)
    return out


def reachable(start, walls, boxes, rows, cols):
    """人在当前箱子布局下能走到的所有格子。"""
    seen = {start}
    q = deque([start])
    while q:
        p = q.popleft()
        for nb in neighbors(p, walls, boxes, rows, cols):
            if nb not in seen:
                seen.add(nb)
                q.append(nb)
    return seen


def reverse_walk(walls, goals, player, rows, cols, pulls, rng):
    """从已解状态反向拉 pulls 次，返回 (boxes, player)。

    正向推：人 A，箱子在 A+d，推完后人在 A+d、箱子在 A+2d。
    反推（拉）：看到箱子 Q、人 P=Q-d，就把箱子拉回 P、人退到 P-d。
    """
    boxes = set(goals)
    pos = player
    for _ in range(pulls):
        can = reachable(pos, walls, boxes, rows, cols)
        moves = []
        for q in list(boxes):
            for (dr, dc) in DIRS:
                p = (q[0] - dr, q[1] - dc)        # 人站在箱子反方向那格
                back = (p[0] - dr, p[1] - dc)     # 人再退一格
                if p not in can:
                    continue
                if back in walls or back in boxes:
                    continue
                if not (0 <= back[0] < rows and 0 <= back[1] < cols):
                    continue
                if not (0 <= p[0] < rows and 0 <= p[1] < cols):
                    continue
                moves.append((q, p, back))
        if not moves:
            break
        rng.shuffle(moves)
        q, p, back = moves[0]
        boxes.discard(q)
        boxes.add(p)
        pos = back
    return boxes, pos


def dead_corner(p, goals, walls):
    if p in goals:
        return False
    r, c = p
    up = (r - 1, c) in walls
    dn = (r + 1, c) in walls
    lf = (r, c - 1) in walls
    rt = (r, c + 1) in walls
    return (up or dn) and (lf or rt)


def fwd_solve(walls, goals, boxes, player, rows, cols, limit=25000):
    """正向 BFS 求最少步数；超限返回 None。"""
    start = (player, frozenset(boxes))
    seen = {start}
    q = deque([(player, frozenset(boxes), 0, 0)])
    n = 0
    while q:
        pl, bx, d, ps = q.popleft()
        n += 1
        if n > limit:
            return None, n, None
        if bx == frozenset(goals):
            return d, n, ps
        for dr, dc in DIRS:
            np = (pl[0] + dr, pl[1] + dc)
            if np in walls:
                continue
            nb = bx
            npush = ps
            if np in bx:
                beyond = (np[0] + dr, np[1] + dc)
                if beyond in walls or beyond in bx:
                    continue
                if dead_corner(beyond, goals, walls):
                    continue
                nb = frozenset((bx - {np}) | {beyond})
                npush += 1
            st = (np, nb)
            if st in seen:
                continue
            seen.add(st)
            q.append((np, nb, d + 1, npush))
    return None, n, None


def make_level(rows, cols, nboxes, pulls, rng):
    walls = set()
    for r in range(rows):
        for c in range(cols):
            if r in (0, rows - 1) or c in (0, cols - 1):
                walls.add((r, c))
    goal_pool = [(r, c) for r in range(2, rows - 2) for c in range(2, cols - 2)]
    if len(goal_pool) < nboxes:
        return None
    goals = set(rng.sample(goal_pool, nboxes))
    # 起点必须是不在目标上的空格 —— 拿 goal_pool 里的格子会正好压在箱子上，
    # 那样 reachable() 一步都走不出去，反向拉直接卡死。
    free = [(r, c) for r in range(1, rows - 1) for c in range(1, cols - 1)
            if (r, c) not in goals]
    boxes, player = reverse_walk(walls, goals, rng.choice(free), rows, cols, pulls, rng)
    if boxes == goals:
        return None  # 一步都没拉动
    if len(boxes) != nboxes:
        return None
    if any(dead_corner(b, goals, walls) for b in boxes):
        return None
    steps, visited, pushes = fwd_solve(walls, goals, boxes, player, rows, cols)
    if steps is None or steps < 10:
        return None
    return dict(walls=walls, goals=goals, boxes=boxes, player=player,
                rows=rows, cols=cols, steps=steps, pushes=pushes)


def render(lv):
    g = [['#'] * lv['cols'] for _ in range(lv['rows'])]
    for r in range(1, lv['rows'] - 1):
        for c in range(1, lv['cols'] - 1):
            g[r][c] = ' '
    for (r, c) in lv['goals']:
        g[r][c] = '.'
    for (r, c) in lv['boxes']:
        # 箱子可能又被拉回到另一个目标点上 —— 那时必须写 `*`。
        # 直接写 `$` 会把那个目标点盖掉，导出「箱 4 目标 3」的坏关。
        g[r][c] = '*' if (r, c) in lv['goals'] else '$'
    pr, pc = lv['player']
    g[pr][pc] = '+' if (pr, pc) in lv['goals'] else '@'
    return [''.join(row) for row in g]


def main():
    rng = random.Random(20261202)
    plan = [
        (7, 8, 2, 50),
        (8, 8, 2, 70),
        (8, 9, 2, 90),
        (8, 9, 3, 110),
        (9, 9, 2, 120),
        (9, 9, 3, 140),
        (9, 10, 3, 160),
        (9, 10, 4, 180),
        (10, 10, 3, 200),
        (10, 10, 4, 220),
        (10, 11, 3, 260),
        (10, 10, 4, 300),
    ]
    picked = []
    for (rows, cols, nb, pulls) in plan:
        best = None
        for _ in range(80):
            lv = make_level(rows, cols, nb, pulls, rng)
            if lv is None:
                continue
            if best is None or lv['steps'] > best['steps']:
                best = lv
        if best is None:
            print(f'❌ {rows}x{cols} {nb}箱 生成失败', file=sys.stderr)
            return 1
        picked.append(best)
        print(f'  ok {rows}x{cols} {nb}箱 -> {best["steps"]} 步', file=sys.stderr, flush=True)
    picked.sort(key=lambda lv: lv['steps'])
    for i, lv in enumerate(picked, 1):
        grid = render(lv)
        print(f'        // 最少 {lv["steps"]} 步 / {lv["pushes"]} 次推动')
        print(f'        Level(')
        print(f'            "第 {i} 关",')
        print(f'            arrayOf(')
        for row in grid:
            print(f'                "{row}",')
        print(f'            )')
        print(f'        ),')
    return 0


if __name__ == '__main__':
    sys.exit(main())
