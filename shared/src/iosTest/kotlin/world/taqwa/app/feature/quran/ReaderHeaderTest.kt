package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.feature.prayer.layoutOf
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_juz_page
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reader's header names the surah and where it is ("Juz 30 · Page 604") between the back
 * chevron and three buttons. At twice the text size both were cut at the side in 1.7.0 and in
 * Manrope ("Al-Fatih", "Juz 1 ·"), and in Manrope the longest surah names were cut at the default
 * size too ("Al-Muddaththir" broke at its hyphen and showed "Al-"). Now a text that does not fit
 * shrinks until it does; one that fits is drawn as its style says. The longest surah names, on a
 * 360 dp phone, in every Latin-script interface.
 */
@OptIn(ExperimentalTestApi::class)
class ReaderHeaderTest {

    private fun ComposeUiTest.header(title: String, caption: String, fontScale: Float, width: Dp = 360.dp, stepDown: Boolean? = null) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalTitlesStepDownOverride provides stepDown,
                ) {
                    Box(Modifier.width(width)) {
                        ReaderHeader(title, caption, mushafSelected = false, onBack = {}, onToggleMode = {}, onOpenSheet = {})
                    }
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun theSurahAndItsPlaceAreWholeAtEveryTextSize() {
        for (tag in listOf("en", "fr", "tr", "id", "ms")) inLanguage(tag) {
            for (title in TITLES) for (fontScale in listOf(1f, 1.3f, 2f)) runComposeUiTest {
                val caption = getString(Res.string.quran_juz_page, "30", "604")
                header(title, caption, fontScale)
                assertOnOneWholeLine(title, "$tag at ${fontScale}x")
                assertOnOneWholeLine(caption, "$tag at ${fontScale}x")
                // A text that fits is drawn as its style says: at the default size, "Al-Fatiha" and the
                // caption are exactly as long as they are in their own 17 and 12 sp. Malay's caption,
                // "Juzuk 30 · Halaman 604", is wider than the 360 dp header leaves it at its own 12 sp,
                // so the shrink draws it a little smaller there, whole on its line (above).
                if (fontScale == 1f && title == "Al-Fatiha") {
                    assertDrawnAtItsOwnSize(title, 17.sp, "$tag at 1x")
                    if (tag == "ms") assertShrunkToItsRoom(caption, 12.sp, "$tag at 1x") else assertDrawnAtItsOwnSize(caption, 12.sp, "$tag at 1x")
                }
            }
        }
    }

    /**
     * A title that fits at a larger text size is drawn at that size, not a step under it: the
     * shrink's steps end exactly at the asked size. "Al-Fatiha" in the iPhone 17 Pro's 402 dp at
     * the iPhone's largest text size, where it fits whole.
     */
    @Test
    fun aTitleThatFitsAtALargerTextSizeIsDrawnAtThatSize() = inLanguage("en") {
        for (fontScale in listOf(1.13f, 1.35f)) runComposeUiTest {
            header("Al-Fatiha", "Juz 1 · Page 1", fontScale, width = 402.dp)
            val layout = layoutOf("Al-Fatiha")
            val input = layout.layoutInput
            val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
                .measure("Al-Fatiha", input.style, softWrap = false, maxLines = 1)
            val drawn = layout.getLineRight(0) - layout.getLineLeft(0)
            val expected = own.getLineRight(0) - own.getLineLeft(0)
            assertTrue(abs(drawn - expected) <= 0.5f, "at ${fontScale}x \"Al-Fatiha\" is $drawn px long, $expected px at its own size")
        }
    }

    /**
     * Under the Bengali interface the title is the surah's Latin name, as under the Latin-script
     * ones, and it shrinks as it does there (the owner's answer to A53): until now only a
     * Latin-script interface shrank it, so on a 360 dp phone at the default size "Al-Mumtahanah",
     * "Al-Munafiqun", "Al-Muzzammil" and "Al-Muddaththir" broke at their hyphen and showed "Al-",
     * with no ellipsis. Each of the four, on a 320, 360 and 411 dp phone, is drawn as the shrink
     * draws it ([headerTextMisfit]); on 360 and 411 dp that is whole on its line. On 320 dp none of
     * the four fits even at three quarters of its size, there or in English, so there it is drawn at
     * that least size.
     */
    @Test
    fun theLongestNamesShrinkUnderTheBengaliInterfaceAsUnderTheLatinOnes() = inLanguage("bn") {
        for (width in listOf(320.dp, 360.dp, 411.dp)) for (title in BENGALI_CUT) runComposeUiTest {
            val digits = createPlatformFormat()
            header(title, getString(Res.string.quran_juz_page, digits.localizedDigits(28), digits.localizedDigits(549)), fontScale = 1f, width = width)
            val what = "bn in $width at 1x"
            assertNull(headerTextMisfit(title, fontScale = 1f, HeaderFit.SHRINK), what)
            if (width > 320.dp) assertTrue(headerTextFits(title, fontScale = 1f), "$what: \"$title\" does not fit even after the shrink")
        }
    }

    /**
     * Above the default size under the Bengali interface a title no line of which may end between its
     * words, and which no size from its own down to the default size's fits, is drawn as the default
     * size draws it: on its one line, at the very size (OB1, the owner's answer of 29 November 2026).
     * That is Android's rule ([titlesStepDownOnOneLine]), where it is every long name, its breaker ending
     * no line after a hyphen; the iPhone keeps round 2's two lines (the next test). It is turned on here
     * ([LocalTitlesStepDownOverride]) since only here can a test lay the header out: this holds the
     * composable's side of the rule (one line, the step-down wired to twoLinesWhole) and
     * [ShrunkAsAtDefault]'s size under iOS's straight-line text scaling. ReaderTitleBreaksTest holds the
     * decision on Android's line breaks, and the devices step the size in Android's own pixels under its
     * curve. "Al-'Ankabut", whose hyphen an apostrophe follows (no line may end there even on the
     * iPhone), in a room too narrow for it at its own size: shrunk and whole where the default size has
     * it whole (320 dp), and cut on its one line at the shrink's floor where the default size cuts it
     * there (300 and 280 dp). Without the rule it takes two lines at the default size's size, broken
     * inside its word.
     */
    @Test
    fun aTitleWithNoWholeWordLayoutIsDrawnAsAtTheDefaultSize() = inLanguage("bn") {
        val title = "Al-'Ankabut"
        val caption = "পারা ২০ · পৃষ্ঠা ৩৯৬"
        val seen = mutableListOf<String>()
        for (width in listOf(320.dp, 300.dp, 280.dp)) {
            var line = 0f
            var end = 0
            var height = 0f
            var shrinks = false
            runComposeUiTest {
                header(title, caption, fontScale = 1f, width = width)
                val (layout, box) = drawnOf(title)
                line = layout.getLineRight(0) - layout.getLineLeft(0)
                end = layout.getLineEnd(0)
                height = box.height
                shrinks = !HeaderMeasure(layout, title).fits(17f)
            }
            assertTrue(shrinks, "\"$title\" fits $width at its own size: this width tests nothing")
            seen += if (end == title.length) "whole in $width" else "cut in $width"
            for (fontScale in listOf(1.15f, 1.3f, 1.5f, 2f)) runComposeUiTest {
                header(title, caption, fontScale, width, stepDown = true)
                val (layout, box) = drawnOf(title)
                val what = "bn in $width at ${fontScale}x"
                val drawn = layout.getLineRight(0) - layout.getLineLeft(0)
                assertEquals(1, layout.lineCount, "$what: \"$title\"'s lines")
                assertEquals(end, layout.getLineEnd(0), "$what: \"$title\" ends its line at ${layout.getLineEnd(0)}, at $end at 1x")
                assertTrue(abs(drawn - line) <= 0.1f, "$what: \"$title\" is $drawn px long, $line px at 1x")
                assertTrue(abs(box.height - height) <= 0.5f, "$what: \"$title\" is ${box.height} px tall, $height px at 1x")
            }
        }
        assertEquals(listOf("whole in 320.0.dp", "cut in 300.0.dp", "cut in 280.0.dp"), seen)
    }

    /**
     * The iPhone takes no OB1 step-down (the owner's call B1 of 1.8.0 keeps it as it was): a name with
     * no break even here keeps round 2's two lines above the default size, at the default size's size,
     * as before. "Al-'Ankabut" on a 320 dp iPhone (an SE, 12 mini or 13 mini at Display Zoom), the room
     * that leaves it no whole-word layout: two lines, the first ending inside the word.
     */
    @Test
    fun onTheIPhoneATitleWithNoBreakKeepsRoundTwosTwoLines() = inLanguage("bn") {
        val title = "Al-'Ankabut"
        val caption = "পারা ২০ · পৃষ্ঠা ৩৯৬"
        for (fontScale in listOf(1.15f, 1.3f, 1.5f, 2f)) runComposeUiTest {
            header(title, caption, fontScale, width = 320.dp)
            val (layout, _) = drawnOf(title)
            val what = "bn in 320 dp at ${fontScale}x"
            assertEquals(2, layout.lineCount, "$what: \"$title\"'s lines")
            assertTrue(!endsBetweenWords(title, layout.getLineEnd(0)), "$what: \"$title\"'s first line ends at ${layout.getLineEnd(0)}")
        }
    }
}

