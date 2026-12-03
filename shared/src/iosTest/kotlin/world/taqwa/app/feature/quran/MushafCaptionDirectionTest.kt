package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSLocale
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.ClockFormat
import world.taqwa.app.i18n.IosPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_juz_n
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The juz above a Mushaf page is the interface's words, and it reads in the interface's order.
 * The page itself is right to left in every language. Laid out in that direction, a Latin caption
 * that opens with its number, Turkish's "3. cüz", was drawn as "cüz .3". Under a Latin-script
 * interface the caption takes the interface's own left-to-right direction; Arabic, Urdu and
 * Bengali keep the page's, in which their captions already read in order.
 *
 * The surah's Latin name beside it is Latin text in every interface that shows it, Bengali's
 * included, so it reads left to right too: in the page's direction, surah 80's "'Abasa" was drawn
 * as "Abasa'".
 *
 * Each case lays out the real page (page 3 of the fixtures, juz 1) in the language, with that
 * language's own digits, and reads where each character of the caption is drawn.
 */
@OptIn(ExperimentalTestApi::class)
class MushafCaptionDirectionTest {

    /** Surah 80 as the bundled quran.db names it, opening with the apostrophe of its ayn. */
    private val abasa = Surah(80, "عبس", "'Abasa", "He frowned", Revelation.MAKKI, 42, 585, 30)

    /** The page in the language, its caption naming [surah] (none by default). */
    private fun pageIn(
        tag: String,
        locale: String,
        surah: Surah? = null,
        check: suspend ComposeUiTest.(format: IosPlatformFormat) -> Unit,
    ) = inLanguage(tag) {
        runComposeUiTest {
            val format = IosPlatformFormat(ClockFormat.TWENTY_FOUR_HOUR, NSLocale(localeIdentifier = locale), tag)
            // The theme's body, as the app has it, but not TaqwaTheme itself: its system-bar
            // effect crashes the simulator test process.
            setContent {
                TaqwaThemeBody(dark = false) {
                    CompositionLocalProvider(LocalPlatformFormat provides format) {
                        Box(Modifier.size(411.dp, 760.dp)) {
                            MushafPageView(
                                page = MUSHAF_PAGE_3,
                                surahOf = { surah },
                                basmala = "",
                                highlighted = null,
                                bookmarked = false,
                                onTapAyah = { _, _ -> },
                                onClearHighlight = {},
                                onBookmark = {},
                                onCopy = {},
                                onShare = {},
                                playing = null,
                                playingLive = false,
                                onPlayAyah = { _, _ -> },
                            )
                        }
                    }
                }
            }
            waitForIdle()
            check(format)
        }
    }

    private fun captionIn(tag: String, locale: String, check: (caption: String, drawn: TextLayoutResult) -> Unit) =
        pageIn(tag, locale) { format ->
            val caption = juzCaption(format)
            check(caption, drawnText(caption))
        }

    private suspend fun juzCaption(format: IosPlatformFormat): String =
        getString(Res.string.quran_juz_n, format.localizedDigits(MUSHAF_PAGE_3.juz))

    /** The node showing [text], as it is drawn. */
    private fun ComposeUiTest.drawnText(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        onNode(hasText(text), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return drawn(layouts.single())
    }

    /**
     * The text as it is drawn. The layout a test is handed is laid out again from the style alone
     * (Compose 1.12's `ParagraphLayoutCache.slowCreateTextLayoutResultOrNull`), without the layout
     * direction the drawn paragraph resolves its style with, so it reads left to right whatever was
     * drawn. Measured again here from the same input in the text's own layout direction, as the
     * drawn paragraph is.
     */
    private fun drawn(layout: TextLayoutResult): TextLayoutResult {
        val input = layout.layoutInput
        return TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection).measure(
            text = input.text,
            style = input.style,
            overflow = input.overflow,
            softWrap = input.softWrap,
            maxLines = input.maxLines,
            constraints = input.constraints,
            layoutDirection = input.layoutDirection,
            density = input.density,
            fontFamilyResolver = input.fontFamilyResolver,
        )
    }

