package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_juz_page
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Under English, French, Turkish and Indonesian the reader's caption joins each number to its word by
 * a no-break space (`quran_juz_page`), so that where the one line a Latin-script interface gives it
 * cuts it, the cut never falls between "Page" and its number. Manrope draws a no-break space as wide
 * as a space, so wherever the caption fits its line the header at the default size is as it was: here
 * that is the header drawing the caption with its no-break spaces and with plain ones, at the same
 * size it shrinks to, in the same box, line for line the same run. Not a pixel check: the owner's own
 * look on an iPhone is.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderCaptionNoBreakSpaceTest {

    private fun ComposeUiTest.header(caption: String, fontScale: Float, width: Dp) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.width(width)) {
                        ReaderHeader("An-Naba", caption, mushafSelected = false, onBack = {}, onToggleMode = {}, onOpenSheet = {})
                    }
                }
            }
        }
        waitForIdle()
    }

    /** One line of a drawn caption: where it ends in the text, and where its run starts and stops. */
    private data class Line(val end: Int, val left: Float, val right: Float)

    /** What the header drew of a caption: its box, whether its line cut it, and its lines. */
    private data class Drawn(val size: IntSize, val cut: Boolean, val lines: List<Line>)

    /**
     * [caption] as the header draws it. Drawn, not laid out again: under a Latin-script interface the
     * caption shrinks to fit its line, and only the header's own pass knows the size it shrank to.
     */
    private fun ComposeUiTest.drawn(caption: String, fontScale: Float, width: Dp): Drawn {
        header(caption, fontScale, width)
        val layout = drawnOf(caption).first
        return Drawn(
            layout.size, layout.didOverflowHeight || layout.didOverflowWidth,
            (0 until layout.lineCount).map { Line(layout.getLineEnd(it), layout.getLineLeft(it), layout.getLineRight(it)) },
        )
    }

    /**
     * Whether a caption whose one line ends at [end] is cut at its dot, before or after it: the line
     * shows the juz with its word, and the cut hides the page with its word. 1.9.0's strings fail it
     * where they are cut: Indonesian's on a 320 dp screen showed "Juz 30 · Halaman ", the page's word
     * without its number, and a Turkish cut after "582." would show a number without its word.
     */
    private fun cutAtItsDot(caption: String, end: Int): Boolean {
        val shown = caption.take(end).trimEnd()
        val juz = caption.substringBefore(" · ")
        return shown == juz || shown == "$juz ·"
    }

    /**
     * Where the caption fits its line at the default size, the no-break spaces move nothing. Where it
     * does not even at the least size it shrinks to (Indonesian's on a 320 dp screen: an iPhone SE or
     * mini at Display Zoom), the header cuts it where a line may last end, as 1.9.0 did, and the
     * no-break spaces may move that cut: 1.9.0 showed the page's word without its number, they end the
     * caption at its dot. That is the owner's call, so the run prints each such caption and holds only
     * that it is cut at its dot ([cutAtItsDot]), never between a word and its number.
     */
    @Test
    fun atTheDefaultSizeTheNoBreakSpacesMoveNothingWhereTheCaptionFits() {
        val moved = mutableListOf<String>()
        val cut = mutableListOf<String>()
        val apart = mutableListOf<String>()
        val unjoined = mutableListOf<String>()
        for (tag in TAGS) inLanguage(tag) {
            for (width in WIDTHS) for ((juz, page) in PLACES) {
                var caption = ""
                lateinit var joined: Drawn
                runComposeUiTest {
                    val digits = createPlatformFormat()
                    caption = getString(Res.string.quran_juz_page, digits.localizedDigits(juz), digits.localizedDigits(page))
                    joined = drawn(caption, fontScale = 1f, width = width)
                }
                val bare = caption.replace(NBSP, ' ')
                lateinit var plain: Drawn
                runComposeUiTest { plain = drawn(bare, fontScale = 1f, width = width) }
                val what = "$tag in $width, \"$bare\""
                if (caption.count { it == NBSP } != 2) unjoined += what
                if (joined.cut && plain.cut) {
                    val end = joined.lines[0].end
                    val shown = bare.take(plain.lines[0].end)
                    val shownJoined = caption.take(end).replace(NBSP, ' ')
                    cut += "$what: shown as \"$shown\", with the no-break spaces \"$shownJoined\"" +
                        if (shown == shownJoined) " (the same)" else " (moved)"
                    if (!cutAtItsDot(caption, end)) apart += "$what: its line shows \"$shownJoined\""
                } else {
                    val same = joined.cut == plain.cut && joined.size == plain.size &&
                        joined.lines.size == plain.lines.size &&
                        joined.lines.zip(plain.lines).all { (a, b) -> abs(a.left - b.left) < 0.01f && abs(a.right - b.right) < 0.01f }
                    if (!same) moved += "$what: $plain, with the no-break spaces $joined"
                }
            }
        }
        println("Captions cut at the default size (${cut.size}):\n" + cut.joinToString("\n"))
        assertEquals(emptyList(), apart, "captions cut between a word and its number")
        assertEquals(emptyList(), moved, "captions whole at the default size that the no-break spaces move")
        assertEquals(emptyList(), unjoined, "captions without their two no-break spaces")
    }

    /**
     * At a larger size the caption shrinks no lower than the default size draws it, in pixels (the
     * shrink's floor is three quarters of the default size's), in a room that does not grow, so the
     * captions cut here are the ones cut at the default size, and at the same place. This holds that
     * no larger size cuts one between a word and its number, should that floor ever move.
     */
    @Test
    fun atALargerSizeNoCutFallsBetweenAWordAndItsNumber() {
        val cut = mutableListOf<String>()
        val apart = mutableListOf<String>()
        for (tag in TAGS) inLanguage(tag) {
            for (fontScale in listOf(1.15f, 1.3f, 1.5f, 2f)) for (width in listOf(320.dp, 360.dp)) for ((juz, page) in PLACES) runComposeUiTest {
                val digits = createPlatformFormat()
                val caption = getString(Res.string.quran_juz_page, digits.localizedDigits(juz), digits.localizedDigits(page))
                header(caption, fontScale, width)
                val drawn = drawnOf(caption).first
                if (drawn.didOverflowHeight) {
                    val end = drawn.getLineEnd(0)
                    val what = "$tag at ${fontScale}x in $width, \"${caption.replace(NBSP, ' ')}\": its line shows \"${caption.take(end).replace(NBSP, ' ')}\""
                    cut += what
                    if (!cutAtItsDot(caption, end)) apart += what
                }
            }
        }
        println("Captions cut at a larger size (${cut.size}):\n" + cut.joinToString("\n"))
        assertEquals(emptyList(), apart, "captions cut between a word and its number")
        // Some caption here is cut, or this tests nothing.
        assertTrue(cut.isNotEmpty(), "no caption was cut")
    }

    private companion object {
        const val NBSP = '\u00A0'
        val TAGS = listOf("en", "fr", "tr", "id")

        /** 320 (an iPhone at Display Zoom), 375 (an SE), 393 and 430 (iPhones as they come), and Android's 360 and 411. */
        val WIDTHS = listOf(320.dp, 360.dp, 375.dp, 393.dp, 411.dp, 430.dp)

        /** Juz 30 at page 582, where the card saw the number alone, and the juz and page LargeTextScreensTest pins. */
        val PLACES = listOf(30 to 582, 28 to 549)
    }
}
