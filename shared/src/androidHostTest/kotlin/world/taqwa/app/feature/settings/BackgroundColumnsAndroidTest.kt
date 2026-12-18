package world.taqwa.app.feature.settings

import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The widget background picker's rows as Android draws them (review of build 7): at twice the text
 * size under Hindi the four options stayed in one row and the semi-transparent label broke inside
 * its second word, because the layout's minimum width splits a word at its hyphen while Android's
 * line breaker ends no line there. The decision is fed each label's width as raqm shapes it in the
 * Android 16 emulator's own fonts (Noto Sans Devanagari at weight 600, Noto Naskh Arabic Bold for
 * Persian) and in the app's Manrope SemiBold for English, at the 14 sp caption the labels are drawn
 * in, on the Shots_Pixel_8 emulator (384 dp wide at 3.75 px a dp, the picker 24 dp in from each
 * side). Android 14 and later scale text above the default size along a curve: at twice the size a
 * 14 sp caption is drawn at 26 dp, not 28. A JVM test with no Android class loaded.
 *
 * Under Urdu (India) at twice the size the system label «نظام کے مطابق» took three lines, one word
 * each, in four columns (WP7-e2, 18 Dec 2026, seen on the emulator at 384 dp): its three words are
 * short, so its least width, its longest word, left room for no two of them together. Urdu's and
 * Bengali's words were shaped by HarfBuzz (hb-shape 14.4, which gives the Persian and Hindi values
 * here to the fourth decimal) in the same emulator's fonts: Noto Naskh Arabic Bold, the face whose
 * line, 1.69 em, is the one on screen, and Noto Sans Bengali at weight 600.
 */
class BackgroundColumnsAndroidTest {

    @Test
    fun `Hindi at twice the size gives two rows of two with the hyphenated word whole in its cell`() {
        val (own, least) = hindi(AT_TWICE)
        // Without the hyphen rule the four fit one row, where the label broke inside its second word.
        assertEquals(4, backgroundColumnsFor(own, WIDTH))
        assertEquals(2, backgroundColumnsFor(least, WIDTH))
        // In a cell of the two-by-two the whole hyphenated word and its padding fit, so no line ends inside it.
        assertTrue(px(HINDI_HYPHENATED_EM * AT_TWICE) + PADDING <= WIDTH / 2, "the word is cut in ${WIDTH / 2} px")
    }

    @Test
    fun `Hindi at the default size keeps the four in one row`() {
        val (own, least) = hindi(AT_DEFAULT)
        assertEquals(4, backgroundColumnsFor(least, WIDTH))
        assertEquals(backgroundColumnsFor(own, WIDTH), backgroundColumnsFor(least, WIDTH))
    }

    @Test
    fun `English and Persian keep their decisions at the default size and at twice it`() {
        for ((tag, ems) in mapOf("en" to ENGLISH_EM, "fa" to PERSIAN_EM)) {
            // No label here has a hyphen: the least width is the layout's own.
            val least = { sp: Float -> ems.map { backgroundLeastWidth(px(it * sp) + PADDING, 0, PADDING) } }
            assertEquals(4, backgroundColumnsFor(least(AT_DEFAULT), WIDTH), "$tag at the default size")
            assertEquals(if (tag == "en") 1 else 2, backgroundColumnsFor(least(AT_TWICE), WIDTH), "$tag at twice the size")
        }
    }

    @Test
    fun `a label without a hyphen keeps its own least width and one with a hyphen takes the wider`() {
        assertEquals(100, backgroundLeastWidth(100, 0, 20))
        assertEquals(130, backgroundLeastWidth(100, 110, 20))
        assertEquals(100, backgroundLeastWidth(100, 50, 20))
    }

    @Test
    fun `a label on two lines or one at its least width keeps that width`() {
        // Two words: two lines below 300 px, one from there.
        val twoWords = { width: Int -> if (width >= 300) 1 else 2 }
        assertEquals(200, backgroundTwoLineWidth(own = 200, most = 300, linesAt = twoWords))
        // A label of one word is one line at its least width, which is its widest, so nothing is measured.
        assertEquals(300, backgroundTwoLineWidth(own = 300, most = 300) { error("measured at $it px") })
    }

    @Test
    fun `a label on three lines at its least width takes the narrowest width that holds it in two`() {
        val threeWords = { width: Int -> if (width >= 633) 1 else if (width >= 375) 2 else 3 }
        assertEquals(375, backgroundTwoLineWidth(own = 316, most = 633, linesAt = threeWords))
        assertEquals(375, backgroundTwoLineWidth(own = 374, most = 633, linesAt = threeWords))
    }