/** The four titles the Bengali interface cut at the default size on a 360 dp phone (A53). */
private val BENGALI_CUT = listOf("Al-Mumtahanah", "Al-Munafiqun", "Al-Muzzammil", "Al-Muddaththir")

/** How a header text is drawn: as the 1.8.0 shrink draws it, or at its own size, as 1.7.0 drew it, cut where it is too long. */
internal enum class HeaderFit { SHRINK, OWN_SIZE }

/** The drawn `Text` with exactly these words: an Arabic caption ("صفحة") holds surah 38's name. */
internal fun headerTextNode(text: String) = hasText(text, substring = false) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

/** The drawn text's layout, as its semantics answer, and its box in the root, in pixels: one look-up. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.drawnOf(text: String): Pair<TextLayoutResult, Rect> {
    val node = onNode(headerTextNode(text), useUnmergedTree = true).fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    return layouts.single() to node.boundsInRoot
}

/** [text] laid out afresh, as the header lays it out, at each size its [HeaderFit] may draw it at. */
private class HeaderMeasure(layout: TextLayoutResult, val text: String) {
    private val input = layout.layoutInput
    private val measurer = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
    private val laidOut = HashMap<Float, TextLayoutResult>()

    /** The size the text's style asks for. An auto-sized text's semantics answer with it, not with the size it is drawn at. */
    val own: Float = input.style.fontSize.value

