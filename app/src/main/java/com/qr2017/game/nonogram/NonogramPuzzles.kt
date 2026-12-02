package com.qr2017.game.nonogram

/**
 * 数织题目。**本文件由 tools/nono_gen.py 生成，不要手改。**
 *
 * 每道题都经过离线求解器验证「恰好一个解」——
 * 数织一旦有多解，玩家按逻辑推到一半会发现两条路都通，题目就废了。
 */
object NonogramPuzzles {

    /** 5×5，12 题，全部经离线求解器验证唯一解。 */
    val SMALL: List<Puzzle> = listOf(
        Puzzle(
            rows = listOf(listOf(5), listOf(1, 1), listOf(3), listOf(2, 1), listOf(1, 1, 1)),
            cols = listOf(listOf(5), listOf(1, 2), listOf(1, 1, 1), listOf(2), listOf(1, 2)),
            solution = "1111110010111001100110101"
        ),
        Puzzle(
            rows = listOf(listOf(4), listOf(1, 1), listOf(3), listOf(1), listOf(1, 1)),
            cols = listOf(listOf(), listOf(1, 1, 1), listOf(3), listOf(1, 1), listOf(2, 2)),
            solution = "0111100101011100000101001"
        ),
        Puzzle(
            rows = listOf(listOf(2), listOf(3, 1), listOf(3), listOf(1, 1), listOf(2)),
            cols = listOf(listOf(3), listOf(2), listOf(3), listOf(1, 1), listOf(2, 1)),
            solution = "0001111101111001010000011"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1), listOf(1, 1), listOf(1), listOf(2, 2), listOf(2, 2)),
            cols = listOf(listOf(4), listOf(2), listOf(1), listOf(2), listOf(2, 2)),
            solution = "0010110001100001101111011"
        ),
        Puzzle(
            rows = listOf(listOf(1, 2), listOf(2), listOf(1, 2), listOf(3), listOf(1, 1)),
            cols = listOf(listOf(2, 1), listOf(2, 1), listOf(2), listOf(1, 3), listOf(1)),
            solution = "0101111000101100111010010"
        ),
        Puzzle(
            rows = listOf(listOf(1), listOf(1, 1), listOf(5), listOf(1, 1), listOf(1, 1)),
            cols = listOf(listOf(3), listOf(1), listOf(3, 1), listOf(2), listOf(2)),
            solution = "0010000101111111001010100"
        ),
        Puzzle(
            rows = listOf(listOf(1), listOf(1), listOf(5), listOf(1, 3), listOf(5)),
            cols = listOf(listOf(4), listOf(1, 1, 1), listOf(3), listOf(3), listOf(3)),
            solution = "0100010000111111011111111"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1), listOf(2, 1), listOf(4), listOf(4), listOf(1, 1, 1)),
            cols = listOf(listOf(1, 1, 1), listOf(3), listOf(4), listOf(2), listOf(2, 2)),
            solution = "1000101101111100111110101"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1), listOf(3, 1), listOf(1, 2), listOf(1), listOf(2)),
            cols = listOf(listOf(4), listOf(1), listOf(2), listOf(1, 1, 1), listOf(1, 1)),
            solution = "1001011101101101000000011"
        ),
        Puzzle(
            rows = listOf(listOf(1, 2), listOf(1), listOf(1, 2), listOf(1, 3), listOf(3)),
            cols = listOf(listOf(1, 1), listOf(1), listOf(2), listOf(1, 3), listOf(5)),
            solution = "1001100001010111011100111"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1), listOf(2), listOf(1, 1), listOf(1), listOf(5)),
            cols = listOf(listOf(1, 2), listOf(3, 1), listOf(1), listOf(1, 1, 1), listOf(1)),
            solution = "0101011000010101000011111"
        ),
        Puzzle(
            rows = listOf(listOf(2), listOf(1, 1), listOf(1, 2), listOf(2, 1), listOf(2, 1)),
            cols = listOf(listOf(1), listOf(1, 2), listOf(3), listOf(3), listOf(1, 2)),
            solution = "0001101010101100110101101"
        )
    )

    /** 10×10，12 题，全部经离线求解器验证唯一解。 */
    val MEDIUM: List<Puzzle> = listOf(
        Puzzle(
            rows = listOf(listOf(1, 2, 5), listOf(1, 2, 3), listOf(5, 2), listOf(3, 2, 3), listOf(1, 1, 1, 1, 1), listOf(4, 2), listOf(1, 6), listOf(1, 4, 1), listOf(1, 3, 3), listOf(2, 1)),
            cols = listOf(listOf(5, 2), listOf(2, 1), listOf(4, 1, 2), listOf(3, 2, 3), listOf(2, 4), listOf(1, 5), listOf(1, 1, 2), listOf(5, 1, 2), listOf(2, 1, 2, 1), listOf(2, 6)),
            solution = "1011011111101100011111111011001110110111100101010100111100110100111111100111100110111001110011000100"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1, 4), listOf(3, 2, 1), listOf(2, 1, 2, 1), listOf(1, 2, 1, 1), listOf(1, 1, 2), listOf(2, 1, 1, 1), listOf(2, 4), listOf(5, 2, 1), listOf(1, 4, 1), listOf(1, 2, 1, 2)),
            cols = listOf(listOf(3, 5), listOf(7), listOf(1, 3), listOf(1, 1, 1, 3), listOf(1, 1, 2), listOf(4, 2), listOf(1, 1, 2), listOf(1, 5), listOf(2, 1, 1, 1), listOf(1, 2, 5)),
            solution = "1001001111111011001011010110010100110101010001011011010001011100001111111110110110111100011011010011"
        ),
        Puzzle(
            rows = listOf(listOf(2, 1, 2, 2), listOf(3, 2, 1, 1), listOf(4, 1, 1), listOf(2, 2, 1), listOf(3, 3), listOf(3, 1, 1, 1), listOf(6, 1, 1), listOf(3, 2, 1, 1), listOf(3, 2, 2), listOf(4, 2)),
            cols = listOf(listOf(3, 4), listOf(3, 5), listOf(2, 6), listOf(1, 3, 1, 1), listOf(1, 1, 5), listOf(2, 4), listOf(1, 1), listOf(8), listOf(1, 1, 2), listOf(8, 1)),
            solution = "1101011011111011010111110001010001101101011100011111101001011111110101111011010111101101100011110011"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1, 4), listOf(1, 2, 2), listOf(4, 1), listOf(1, 2, 2), listOf(2, 3, 1), listOf(8), listOf(1, 1, 2), listOf(1, 8), listOf(1, 7), listOf(3, 2, 1)),
            cols = listOf(listOf(1, 3, 2), listOf(1, 1, 2), listOf(2, 1, 1, 1), listOf(1, 2, 5), listOf(2, 2, 3), listOf(2, 5), listOf(1, 2, 3), listOf(3, 5), listOf(2, 1, 3), listOf(2, 3)),
            solution = "0101011110100011011001111001001011000011110011100111111111000001010110101111111110011111110011101101"
        ),
        Puzzle(
            rows = listOf(listOf(2, 2, 2, 1), listOf(1, 4, 1, 1), listOf(6, 2), listOf(4, 1, 2), listOf(8), listOf(2, 3, 1), listOf(5, 2), listOf(2, 3, 1), listOf(2, 2, 1), listOf(1, 2)),
            cols = listOf(listOf(3), listOf(1, 5), listOf(8), listOf(5, 4), listOf(7), listOf(2, 4), listOf(1, 3, 3), listOf(3, 1, 3), listOf(5), listOf(2, 1, 3)),
            solution = "1101101101101111010111111101100111101011011111111001101110100111110011001101110100110011010001001100"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1, 3), listOf(1, 5), listOf(1, 1), listOf(1, 2, 1), listOf(1, 1), listOf(1, 1, 1, 2), listOf(2, 2, 1), listOf(4), listOf(3, 2, 3), listOf(2, 3)),
            cols = listOf(listOf(2, 1, 1, 1), listOf(1, 1), listOf(1, 1, 2, 2), listOf(2, 1, 1), listOf(1), listOf(1, 6), listOf(2, 1, 2, 1), listOf(2, 1, 3), listOf(2, 1, 2), listOf(1, 2, 1)),
            solution = "1010001110100001111101010000001011001000000001010010100100110011011001000001111011101101110011011100"
        ),
        Puzzle(
            rows = listOf(listOf(3, 1), listOf(2, 1, 2), listOf(1, 1, 1, 1), listOf(5, 2), listOf(2, 4), listOf(2, 2), listOf(3, 1), listOf(3, 3), listOf(2, 2, 1), listOf(1, 2, 2)),
            cols = listOf(listOf(3, 3), listOf(2, 2, 2), listOf(1, 3, 1), listOf(1, 1, 1), listOf(5, 2), listOf(1, 2, 3), listOf(1, 1, 2), listOf(1, 1, 1, 1), listOf(3, 2, 1), listOf(1, 1, 1)),
            solution = "1110001000110001011010101000100111110011011011110000011000110000111010111001110011001100011001100110"
        ),
        Puzzle(
            rows = listOf(listOf(4, 1, 1), listOf(1, 2, 3), listOf(1, 1, 3), listOf(1, 1, 3, 2), listOf(3, 2, 2), listOf(1, 2, 2, 1), listOf(3, 1, 1), listOf(1, 2, 1), listOf(1, 1, 1, 2), listOf(1, 1)),
            cols = listOf(listOf(7), listOf(1, 1, 3), listOf(1, 3, 1), listOf(2, 1, 3), listOf(1, 1, 1, 1), listOf(1, 2), listOf(4, 1), listOf(3, 1), listOf(4, 2), listOf(6, 2)),
            solution = "1111010100100110011110100001111010111011111001101110011011011110001001010110001001010010110001000001"
        ),
        Puzzle(
            rows = listOf(listOf(1, 5), listOf(2, 2), listOf(3, 1), listOf(1, 3, 1, 1), listOf(1, 2, 2), listOf(1, 3, 2), listOf(2, 1, 1, 1), listOf(2, 3, 1), listOf(1, 1, 2, 1), listOf(1, 1, 3)),
            cols = listOf(listOf(1, 3, 1), listOf(2, 2, 1), listOf(2, 1, 1), listOf(3, 1), listOf(1, 2, 5), listOf(1, 1, 1, 1), listOf(1, 1, 1, 2), listOf(1, 1, 1, 2), listOf(2, 3, 1), listOf(2, 4)),
            solution = "0100111110110000001100011100011011101010101100011010001110110110100101110111000100101011010100101110"
        ),
        Puzzle(
            rows = listOf(listOf(1, 2, 1), listOf(2, 4), listOf(2, 5), listOf(1, 1, 3), listOf(2, 2, 1), listOf(1, 2), listOf(5, 3), listOf(1, 1, 1, 1), listOf(2, 1, 1, 1), listOf(2, 1, 3)),
            cols = listOf(listOf(1, 3, 1, 1), listOf(1, 1, 4), listOf(2, 1, 1, 1), listOf(3, 1, 1, 1), listOf(1, 1, 2, 1), listOf(2, 1), listOf(3, 1, 3), listOf(3, 2, 1), listOf(1, 1, 2, 2), listOf(1, 2)),
            solution = "1011001000001101111011011111001010000111110110100000000101101111100111010010100111010010100110101110"
        ),
        Puzzle(
            rows = listOf(listOf(1, 2), listOf(4, 1, 3), listOf(6, 3), listOf(2, 1, 4), listOf(2, 4, 1), listOf(8), listOf(1, 1, 1, 1), listOf(1, 1, 3, 2), listOf(5, 1), listOf(4, 1, 1)),
            cols = listOf(listOf(5, 2, 1), listOf(5, 1), listOf(2, 1, 1, 1), listOf(5, 2), listOf(1, 2, 2), listOf(9), listOf(3, 2), listOf(3, 2, 1), listOf(6, 1), listOf(3, 4)),
            solution = "1000000011111101011111111101111101011110110111101001111111101000010101101011101100011111011111010001"
        ),
        Puzzle(
            rows = listOf(listOf(2, 2, 2), listOf(1, 2), listOf(1, 1, 2, 1), listOf(1, 1, 1, 2), listOf(3, 1, 2), listOf(1, 1, 2), listOf(1, 1, 2, 1), listOf(1, 1, 2, 1), listOf(3, 2, 1), listOf(4, 2)),
            cols = listOf(listOf(1, 2, 2, 1), listOf(1, 3), listOf(2, 2), listOf(2, 2, 1), listOf(2, 1, 2), listOf(1, 2, 1), listOf(8), listOf(2, 1, 1), listOf(1, 2, 1, 2), listOf(1, 3, 1)),
            solution = "1100011011000010110010001011011001001011001110101110100110001001011010010100110111101100100111100110"
        )
    )

    /** 15×15，10 题，全部经离线求解器验证唯一解。 */
    val LARGE: List<Puzzle> = listOf(
        Puzzle(
            rows = listOf(listOf(2, 2, 1, 3), listOf(2, 3, 4), listOf(1, 2, 8), listOf(5, 1, 1, 4), listOf(3, 4, 4), listOf(2, 2, 1, 7), listOf(1, 1, 1, 2), listOf(3, 1, 3, 1), listOf(1, 2, 2, 2), listOf(1, 2, 3, 1), listOf(1, 3, 1, 3, 1), listOf(2, 7, 2), listOf(5, 3, 1), listOf(4, 4, 3), listOf(1, 2, 3, 5)),
            cols = listOf(listOf(1, 8, 1), listOf(5, 1, 3), listOf(1, 2, 2, 1, 3), listOf(1, 4, 1, 1, 3), listOf(1, 2, 1, 2, 2), listOf(1, 1, 2, 1, 1), listOf(3, 2, 2, 2), listOf(5, 3, 4), listOf(1, 11), listOf(4, 1, 1, 5), listOf(2, 2, 2, 1), listOf(8, 1, 1), listOf(6, 2), listOf(1, 4, 4, 2), listOf(3, 1, 4)),
            solution = "000110110101110011001110111100010110111111110111110010101111011101111001111110110101111111100001001011000111001011101000101100011000011100011011100010101110101110010110001111111011111110011100001011110111100111101100111011111"
        ),
        Puzzle(
            rows = listOf(listOf(4, 1, 4, 1), listOf(1, 5, 1, 1), listOf(1, 1, 1, 3, 1), listOf(4, 1, 6), listOf(1, 2, 2, 4), listOf(1, 7, 3), listOf(5, 1, 1, 1, 1), listOf(2, 2, 1, 3), listOf(1, 2, 1, 3, 1), listOf(1, 1, 1, 1), listOf(2, 4, 2, 1), listOf(2, 6, 5), listOf(2, 3, 3, 1), listOf(1, 4, 1, 1, 1), listOf(3, 4, 4)),
            cols = listOf(listOf(1, 4, 1, 2, 1), listOf(2, 1, 2, 3, 1), listOf(1, 2, 4, 1, 1), listOf(2, 4, 1, 4), listOf(2, 4, 2, 1), listOf(1, 1, 8), listOf(4, 2, 5), listOf(1, 1, 3, 1), listOf(3, 1, 1, 1), listOf(2, 2, 3, 1), listOf(1, 2, 7), listOf(1, 4, 1, 3, 1), listOf(8, 1, 2), listOf(3, 2, 2, 1), listOf(1, 1, 1, 2, 3)),
            solution = "111100100111101010111110100100001010100011101111100101111110100110001101111101111111001110111110100100101011011000100111101101000111010010001001010000110011110011010110111111011111001101110111001100111100010101011101111011110"
        ),
        Puzzle(
            rows = listOf(listOf(3, 1, 2, 2, 1), listOf(2, 2, 3, 1, 2), listOf(5, 3, 1, 1), listOf(3, 1, 3, 4), listOf(2, 3, 4), listOf(3, 8, 1), listOf(4, 2, 5, 1), listOf(2, 3, 3), listOf(2, 1, 1, 1, 5), listOf(2, 1, 4, 1, 2), listOf(2, 1, 7, 1), listOf(1, 1, 1, 1, 2), listOf(6, 7), listOf(3, 1, 2), listOf(4, 1, 1)),
            cols = listOf(listOf(8, 1, 3), listOf(11, 3), listOf(1, 2, 2, 1, 4), listOf(3, 1, 1, 1, 1), listOf(4, 2, 1), listOf(1, 3, 1, 1), listOf(4, 3, 1), listOf(4, 1, 1, 2), listOf(11, 1), listOf(6, 5), listOf(3, 1, 1, 1), listOf(2, 4, 6), listOf(1, 2, 4, 1, 2), listOf(1, 1, 3, 2, 1), listOf(4, 8)),
            solution = "011101011001101110110011101011111110011100101111010011101111110011101111000111001111111101111101101111101110000111000111110101001011111011010111101011110010111111101001000100101011111111001111111111000000101100111100100000010"
        ),
        Puzzle(
            rows = listOf(listOf(2, 2, 1, 2), listOf(1, 1, 4), listOf(2, 1, 1, 3, 3), listOf(2, 3, 1, 1), listOf(1, 1, 5, 1), listOf(3, 5, 2), listOf(2, 1, 1, 2, 2), listOf(1, 2, 2, 4), listOf(1, 1, 1, 1, 1), listOf(8, 1), listOf(1, 3, 6), listOf(4, 1, 2, 1, 1), listOf(5, 4, 1, 1), listOf(2, 1, 1, 3), listOf(1, 4, 4)),
            cols = listOf(listOf(1, 1, 2, 2), listOf(4, 10), listOf(1, 2, 1, 3), listOf(1, 1, 4, 1), listOf(1, 2, 3, 3), listOf(1, 1, 3, 1), listOf(4, 1, 1, 1), listOf(1, 1, 5), listOf(6, 4, 1), listOf(2, 1, 1, 1, 3), listOf(5, 1, 1, 1), listOf(2, 4, 2, 1), listOf(4, 2, 1, 2), listOf(3, 2, 1), listOf(3, 1, 4, 3)),
            solution = "110110000001011010000000101111110100101110111011000111010100100000101111101111011111011000011010001011011010001101101111010010010000101011111111000001010111011111100111101011001001111110011110101011010000100111010111101111000"
        ),
        Puzzle(
            rows = listOf(listOf(1, 1, 4, 2), listOf(1, 1, 2, 4), listOf(7, 1, 1), listOf(3, 3), listOf(2, 1, 3, 1, 3), listOf(1, 2, 2, 1), listOf(6, 1, 2, 1), listOf(3, 2, 2, 2), listOf(2, 2, 4), listOf(1, 3, 2, 1, 1), listOf(4, 2, 1, 2), listOf(5), listOf(1, 3, 7), listOf(1, 2, 3, 3), listOf(1, 2, 1, 1)),
            cols = listOf(listOf(1, 3, 3, 1), listOf(1, 3, 1, 1, 1), listOf(1, 2, 2, 1), listOf(3, 2, 2, 1), listOf(3, 2, 2, 1, 1), listOf(1, 3, 2, 3), listOf(3, 1, 1, 1), listOf(1, 3, 2, 3, 1), listOf(4, 6), listOf(2, 7, 3), listOf(1, 4, 5), listOf(1, 2, 2), listOf(2, 4, 1, 2), listOf(3, 1, 1, 2, 2), listOf(1, 1, 1)),
            solution = "101000111100110000010101101111001111111010010001110011100000110101110100111100011000110100111111010110100011100110110110110011001111000100111001101010111100011010110000000011111000010111011111110100001101110111010011010010000"
        ),
        Puzzle(
            rows = listOf(listOf(2, 2, 1, 3), listOf(2, 1, 2, 1, 1), listOf(2, 1, 1, 2, 1), listOf(1, 1, 3, 2), listOf(2, 1, 2, 1, 1), listOf(3, 2, 4, 1), listOf(1, 1, 2, 1, 1), listOf(2, 1, 4), listOf(2, 3), listOf(1, 5, 3), listOf(1, 1, 3, 1), listOf(1, 2, 1, 2, 2), listOf(2, 1, 2), listOf(2, 3, 1), listOf(3, 4, 3)),
            cols = listOf(listOf(1, 2, 1, 1), listOf(1, 2, 1, 1), listOf(1, 3, 1, 2), listOf(4, 8), listOf(2, 2, 2, 1), listOf(1, 1, 3), listOf(2, 1, 2, 1), listOf(1, 2, 1, 3, 1), listOf(2, 1, 1, 1), listOf(1, 1, 5, 3), listOf(4, 3, 1, 1), listOf(3, 7, 1), listOf(1, 1, 1, 1, 1), listOf(1, 2, 1, 1, 1), listOf(4, 1, 2)),
            solution = "110011010000111000110101101001001100101011001000100010111011110100110010010111011000111101001010001101010001100010111100000110000111000100111110111000010101110001000101101011011000000110000100110001100000111001011100111100111"
        ),
        Puzzle(
            rows = listOf(listOf(1, 3, 4), listOf(1, 6, 2), listOf(1, 1, 3, 1), listOf(2, 7), listOf(3, 4, 3), listOf(1, 3, 1), listOf(1, 1, 2, 1), listOf(3, 1, 1, 1), listOf(2, 1, 2, 1), listOf(2, 1, 1, 3, 2), listOf(1, 4, 3, 1), listOf(6, 2, 2, 1), listOf(2, 1, 1, 3, 1), listOf(1, 1, 5, 1, 1), listOf(5, 1, 2)),
            cols = listOf(listOf(1, 1, 2, 6), listOf(1, 1, 1, 2, 1), listOf(3, 2, 2), listOf(1, 2, 6, 1), listOf(1, 4, 2, 2), listOf(3, 1, 1, 5), listOf(2, 1, 1, 2), listOf(4, 1, 3), listOf(1, 4, 1, 3), listOf(2, 2, 3, 1, 1), listOf(2, 2, 4, 1), listOf(1, 1, 4), listOf(2, 2, 1, 1, 1), listOf(4, 1, 2), listOf(1, 2, 1, 1)),
            solution = "100111000111100010001111110110101001110000010001100011111110011100011110111100011101000000100010011000010000111000010101000110100110001110101001110110101111000111010111111011001101110101011101000101011111001001111110100110000"
        ),
        Puzzle(
            rows = listOf(listOf(5, 4), listOf(3, 2, 2), listOf(3, 1, 1, 1), listOf(1, 2, 3, 1, 1), listOf(2, 2, 1), listOf(3, 3, 5), listOf(1, 4, 3, 2), listOf(1, 1, 4), listOf(3, 3, 2, 2), listOf(5, 1, 1, 2), listOf(6, 1, 1), listOf(4, 5, 1), listOf(6, 1, 3), listOf(2, 2, 3, 3), listOf(2, 1, 3, 2, 1)),
            cols = listOf(listOf(1, 1), listOf(1, 3, 3, 4), listOf(1, 1, 2, 7), listOf(2, 1, 8), listOf(2, 1, 2, 2, 3), listOf(2, 1, 2, 2), listOf(1, 2, 5, 1), listOf(1, 3, 1, 2, 2), listOf(10, 1, 2), listOf(2, 1, 2, 1, 1), listOf(1, 5, 2, 1), listOf(1, 2, 1, 2), listOf(1, 1, 2, 1, 2), listOf(1, 2, 3, 3), listOf(4, 1, 2)),
            solution = "011111011110000000111001100110111000101000001010110011100101011000011000001001110111011111010111101110110010100001111000011100111011011001111101010110001111110001010111100111110001011111100010111011011011101110011010111011010"
        ),
        Puzzle(
            rows = listOf(listOf(1, 4, 2, 1), listOf(8, 2, 2), listOf(4, 1, 4, 1, 1), listOf(2, 1, 1, 3, 1), listOf(1, 4, 3, 1), listOf(3, 2, 1, 2, 1), listOf(1, 3, 2, 3), listOf(1, 5, 5), listOf(2, 3, 1, 1, 4), listOf(1, 4, 1, 3), listOf(3, 3, 4), listOf(9, 2, 1), listOf(3, 1, 4), listOf(1, 1, 1, 1, 2), listOf(2, 3, 2)),
            cols = listOf(listOf(4, 4, 2), listOf(3, 1, 5, 1), listOf(3, 2, 1, 3), listOf(3, 7, 1), listOf(2, 7, 1, 2), listOf(3, 9, 1), listOf(1, 2, 1, 3, 1), listOf(2, 2, 1, 2), listOf(1, 2, 1, 1, 2), listOf(5, 3, 2, 1), listOf(5, 1, 1, 3), listOf(1, 9), listOf(2, 6), listOf(1, 8, 1), listOf(1, 1, 1, 1)),
            solution = "101111001101000111111110110110111101011110101110010101110010001011110111010111011010011010100111001101110101111100111110110111010101111010111101001110011101110011110011111111101101011101001111000100010100010011110111000110000"
        ),
        Puzzle(
            rows = listOf(listOf(4, 4, 2), listOf(2, 2, 4), listOf(2, 2, 2, 2, 1), listOf(1, 1, 2, 1), listOf(2, 3, 2, 2), listOf(4, 3, 2, 3), listOf(2, 1, 2, 5), listOf(3, 1, 2, 1, 3), listOf(4, 2, 1, 4), listOf(1, 2, 1), listOf(1, 1, 2, 1, 1), listOf(1, 2, 4, 1, 2), listOf(1, 2, 1, 1, 2), listOf(4, 1, 2, 2), listOf(1, 1, 2, 2)),
            cols = listOf(listOf(5, 1, 3), listOf(2, 6, 1), listOf(4, 1), listOf(1, 4, 2, 1, 2), listOf(1, 1, 1, 5, 2), listOf(2, 2, 4), listOf(3, 4, 1, 2), listOf(1, 4, 2), listOf(1, 2, 2, 1), listOf(2, 6, 1, 1), listOf(2, 2, 1, 1), listOf(3, 1, 1, 1, 3), listOf(2, 4, 1, 1), listOf(1, 6, 1, 1), listOf(1, 4, 2, 2, 1)),
            solution = "000111101111011110001100111100110110110001101100100001100001110111001100011111101110110111011010110111110111010110100111011110110101111010110000000010100010001101001101101111010011100011010101100000111101011011010101100001100"
        )
    )

    val BY_SIZE: Map<Int, List<Puzzle>> = mapOf(
        5 to SMALL,
        10 to MEDIUM,
        15 to LARGE
    )
}