    @Test
    fun `Urdu at twice the size gives the system label no third line on a 384 dp phone`() {
        val phone = Phone(screenPx = 1440, density = 3.75f)
        val urdu = phone.urdu(AT_TWICE)
        // As 1.9.0 decided, the four stayed in one row, and the system label could be given as little as
        // its longest word, where each of its three words took a line: the emulator gave it 341 px.
        assertEquals(4, backgroundColumnsFor(urdu.own, phone.picker))
        assertEquals(3, urdu.linesAt(0, urdu.own[0]))
        assertEquals(3, urdu.linesAt(0, 341))
        // Now its least width holds it in two lines, «نظام کے» over «مطابق», and no other label's moves.
        assertEquals(2, urdu.linesAt(0, urdu.least[0]))
        assertEquals(urdu.own.drop(1), urdu.least.drop(1))
    }

    @Test
    fun `Urdu at twice the size gives two rows of two on a 376 dp phone where four left the system label a third line`() {
        val phone = Phone(screenPx = 1080, density = 2.875f)
        val urdu = phone.urdu(AT_TWICE)
        assertEquals(4, backgroundColumnsFor(urdu.own, phone.picker))
        assertEquals(3, urdu.linesAt(0, urdu.own[0]))
        assertEquals(2, backgroundColumnsFor(urdu.least, phone.picker))
        // In its cell, half the row, it takes two lines.
        assertEquals(2, urdu.linesAt(0, phone.picker / 2))
    }

    @Test
    fun `Urdu at the default size keeps the four in one row with every label on one line`() {
        val phone = Phone(screenPx = 1440, density = 3.75f)
        val urdu = phone.urdu(AT_DEFAULT)
        assertEquals(4, backgroundColumnsFor(urdu.least, phone.picker))
        // Every label fits its line together, so each keeps its line (and the least widths are not read).
        assertTrue(urdu.most.sum() <= phone.picker, "${urdu.most} in ${phone.picker} px")
    }

    @Test
    fun `English Persian Hindi and Bengali keep their decisions at the default size and at twice it`() {
        val phone = Phone(screenPx = 1440, density = 3.75f)
        // The tables above as the tests above read them, through the second step: a label of one word,
        // the hyphenated one included, is its widest at its least width, so it is not even measured.
        val oneWord = { own: Int -> backgroundTwoLineWidth(own, own) { width -> error("measured at $width px") } }
        for ((tag, ems) in mapOf("en" to ENGLISH_EM, "fa" to PERSIAN_EM)) {
            val least = { sp: Float -> ems.map { oneWord(backgroundLeastWidth(px(it * sp) + PADDING, 0, PADDING)) } }
            assertEquals(4, backgroundColumnsFor(least(AT_DEFAULT), WIDTH), "$tag at the default size")
            assertEquals(if (tag == "en") 1 else 2, backgroundColumnsFor(least(AT_TWICE), WIDTH), "$tag at twice the size")
        }
        for ((sp, columns) in mapOf(AT_DEFAULT to 4, AT_TWICE to 2)) {
            assertEquals(columns, backgroundColumnsFor(hindi(sp).second.map(oneWord), WIDTH), "hi at $sp dp")
        }
        // A label of two words takes two lines at its longest word, so its least width stays as it was.
        for (sp in listOf(AT_DEFAULT, AT_TWICE)) {
            val bengali = phone.labels(BENGALI_WORDS_EM, sp)
            assertEquals(bengali.own, bengali.least, "bn at $sp dp")
        }
    }

    /** Hindi's four options at [sp]: the layout's own least widths, and those the hyphen rule makes of them. */
    private fun hindi(sp: Float): Pair<List<Int>, List<Int>> {
        val own = HINDI_LONGEST_PART_EM.map { px(it * sp) + PADDING }
        val hyphenated = listOf(0, 0, 0, px(HINDI_HYPHENATED_EM * sp))
        return own to own.indices.map { backgroundLeastWidth(own[it], hyphenated[it], PADDING) }
    }

    /**
     * A phone [screenPx] wide at [density] px a dp, with the sizes the picker's layout reads from its
     * options: each side's inset and padding rounded to whole pixels on its own, as the modifiers round
     * them.
     */
    private class Phone(screenPx: Int, val density: Float) {
        private fun roundPx(dp: Float) = (dp * density).roundToInt()

        /** The picker's width: the screen less Settings' 24 dp each side. */
        val picker = screenPx - 2 * roundPx(24f)

