package world.taqwa.app.ramadan.sheet

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Reads the drawn code as a phone does, by ISO/IEC 18004: a sheet that is printed cannot be mended afterwards. */
class GetTaqwaCodeTest {
    private val side = GetTaqwaCode.MODULES

    /** The outlines, each a list of corners. */
    private val outlines: List<List<Pair<Int, Int>>> = GetTaqwaCode.CODE.split("Z").filter { it.isNotEmpty() }.map { outline ->
        assertTrue(outline.startsWith("M") && outline.count { it == 'M' } == 1 && outline.count { it == 'L' } == 1, outline)
        Regex("\\d+").findAll(outline).map { it.value.toInt() }.toList().chunked(2) { (x, y) -> x to y }
    }

    /** How often the outlines go round a module's middle: 1 on ink, 0 on paper, by whichever rule a platform fills. */
    private fun windings(x: Int, y: Int): Int = outlines.sumOf { corners ->
        corners.indices.sumOf { i ->
            val (x1, y1) = corners[i]
            val (x2, y2) = corners[(i + 1) % corners.size]
            if (x1 != x2 || x1 <= x) 0 else if (y in y1 until y2) 1 else if (y in y2 until y1) -1 else 0
        }
    }

    private val dark = List(side) { y -> List(side) { x -> windings(x, y).also { assertTrue(it == 0 || it == 1, "$x $y") } == 1 } }

    @Test fun everyOutlineIsClosedAndRunsAlongTheModules() = outlines.forEach { corners ->
        corners.indices.forEach { i ->
            val (x1, y1) = corners[i]
            val (x2, y2) = corners[(i + 1) % corners.size]
            assertTrue((x1 == x2) != (y1 == y2) && maxOf(x1, y1) <= side, "$corners")
        }
    }

    @Test fun aPhoneFindsTheCodeByItsThreeCorners() = listOf(0 to 0, side - 7 to 0, 0 to side - 7).forEach { (left, top) ->
        for (y in -1..7) for (x in -1..7) if (left + x in 0 until side && top + y in 0 until side) {
            val ring = maxOf(abs(x - 3), abs(y - 3))
            assertEquals(ring != 2 && ring != 4, dark[top + y][left + x], "$left $top: $x $y")
        }
    }

    @Test fun theCodeSaysTheAddress() {
        // Version 3 with one more square, and the fifteen format bits, twice: the level and the mask.
        assertEquals(29, side)
        val near = (0..5).map { dark[it][8] } + dark[7][8] + dark[8][8] + dark[8][7] + (5 downTo 0).map { dark[8][it] }
        val far = (0..7).map { dark[8][side - 1 - it] } + (0..6).map { dark[side - 7 + it][8] }
        assertEquals(near, far)
        val format = near.foldIndexed(0) { bit, sum, on -> if (on) sum or (1 shl bit) else sum } xor 0x5412
        assertEquals(0, remainder(format), "the format's own check")
        assertEquals(0, format shr 13, "level M")
        val mask = format shr 10 and 7

        // The bits, two modules wide up and down from the far corner, without what every code has.
        fun fixed(x: Int, y: Int) = x == 6 || y == 6 || x < 9 && y < 9 || x > side - 9 && y < 9 || x < 9 && y > side - 9 ||
            x in side - 9..side - 5 && y in side - 9..side - 5
        val bits = buildList {
            (listOf(side - 1 downTo 7 step 2, 5 downTo 1 step 2)).flatMap { it.toList() }.forEachIndexed { pair, right ->
                for (row in 0 until side) for (x in right downTo right - 1) {
                    val y = if (pair % 2 == 0) side - 1 - row else row
                    if (!fixed(x, y)) add(dark[y][x] != masked(mask, y, x))
                }
            }
        }
        val words = bits.chunked(8).filter { it.size == 8 }.map { byte -> byte.fold(0) { sum, on -> sum * 2 + if (on) 1 else 0 } }
        assertEquals(44 + 26, words.size)
        (0 until 26).forEach { root -> assertEquals(0, valueAt(words, root), "no module is wrong: $root") }

        // One stretch of bytes: 0100, its length in eight bits, the letters, and the end.
        assertEquals(4, words[0] shr 4)
        val nibbles = words.take(44).flatMap { listOf(it shr 4, it and 15) }
        val length = nibbles[1] * 16 + nibbles[2]
        val text = (0 until length).map { (nibbles[3 + 2 * it] * 16 + nibbles[4 + 2 * it]).toChar() }.joinToString("")
        assertEquals(GetTaqwaCode.ADDRESS, text)
        assertEquals(0, nibbles[3 + 2 * length])
    }

    @Test fun theCodeIsLargeEnoughToBeReadFromPaperAndFromAPicture() {
        // A module of half a millimetre is read from paper at arm's length, and still has two dots of a picture 1000 high.
        assertTrue(GetTaqwaCode.SIZE / side * 25.4f / 72f >= 0.5f)
        assertTrue(GetTaqwaCode.SIZE / side * 1000f / 842f >= 1.9f)
        assertTrue(GetTaqwaCode.UNDER_RULE >= 4 * GetTaqwaCode.SIZE / side, "four modules of paper above it")
        assertTrue(GetTaqwaCode.CLEAR >= 4 * GetTaqwaCode.SIZE / side, "and beside it")
    }

    private fun remainder(format: Int): Int = (14 downTo 10).fold(format) { rest, bit -> if (rest shr bit and 1 == 1) rest xor (0x537 shl bit - 10) else rest }

    private fun masked(mask: Int, y: Int, x: Int): Boolean = when (mask) {
        0 -> (y + x) % 2
        1 -> y % 2
        2 -> x % 3
        3 -> (y + x) % 3
        4 -> (y / 2 + x / 3) % 2
        5 -> y * x % 2 + y * x % 3
        6 -> (y * x % 2 + y * x % 3) % 2
        else -> ((y + x) % 2 + y * x % 3) % 2
    } == 0

    /** All the code's words as a polynomial over GF(256) at 2 to the [power]: 0 at every root while no word is wrong. */
    private fun valueAt(words: List<Int>, power: Int): Int = words.fold(0) { sum, word -> (0 until power).fold(sum) { v, _ -> doubled(v) } xor word }

    private fun doubled(value: Int): Int = (value shl 1).let { if (it > 255) it xor 0x11d else it }
}
