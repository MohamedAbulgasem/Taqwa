package world.taqwa.app.feature.quran

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.quran.Revelation
import world.taqwa.app.quran.Surah
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A surah's band holds its name (hunt-reader-display-2). On a wide frame, a phone held sideways or a
 * tablet, the page is set at its largest size and the band grows to the name's whole line, so the
 * name is laid out with nothing cut. On a phone held upright the band stays 40 dp tall.
 *
 * Page 1 of the fixtures opens with its band. Its widest line sets it at 28 sp on a 411 dp phone,
 * where the name's line is taller than 40 dp, and at 34 sp on a wide frame. The band draws whatever
 * name it is given: Al-Faatiha's, and Aal-Imraan's, whose madda alef the Mushaf face lacks, so the
 * band draws it as alef and maddah above (bandNameForFace) while its semantics keep quran.db's name.
 */
@OptIn(ExperimentalTestApi::class)
class MushafSurahBandTest {

    /** Al-Faatiha, its name as quran.db has it. */
    private val faatiha = Surah(1, "\u0627\u0644\u0641\u0627\u062A\u062D\u0629", "Al-Faatiha", "The Opening", Revelation.MAKKI, 7, 1, 1)

    /** Aal-Imraan, its name as quran.db has it: it opens with U+0622, which the Hafs face has no glyph for. */
    private val imraan = Surah(3, "\u0622\u0644\u0020\u0639\u0645\u0631\u0627\u0646", "Aal-Imraan", "The Family of Imraan", Revelation.MADANI, 200, 50, 3)

    /** Al-Faatiha's first ayah without its number is the basmala: taken from the fixtures, not retyped. */
    private val basmala = MUSHAF_PAGE_1.lines[1].text!!.let { it.substring(0, digitsStart(it)).trimEnd() }

    /** Page 1, its band drawing [surah]'s name, in a box of the screen's size whatever the test window's. */
    @Composable
    private fun Page(width: Dp, height: Dp, surah: Surah = faatiha) {
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalPlatformFormat provides EnglishPlatformFormat,
        ) {
            Box(Modifier.requiredSize(width, height)) {
                MushafPageView(
                    page = MUSHAF_PAGE_1,
                    surahOf = { surah },
                    basmala = basmala,
                    highlighted = null,
                    bookmarked = false,
                    onTapAyah = { _, _ -> },
                    onClearHighlight = {},
                    onBookmark = {},
                    onCopy = {},
                    onShare = {},
                )
            }
        }
    }

    /** The band's name as laid out, and the height of the one node that draws it. */
    private fun ComposeUiTest.nameLayout(surah: Surah = faatiha): Pair<TextLayoutResult, Float> {
        val node = onAllNodesWithText(surah.nameArabic, useUnmergedTree = true).fetchSemanticsNodes().single()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single() to node.size.height.toFloat()
    }

    private fun TextLayoutResult.cut() = "the name's ${multiParagraph.height} px line is cut to ${size.height} px"

    @Test
    fun aPhoneHeldSidewaysDrawsTheSurahsNameWhole() = runComposeUiTest {
        // 968 dp across the gutters: the 600 dp column, the page scrolling.
        setContent { Page(1000.dp, 700.dp) }
        val (layout, _) = nameLayout()
        assertFalse(layout.didOverflowHeight, layout.cut())
    }

    @Test
    fun aTabletHeldUprightDrawsTheSurahsNameWhole() = runComposeUiTest {
        // The same column, upright, so the page is fitted to the frame's height with the band in it.
        setContent { Page(700.dp, 760.dp) }
        val (layout, _) = nameLayout()
        assertFalse(layout.didOverflowHeight, layout.cut())
    }

    @Test
    fun aNameWithALetterTheMushafFaceLacksIsDrawnWholeToo() = runComposeUiTest {
        // The band is measured with a word of the Mushaf face; this name's first letter is drawn as the
        // face's own alef and maddah above, and the node is still found by quran.db's name.
        setContent { Page(1000.dp, 700.dp, imraan) }
        val (layout, _) = nameLayout(imraan)
        assertFalse(layout.didOverflowHeight, layout.cut())
    }

    @Test
    fun aBandDrawsTheMaddaAlefAsAlefAndMaddahButReadsTheStoredName() = runComposeUiTest {
        setContent { Page(1000.dp, 700.dp, imraan) }
        val (layout, _) = nameLayout(imraan)
        // Drawn: no U+0622, which the face lacks.
        assertEquals("\u0627\u0653\u0644\u0020\u0639\u0645\u0631\u0627\u0646", layout.layoutInput.text.text)
        // Read: the stored name, found by it, and no node reads the drawn spelling.
        assertEquals(0, onAllNodesWithText(layout.layoutInput.text.text, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun aPhoneHeldUprightKeepsTheBandAt40Dp() = runComposeUiTest {
        setContent { Page(411.dp, 760.dp) }
        val (layout, height) = nameLayout()
        val band = with(density) { 40.dp.roundToPx().toFloat() }
        // At this size the name's line is taller than the band, and the band does not grow for it:
        // the name is laid out in the band's 40 dp, as it always was on a phone.
        assertTrue(layout.multiParagraph.height > band, "line ${layout.multiParagraph.height} px, band $band px")
        assertEquals(band, height)
    }
}
