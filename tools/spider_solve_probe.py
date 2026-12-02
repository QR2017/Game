import sys, time, random
sys.path.insert(0,'tools')
import spider_seeds as S

def dfs(st, budget, seen, rng, depth=0):
    if st.done == 8: return True
    budget[0] -= 1
    if budget[0] <= 0 or depth > 400: return False
    k = st.key()
    if k in seen: return False
    seen.add(k)
    mv = []
    for src in range(10):
        up = st.up(src)
        if not up: continue
        maxn = S.movable_len(st, src)
        for count in range(1, maxn+1):
            seg = up[-count:]
            head = seg[0]
            for dst in range(10):
                if dst == src or not S.can_move(st, src, count, dst): continue
                if not st.cols[dst] and count == len(st.cols[src]): continue
                sc = 0.0
                if count == len(up) and st.face_down[src] > 0: sc += 8.0
                if st.cols[dst] and st.cols[dst][-1][0] == head[0]: sc += 3.0
                if count == len(st.cols[src]): sc += 2.5
                if not st.cols[dst]: sc += 1.0
                if count == maxn: sc += 1.0
                sc += rng.random()*0.9
                mv.append((sc, src, count, dst))
    mv.sort(key=lambda x: -x[0])
    for _, src, count, dst in mv:
        nx = st.copy(); S.do_move(nx, src, count, dst); S.harvest(nx)
        if dfs(nx, budget, seen, rng, depth+1): return True
    if st.stock:
        nx = st.copy()
        if S.deal(nx):
            S.harvest(nx)
            if dfs(nx, budget, seen, rng, depth+1): return True
    return False

def solve(seed, suits, budget=1_500_000, restarts=6):
    for a in range(restarts):
        rng = random.Random(seed*104729+a)
        base = S.initial_state(seed, suits); S.harvest(base)
        if dfs(base, [budget], set(), rng): return True
    return False

if __name__ == '__main__':
    suits = int(sys.argv[1]); seeds = [int(x) for x in sys.argv[2:]]
    for seed in seeds:
        t0 = time.time()
        r = solve(seed, suits)
        print(f"suits={suits} seed={seed}: {'WIN' if r else 'lost'} {time.time()-t0:.0f}s", flush=True)
