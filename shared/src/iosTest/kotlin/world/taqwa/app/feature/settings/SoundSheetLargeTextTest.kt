package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.domain.AdhanVoice
import world.taqwa.app.domain.PrayerSound
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The notification sound sheet (Tahajjud, Duha, Iqama and Adhkar, and a prayer's while Iqama is
 * off) held its four sounds and its footnote in a plain column, so at twice the text size on a
 * 360 dp phone the full Adhan and the footnote were below the screen's edge with no way to reach
 * them. Larger text now scrolls it, as the sheets beside it always did; the default size is drawn
 * as before and has no scroll at all. The sheet's content in 360 by 640 dp, about what a sheet has
 * on a 360 by 780 dp phone.
 */
@OptIn(ExperimentalTestApi::class)
class SoundSheetLargeTextTest {

    private fun ComposeUiTest.show(fontScale: Float) {
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        SoundSheet(
                            current = PrayerSound.ADHAN,
                            voice = AdhanVoice.ORIGINAL,
                            onPick = {},
                            onPreview = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    /** The drawn words, not the merged row that also says them. */
    private fun ComposeUiTest.drawn(text: String, substring: Boolean = false) =
        onNode(
            hasText(text, substring = substring) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        )

    @Test
    fun theAdhanAndTheFootnoteCanBeScrolledIntoViewAtTwiceTheTextSize() = inLanguage("en") {
        runComposeUiTest {
            show(2f)
            for ((text, substring) in listOf("Adhan" to false, "A prayer notification plays the first" to true)) {
                val node = drawn(text, substring)
                node.performScrollTo()
                waitForIdle()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(bounds.top >= 0.dp && bounds.bottom <= 640.dp, "\"$text\" is at $bounds, outside the sheet's 640 dp")
            }
        }
    }

    @Test
    fun theDefaultSizeHasNoScrollAndKeepsItsRowsWhereTheyWere() = inLanguage("en") {
        runComposeUiTest {
            show(1f)
            onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true)
                .assertCountEquals(0)
            val rows = listOf("Notification sound", "Silent", "Notification", "Takbir", "Adhan")
            val seen = rows.map { drawn(it).getUnclippedBoundsInRoot().let { b -> "$it ${b.top.value} ${b.bottom.value}" } } +
                drawn("A prayer notification plays the first", substring = true).getUnclippedBoundsInRoot()
                    .let { "footnote ${it.top.value} ${it.bottom.value}" }
            assertEquals(PINS_AT_DEFAULT_SIZE, seen)
        }
    }

    private companion object {
        /** Read from the sheet before the change: each row's top and bottom in dp. */
        val PINS_AT_DEFAULT_SIZE = listOf(
            "Notification sound 0.0 33.0",
            "Silent 61.0 84.0",
            "Notification 132.0 155.0",
            "Takbir 222.0 245.0",
            "Adhan 312.0 335.0",
            "footnote 386.0 443.0",
        )
    }
}
