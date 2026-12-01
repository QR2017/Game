# Game

一个纯离线的安卓小游戏合集。

## 原则

- **零权限、零联网、零广告**：装完就能玩，不申请任何权限。
- **退出即存**：进度写本地，回来接着玩。
- **不引游戏引擎**：四个 2D 网格游戏，自绘 View 足够，APK 小、构建快。

## 进度

| 游戏 | 状态 |
| --- | --- |
| 2048 | 可玩 |
| 俄罗斯方块 | 计划中 |
| 扫雷 | 可玩 |
| 贪吃蛇 | 可玩 |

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
  snake/
    Snake.kt               全部规则（纯 Kotlin，转向队列）
    SnakeView.kt           自绘棋盘 + 滑动手势
    SnakeActivity.kt       界面、速度递进、暂停
app/src/test/java/com/qr2017/game/
  Board2048Test.kt         25 条规则测试
  ScoresTest.kt            11 条排行榜测试
  MinesweeperTest.kt       19 条扫雷测试
  SnakeTest.kt             17 条贪吃蛇测试
tools/make_icon.py         生成图标（改配色后重跑）
```

**规则和界面分开是硬要求**：合并顺序、每块每步只能合一次、结束判定这些，
在手机上要滑几百次才可能撞见一次错误，写成纯函数就能一行断言钉死。