    /** One line at most in the room the text has, as the header's `Text(maxLines = 1)` and its shrink lay it out. */
    fun at(size: Float): TextLayoutResult = laidOut.getOrPut(size) {
        measurer.measure(
            text, input.style.copy(fontSize = size.sp), softWrap = true, maxLines = 1,
            constraints = Constraints(maxWidth = input.constraints.maxWidth),
        )
    }

    fun fits(size: Float): Boolean = !at(size).hasVisualOverflow

    /**
     * The size OwnSizeOrShrunk draws the text at: [own] where it fits there, else the largest of
     * TextAutoSize.StepBased's sizes that fits, which go up from three quarters of the size the
     * default text size draws it at in quarter points, else the least of them. A longer text needs
     * more room at a larger size, so the sizes that fit are the lower ones; the search starts at the
     * step the text's one-line width at its own size points to and walks to the last that fits.
     */
    fun shrunk(fontScale: Float): Float {
        if (fits(own)) return own
        val least = own / fontScale.coerceAtLeast(1f) * 0.75f
        var top = 0
        while (least + (top + 1) * 0.25f < own) top++
        fun step(k: Int) = least + k * 0.25f
        val oneLine = at(own).multiParagraph.intrinsics.maxIntrinsicWidth
        var k = ((own * input.constraints.maxWidth / oneLine - least) / 0.25f).toInt().coerceIn(0, top)
        if (fits(step(k))) {
            while (k < top && fits(step(k + 1))) k++
        } else {
            while (k > 0 && !fits(step(k))) k--
        }
        return step(k)
    }
}

