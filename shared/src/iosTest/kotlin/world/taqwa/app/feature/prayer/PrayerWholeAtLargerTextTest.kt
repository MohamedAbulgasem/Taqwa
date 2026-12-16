package world.taqwa.app.feature.prayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.LineSeparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Prayer header's Gregorian date and the Qibla card's distance are kept whole (no-break spaces)
 * only at a larger text size, under a Latin-script interface, Persian and Hindi (review of build 7):
 * at the default size every language draws them with the ordinary spaces it always had, so a narrow
 * phone wraps the header where it always did. Under Arabic they keep their spaces at every size.
 *
 * The Qibla line's own separator is not one of those spaces: under Persian it is the bar
 * ([LineSeparator.BAR]), held to the bearing before it by a no-break space at every size so that a
 * wrapped line never starts with the bar. The counts below are of the spaces outside it, and the
 * bar is checked apart.
 */
@OptIn(ExperimentalTestApi::class)
class PrayerWholeAtLargerTextTest {

    private val gregorian = "22 October 2026"

    /** The one text on Home that holds [part], as its semantics give it. */
    private fun ComposeUiTest.textHolding(part: String): String {
        val texts = onAllNodes(hasText(part, substring = true), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
            .filter { part in it }
            .distinct()
        assertEquals(1, texts.size, "texts holding \"$part\": $texts")
        return texts.single()
    }

    /** The header's date line and the Qibla card's line, in [tag] at [fontScale]. */
    private fun linesIn(tag: String, fontScale: Float): Pair<String, String> = inLanguage(tag) {
        var lines: Pair<String, String>? = null
        runComposeUiTest {
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalTaqwaColors provides LightColors, LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.size(384.dp, 2400.dp)) {
                        PrayerScreen(
                            state = readyHome(),
                            onChooseCity = {},
                            onOpenLocationSettings = {},
                            onOpenQibla = {},
                            onOpenAdhkar = {},
                            onOpenTasbeeh = {},
                        )
                    }
                }
            }
            waitForIdle()
            // The Hijri half, which no rule here touches, finds the header; the degree sign the Qibla line.
            lines = textHolding("1448") to textHolding("\u00B0")
        }
        lines!!
    }

    /**
     * [qibla] without its separator, after checking the separator is the one [tag] takes: the bar,
     * its no-break space before it and an ordinary space after, under Persian; the dot elsewhere.
     */
    private fun outsideTheSeparator(tag: String, fontScale: Float, qibla: String): String {
        val separator = if (tag == "fa") LineSeparator.BAR else LineSeparator.DOT
        assertEquals(1, qibla.split(separator).size - 1, "$tag at ${fontScale}x: the separator in \"$qibla\"")
        if (tag == "fa") assertTrue('\u00B7' !in qibla, "$tag at ${fontScale}x: a dot beside the bar in \"$qibla\"")
        return qibla.replace(separator, " ")
    }

    @Test
    fun atTheDefaultSizeTheDateAndTheDistanceKeepTheirSpacesInEveryLanguage() {
        for (tag in listOf("en", "fa", "hi", "ar")) {
            val (header, qibla) = linesIn(tag, 1f)
            assertTrue("\u2068${gregorian}\u2069" in header, "$tag at 1x: the date is not as it was in \"$header\"")
            assertTrue('\u00A0' !in outsideTheSeparator(tag, 1f, qibla), "$tag at 1x: the Qibla line holds a no-break space: \"$qibla\"")
        }
    }

    @Test
    fun atALargerSizeTheDateAndTheDistanceStayWholeUnderEnglishPersianAndHindi() {
        for (tag in listOf("en", "fa", "hi")) for (fontScale in listOf(1.3f, 2f)) {
            val (header, qibla) = linesIn(tag, fontScale)
            assertTrue("\u2068${gregorian.replace(' ', '\u00A0')}\u2069" in header, "$tag at ${fontScale}x: the date can break in \"$header\"")
            assertEquals(1, outsideTheSeparator(tag, fontScale, qibla).count { it == '\u00A0' }, "$tag at ${fontScale}x: the distance is not held to its unit in \"$qibla\"")
        }
    }

    @Test
    fun underArabicTheyKeepTheirSpacesAtALargerSizeToo() {
        val (header, qibla) = linesIn("ar", 2f)
        assertTrue("\u2068${gregorian}\u2069" in header, "ar at 2x: \"$header\"")
        assertTrue('\u00A0' !in outsideTheSeparator("ar", 2f, qibla), "ar at 2x: \"$qibla\"")
    }
}
