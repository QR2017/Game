N=8
EMPTY,RM,RK,BM,BK=0,1,2,-1,-2
board=[EMPTY]*(N*N)
def playable(r,c): return (r+c)%2==1
def sideOf(v): return 1 if v>0 else (-1 if v<0 else 0)
def isKing(v): return v in (RK,BK)
def dirsFor(v):
    if isKing(v): return [(-1,-1),(-1,1),(1,-1),(1,1)]
    if v>0: return [(-1,-1),(-1,1)]
    return [(1,-1),(1,1)]
def capturesFrom(fr):
    v=board[fr]; side=sideOf(v); out=[]
    for dr,dc in dirsFor(v):
        mr,mc=fr//N+dr, fr%N+dc
        tr,tc=fr//N+dr*2, fr%N+dc*2
        if not(0<=tr<N and 0<=tc<N): continue
        if not playable(tr,tc): continue
        mid=board[mr*N+mc]
        if mid==0 or sideOf(mid)==side: continue
        if board[tr*N+tc]!=EMPTY: continue
        out.append(tr*N+tc)
    return out

# 复盘：红王在中间，可以来回跳
# 摆一个红王 + 蓝兵，让红王能反复吃同一颗
board=[EMPTY]*(N*N)
board[4*N+3]=RK      # (4,3) 红王
board[3*N+4]=BM      # (3,4) 蓝兵  (4,3)->(2,5) 吃它
board[2*N+5]=EMPTY
# 再放一颗让自己能被反复吃
board[1*N+4]=BM
print("红王 (4,3) 能吃:", [(t//N,t%N) for t in capturesFrom(4*N+3)])

calls=[0]
def collect(fr,to,path):
    calls[0]+=1
    if calls[0]>2000:
        raise RecursionError("无限递归：已展开 %d 层，path 长度 %d" % (calls[0], len(path)))
    v=board[fr]
    saved=board[:]
    row=to//N
    promoted=(v==RM and row==0) or (v==BM and row==N-1)
    board[fr]=EMPTY
    # 注意：这里【没有】清除被跳过的子 —— 就是要复现这个 bug
    board[to]=v
    nxt=capturesFrom(to)
    if not promoted and nxt:
        for t in nxt: collect(to,t,path+[t])
    board[:]=saved

try:
    collect(4*N+3,2*N+5,[4*N+3,2*N+5])
    print("没有复现（意外）")
except RecursionError as e:
    print("✅ 复现:", e)
