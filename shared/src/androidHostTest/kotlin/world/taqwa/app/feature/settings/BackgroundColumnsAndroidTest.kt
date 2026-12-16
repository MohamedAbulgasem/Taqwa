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

    /** Hindi's four options at [sp]: the layout's own least widths, and those the hyphen rule makes of them. */
    private fun hindi(sp: Float): Pair<List<Int>, List<Int>> {
        val own = HINDI_LONGEST_PART_EM.map { px(it * sp) + PADDING }
        val hyphenated = listOf(0, 0, 0, px(HINDI_HYPHENATED_EM * sp))
        return own to own.indices.map { backgroundLeastWidth(own[it], hyphenated[it], PADDING) }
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

        fun px(dp: Float): Int = ceil(dp * DENSITY).toInt()
    }
}
