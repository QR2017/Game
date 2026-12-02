# -*- coding: utf-8 -*-
"""华容道布局体检：解析 KlotskiLayouts.kt 里的 12 个盘面，BFS 求最少步数。

与推箱子同理：**手摆的布局可能根本解不开**，而且玩家要推几十步才发现。
这里把「可解」和「最少步数」都算出来，和注释里写的对一遍。

用法：python3 tools/klotski_check.py
"""
import re
import sys
from collections import deque

SRC = 'app/src/main/java/com/qr2017/game/klotski/KlotskiLayouts.kt'
ROWS, COLS = 5, 4
EXIT_R, EXIT_C = 3, 1
SHAPES = {'C': (2, 2), 'Z': (1, 2), 'G': (2, 1), 'P': (1, 1)}


def parse_all(src):
    # Layout("名字", arrayOf("....", ...), 步数)
    pat = re.compile(r'Layout\(\s*"([^"]+)",\s*arrayOf\((.*?)\),\s*(\d+)\s*\)', re.S)
    out = []
    for name, body, best in pat.findall(src):
        rows = re.findall(r'"([^"]*)"', body)
        out.append((name, rows, int(best)))
    return out


def parse_grid(rows, name):
    assert len(rows) == ROWS, f'{name}: 需要 {ROWS} 行'
    for r in rows:
        assert len(r) == COLS, f'{name}: 每行需要 {COLS} 列 -> {r}'
    pieces = []
    used = [[False] * COLS for _ in range(ROWS)]
    for r in range(ROWS):
        for c in range(COLS):
            if used[r][c]:
                continue
            ch = rows[r][c]
            if ch == '.':
                continue
            if ch not in SHAPES:
                raise AssertionError(f'{name}: 未知字符 {ch}')
            w, h = SHAPES[ch]
            for rr in range(r, r + h):
                for cc in range(c, c + w):
                    assert rows[rr][cc] == ch, f'{name}: ({r},{c}) {ch} 区域不整齐'
                    used[rr][cc] = True
            pieces.append((r, c, w, h))
    assert len([p for p in pieces if p[2] == 2 and p[3] == 2]) == 1, f'{name}: 曹操数量不是 1'
    assert len([p for p in pieces if p[2] == 1 and p[3] == 2]) == 4, f'{name}: 竖将不是 4 个'
    assert len([p for p in pieces if p[2] == 2 and p[3] == 1]) == 1, f'{name}: 关羽不是 1 个'
    assert len([p for p in pieces if p[2] == 1 and p[3] == 1]) == 4, f'{name}: 卒不是 4 个'
    assert sum(w * h for _, _, w, h in pieces) == 18, f'{name}: 占用不是 18 格'
    return pieces


def canon(pieces):
    """同形状棋子视作可互换。"""
    return tuple(sorted((r, c, w, h) for (r, c, w, h) in pieces))


def solve(pieces, limit=800000):
    start = tuple(pieces)
    q = deque([(start, 0)])
    seen = {canon(pieces)}
    n = 0
    while q:
        state, d = q.popleft()
        n += 1
        if n > limit:
            return None, n
        for (r, c, w, h) in state:
            if w == 2 and h == 2 and r == EXIT_R and c == EXIT_C:
                return d, n
        grid = {}
        for i, (r, c, w, h) in enumerate(state):
            for rr in range(r, r + h):
                for cc in range(c, c + w):
                    grid[(rr, cc)] = i
        for i, (r, c, w, h) in enumerate(state):
            for dr, dc in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                nr, nc = r + dr, c + dc
                if nr < 0 or nc < 0 or nr + h > ROWS or nc + w > COLS:
                    continue
                ok = True
                for rr in range(nr, nr + h):
                    for cc in range(nc, nc + w):
                        o = grid.get((rr, cc))
                        if o is not None and o != i:
                            ok = False
                            break
                    if not ok:
                        break
                if not ok:
                    continue
                nxt = list(state)
                nxt[i] = (nr, nc, w, h)
                key = canon(nxt)
                if key in seen:
                    continue
                seen.add(key)
                q.append((tuple(nxt), d + 1))
    return None, n


def main():
    layouts = parse_all(open(SRC, encoding='utf-8').read())
    print(f'找到 {len(layouts)} 个布局\n')
    bad = 0
    for name, rows, claimed in layouts:
        try:
            pieces = parse_grid(rows, name)
        except AssertionError as e:
            print(f'❌ {e}')
            bad += 1
            continue
        steps, visited = solve(pieces)
        if steps is None:
            print(f'❌ {name}: 无解（搜索 {visited}）')
            bad += 1
        elif steps != claimed:
            print(f'⚠️  {name}: 实测 {steps} 步，注释写 {claimed} 步')
        else:
            print(f'✅ {name}: {steps} 步（搜索 {visited}）')
    print(f'\n{len(layouts) - bad}/{len(layouts)} 个布局可解')
    if bad:
        sys.exit(1)


if __name__ == '__main__':
    main()
