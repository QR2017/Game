# Game

一个纯离线的安卓小游戏合集。

## 原则

- **零权限、零联网、零广告**：装完就能玩，不申请任何权限。
- **退出即存**：进度写本地，回来接着玩。
- **不引游戏引擎**：全是 2D 网格游戏，自绘 View 足够，APK 小、构建快。
- **关卡必须机器验证**：推箱子和华容道的关卡都可能「看着能玩其实解不开」，
  所以 `tools/sok_check.py` 与 `tools/klotski_check.py` 用 BFS 逐关求最短解，
  生成脚本（`sok_gen.py`）也是反向可逆地造出来的 —— 不是手摆的。

## 进度

| 游戏 | 状态 | 榜 | 续玩 |
| --- | --- | --- | --- |
| 2048 | 可玩 | 一份 | 未失败则保留 |
| 俄罗斯方块 | 可玩 | 一份 | 未堆顶则保留 |
| 星之战 | 可玩（单星 + 双星） | 四档 | 每次新局 |
| 扫雷 | 可玩 | 三档 | 未踩雷则保留 |
| 贪吃蛇 | 可玩 | 一份 | 未撞死则保留 |
| 数独 | 可玩 | 三档 | 每次新局 |
| 连连看 | 可玩 | 四档 | 每次新局 |
| 记忆翻牌 | 可玩 | 四档 | 每次新局 |
| 推箱子 | 可玩（12 关） | 每关一份 | 保留（含撤销） |
| 华容道 | 可玩（12 种布局） | 每种一份 | 保留 |

**「续玩」的口径**：只有**没失败**的局才存。死盘、堆顶、踩雷的盘面一律不写，
否则下次打开就是「一进来就走不动」，那是用户明确报过的 bug。
推箱子额外给了**撤销**（一次推错就可能把箱子推进死角，整关重来的代价太高）。

## 界面结构

底部三个 tab：

- **游戏** —— 十个游戏的入口，卡片上直接显示各自最高成绩
- **排行榜** —— 顶部切游戏标签，各看各的榜。扫雷再分初/中/高三档，各记各的
  （2048/方块的分数越高越好，扫雷用时越短越好）
- **我的** —— 震动、音效开关，清除所有记录

## 结构

```
app/src/main/java/com/qr2017/game/
  HomeActivity.kt          游戏列表
  game2048/
    Board2048.kt           全部规则（纯 Kotlin，不碰 Android，可单测）
    BoardView.kt           自绘棋盘 + 滑动/合并动画
    GameActivity.kt        界面、分数、最高分、撤销、存档
  game2048/
    Scores.kt              本地排行榜逻辑（纯 Kotlin）
  minesweeper/
    Minesweeper.kt         全部规则（纯 Kotlin，首点必不炸）
    MinesweeperView.kt     自绘棋盘 + 长按插旗
    MinesweeperActivity.kt 界面、三种难度、计时
  core/
    Records.kt             成绩排序/裁剪（纯 Kotlin，处理"分数越高越好"和"用时越短越好"两种方向）
    Prefs.kt               设置与成绩的存取
    Fx.kt                  震动与音效
  star/
    StarBattle.kt          规则层（纯 Kotlin：区域、三态标记、冲突检测）
    StarPuzzles.kt         单星内置题库（90 题，全部验证唯一解）
    StarPuzzles2.kt        双星内置题库（30 题，8×8）
    StarView.kt            自绘棋盘（区域分界 + 五星 + 叉）
    StarBattleActivity.kt  界面、三档难度、计时
  tetris/
    Tetris.kt              全部规则（纯 Kotlin，7-bag 随机 + 踢墙）
    PieceArt.kt            形状与颜色（规则层和绘制层共用一份）
    TetrisView.kt          自绘棋盘 + 幽灵方块
    NextPieceView.kt       「下一个」预览
    TetrisActivity.kt      界面、下一个预览、等级
  snake/
    Snake.kt               全部规则（纯 Kotlin，转向队列）
    SnakeView.kt           自绘棋盘 + 滑动手势
    SnakeActivity.kt       界面、速度递进、暂停
app/src/test/java/com/qr2017/game/
  Board2048Test.kt         25 条规则测试
  ScoresTest.kt            11 条排行榜测试
  MinesweeperTest.kt       19 条扫雷测试
  SnakeTest.kt             17 条贪吃蛇测试
  TetrisTest.kt            24 条俄罗斯方块测试
  GamesTest.kt             5 条榜单键测试
  StarBattleTest.kt        17 条星之战测试（含全部题库自检）
  RecordsTest.kt           15 条成绩逻辑测试
tools/make_icon.py         生成图标（改配色后重跑）
```

**规则和界面分开是硬要求**：合并顺序、每块每步只能合一次、结束判定这些，
在手机上要滑几百次才可能撞见一次错误，写成纯函数就能一行断言钉死。
