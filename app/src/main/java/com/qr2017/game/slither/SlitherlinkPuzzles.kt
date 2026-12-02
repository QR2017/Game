package com.qr2017.game.slither

/**
 * 数回题目。**由 tools/slither_gen.py 生成，不要手改。**
 *
 * 每道题都用求解器枚举过，**恰好一个解**才收 —— 数回出多解题，
 * 玩家画到一半会发现两种连法都能闭合，题目就废了。
 *
 * 重新生成：`python3 tools/slither_gen.py`
 */
object SlitherlinkPuzzles {

    val levelNames = listOf("5×5", "7×7", "9×9")

    /** 三档，每档若干题。每档一份榜。 */
    val LEVELS: List<List<Slitherlink.Puzzle>> = listOf(
        // ---- 5×5 ----
        listOf(
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(2, 0, 0), Slitherlink.Clue(2, 3, 3), Slitherlink.Clue(2, 4, 2), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 3, 1), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 4, 3)),
                listOf(13, 17, 19, 22, 23, 29, 45, 46, 50, 53, 58, 59)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(1, 1, 2), Slitherlink.Clue(1, 3, 2), Slitherlink.Clue(1, 4, 0), Slitherlink.Clue(2, 1, 3), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 3, 2), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(4, 0, 1), Slitherlink.Clue(4, 4, 0)),
                listOf(7, 11, 13, 16, 21, 23, 26, 27, 38, 39, 43, 46, 50, 52, 55, 57)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(2, 0, 1), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(4, 1, 2), Slitherlink.Clue(4, 2, 3), Slitherlink.Clue(4, 4, 0)),
                listOf(15, 21, 22, 25, 26, 27, 48, 49, 54, 57)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 3), Slitherlink.Clue(0, 1, 3), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(1, 3, 1), Slitherlink.Clue(2, 3, 1), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 1, 1), Slitherlink.Clue(3, 2, 2), Slitherlink.Clue(4, 1, 1), Slitherlink.Clue(4, 4, 0)),
                listOf(0, 2, 6, 10, 11, 27, 30, 31, 32, 33, 36, 39, 44, 45, 50, 51, 56, 57)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 1), Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(1, 3, 0), Slitherlink.Clue(2, 1, 1), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(3, 0, 2), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 0, 3), Slitherlink.Clue(4, 1, 1), Slitherlink.Clue(4, 4, 0)),
                listOf(5, 25, 36, 37, 42, 43, 48, 49, 54, 55)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 2, 2), Slitherlink.Clue(1, 0, 3), Slitherlink.Clue(1, 1, 1), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(1, 4, 3), Slitherlink.Clue(2, 1, 2), Slitherlink.Clue(2, 2, 3), Slitherlink.Clue(2, 3, 2), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 4, 0)),
                listOf(1, 2, 5, 8, 9, 10, 11, 13, 14, 17, 31, 33, 36, 41, 44, 45)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(1, 0, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 2, 1), Slitherlink.Clue(2, 3, 2), Slitherlink.Clue(2, 4, 2), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 2, 1), Slitherlink.Clue(3, 4, 2), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 4, 1)),
                listOf(13, 14, 23, 24, 45, 47, 51, 53)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 2, 1), Slitherlink.Clue(1, 0, 2), Slitherlink.Clue(1, 3, 0), Slitherlink.Clue(2, 0, 3), Slitherlink.Clue(2, 1, 2), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(3, 0, 1), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 3, 0)),
                listOf(1, 5, 11, 15, 31, 32, 36, 38, 42, 43)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 0, 3), Slitherlink.Clue(0, 1, 2), Slitherlink.Clue(0, 3, 2), Slitherlink.Clue(1, 3, 3), Slitherlink.Clue(1, 4, 2), Slitherlink.Clue(2, 0, 2), Slitherlink.Clue(2, 1, 3), Slitherlink.Clue(2, 3, 1), Slitherlink.Clue(2, 4, 2), Slitherlink.Clue(3, 0, 1), Slitherlink.Clue(3, 1, 2), Slitherlink.Clue(3, 2, 1), Slitherlink.Clue(3, 3, 1), Slitherlink.Clue(4, 1, 2), Slitherlink.Clue(4, 3, 1)),
                listOf(0, 2, 3, 4, 8, 9, 13, 14, 16, 21, 22, 23, 24, 25, 30, 31, 32, 35, 36, 37, 38, 39, 42, 43, 44, 47, 48, 53, 54, 55)
            ),
            Slitherlink.Puzzle(
                5, 5,
                listOf(Slitherlink.Clue(0, 1, 3), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(1, 2, 2), Slitherlink.Clue(2, 0, 1), Slitherlink.Clue(2, 1, 1), Slitherlink.Clue(2, 2, 2), Slitherlink.Clue(2, 3, 1), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(3, 0, 1), Slitherlink.Clue(3, 1, 3), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 1, 1), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 4, 0)),
                listOf(1, 7, 17, 21, 31, 32, 37, 39, 43, 45, 49, 50)
            )
        ),
        // ---- 7×7 ----
        listOf(
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 5, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 6, 0), Slitherlink.Clue(3, 4, 2), Slitherlink.Clue(4, 4, 2), Slitherlink.Clue(5, 2, 0), Slitherlink.Clue(5, 3, 2), Slitherlink.Clue(5, 5, 1), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(6, 4, 2)),
                listOf(25, 26, 33, 45, 52, 53, 84, 86, 92, 93, 100, 101, 107, 109)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(2, 5, 0), Slitherlink.Clue(3, 0, 3), Slitherlink.Clue(3, 2, 3), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 2, 1), Slitherlink.Clue(5, 0, 0), Slitherlink.Clue(5, 1, 0)),
                listOf(21, 22, 23, 28, 29, 30, 80, 83)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 3, 1), Slitherlink.Clue(0, 5, 2), Slitherlink.Clue(1, 0, 0), Slitherlink.Clue(1, 3, 1), Slitherlink.Clue(1, 6, 2), Slitherlink.Clue(2, 0, 2), Slitherlink.Clue(2, 3, 2), Slitherlink.Clue(2, 5, 2), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 5, 1), Slitherlink.Clue(3, 6, 3), Slitherlink.Clue(4, 1, 2), Slitherlink.Clue(4, 2, 2), Slitherlink.Clue(4, 4, 0), Slitherlink.Clue(5, 3, 1), Slitherlink.Clue(5, 4, 0), Slitherlink.Clue(5, 5, 1), Slitherlink.Clue(6, 0, 0), Slitherlink.Clue(6, 1, 1), Slitherlink.Clue(6, 2, 3), Slitherlink.Clue(6, 3, 1), Slitherlink.Clue(6, 5, 3)),
                listOf(4, 5, 6, 11, 12, 15, 16, 17, 19, 21, 25, 27, 28, 29, 34, 37, 44, 47, 51, 52, 53, 55, 60, 63, 70, 71, 73, 76, 77, 79, 80, 86, 90, 95, 99, 103, 106, 109, 110, 111)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 2, 2), Slitherlink.Clue(0, 5, 3), Slitherlink.Clue(1, 0, 0), Slitherlink.Clue(1, 1, 1), Slitherlink.Clue(1, 2, 2), Slitherlink.Clue(1, 4, 1), Slitherlink.Clue(1, 5, 3), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 3, 3), Slitherlink.Clue(2, 6, 1), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 2, 1), Slitherlink.Clue(3, 6, 1), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 1), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(5, 2, 3), Slitherlink.Clue(5, 3, 3), Slitherlink.Clue(5, 4, 2), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(6, 0, 1), Slitherlink.Clue(6, 2, 1), Slitherlink.Clue(6, 3, 2), Slitherlink.Clue(6, 4, 2), Slitherlink.Clue(6, 6, 0)),
                listOf(2, 3, 4, 5, 12, 16, 17, 19, 24, 31, 33, 37, 43, 45, 50, 51, 52, 53, 58, 62, 66, 69, 76, 78, 83, 86, 92, 93, 98, 99, 100, 101, 105, 109)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 0, 1), Slitherlink.Clue(0, 1, 1), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(1, 0, 2), Slitherlink.Clue(1, 1, 2), Slitherlink.Clue(1, 2, 2), Slitherlink.Clue(1, 3, 1), Slitherlink.Clue(1, 5, 1), Slitherlink.Clue(2, 2, 1), Slitherlink.Clue(2, 4, 2), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 3, 1), Slitherlink.Clue(3, 6, 1), Slitherlink.Clue(4, 5, 1), Slitherlink.Clue(5, 0, 1), Slitherlink.Clue(5, 3, 3), Slitherlink.Clue(5, 5, 3), Slitherlink.Clue(5, 6, 2), Slitherlink.Clue(6, 0, 2), Slitherlink.Clue(6, 1, 1), Slitherlink.Clue(6, 2, 2), Slitherlink.Clue(6, 3, 2), Slitherlink.Clue(6, 4, 3)),
                listOf(7, 8, 16, 17, 19, 20, 32, 38, 40, 49, 50, 51, 53, 55, 64, 66, 72, 76, 77, 79, 80, 84, 85, 87, 88, 95, 96, 99, 100, 101, 102, 103, 104, 107, 108, 109, 110, 111)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 6, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 4, 1), Slitherlink.Clue(1, 6, 1), Slitherlink.Clue(2, 0, 0), Slitherlink.Clue(2, 2, 1), Slitherlink.Clue(2, 3, 2), Slitherlink.Clue(2, 4, 3), Slitherlink.Clue(2, 5, 1), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 3, 2), Slitherlink.Clue(3, 6, 0), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 5, 1), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(5, 0, 0), Slitherlink.Clue(5, 1, 0), Slitherlink.Clue(5, 5, 0), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(6, 1, 0), Slitherlink.Clue(6, 2, 0), Slitherlink.Clue(6, 5, 0), Slitherlink.Clue(6, 6, 0)),
                listOf(4, 10, 12, 18, 19, 25, 31, 39, 60, 61, 67, 70, 75, 76, 83, 85, 92, 93)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(1, 0, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 3, 0), Slitherlink.Clue(1, 5, 0), Slitherlink.Clue(1, 6, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 6, 0), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 4, 1), Slitherlink.Clue(3, 5, 3), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 5, 2), Slitherlink.Clue(4, 6, 1), Slitherlink.Clue(5, 0, 0), Slitherlink.Clue(5, 1, 0), Slitherlink.Clue(5, 3, 0), Slitherlink.Clue(6, 0, 0), Slitherlink.Clue(6, 1, 0), Slitherlink.Clue(6, 3, 1), Slitherlink.Clue(6, 5, 2)),
                listOf(26, 46, 53, 54, 85, 86, 93, 94, 101, 102, 108, 110)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(1, 4, 0), Slitherlink.Clue(1, 5, 0), Slitherlink.Clue(1, 6, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(2, 5, 0), Slitherlink.Clue(3, 6, 0), Slitherlink.Clue(4, 0, 1), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(5, 0, 3), Slitherlink.Clue(5, 2, 2), Slitherlink.Clue(5, 3, 2), Slitherlink.Clue(5, 4, 3), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(6, 1, 2), Slitherlink.Clue(6, 4, 1)),
                listOf(35, 37, 38, 39, 43, 45, 46, 49, 50, 51, 96, 97, 98, 101, 104, 107)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 2, 3), Slitherlink.Clue(0, 6, 0), Slitherlink.Clue(1, 0, 0), Slitherlink.Clue(1, 2, 2), Slitherlink.Clue(1, 4, 2), Slitherlink.Clue(1, 6, 0), Slitherlink.Clue(2, 0, 0), Slitherlink.Clue(2, 3, 3), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(2, 6, 0), Slitherlink.Clue(3, 1, 0), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 5, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 5, 0), Slitherlink.Clue(5, 0, 0), Slitherlink.Clue(5, 1, 0), Slitherlink.Clue(5, 3, 0), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(6, 0, 0), Slitherlink.Clue(6, 3, 0)),
                listOf(2, 3, 4, 9, 11, 24, 58, 61, 67, 68, 75, 76)
            ),
            Slitherlink.Puzzle(
                7, 7,
                listOf(Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(0, 6, 0), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(2, 6, 0), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 5, 1), Slitherlink.Clue(3, 6, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 4, 1), Slitherlink.Clue(4, 6, 2), Slitherlink.Clue(5, 1, 0), Slitherlink.Clue(5, 6, 2), Slitherlink.Clue(6, 4, 3), Slitherlink.Clue(6, 6, 2)),
                listOf(33, 41, 46, 53, 54, 55, 93, 94, 101, 103, 108, 111)
            )
        ),
        // ---- 9×9 ----
        listOf(
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 2, 1), Slitherlink.Clue(0, 3, 3), Slitherlink.Clue(0, 5, 0), Slitherlink.Clue(0, 6, 0), Slitherlink.Clue(0, 7, 0), Slitherlink.Clue(1, 2, 1), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(2, 7, 0), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(3, 5, 0), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 4, 0), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(6, 4, 0), Slitherlink.Clue(7, 1, 0), Slitherlink.Clue(7, 3, 0), Slitherlink.Clue(8, 3, 0)),
                listOf(3, 13, 21, 22, 93, 94, 103, 105)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 5, 0), Slitherlink.Clue(1, 7, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 8, 0), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 1, 1), Slitherlink.Clue(4, 4, 0), Slitherlink.Clue(5, 0, 1), Slitherlink.Clue(5, 2, 2), Slitherlink.Clue(5, 4, 0), Slitherlink.Clue(5, 5, 0), Slitherlink.Clue(5, 8, 0), Slitherlink.Clue(6, 0, 1), Slitherlink.Clue(6, 2, 3), Slitherlink.Clue(7, 0, 0), Slitherlink.Clue(7, 1, 1), Slitherlink.Clue(7, 5, 0), Slitherlink.Clue(8, 1, 0)),
                listOf(46, 56, 64, 65, 141, 142, 151, 153)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(1, 7, 0), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 5, 0), Slitherlink.Clue(2, 6, 1), Slitherlink.Clue(2, 7, 0), Slitherlink.Clue(3, 0, 0), Slitherlink.Clue(3, 4, 1), Slitherlink.Clue(3, 5, 2), Slitherlink.Clue(3, 7, 1), Slitherlink.Clue(3, 8, 1), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 1, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 3, 1), Slitherlink.Clue(5, 2, 0), Slitherlink.Clue(5, 3, 0), Slitherlink.Clue(5, 7, 2), Slitherlink.Clue(5, 8, 2), Slitherlink.Clue(6, 1, 0), Slitherlink.Clue(6, 3, 0), Slitherlink.Clue(6, 5, 0), Slitherlink.Clue(6, 8, 1), Slitherlink.Clue(7, 2, 0), Slitherlink.Clue(7, 7, 0), Slitherlink.Clue(8, 7, 0)),
                listOf(33, 40, 41, 44, 49, 50, 52, 60, 61, 62, 126, 127, 134, 137, 138, 139, 146, 149)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 5, 2), Slitherlink.Clue(1, 1, 0), Slitherlink.Clue(1, 4, 3), Slitherlink.Clue(1, 5, 1), Slitherlink.Clue(1, 7, 1), Slitherlink.Clue(1, 8, 3), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(2, 7, 1), Slitherlink.Clue(2, 8, 1), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 7, 0), Slitherlink.Clue(3, 8, 0), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(4, 7, 0), Slitherlink.Clue(5, 0, 0), Slitherlink.Clue(5, 2, 0), Slitherlink.Clue(5, 4, 0), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(5, 8, 0), Slitherlink.Clue(6, 0, 0), Slitherlink.Clue(6, 1, 0), Slitherlink.Clue(6, 2, 0), Slitherlink.Clue(6, 6, 0), Slitherlink.Clue(7, 2, 0), Slitherlink.Clue(7, 3, 0), Slitherlink.Clue(7, 4, 0), Slitherlink.Clue(7, 6, 0), Slitherlink.Clue(7, 7, 0), Slitherlink.Clue(7, 8, 0), Slitherlink.Clue(8, 1, 0), Slitherlink.Clue(8, 2, 0), Slitherlink.Clue(8, 3, 0), Slitherlink.Clue(8, 4, 0), Slitherlink.Clue(8, 6, 0)),
                listOf(5, 6, 7, 13, 17, 22, 23, 24, 25, 26, 95, 98, 104, 109)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 3, 3), Slitherlink.Clue(0, 4, 2), Slitherlink.Clue(0, 8, 0), Slitherlink.Clue(1, 2, 0), Slitherlink.Clue(1, 5, 3), Slitherlink.Clue(1, 6, 2), Slitherlink.Clue(1, 7, 2), Slitherlink.Clue(1, 8, 1), Slitherlink.Clue(2, 0, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(2, 5, 3), Slitherlink.Clue(2, 6, 0), Slitherlink.Clue(2, 8, 2), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 7, 1), Slitherlink.Clue(4, 0, 0), Slitherlink.Clue(4, 3, 0), Slitherlink.Clue(4, 8, 1), Slitherlink.Clue(5, 1, 0), Slitherlink.Clue(5, 2, 0), Slitherlink.Clue(5, 4, 0), Slitherlink.Clue(5, 5, 0), Slitherlink.Clue(5, 6, 0), Slitherlink.Clue(5, 7, 0), Slitherlink.Clue(6, 4, 0), Slitherlink.Clue(6, 5, 0), Slitherlink.Clue(6, 8, 0), Slitherlink.Clue(7, 3, 0), Slitherlink.Clue(7, 7, 0), Slitherlink.Clue(8, 3, 0), Slitherlink.Clue(8, 6, 0), Slitherlink.Clue(8, 7, 0), Slitherlink.Clue(8, 8, 0)),
                listOf(3, 4, 5, 6, 12, 13, 14, 23, 25, 26, 32, 42, 43, 44, 93, 97, 106, 107, 115, 119, 126, 129)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 4, 1), Slitherlink.Clue(0, 5, 3), Slitherlink.Clue(0, 6, 3), Slitherlink.Clue(0, 8, 3), Slitherlink.Clue(1, 6, 2), Slitherlink.Clue(2, 6, 1), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 6, 0), Slitherlink.Clue(4, 2, 0), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(5, 5, 0), Slitherlink.Clue(6, 0, 0), Slitherlink.Clue(6, 3, 0), Slitherlink.Clue(6, 8, 0), Slitherlink.Clue(7, 1, 0), Slitherlink.Clue(7, 7, 0)),
                listOf(5, 7, 8, 15, 17, 23, 24, 25, 95, 96, 97, 99, 105, 108)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 0, 0), Slitherlink.Clue(0, 3, 0), Slitherlink.Clue(0, 4, 0), Slitherlink.Clue(0, 7, 0), Slitherlink.Clue(1, 4, 0), Slitherlink.Clue(2, 1, 0), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 3, 0), Slitherlink.Clue(2, 4, 0), Slitherlink.Clue(2, 5, 0), Slitherlink.Clue(2, 6, 1), Slitherlink.Clue(2, 7, 1), Slitherlink.Clue(3, 4, 0), Slitherlink.Clue(4, 5, 1), Slitherlink.Clue(4, 8, 2), Slitherlink.Clue(5, 2, 0), Slitherlink.Clue(5, 3, 0), Slitherlink.Clue(5, 7, 3), Slitherlink.Clue(5, 8, 3), Slitherlink.Clue(6, 2, 0), Slitherlink.Clue(6, 6, 1), Slitherlink.Clue(6, 7, 0), Slitherlink.Clue(7, 0, 0), Slitherlink.Clue(7, 5, 0), Slitherlink.Clue(8, 1, 0)),
                listOf(33, 34, 44, 52, 60, 62, 126, 128, 136, 139, 146, 147, 148, 149)
            ),
            Slitherlink.Puzzle(
                9, 9,
                listOf(Slitherlink.Clue(0, 1, 0), Slitherlink.Clue(0, 2, 0), Slitherlink.Clue(0, 4, 1), Slitherlink.Clue(0, 6, 1), Slitherlink.Clue(0, 8, 0), Slitherlink.Clue(1, 3, 0), Slitherlink.Clue(1, 4, 1), Slitherlink.Clue(1, 8, 0), Slitherlink.Clue(2, 2, 0), Slitherlink.Clue(2, 4, 1), Slitherlink.Clue(2, 6, 1), Slitherlink.Clue(3, 2, 0), Slitherlink.Clue(3, 3, 0), Slitherlink.Clue(3, 4, 1), Slitherlink.Clue(4, 6, 0), Slitherlink.Clue(5, 5, 0), Slitherlink.Clue(6, 2, 0), Slitherlink.Clue(6, 6, 0), Slitherlink.Clue(7, 6, 0), Slitherlink.Clue(8, 3, 0), Slitherlink.Clue(8, 4, 0), Slitherlink.Clue(8, 6, 0), Slitherlink.Clue(8, 8, 0)),
                listOf(5, 41, 95, 96, 105, 106, 115, 116, 125, 126)
            )
        )
    )
}
