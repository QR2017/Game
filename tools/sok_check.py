# -*- coding: utf-8 -*-
"""推箱子关卡体检：结构合法 + BFS 可解 + 目标不贴墙。

为什么要这个脚本（教训）：
0.1.16 我手设计 10 关，BFS 一验有 4 关根本无解，其中一关箱子 4 个、
目标 3 个 —— 数量不等时 isSolved() 数学上不可能成立。
人对自己设计的关卡完全没有判断力，必须机器验证。

0.1.19 用户又反馈「前两关根本是凑数的」。那一版的目标点全贴着墙，
箱子一旦推到墙角就死，而"推死"提示还会误报。现在多加两条体检：

1. **目标点不许贴墙**（上下左右至少留一格空地）—— 目标在墙边时，
   箱子只能沿着墙推过去，稍有偏差就进死角，玩起来像被坑。
2. **箱子不许开局就在墙角**。

用法：python3 tools/sok_check.py
退出码非 0 表示有关卡不合格（CI 可直接用）。
"""
import re
import sys
from collections import deque

SRC = 'app/src/main/java/com/qr2017/game/sokoban/SokobanLevels.kt'


def parse_levels(src):
    """抽出 Level("名字", arrayOf( ... )) 里的字符串行。"""
    blocks = re.findall(r'Level\(\s*"([^"]+)",\s*arrayOf\((.*?)\)\s*\)', src, re.S)
    out = []
    for name, body in blocks:
        rows = re.findall(r'"([^"]*)"', body)
        out.append((name, rows))
    return out


def parse(rows):
    walls, goals, boxes = set(), set(), set()
    player = None
    h = len(rows)
    w = max(len(r) for r in rows)
    for r, line in enumerate(rows):
        for c in range(w):
            ch = line[c] if c < len(line) else ' '
            p = (r, c)
            if ch == '#':
                walls.add(p)
            elif ch == '.':
                goals.add(p)
            elif ch == '*':
                goals.add(p)
                boxes.add(p)
            elif ch == '$':
                boxes.add(p)
            elif ch == '@':
                player = p
            elif ch == '+':
                goals.add(p)
                player = p
    return walls, goals, boxes, player, h, w


def structural(name, rows):
    walls, goals, boxes, player, h, w = parse(rows)
    errs = []
    if player is None:
        errs.append('没有玩家 @')
    if not boxes:
        errs.append('没有箱子 $')
    if len(boxes) != len(goals):
        errs.append(f'箱子 {len(boxes)} 个 ≠ 目标 {len(goals)} 个')
    # 目标点贴墙 = 只能沿墙推，一点偏差就进死角
    for (r, c) in goals:
        adj = [(r - 1, c), (r + 1, c), (r, c - 1), (r, c + 1)]
        if any(p in walls for p in adj):
            errs.append(f'目标 ({r},{c}) 贴着墙')
    # 开局就在墙角 = 一开局就是死的
    for (r, c) in boxes:
        up = (r - 1, c) in walls
        dn = (r + 1, c) in walls
        lf = (r, c - 1) in walls
        rt = (r, c + 1) in walls
        if (up or dn) and (lf or rt) and (r, c) not in goals:
            errs.append(f'箱子 ({r},{c}) 开局在墙角')
    return errs, (walls, goals, boxes, player, h, w)


def dead_corner(p, goals, walls):
    """只有真墙角才判死 —— 贴墙但不在墙角还能沿墙滑，不是死局。

    老版本这里还判了「贴墙且整行没目标」，那是**误报**：
    箱子贴墙照样能被人从侧面推到别的行去。宁可漏报，不能误报。
    """
    if p in goals:
        return False
    r, c = p
    up = (r - 1, c) in walls
    dn = (r + 1, c) in walls
    lf = (r, c - 1) in walls
    rt = (r, c + 1) in walls
    return (up or dn) and (lf or rt)


def solve(walls, goals, boxes, player, h, w, limit=400000):
    """BFS：最短步数（人走一步算一步）。返回 (步数 or None, 访问数, 最少推动数)。"""
    start = (player, frozenset(boxes))
    seen = {start}
    q = deque([(player, frozenset(boxes), 0, 0)])
    n = 0
    while q:
        pl, bx, d, pushes = q.popleft()
        n += 1
        if n > limit:
            return None, n, None
        if bx == frozenset(goals):
            return d, n, pushes
        for dr, dc in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            np = (pl[0] + dr, pl[1] + dc)
            if np in walls:
                continue
            nb = bx
            npush = pushes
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


def main():
    src = open(SRC, encoding='utf-8').read()
    levels = parse_levels(src)
    print(f'找到 {len(levels)} 关\n')
    bad = 0
    for name, rows in levels:
        errs, parsed = structural(name, rows)
        walls, goals, boxes, player, h, w = parsed
        if errs:
            print(f'❌ {name}: ' + '；'.join(errs))
            bad += 1
            continue
        steps, visited, pushes = solve(walls, goals, boxes, player, h, w)
        if steps is None:
            print(f'❌ {name}: 无解（搜索 {visited} 个状态）')
            bad += 1
        else:
            print(f'✅ {name}: 最少 {steps} 步 / {pushes} 次推动（搜索 {visited}）')
    print(f'\n{len(levels) - bad}/{len(levels)} 关合格')
    if bad:
        sys.exit(1)


if __name__ == '__main__':
    main()