/** Whether [text] in the header, at the size its shrink draws it at, is whole on its line. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.headerTextFits(text: String, fontScale: Float): Boolean {
    val measure = HeaderMeasure(drawnOf(text).first, text)
    return measure.fits(measure.shrunk(fontScale))
}

/**
 * Null when [text], drawn in the header at [fontScale], is drawn as [fit] says, else what differs.
 * Its words are laid out afresh at the size [fit] gives, in the drawn text's style, font, density
 * and room, and that layout must be the drawn one: the text's box as wide and as tall, and, where
 * the size is under its own, the auto-sized text's line ending where it does and as long. Not the
 * plain `Text`'s semantics alone, which lay it out again and under the Bengali interface not in the
 * drawn face (the four titles of [BENGALI_CUT] answered whole, 108 px long, where the screen shows
 * "Al-"); the box is the drawn one in both.
 */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.headerTextMisfit(text: String, fontScale: Float, fit: HeaderFit): String? {
    val (layout, box) = drawnOf(text)
    val measure = HeaderMeasure(layout, text)
    val size = if (fit == HeaderFit.SHRINK) measure.shrunk(fontScale) else measure.own
    val expected = measure.at(size)
    val drawnLine = layout.getLineRight(0) - layout.getLineLeft(0)
    val expectedLine = expected.getLineRight(0) - expected.getLineLeft(0)
    return when {
        abs(box.width - expected.size.width) > 1f || abs(box.height - expected.size.height) > 1f ->
            "\"$text\" is drawn in ${box.width} x ${box.height} px, ${expected.size} at $size sp ($fit)"
        size < measure.own && (layout.getLineEnd(0) != expected.getLineEnd(0) || abs(drawnLine - expectedLine) > 0.5f) ->
            "\"$text\" ends its line at ${layout.getLineEnd(0)} after $drawnLine px, at ${expected.getLineEnd(0)} after $expectedLine px at $size sp ($fit)"
        else -> null
    }
}

/**
 * [text] drawn whole on its one line: every character of it on the first line (a text cut at one
 * line, or broken inside a word, ends its first line early) and that line inside the box it is drawn
 * in. Read from the layout as drawn, at the size it was shrunk to: assertWhole measures the text
 * again in its style's own size, which an auto-sized text does not draw at.
 */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.assertOnOneWholeLine(text: String, what: String) {
    val layout = layoutOf(text)
    assertEquals(text.length, layout.getLineEnd(0), "$what: \"$text\" ends its line at ${layout.getLineEnd(0)}: \"${text.substring(0, layout.getLineEnd(0))}\"")
    assertTrue(!layout.isLineEllipsized(0), "$what: \"$text\" ends in an ellipsis")
    assertTrue(
        layout.getLineRight(0) - layout.getLineLeft(0) <= layout.size.width + 1f,
        "$what: \"$text\" is ${layout.getLineRight(0) - layout.getLineLeft(0)} px long in a box ${layout.size.width} px wide",
    )
}

/** [text] drawn at [size], its style's own: its line exactly as long as the text measured at that size. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.assertDrawnAtItsOwnSize(text: String, size: TextUnit, what: String) {
    val layout = layoutOf(text)
    val input = layout.layoutInput
    assertEquals(size, input.style.fontSize, "$what: \"$text\"'s style")
    val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        .measure(text, input.style, softWrap = false, maxLines = 1)
    val drawn = layout.getLineRight(0) - layout.getLineLeft(0)
    val expected = own.getLineRight(0) - own.getLineLeft(0)
    assertTrue(abs(drawn - expected) <= 0.5f, "$what: \"$text\" is $drawn px long, $expected px at its own $size")
}

/**
 * [text], whose style asks for [size], drawn smaller than that and no smaller than the shrink's
 * floor, three quarters of it: a text too wide for its room at its own size.
 */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.assertShrunkToItsRoom(text: String, size: TextUnit, what: String) {
    val layout = layoutOf(text)
    val input = layout.layoutInput
    assertEquals(size, input.style.fontSize, "$what: \"$text\"'s style")
    val own = TextMeasurer(input.fontFamilyResolver, input.density, input.layoutDirection)
        .measure(text, input.style, softWrap = false, maxLines = 1)
    val drawn = layout.getLineRight(0) - layout.getLineLeft(0)
    val whole = own.getLineRight(0) - own.getLineLeft(0)
    assertTrue(drawn < whole - 0.5f && drawn >= whole * 0.75f - 0.5f, "$what: \"$text\" is $drawn px long, $whole px at its own $size")
}

private val TITLES = listOf("Al-Fatiha", "Al-Muddaththir", "Al-Mumtahanah", "Al-Mutaffifin")