    /** Every character of [caption] is drawn to the right of the one before it: it reads left to right. */
    private fun assertReadsLeftToRight(caption: String, drawn: TextLayoutResult) {
        val lefts = caption.indices.map { drawn.getBoundingBox(it).left }
        val order = caption.indices.sortedBy { lefts[it] }.joinToString("") { caption[it].toString() }
        assertEquals(caption, order, "\"$caption\" is drawn as \"$order\"")
    }

    /** Laid out in the page's right-to-left direction, as before. */
    private fun assertInThePagesDirection(caption: String, drawn: TextLayoutResult) =
        assertEquals(LayoutDirection.Rtl, drawn.layoutInput.layoutDirection, "\"$caption\" is not laid out right to left")

    /** The row keeps its sides: the juz on the right, the page's start, and [name] on the left. */
    private suspend fun ComposeUiTest.assertTheJuzIsOnTheRightOf(name: String, format: IosPlatformFormat) {
        val juz = onNode(hasText(juzCaption(format)), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val surah = onNode(hasText(name), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(juz.left > surah.right, "the juz ($juz) is not on the right of \"$name\" ($surah)")
    }

    @Test
    fun theTurkishJuzReadsWithItsNumberFirst() = captionIn("tr", "tr_TR") { caption, drawn ->
        assertEquals("1. cüz", caption)
        assertReadsLeftToRight(caption, drawn)
    }

    @Test
    fun theEnglishJuzReadsLeftToRight() = captionIn("en", "en_GB") { caption, drawn ->
        assertEquals("Juz 1", caption)
        assertReadsLeftToRight(caption, drawn)
    }

    @Test
    fun theFrenchJuzReadsLeftToRight() = captionIn("fr", "fr_FR") { caption, drawn ->
        assertEquals("Juz 1", caption)
        assertReadsLeftToRight(caption, drawn)
    }

    @Test
    fun theIndonesianJuzReadsLeftToRight() = captionIn("id", "id_ID") { caption, drawn ->
        assertReadsLeftToRight(caption, drawn)
    }

    /** Its first character, the first letter of the word, is drawn to the right of the number at its end. */
    @Test
    fun theArabicJuzKeepsThePagesDirection() = captionIn("ar", "ar_EG") { caption, drawn ->
        assertInThePagesDirection(caption, drawn)
        assertTrue(drawn.getBoundingBox(0).left > drawn.getBoundingBox(caption.lastIndex).left, "\"$caption\" does not read right to left")
    }

    @Test
    fun theUrduJuzKeepsThePagesDirection() = captionIn("ur", "ur_PK") { caption, drawn ->
        assertInThePagesDirection(caption, drawn)
        assertTrue(drawn.getBoundingBox(0).left > drawn.getBoundingBox(caption.lastIndex).left, "\"$caption\" does not read right to left")
    }

    /** Bengali's letters and digits run left to right of their own, so in the page's direction its caption still reads in order. */
    @Test
    fun theBengaliJuzKeepsThePagesDirectionAndReadsInOrder() = captionIn("bn", "bn_BD") { caption, drawn ->
        assertInThePagesDirection(caption, drawn)
        assertTrue(drawn.getBoundingBox(0).left < drawn.getBoundingBox(caption.lastIndex).left, "\"$caption\" does not read left to right")
    }

    @Test
    fun theSurahsLatinNameReadsWithItsApostropheFirst() = pageIn("en", "en_GB", abasa) { format ->
        assertReadsLeftToRight("'Abasa", drawnText("'Abasa"))
        assertTheJuzIsOnTheRightOf("'Abasa", format)
    }

    /** Bengali shows the Latin name as well: only Arabic and Urdu show the Arabic one. */
    @Test
    fun theSurahsLatinNameReadsLeftToRightUnderBengali() = pageIn("bn", "bn_BD", abasa) { format ->
        assertReadsLeftToRight("'Abasa", drawnText("'Abasa"))
        assertTheJuzIsOnTheRightOf("'Abasa", format)
    }
}
