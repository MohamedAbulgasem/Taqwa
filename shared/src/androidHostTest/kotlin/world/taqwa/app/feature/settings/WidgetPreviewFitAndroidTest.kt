package world.taqwa.app.feature.settings

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The widget picture's two cards as Android draws them (review of build 5: the simulator's
 * WidgetPreviewCountdownTest passes with or without the Persian fix, because the iPhone's Arabic
 * face draws shorter lines). Android 16 draws Persian's digits and the label in Noto Naskh Arabic,
 * whose line is 1.703 em (Roboto's 1.172), and «مانده تا مغرب» is 5.07 em at 10 sp, wider than the
 * countdown, so on two lines it pushed the time out of the card's 84 dp column. Here the decision is
 * fed those faces' measures, as the Shots_Pixel_8 emulator draws them at 600 dpi (3.75 px a dp), in
 * Settings' wide card (its row 147.7 dp wide) and in onboarding's narrower one.
 *
 * The widths in em besides the label's are read off build 5's shots of the Persian picture: the
 * countdown 1.49 em at 26 sp, the time 1.68 em at 10 sp, a row's name at most 2.1 em and its time
 * 1.87 em at 9 sp. The small card stacks the same label at 10 sp, the countdown at 30 and the time
 * at 11, one line each, in the 88 dp its 100 dp box leaves inside: about 87 dp under Persian at the
 * default size, and past the 88 above it, where every language not written in Latin script follows
 * the phone's text size. A JVM test with no Android class loaded, as the other host tests here.
 */
class WidgetPreviewFitAndroidTest {

    @Test
    fun `Persian at the default size draws its label on one line and the time whole`() {
        for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val measures = persian(row)
            assertTrue(measures.labelWrapped + measures.number.height + measures.time.height > ROOM, "the old column fits in $row dp")
            val block = countdownBlockFor(measures, persianTall(1f), persianOneLine(1f))
            assertEquals(CountdownBlock(1f, measures.label.width), block, "in $row dp")
            // The column as drawn: the label on one line over the countdown and the time, in the 84 dp.
            assertTrue(measures.label.height + measures.number.height + measures.time.height <= ROOM, "in $row dp")
        }
    }

    @Test
    fun `the label on one line keeps the list beside it whole`() {
        val measures = persian(SETTINGS_ROW)
        val list = measures.rowWidth - measures.label.width - measures.columnGap
        assertTrue(measures.rows.all { it.name + measures.rowGap + it.time <= list })
    }

    @Test
    fun `where the widened column leaves the list too little room the three are drawn smaller instead`() {
        // A row too narrow for the list beside a column as wide as the label.
        val measures = persian(64f)
        val block = countdownBlockFor(measures, persianTall(1f), persianOneLine(1f))
        assertNull(block.labelOnOneLine)
        assertTrue(block.share < 1f && block.share >= 0.5f, "share ${block.share}")
        assertLargestThatFits(block.share, persianTall(1f))
    }

    @Test
    fun `Persian at 130 percent draws the three at the largest share that fits`() {
        val measures = persian(SETTINGS_ROW, scale = 1.3f)
        val block = countdownBlockFor(measures, persianTall(1.3f), persianOneLine(1.3f))
        assertNull(block.labelOnOneLine)
        assertTrue(block.share < 1f && block.share >= 0.5f, "share ${block.share}")
        assertLargestThatFits(block.share, persianTall(1.3f))
    }

    @Test
    fun `Latin labels keep the old column even on two lines`() {
        // Roboto's lines: a label wider than its column, on two lines, still leaves the time room.
        for ((labelEm, numberEm) in listOf(5.2f to 2.2f, 7.9f to 2.2f, 8.6f to 2.4f)) for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val label = line(labelEm, 10f, ROBOTO)
            val number = line(numberEm, 26f, ROBOTO)
            val time = line(2.1f, 10f, ROBOTO)
            val lines = if (label.width > number.width) 2 else 1
            val measures = CountdownMeasures(
                room = ROOM, rowWidth = px(row), columnGap = px(8f), label = label,
                labelWrapped = px(lines * ROBOTO * 10f), number = number, time = time,
                rows = List(5) { RowWidths(px(7f * 9f), px(2.4f * 9f)) }, rowGap = 4f * DENSITY,
            )
            assertEquals(CountdownBlock.AsDrawn, countdownBlockFor(measures, { error("measured a smaller column") }, { error("measured a smaller column") }), "$labelEm em in $row dp")
        }
    }

    @Test
    fun `Persian's small card fits at the default size and shrinks to the largest share that fits above it`() {
        // About 87 dp of the 88 at the default size: drawn as before.
        assertEquals(1f, smallCardShare(SMALL_ROOM, SMALL_ROOM, persianSmall(1f)))
        for (scale in listOf(1.3f, 1.5f, 2f)) {
            val share = smallCardShare(SMALL_ROOM, SMALL_ROOM, persianSmall(scale))
            assertTrue(share < 1f && share >= 0.5f, "share $share at $scale")
            val fits = { at: Float -> persianSmall(scale)(at).let { lines -> lines.all { it.width <= SMALL_ROOM } && lines.sumOf { it.height } <= SMALL_ROOM } }
            assertTrue(fits(share), "share $share at $scale does not fit")
            assertTrue(fits(share + 1f / 64f).not(), "a larger share than $share fits at $scale")
        }
    }

    @Test
    fun `a Latin small card in Roboto's lines keeps its own sizes`() {
        // Latin pictures are drawn at the default text size whatever the phone's.
        for (labelEm in listOf(4.5f, 7.6f)) {
            val lines = listOf(line(labelEm, 10f, ROBOTO), line(2.2f, 30f, ROBOTO), line(2.4f, 11f, ROBOTO))
            assertEquals(1f, smallCardShare(SMALL_ROOM, SMALL_ROOM) { share -> if (share == 1f) lines else error("measured a smaller card") })
        }
    }

    @Test
    fun `a small card too tall even at half its sizes is drawn at half`() {
        assertEquals(0.5f, smallCardShare(SMALL_ROOM, SMALL_ROOM) { listOf(LineBox(10, SMALL_ROOM), LineBox(10, 1)) })
    }

    @Test
    fun `Persian at the default size draws six whole rows with Sunrise beside its label on one line`() {
        for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val measures = persian(row)
            val column = countdownBlockFor(measures, persianTall(1f), persianOneLine(1f)).labelOnOneLine
            assertEquals(measures.label.width, column, "in $row dp")
            // The list's width: the row less the label's column and the gap.
            val list = px(row) - column!! - measures.columnGap
            val share = sixRowsShareFor(list, ROOM, ROW_GAP, persianSix(1f))
            // Six of Noto Naskh's lines at 9 sp need 348 px of the 315: drawn smaller, but drawn.
            assertTrue(share != null && share >= 0.5f && share < 1f, "share $share in $row dp")
            assertSixFit(persianSix(1f)(share), list, "share $share in $row dp")
            assertFalse(sixFit(persianSix(1f)(share + 1f / 64f), list), "a larger share than $share fits in $row dp")
        }
    }

    @Test
    fun `six rows too tall even at half keep the five and six that fit keep their own size`() {
        assertNull(sixRowsShareFor(px(89f), px(40f), ROW_GAP, persianSix(1f)))
        // Roboto's lines, 1.172 em: six rows of 9 sp fit the 84 dp.
        val roboto = { share: Float -> List(6) { RowBoxes(line(5f, 9f * share, ROBOTO), line(2.4f, 9f * share, ROBOTO)) } }
        assertEquals(1f, sixRowsShareFor(px(89f), ROOM, ROW_GAP, roboto))
        // A Sunrise row wider than the list at every share down to half.
        assertNull(sixRowsShareFor(px(20f), ROOM, ROW_GAP, persianSix(1f)))
    }

    @Test
    fun `Persian at 200 percent in onboarding draws its label on one line where even half on two lines cut the time`() {
        val measures = persian(ONBOARDING_ROW, scale = 2f)
        // The old column: at half its sizes, the label on two lines, still taller than the 84 dp.
        assertTrue(persianTall(2f)(0.5f) > ROOM, "the old column fits at half: ${persianTall(2f)(0.5f)} px of $ROOM")
        val block = countdownBlockFor(measures, persianTall(2f), persianOneLine(2f))
        assertTrue(block.share >= 0.5f && block.share < 1f, "share ${block.share}")
        val lines = persianOneLine(2f)(block.share)
        assertEquals(lines[0].width, block.labelOnOneLine)
        assertTrue(lines.sumOf { it.height } <= ROOM, "share ${block.share}: ${lines.sumOf { it.height }} px of $ROOM")
        assertTrue(persianOneLine(2f)(block.share + 1f / 64f).sumOf { it.height } > ROOM, "a larger share than ${block.share} fits")
        // The list beside the widened column holds its five rows, at the share they are drawn at.
        val list = px(ONBOARDING_ROW) - block.labelOnOneLine!! - measures.columnGap
        val rows = persianFive(2f)(fiveRowsShareFor(null, ROOM, ROW_GAP, SPILL, persianFive(2f)))
        assertTrue(rows.all { it.name.width + ROW_GAP + it.time.width <= list }, "the rows run into their times in $list px")
    }

    @Test
    fun `below 200 percent Persian's column keeps its label on two lines at the share it had`() {
        for (scale in listOf(1.3f, 1.5f)) for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val block = countdownBlockFor(persian(row, scale), persianTall(scale)) { error("measured the label on one line at $scale") }
            assertNull(block.labelOnOneLine, "at $scale in $row dp")
            assertLargestThatFits(block.share, persianTall(scale))
        }
    }

    @Test
    fun `Persian's five rows at 130 percent and above are drawn at the largest share at which the last row's time keeps its digits`() {
        for (scale in listOf(1.3f, 1.5f, 2f)) {
            val five = persianFive(scale)
            // At their own size the last row's time was cut: the four rows above leave it less than its digits' ink.
            assertTrue(fiveTall(five(1f).dropLast(1)) + five(1f).last().timeInk > ROOM, "the last row's time is whole at $scale")
            val share = fiveRowsShareFor(null, ROOM, ROW_GAP, SPILL, five)
            assertTrue(share >= 0.5f && share < 1f, "share $share at $scale")
            assertTrue(drawnWhole(five(share)), "share $share at $scale is not drawn whole")
            assertFalse(drawnWhole(five(share + 1f / 64f)), "a larger share than $share is drawn whole at $scale")
        }
    }

    @Test
    fun `at 115 percent Arabic Urdu and Persian keep their five rows at their own size where only the line under the last time's digits passes the list`() {
        // One Noto Naskh Arabic line at 9 sp is 67 px at 115 %, so five are 335 px of the list's 315, and the last
        // row is given the 47 px the four above leave: its time's digits end 1.135 em down, 44 px, and its name runs
        // into the card's padding under the list. Build 6 drew these whole at their own size (review of build 7).
        for ((tag, rowsEm) in NASKH_FIVE_EM) for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val what = "$tag in $row dp"
            val five = naskhRows(rowsEm, 1.15f)
            assertTrue(fiveTall(five(1f)) > ROOM, "$what: the five lines fit the list")
            // The list beside the countdown column at its widest, the label on one line.
            val list = px(row) - line(LABEL_EM.getValue(tag), 10f * 1.15f, NASKH).width - px(8f)
            assertEquals(1f, fiveRowsShareFor(list, ROOM, ROW_GAP, SPILL, five), what)
            // The last row's time keeps its digits whole in the room the four above leave it.
            val room = ROOM - fiveTall(five(1f).dropLast(1))
            assertTrue(px(NASKH_DIGITS_INK * 9f * 1.15f) <= room, "$what: the time's ink is cut in $room px")
        }
    }

    @Test
    fun `the last row is counted to its time's whole line where the time has a letter`() {
        // A 12-hour time, whose «م» may reach under its baseline: counted whole, the five at 115 % are drawn smaller.
        val five = { share: Float -> naskhRows(NASKH_FIVE_EM.getValue("ar"), 1.15f)(share).map { it.copy(timeInk = it.time.height) } }
        assertTrue(fiveRowsShareFor(null, ROOM, ROW_GAP, SPILL, five) < 1f)
        // A name whose line passes the card's padding under the list is drawn smaller too, its time's ink fitting.
        val tallName = { share: Float -> List(5) { RowBoxes(LineBox(10, ((ROOM + SPILL) / 4.5f * share).toInt()), LineBox(10, 10), timeInk = 1) } }
        assertTrue(fiveRowsShareFor(null, ROOM, ROW_GAP, SPILL, tallName) < 1f)
    }

    @Test
    fun `twelve-hour rows at the default size keep their own size where they fit`() {
        // Build 7 checked 24-hour times only (review fix of build 7). A 12-hour time has a letter, so the last row is
        // counted to its whole line; five Noto Naskh lines at 9 sp are 290 px of the list's 315, so all five fit.
        for ((tag, timesEm) in TWELVE_HOUR_EM) {
            val five = twelveHourRows(tag, timesEm, 1f)
            assertTrue(five(1f).all { it.timeInk == it.time.height }, "$tag: a 12-hour time counted to its digits")
            // At the default size the picture passes no width; and in onboarding's 296 dp picture every row fits
            // beside its time anyway.
            assertEquals(1f, fiveRowsShareFor(null, ROOM, ROW_GAP, SPILL, five), "$tag with no width")
            assertEquals(1f, fiveRowsShareFor(twelveHourList(tag, 1f), ROOM, ROW_GAP, SPILL, five), "$tag in onboarding's list")
        }
    }

    @Test
    fun `twelve-hour rows at a larger size are drawn at the largest share at which each is whole and fits beside its time`() {
        for ((tag, timesEm) in TWELVE_HOUR_EM) for (scale in listOf(1.3f, 2f)) {
            val what = "$tag at $scale"
            val five = twelveHourRows(tag, timesEm, scale)
            val list = twelveHourList(tag, scale)
            val share = fiveRowsShareFor(list, ROOM, ROW_GAP, SPILL, five)
            assertTrue(share >= 0.5f && share < 1f, "$what: share $share")
            fun fits(rows: List<RowBoxes>) = drawnWhole(rows) && rows.all { it.name.width + ROW_GAP + it.time.width <= list }
            assertTrue(fits(five(share)), "$what: share $share is cut or runs into its times")
            assertFalse(fits(five(share + 1f / 64f)), "$what: a larger share than $share fits")
        }
    }

    /** The five rows at a share of their 9 sp at [scale] times the text with 12-hour times ([timesEm]), each time counted to its whole line. */
    private fun twelveHourRows(tag: String, timesEm: List<Float>, scale: Float): (Float) -> List<RowBoxes> = { share ->
        val sp = 9f * scale * share
        NASKH_FIVE_EM.getValue(tag).zip(timesEm).map { (row, time) ->
            val timeBox = line(time, sp, NASKH)
            RowBoxes(line(row.first, sp, NASKH), timeBox, timeInk = timeBox.height)
        }
    }

    /**
     * Onboarding's list in the 296 dp picture at [scale] times the text: the row less the countdown column as
     * [countdownBlockFor] decides it from the 12-hour time under the countdown ([TWELVE_HOUR_COLUMN_EM]), as wide as
     * its label on one line where the block says so and never narrower than its widest word, countdown or time, and
     * less the gap.
     */
    private fun twelveHourList(tag: String, scale: Float): Int {
        val (label, word, number, time) = TWELVE_HOUR_COLUMN_EM.getValue(tag)
        val measures = CountdownMeasures(
            room = ROOM, rowWidth = px(ONBOARDING_ROW), columnGap = px(8f), label = line(label, 10f * scale, NASKH),
            labelWrapped = px(2 * NASKH * 10f * scale), number = line(number, 26f * scale, NASKH), time = line(time, 10f * scale, NASKH),
            rows = twelveHourRows(tag, TWELVE_HOUR_EM.getValue(tag), scale)(1f).map { RowWidths(it.name.width, it.time.width) },
            rowGap = ROW_GAP,
        )
        val tall = { share: Float -> px(2 * NASKH * 10f * scale * share) + px(NASKH * 26f * scale * share) + px(NASKH * 10f * scale * share) }
        val oneLine = { share: Float -> listOf(line(label, 10f * scale * share, NASKH), line(number, 26f * scale * share, NASKH), line(time, 10f * scale * share, NASKH)) }
        val block = countdownBlockFor(measures, tall, oneLine)
        val at = block.share
        val column = maxOf(block.labelOnOneLine ?: 0, px(word * 10f * scale * at), px(number * 26f * scale * at), px(time * 10f * scale * at))
        return px(ONBOARDING_ROW) - column - px(8f)
    }

    @Test
    fun `at the default size every language keeps its five rows at their own size`() {
        for ((tag, face) in FACES) for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val what = "$tag in $row dp"
            val five = { share: Float ->
                if (share != 1f) error("$what: measured the five rows at $share")
                List(5) { RowBoxes(line(2.1f, 9f, face), line(1.87f, 9f, face)) }
            }
            assertEquals(1f, fiveRowsShareFor(px(row), ROOM, ROW_GAP, SPILL, five), what)
        }
    }

    @Test
    fun `five rows whose names run into their times are drawn at the largest share where each fits beside its time`() {
        // Names as wide as a paired Hindi one beside its time, in rows that fit the card's height:
        // at their own size each runs into its time in the list's width.
        val list = px(80f)
        val five = { share: Float -> List(5) { RowBoxes(line(5.6f, 9f * 2f * share, ROBOTO), line(2.4f, 9f * 2f * share, ROBOTO)) } }
        assertTrue(five(1f).all { it.name.width + ROW_GAP + it.time.width > list })
        assertTrue(fiveTall(five(1f)) <= 2 * ROOM)
        val share = fiveRowsShareFor(list, 2 * ROOM, ROW_GAP, SPILL, five)
        assertTrue(share >= 0.5f && share < 1f, "share $share")
        assertTrue(five(share).all { it.name.width + ROW_GAP + it.time.width <= list }, "share $share runs into the times")
        assertTrue(five(share + 1f / 64f).any { it.name.width + ROW_GAP + it.time.width > list }, "a larger share than $share fits")
        // Where every name fits beside its time and the five fit the height, they keep their own size.
        assertEquals(1f, fiveRowsShareFor(px(200f), 2 * ROOM, ROW_GAP, SPILL, five))
    }

    @Test
    fun `at the default size no language's column reaches the one-line shrink`() {
        for ((tag, face) in FACES) for (row in listOf(SETTINGS_ROW, ONBOARDING_ROW)) {
            val what = "$tag in $row dp"
            // The label wider than its column, on two lines: the column is drawn as it was, or with its
            // label on one line at its own size, never through the one-line shrink.
            val label = line(5.07f, 10f, face)
            val measures = CountdownMeasures(
                room = ROOM, rowWidth = px(row), columnGap = px(8f), label = label, labelWrapped = px(2 * face * 10f),
                number = line(1.49f, 26f, face), time = line(1.68f, 10f, face),
                rows = List(5) { RowWidths(px(2.1f * 9f), px(1.87f * 9f)) }, rowGap = ROW_GAP,
            )
            val block = countdownBlockFor(measures, { error("$what: measured a smaller column") }, { error("$what: measured the one-line shrink") })
            assertTrue(block == CountdownBlock.AsDrawn || block == CountdownBlock(1f, label.width), "$what: $block")
        }
    }

    /** Persian's small card at a share of its sizes at [scale] times the text: label, countdown, time. */
    private fun persianSmall(scale: Float): (Float) -> List<LineBox> = { share ->
        listOf(line(5.07f, 10f * scale * share, NASKH), line(1.49f, 30f * scale * share, NASKH), line(1.68f, 11f * scale * share, NASKH))
    }

    /**
     * Persian's six rows with Sunrise at a share of their 9 sp at [scale] times the text, each name
     * and time in its em as raqm shapes it in the emulator's own Noto Naskh Arabic (Bold for the
     * current prayer, Asr): «طلوع آفتاب» is 4.24 em, its time 1.54.
     */
    private fun persianSix(scale: Float): (Float) -> List<RowBoxes> = naskhRows(SIX_EM, scale)

    /**
     * Rows in Noto Naskh Arabic at a share of their 9 sp at [scale] times the text, each name and time
     * in its em ([rowsEm]), the time's digits counted to its baseline and a tenth of an em under it as
     * the picture counts them.
     */
    private fun naskhRows(rowsEm: List<Pair<Float, Float>>, scale: Float): (Float) -> List<RowBoxes> = { share ->
        val sp = 9f * scale * share
        rowsEm.map { (name, time) -> RowBoxes(line(name, sp, NASKH), line(time, sp, NASKH), ceil((NASKH_BASELINE + 0.1f) * sp * DENSITY).toInt()) }
    }

    /** The five rows drawn whole, as the picture's list draws them: the four above in their lines, the last to its time's ink. */
    private fun drawnWhole(rows: List<RowBoxes>): Boolean {
        val above = fiveTall(rows.dropLast(1))
        val last = rows.last()
        return above + last.timeInk <= ROOM && above + maxOf(last.name.height, last.time.height) <= ROOM + SPILL
    }

    /** Persian's five rows at a share of their 9 sp at [scale] times the text, as [persianSix] less Sunrise. */
    private fun persianFive(scale: Float): (Float) -> List<RowBoxes> = { share -> persianSix(scale)(share).filterIndexed { i, _ -> i != 1 } }

    private fun fiveTall(rows: List<RowBoxes>): Int = rows.sumOf { maxOf(it.name.height, it.time.height) }

    private fun sixFit(rows: List<RowBoxes>, list: Int): Boolean =
        rows.all { it.name.width + ROW_GAP + it.time.width <= list } && rows.sumOf { maxOf(it.name.height, it.time.height) } <= ROOM

    private fun assertSixFit(rows: List<RowBoxes>, list: Int, what: String) {
        assertEquals(6, rows.size)
        assertTrue(sixFit(rows, list), "$what: the six rows do not fit $list px by $ROOM")
    }

    /** Persian's column and list at [scale] times the text, in a row [row] dp wide. */
    private fun persian(row: Float, scale: Float = 1f): CountdownMeasures {
        val label = line(5.07f, 10f * scale, NASKH)
        return CountdownMeasures(
            room = ROOM,
            rowWidth = px(row),
            columnGap = px(8f),
            label = label,
            // Wider than the countdown, the label wraps onto two lines.
            labelWrapped = px(2 * NASKH * 10f * scale),
            number = line(1.49f, 26f * scale, NASKH),
            time = line(1.68f, 10f * scale, NASKH),
            rows = List(5) { RowWidths(px(2.1f * 9f * scale), px(1.87f * 9f * scale)) },
            rowGap = 4f * DENSITY,
        )
    }

    /** Persian's column at a share of its sizes at [scale] times the text, each line on its own: label, countdown, time. */
    private fun persianOneLine(scale: Float): (Float) -> List<LineBox> = { share ->
        listOf(line(5.07f, 10f * scale * share, NASKH), line(1.49f, 26f * scale * share, NASKH), line(1.68f, 10f * scale * share, NASKH))
    }

    /** Persian's column at a share of its sizes at [scale] times the text: the label on two lines. */
    private fun persianTall(scale: Float): (Float) -> Int = { share ->
        px(2 * NASKH * 10f * scale * share) + px(NASKH * 26f * scale * share) + px(NASKH * 10f * scale * share)
    }

    private fun assertLargestThatFits(share: Float, tall: (Float) -> Int) {
        assertTrue(tall(share) <= ROOM, "share $share does not fit: ${tall(share)} px of $ROOM")
        if (share > 0.5f) assertTrue(tall(share + 1f / 64f) > ROOM, "a larger share than $share fits")
    }

    private companion object {
        /** The Shots_Pixel_8 emulator's px a dp, at 600 dpi. */
        const val DENSITY = 3.75f

        /** Between a row's name and its time, 4 dp, in px. */
        const val ROW_GAP = 4f * DENSITY

        /** The wide card's padding under its list, 8 dp, in px, as Compose rounds it. */
        val SPILL = (8f * DENSITY).roundToInt()

        /**
         * The six rows' name and time in em, in Noto Naskh Arabic: Fajr, Sunrise, Dhuhr, Asr (bold,
         * the current prayer), Maghrib, Isha, with the sample day's Persian digits.
         */
        val SIX_EM = listOf(1.744f to 1.591f, 4.241f to 1.540f, 1.431f to 1.845f, 1.757f to 1.949f, 2.031f to 1.849f, 1.857f to 1.720f)

        /** Noto Naskh Arabic's line on Android 16, in em. */
        const val NASKH = 1.703f

        /** Noto Naskh Arabic's baseline under its line's top (hhea ascent 2189 of 2048), in em. */
        const val NASKH_BASELINE = 1.0688f

        /** How far under its line's top Noto Naskh Arabic's digits' ink reaches, raqm's bounds of the five times, in em. */
        const val NASKH_DIGITS_INK = 1.135f

        /**
         * The five rows' name and time in em in Noto Naskh Arabic as raqm shapes them in the emulator's own font
         * (Bold for Asr): Egyptian Arabic's names with Arabic-Indic digits, Urdu's and Persian's with their own.
         */
        val NASKH_FIVE_EM = mapOf(
            "ar" to listOf(1.893f to 1.447f, 1.851f to 1.800f, 2.189f to 1.959f, 2.439f to 1.849f, 2.216f to 1.651f),
            "ur" to listOf(1.476f to 1.591f, 1.445f to 1.845f, 1.757f to 1.959f, 2.031f to 1.849f, 1.857f to 1.720f),
            "fa" to listOf(1.744f to 1.591f, 1.431f to 1.845f, 1.757f to 1.949f, 2.031f to 1.849f, 1.857f to 1.720f),
        )

        /**
         * The five sample times written 12-hour as Android 16 writes them (the hour and minute, a no-break space and
         * the day period of DateFormatSymbols: Persian's two words, Egyptian Arabic's one letter), in em of Noto Naskh
         * Arabic as raqm shapes them in the emulator's own font (Bold for Asr).
         */
        val TWELVE_HOUR_EM = mapOf(
            "fa" to listOf(5.157f, 5.269f, 5.23f, 4.964f, 4.835f),
            "ar" to listOf(2.763f, 2.51f, 2.313f, 2.251f, 2.047f),
        )

        /**
         * The countdown column with a 12-hour time under it, in em of Noto Naskh Arabic: the label on one line and its
         * widest word (Bold, raqm), the countdown (read off build 5's shots, as [persian]) and Maghrib's 12-hour time.
         */
        val TWELVE_HOUR_COLUMN_EM = mapOf(
            "fa" to listOf(5.125f, 2.122f, 1.49f, 4.964f),
            "ar" to listOf(6.214f, 2.563f, 1.49f, 2.251f),
        )

        /** The countdown's label before Maghrib on one line in Noto Naskh Arabic Bold as raqm shapes it, in em. */
        val LABEL_EM = mapOf("ar" to 6.214f, "ur" to 5.689f, "fa" to 5.125f)

        /** Noto Sans Devanagari's line on Android 16, in em. */
        const val DEVANAGARI = 1.304f

        /** Noto Sans Bengali's line on Android 16, in em. */
        const val BENGALI = 1.325f

        /**
         * Each interface language's tallest face on Android 16, its line in em: Roboto for the five
         * Latin ones, Noto Naskh Arabic for Arabic, Urdu and Persian, Noto Sans Devanagari for Hindi
         * and Noto Sans Bengali for Bengali (their hhea ascent and descent, read from the emulator's
         * fonts), each taller than Roboto's digits beside it.
         */
        val FACES = mapOf(
            "en" to ROBOTO, "fr" to ROBOTO, "id" to ROBOTO, "tr" to ROBOTO, "ms" to ROBOTO,
            "ar" to NASKH, "ur" to NASKH, "fa" to NASKH, "hi" to DEVANAGARI, "bn" to BENGALI,
        )

        /** Roboto's line, in em. */
        const val ROBOTO = 1.172f

        /** Settings' wide card's row, on the 384 dp emulator. */
        const val SETTINGS_ROW = 147.7f

        /** Onboarding's wide card's row in a 296 dp picture. */
        const val ONBOARDING_ROW = 132f

        fun px(dp: Float): Int = ceil(dp * DENSITY).toInt()

        /** A line [em] wide at [sp], in a face whose line is [lineEm]: sp drawn as dp at the default size. */
        fun line(em: Float, sp: Float, lineEm: Float) = LineBox(px(em * sp), px(lineEm * sp))

        /** The card's 100 dp less its 8 dp padding above and below. */
        val ROOM = px(84f)

        /** The small card's 100 dp box less its 6 dp padding all round, as the padding rounds each side. */
        val SMALL_ROOM = px(100f) - 2 * (6f * DENSITY).roundToInt()
    }
}
