package com.qr2017.game.bridges

/**
 * 数桥题目。**由 tools/bridges_gen.py 生成，不要手改。**
 *
 * 每道题都用求解器验证过**恰好一个解** —— 数桥出多解题，
 * 玩家推到一半会发现两条路都通，题目就废了。
 *
 * 重新生成：`python3 tools/bridges_gen.py`
 */
object BridgesPuzzles {

    val levelNames = listOf("7×7", "8×8", "9×9")

    /** 三档，每档若干题。每档一份榜。 */
    val LEVELS: List<List<Bridges.Puzzle>> = listOf(
        // ---- 7×7 ----
        listOf(
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(6, 6, 3), Bridges.Puzzle.Island(6, 1, 3), Bridges.Puzzle.Island(4, 4, 1),
                    Bridges.Puzzle.Island(4, 1, 3), Bridges.Puzzle.Island(2, 3, 1), Bridges.Puzzle.Island(1, 6, 1),
                    Bridges.Puzzle.Island(2, 1, 4), Bridges.Puzzle.Island(6, 4, 5), Bridges.Puzzle.Island(0, 1, 2),
                    Bridges.Puzzle.Island(0, 4, 1),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(6, 4, 3), Bridges.Puzzle.Island(0, 2, 3), Bridges.Puzzle.Island(4, 1, 1),
                    Bridges.Puzzle.Island(0, 0, 2), Bridges.Puzzle.Island(6, 2, 1), Bridges.Puzzle.Island(0, 6, 2),
                    Bridges.Puzzle.Island(4, 4, 5), Bridges.Puzzle.Island(2, 6, 5), Bridges.Puzzle.Island(4, 6, 4),
                    Bridges.Puzzle.Island(2, 3, 2),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(0, 5, 2), Bridges.Puzzle.Island(2, 6, 4), Bridges.Puzzle.Island(5, 6, 4),
                    Bridges.Puzzle.Island(4, 2, 2), Bridges.Puzzle.Island(2, 3, 2), Bridges.Puzzle.Island(0, 2, 4),
                    Bridges.Puzzle.Island(4, 4, 3), Bridges.Puzzle.Island(0, 0, 3), Bridges.Puzzle.Island(5, 0, 4),
                    Bridges.Puzzle.Island(6, 4, 2),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(0, 3, 4), Bridges.Puzzle.Island(2, 2, 2), Bridges.Puzzle.Island(4, 3, 3),
                    Bridges.Puzzle.Island(5, 6, 3), Bridges.Puzzle.Island(2, 4, 3), Bridges.Puzzle.Island(0, 1, 4),
                    Bridges.Puzzle.Island(2, 6, 2), Bridges.Puzzle.Island(5, 1, 4), Bridges.Puzzle.Island(6, 3, 2),
                    Bridges.Puzzle.Island(0, 5, 1),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(6, 3, 4), Bridges.Puzzle.Island(0, 1, 4), Bridges.Puzzle.Island(2, 5, 3),
                    Bridges.Puzzle.Island(0, 3, 5), Bridges.Puzzle.Island(4, 1, 4), Bridges.Puzzle.Island(0, 5, 3),
                    Bridges.Puzzle.Island(6, 5, 1), Bridges.Puzzle.Island(6, 0, 2), Bridges.Puzzle.Island(4, 4, 4),
                    Bridges.Puzzle.Island(4, 6, 2),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(2, 1, 2), Bridges.Puzzle.Island(0, 1, 1), Bridges.Puzzle.Island(6, 1, 3),
                    Bridges.Puzzle.Island(3, 6, 3), Bridges.Puzzle.Island(1, 6, 2), Bridges.Puzzle.Island(1, 4, 3),
                    Bridges.Puzzle.Island(5, 6, 2), Bridges.Puzzle.Island(6, 4, 4), Bridges.Puzzle.Island(4, 3, 2),
                    Bridges.Puzzle.Island(4, 1, 4),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(5, 1, 1), Bridges.Puzzle.Island(2, 2, 2), Bridges.Puzzle.Island(5, 6, 3),
                    Bridges.Puzzle.Island(0, 5, 2), Bridges.Puzzle.Island(2, 6, 3), Bridges.Puzzle.Island(5, 4, 3),
                    Bridges.Puzzle.Island(1, 0, 1), Bridges.Puzzle.Island(0, 2, 3), Bridges.Puzzle.Island(3, 4, 2),
                    Bridges.Puzzle.Island(3, 0, 2),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(4, 5, 1), Bridges.Puzzle.Island(6, 0, 3), Bridges.Puzzle.Island(0, 4, 1),
                    Bridges.Puzzle.Island(2, 2, 4), Bridges.Puzzle.Island(2, 6, 4), Bridges.Puzzle.Island(4, 0, 4),
                    Bridges.Puzzle.Island(5, 2, 2), Bridges.Puzzle.Island(2, 0, 4), Bridges.Puzzle.Island(2, 4, 3),
                    Bridges.Puzzle.Island(6, 6, 4),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(6, 3, 3), Bridges.Puzzle.Island(5, 6, 2), Bridges.Puzzle.Island(3, 4, 3),
                    Bridges.Puzzle.Island(3, 2, 1), Bridges.Puzzle.Island(1, 3, 2), Bridges.Puzzle.Island(6, 0, 3),
                    Bridges.Puzzle.Island(0, 0, 2), Bridges.Puzzle.Island(3, 6, 6), Bridges.Puzzle.Island(2, 0, 3),
                    Bridges.Puzzle.Island(1, 6, 3),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(0, 4, 4), Bridges.Puzzle.Island(0, 2, 3), Bridges.Puzzle.Island(6, 4, 4),
                    Bridges.Puzzle.Island(4, 0, 3), Bridges.Puzzle.Island(5, 2, 1), Bridges.Puzzle.Island(2, 0, 1),
                    Bridges.Puzzle.Island(4, 4, 6), Bridges.Puzzle.Island(6, 6, 1), Bridges.Puzzle.Island(6, 0, 1),
                    Bridges.Puzzle.Island(3, 2, 2),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(2, 3, 3), Bridges.Puzzle.Island(0, 0, 2), Bridges.Puzzle.Island(6, 1, 2),
                    Bridges.Puzzle.Island(2, 6, 2), Bridges.Puzzle.Island(6, 3, 4), Bridges.Puzzle.Island(4, 5, 4),
                    Bridges.Puzzle.Island(6, 5, 3), Bridges.Puzzle.Island(3, 0, 1), Bridges.Puzzle.Island(0, 5, 2),
                    Bridges.Puzzle.Island(4, 2, 1),
                )
            ),
            Bridges.Puzzle(
                7, 7,
                listOf(
                    Bridges.Puzzle.Island(4, 1, 4), Bridges.Puzzle.Island(2, 2, 2), Bridges.Puzzle.Island(4, 6, 1),
                    Bridges.Puzzle.Island(4, 3, 5), Bridges.Puzzle.Island(0, 5, 1), Bridges.Puzzle.Island(6, 1, 3),
                    Bridges.Puzzle.Island(2, 0, 4), Bridges.Puzzle.Island(0, 0, 4), Bridges.Puzzle.Island(6, 4, 1),
                    Bridges.Puzzle.Island(0, 3, 5),
                )
            ),
        ),
        // ---- 8×8 ----
        listOf(
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(0, 3, 3), Bridges.Puzzle.Island(3, 5, 2), Bridges.Puzzle.Island(5, 4, 2),
                    Bridges.Puzzle.Island(0, 5, 3), Bridges.Puzzle.Island(5, 2, 3), Bridges.Puzzle.Island(2, 7, 2),
                    Bridges.Puzzle.Island(7, 2, 5), Bridges.Puzzle.Island(7, 0, 3), Bridges.Puzzle.Island(1, 0, 2),
                    Bridges.Puzzle.Island(5, 0, 3), Bridges.Puzzle.Island(7, 5, 3), Bridges.Puzzle.Island(2, 3, 3),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(5, 2, 2), Bridges.Puzzle.Island(2, 0, 2), Bridges.Puzzle.Island(7, 7, 3),
                    Bridges.Puzzle.Island(0, 1, 1), Bridges.Puzzle.Island(7, 2, 2), Bridges.Puzzle.Island(2, 3, 5),
                    Bridges.Puzzle.Island(3, 5, 2), Bridges.Puzzle.Island(2, 7, 3), Bridges.Puzzle.Island(0, 3, 5),
                    Bridges.Puzzle.Island(4, 7, 4), Bridges.Puzzle.Island(5, 4, 1), Bridges.Puzzle.Island(0, 5, 4),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(5, 7, 4), Bridges.Puzzle.Island(1, 6, 1), Bridges.Puzzle.Island(2, 2, 1),
                    Bridges.Puzzle.Island(7, 7, 4), Bridges.Puzzle.Island(3, 6, 2), Bridges.Puzzle.Island(7, 1, 2),
                    Bridges.Puzzle.Island(5, 4, 5), Bridges.Puzzle.Island(0, 0, 2), Bridges.Puzzle.Island(5, 2, 2),
                    Bridges.Puzzle.Island(0, 4, 3), Bridges.Puzzle.Island(4, 0, 1), Bridges.Puzzle.Island(3, 4, 5),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(4, 0, 4), Bridges.Puzzle.Island(0, 3, 3), Bridges.Puzzle.Island(2, 2, 4),
                    Bridges.Puzzle.Island(7, 6, 2), Bridges.Puzzle.Island(6, 2, 2), Bridges.Puzzle.Island(4, 7, 3),
                    Bridges.Puzzle.Island(0, 5, 3), Bridges.Puzzle.Island(3, 5, 2), Bridges.Puzzle.Island(7, 0, 3),
                    Bridges.Puzzle.Island(0, 0, 4), Bridges.Puzzle.Island(2, 7, 4), Bridges.Puzzle.Island(4, 3, 2),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(4, 1, 6), Bridges.Puzzle.Island(7, 5, 2), Bridges.Puzzle.Island(2, 3, 5),
                    Bridges.Puzzle.Island(1, 7, 1), Bridges.Puzzle.Island(4, 7, 2), Bridges.Puzzle.Island(0, 1, 3),
                    Bridges.Puzzle.Island(6, 7, 2), Bridges.Puzzle.Island(6, 1, 3), Bridges.Puzzle.Island(2, 5, 3),
                    Bridges.Puzzle.Island(4, 3, 2), Bridges.Puzzle.Island(0, 3, 3), Bridges.Puzzle.Island(2, 0, 2),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(2, 6, 3), Bridges.Puzzle.Island(5, 1, 2), Bridges.Puzzle.Island(0, 1, 3),
                    Bridges.Puzzle.Island(6, 6, 2), Bridges.Puzzle.Island(3, 0, 3), Bridges.Puzzle.Island(3, 3, 4),
                    Bridges.Puzzle.Island(0, 3, 3), Bridges.Puzzle.Island(7, 3, 1), Bridges.Puzzle.Island(4, 6, 3),
                    Bridges.Puzzle.Island(7, 0, 2), Bridges.Puzzle.Island(5, 3, 1), Bridges.Puzzle.Island(0, 6, 3),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(7, 0, 4), Bridges.Puzzle.Island(7, 3, 4), Bridges.Puzzle.Island(2, 0, 2),
                    Bridges.Puzzle.Island(6, 6, 2), Bridges.Puzzle.Island(2, 3, 6), Bridges.Puzzle.Island(4, 1, 3),
                    Bridges.Puzzle.Island(2, 6, 4), Bridges.Puzzle.Island(0, 6, 1), Bridges.Puzzle.Island(0, 3, 5),
                    Bridges.Puzzle.Island(4, 4, 2), Bridges.Puzzle.Island(4, 6, 4), Bridges.Puzzle.Island(0, 1, 3),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(0, 3, 3), Bridges.Puzzle.Island(5, 1, 4), Bridges.Puzzle.Island(0, 0, 2),
                    Bridges.Puzzle.Island(7, 5, 3), Bridges.Puzzle.Island(2, 4, 2), Bridges.Puzzle.Island(5, 4, 4),
                    Bridges.Puzzle.Island(3, 7, 3), Bridges.Puzzle.Island(1, 7, 1), Bridges.Puzzle.Island(7, 1, 3),
                    Bridges.Puzzle.Island(3, 1, 4), Bridges.Puzzle.Island(5, 6, 1), Bridges.Puzzle.Island(0, 5, 2),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(7, 6, 3), Bridges.Puzzle.Island(5, 2, 2), Bridges.Puzzle.Island(3, 4, 3),
                    Bridges.Puzzle.Island(2, 2, 2), Bridges.Puzzle.Island(4, 7, 2), Bridges.Puzzle.Island(0, 6, 2),
                    Bridges.Puzzle.Island(0, 4, 4), Bridges.Puzzle.Island(6, 4, 1), Bridges.Puzzle.Island(0, 0, 3),
                    Bridges.Puzzle.Island(7, 2, 3), Bridges.Puzzle.Island(2, 7, 3), Bridges.Puzzle.Island(5, 0, 2),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(7, 4, 5), Bridges.Puzzle.Island(2, 7, 4), Bridges.Puzzle.Island(0, 3, 1),
                    Bridges.Puzzle.Island(7, 0, 4), Bridges.Puzzle.Island(2, 3, 2), Bridges.Puzzle.Island(4, 4, 2),
                    Bridges.Puzzle.Island(4, 1, 2), Bridges.Puzzle.Island(7, 7, 3), Bridges.Puzzle.Island(2, 5, 1),
                    Bridges.Puzzle.Island(0, 1, 1), Bridges.Puzzle.Island(2, 0, 3), Bridges.Puzzle.Island(0, 7, 2),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(5, 3, 2), Bridges.Puzzle.Island(1, 0, 2), Bridges.Puzzle.Island(3, 1, 2),
                    Bridges.Puzzle.Island(1, 5, 6), Bridges.Puzzle.Island(0, 2, 2), Bridges.Puzzle.Island(3, 7, 4),
                    Bridges.Puzzle.Island(7, 5, 4), Bridges.Puzzle.Island(7, 2, 4), Bridges.Puzzle.Island(3, 4, 4),
                    Bridges.Puzzle.Island(7, 7, 1), Bridges.Puzzle.Island(1, 7, 3), Bridges.Puzzle.Island(5, 5, 6),
                )
            ),
            Bridges.Puzzle(
                8, 8,
                listOf(
                    Bridges.Puzzle.Island(0, 0, 4), Bridges.Puzzle.Island(5, 7, 3), Bridges.Puzzle.Island(7, 4, 1),
                    Bridges.Puzzle.Island(2, 5, 2), Bridges.Puzzle.Island(4, 5, 4), Bridges.Puzzle.Island(5, 2, 4),
                    Bridges.Puzzle.Island(4, 0, 6), Bridges.Puzzle.Island(0, 2, 6), Bridges.Puzzle.Island(3, 7, 2),
                    Bridges.Puzzle.Island(3, 3, 1), Bridges.Puzzle.Island(7, 0, 3), Bridges.Puzzle.Island(0, 6, 2),
                )
            ),
        ),
        // ---- 9×9 ----
        listOf(
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(4, 3, 1), Bridges.Puzzle.Island(3, 5, 2), Bridges.Puzzle.Island(5, 5, 5),
                    Bridges.Puzzle.Island(5, 8, 5), Bridges.Puzzle.Island(2, 8, 3), Bridges.Puzzle.Island(1, 1, 3),
                    Bridges.Puzzle.Island(5, 1, 4), Bridges.Puzzle.Island(7, 6, 3), Bridges.Puzzle.Island(3, 0, 1),
                    Bridges.Puzzle.Island(7, 2, 1), Bridges.Puzzle.Island(1, 6, 1), Bridges.Puzzle.Island(0, 3, 3),
                    Bridges.Puzzle.Island(7, 8, 3), Bridges.Puzzle.Island(0, 8, 3),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(8, 6, 5), Bridges.Puzzle.Island(0, 6, 1), Bridges.Puzzle.Island(3, 1, 2),
                    Bridges.Puzzle.Island(1, 1, 1), Bridges.Puzzle.Island(3, 4, 4), Bridges.Puzzle.Island(8, 2, 1),
                    Bridges.Puzzle.Island(1, 3, 3), Bridges.Puzzle.Island(5, 5, 2), Bridges.Puzzle.Island(3, 7, 1),
                    Bridges.Puzzle.Island(5, 8, 3), Bridges.Puzzle.Island(8, 8, 4), Bridges.Puzzle.Island(5, 3, 5),
                    Bridges.Puzzle.Island(8, 4, 4), Bridges.Puzzle.Island(5, 0, 2),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(7, 7, 4), Bridges.Puzzle.Island(5, 6, 2), Bridges.Puzzle.Island(2, 1, 1),
                    Bridges.Puzzle.Island(3, 5, 3), Bridges.Puzzle.Island(7, 2, 3), Bridges.Puzzle.Island(5, 2, 5),
                    Bridges.Puzzle.Island(0, 5, 3), Bridges.Puzzle.Island(3, 3, 1), Bridges.Puzzle.Island(0, 0, 4),
                    Bridges.Puzzle.Island(0, 2, 6), Bridges.Puzzle.Island(5, 4, 4), Bridges.Puzzle.Island(8, 5, 1),
                    Bridges.Puzzle.Island(2, 7, 3), Bridges.Puzzle.Island(5, 0, 2),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(5, 0, 2), Bridges.Puzzle.Island(1, 3, 5), Bridges.Puzzle.Island(1, 8, 1),
                    Bridges.Puzzle.Island(3, 8, 3), Bridges.Puzzle.Island(7, 8, 1), Bridges.Puzzle.Island(3, 3, 6),
                    Bridges.Puzzle.Island(4, 5, 2), Bridges.Puzzle.Island(1, 1, 1), Bridges.Puzzle.Island(8, 0, 3),
                    Bridges.Puzzle.Island(6, 5, 4), Bridges.Puzzle.Island(6, 2, 1), Bridges.Puzzle.Island(8, 5, 3),
                    Bridges.Puzzle.Island(8, 3, 5), Bridges.Puzzle.Island(1, 5, 3),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(3, 1, 4), Bridges.Puzzle.Island(1, 5, 1), Bridges.Puzzle.Island(3, 6, 4),
                    Bridges.Puzzle.Island(4, 3, 3), Bridges.Puzzle.Island(6, 0, 2), Bridges.Puzzle.Island(6, 6, 3),
                    Bridges.Puzzle.Island(1, 3, 2), Bridges.Puzzle.Island(6, 4, 3), Bridges.Puzzle.Island(0, 7, 2),
                    Bridges.Puzzle.Island(8, 6, 3), Bridges.Puzzle.Island(8, 3, 4), Bridges.Puzzle.Island(6, 2, 4),
                    Bridges.Puzzle.Island(0, 1, 4), Bridges.Puzzle.Island(3, 8, 1),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(0, 5, 4), Bridges.Puzzle.Island(7, 5, 2), Bridges.Puzzle.Island(8, 1, 2),
                    Bridges.Puzzle.Island(4, 3, 4), Bridges.Puzzle.Island(6, 8, 2), Bridges.Puzzle.Island(6, 1, 3),
                    Bridges.Puzzle.Island(4, 1, 2), Bridges.Puzzle.Island(0, 8, 3), Bridges.Puzzle.Island(4, 5, 5),
                    Bridges.Puzzle.Island(0, 2, 4), Bridges.Puzzle.Island(3, 8, 2), Bridges.Puzzle.Island(2, 0, 2),
                    Bridges.Puzzle.Island(2, 2, 4), Bridges.Puzzle.Island(6, 3, 3),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(5, 1, 3), Bridges.Puzzle.Island(5, 8, 3), Bridges.Puzzle.Island(1, 5, 2),
                    Bridges.Puzzle.Island(8, 5, 1), Bridges.Puzzle.Island(7, 8, 3), Bridges.Puzzle.Island(6, 5, 2),
                    Bridges.Puzzle.Island(4, 5, 2), Bridges.Puzzle.Island(7, 2, 3), Bridges.Puzzle.Island(7, 0, 1),
                    Bridges.Puzzle.Island(3, 7, 4), Bridges.Puzzle.Island(0, 3, 2), Bridges.Puzzle.Island(1, 1, 2),
                    Bridges.Puzzle.Island(3, 1, 4), Bridges.Puzzle.Island(0, 7, 4),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(6, 3, 1), Bridges.Puzzle.Island(4, 1, 4), Bridges.Puzzle.Island(4, 6, 4),
                    Bridges.Puzzle.Island(7, 0, 2), Bridges.Puzzle.Island(0, 1, 3), Bridges.Puzzle.Island(0, 4, 3),
                    Bridges.Puzzle.Island(7, 6, 4), Bridges.Puzzle.Island(2, 6, 3), Bridges.Puzzle.Island(2, 2, 2),
                    Bridges.Puzzle.Island(5, 8, 3), Bridges.Puzzle.Island(8, 8, 3), Bridges.Puzzle.Island(8, 4, 3),
                    Bridges.Puzzle.Island(4, 3, 4), Bridges.Puzzle.Island(1, 8, 1),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(7, 4, 1), Bridges.Puzzle.Island(5, 2, 5), Bridges.Puzzle.Island(5, 4, 3),
                    Bridges.Puzzle.Island(1, 5, 2), Bridges.Puzzle.Island(8, 8, 2), Bridges.Puzzle.Island(5, 0, 3),
                    Bridges.Puzzle.Island(0, 2, 2), Bridges.Puzzle.Island(5, 8, 4), Bridges.Puzzle.Island(3, 0, 3),
                    Bridges.Puzzle.Island(3, 6, 2), Bridges.Puzzle.Island(3, 3, 3), Bridges.Puzzle.Island(8, 2, 1),
                    Bridges.Puzzle.Island(2, 8, 2), Bridges.Puzzle.Island(1, 0, 3),
                )
            ),
            Bridges.Puzzle(
                9, 9,
                listOf(
                    Bridges.Puzzle.Island(5, 2, 3), Bridges.Puzzle.Island(1, 6, 2), Bridges.Puzzle.Island(5, 4, 6),
                    Bridges.Puzzle.Island(7, 7, 2), Bridges.Puzzle.Island(5, 8, 2), Bridges.Puzzle.Island(2, 8, 4),
                    Bridges.Puzzle.Island(1, 4, 2), Bridges.Puzzle.Island(7, 0, 2), Bridges.Puzzle.Island(2, 0, 3),
                    Bridges.Puzzle.Island(5, 6, 3), Bridges.Puzzle.Island(3, 6, 3), Bridges.Puzzle.Island(7, 5, 3),
                    Bridges.Puzzle.Island(2, 2, 4), Bridges.Puzzle.Island(0, 8, 1),
                )
            ),
        ),
    )

    val total: Int get() = LEVELS.sumOf { it.size }
}
