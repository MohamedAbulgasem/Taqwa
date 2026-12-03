package world.taqwa.app.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The timetable's earlier-than warning ("Cape community calendar": its Isha begins 10 minutes
 * before the cautious times…) asks with a button and a link under it. At twice the text size the
 * link, "Follow it", was half under the screen's edge in 1.7.0 and wholly below it in Manrope's
 * taller lines; the sheet now scrolls, so the link can be brought into view and tapped. The
 * sheet's content in 360 by 400 dp.
 */
@OptIn(ExperimentalTestApi::class)
class ConfirmSheetScrollTest {

    @Test
    fun bothAnswersCanBeScrolledIntoViewAtTwiceTheTextSize() = inLanguage("en") {
        runComposeUiTest {
            setContent {
                val density = LocalDensity.current
                TaqwaThemeBody(dark = false) {
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                        Box(Modifier.size(360.dp, 400.dp)) {
                            ConfirmSheetContent(
                                title = "Cape community calendar",
                                body = "Its Isha begins 10 minutes before the cautious times on some days. Follow it only if your mosque does.",
                                safe = "Keep Automatic",
                                other = "Follow it",
                                onSafe = {},
                                onOther = {},
                            )
                        }
                    }
                }
            }
            waitForIdle()
            for (text in listOf("Keep Automatic", "Follow it")) {
                // The drawn words: the button and the link carry them on their own nodes too, since
                // each clears its Text and sets its label itself (accessibility round 2).
                val node = onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
                node.performScrollTo()
                waitForIdle()
                val bounds = node.getUnclippedBoundsInRoot()
                assertTrue(bounds.top >= 0.dp && bounds.bottom <= 400.dp, "\"$text\" is at $bounds, outside the sheet's 400 dp")
            }
        }
    }
}