        /** An option's width besides its label: the 3 dp inset and 8 dp padding each side. */
        val padding = 2 * (roundPx(3f) + roundPx(8f))

        fun textPx(em: Float, sp: Float): Float = em * sp * density

        /** Urdu's four options at [sp], as HarfBuzz shapes them ([URDU_WORDS_EM]). */
        fun urdu(sp: Float) = labels(URDU_WORDS_EM, sp)

        /** Four options whose labels are [words] in em, wrapped as Android wraps them at [sp]. */
        fun labels(words: List<List<Float>>, sp: Float) = Options(this, words, sp)
    }

    /**
     * Options whose labels are [words], each word in em with [SPACE_EM] between them, at [sp] on
     * [phone]: their least widths as the layout reads them ([own]), their widths on one line ([most]),
     * and their least widths with each label on at most two lines ([least], [backgroundTwoLineWidth]),
     * its words wrapped as Android's line breaker wraps them: as many as fit on a line, in order.
     */
    private class Options(private val phone: Phone, private val words: List<List<Float>>, private val sp: Float) {
        private fun widthOf(label: List<Float>) = phone.textPx(label.sum() + SPACE_EM * (label.size - 1), sp)

        val own = words.map { label -> ceil(label.maxOf { phone.textPx(it, sp) }).toInt() + phone.padding }
        val most = words.map { label -> ceil(widthOf(label)).toInt() + phone.padding }

        /** How many lines option [i]'s label takes in an option [width] px wide. */
        fun linesAt(i: Int, width: Int): Int {
            val room = width - phone.padding
            var lines = 1
            var line = emptyList<Float>()
            for (word in words[i]) {
                line = if (line.isEmpty() || widthOf(line + word) <= room) line + word else listOf(word).also { lines++ }
            }
            return lines
        }

        val least = words.indices.map { i ->
            backgroundTwoLineWidth(own[i], most[i]) { width -> linesAt(i, width) }
        }
    }

    private companion object {
        /** The Shots_Pixel_8 emulator's px a dp, at 600 dpi. */
        const val DENSITY = 3.75f

        /** The picker's width: the 384 dp screen less Settings' 24 dp each side. */
        val WIDTH = ((384f - 2 * 24f) * DENSITY).roundToInt()

        /** Each option's 3 dp inset and 8 dp label padding, both sides. */
        val PADDING = ((3f + 8f) * 2 * DENSITY).roundToInt()

        /** The 14 sp caption at the default text size, in dp. */
        const val AT_DEFAULT = 14f

        /** The 14 sp caption at twice the text size on Android 14 and later (its nonlinear font scale), in dp. */
        const val AT_TWICE = 26f

        /** System, Light, Dark, Translucent in Manrope SemiBold, in em. */
        val ENGLISH_EM = listOf(3.579f, 2.4355f, 2.1705f, 5.6975f)

        /** The four Persian labels in Noto Naskh Arabic Bold, in em; the last is one word joined by a zero-width non-joiner. */
        val PERSIAN_EM = listOf(2.6719f, 2.1728f, 1.4946f, 3.7891f)

        /** The four Hindi labels' longest part in Noto Sans Devanagari at weight 600, in em: the last label's after its hyphen. */
        val HINDI_LONGEST_PART_EM = listOf(2.5728f, 2.031f, 1.684f, 2.853f)

        /** Hindi's semi-transparent label, one word joined by a hyphen, in em. */
        const val HINDI_HYPHENATED_EM = 4.683f

        /**
         * Urdu's four labels word by word in Noto Naskh Arabic Bold, in em: «نظام کے مطابق», «روشن»,
         * «تاریک», «نیم شفاف».
         */
        val URDU_WORDS_EM = listOf(listOf(1.7837f, 0.9692f, 2.3867f), listOf(2.1729f), listOf(2.0986f), listOf(1.2031f, 2.2617f))

        /** Bengali's four labels word by word in Noto Sans Bengali at weight 600, in em: «সিস্টেম অনুযায়ী» and three of one word. */
        val BENGALI_WORDS_EM = listOf(listOf(2.997f, 3.438f), listOf(2.734f), listOf(1.556f), listOf(1.75f))

        /**
         * The space between two words of an Arabic-script or Bengali label, in em: Roboto's at weight
         * 600. Android draws a space in the first font that has one, the system's Roboto, not the
         * script's; the labels' widths on the emulator at 130 % and 150 % fit it and not Naskh's own.
         */
        const val SPACE_EM = 0.2485f

        fun px(dp: Float): Int = ceil(dp * DENSITY).toInt()
    }
}
