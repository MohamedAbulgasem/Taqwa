package world.taqwa.app.feature.quran

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.quran_action_copied
import world.taqwa.app.resources.quran_action_copy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The action row's "Copied" feedback to a screen reader: the copy label is swapped for "Copied"
 * for a moment, and the swap is a polite live region, so the confirmation is announced instead of
 * being a silent change under the reader's finger. Only the semantics are asserted. Whether
 * VoiceOver speaks the change is for an iPhone to settle.
 */
@OptIn(ExperimentalTestApi::class)
class AyahCopiedLiveRegionTest {

    private var copies = 0

    @Composable
    private fun Row(copySucceeds: Boolean = true) {
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides EnglishPlatformFormat) {
                AyahActions(
                    bookmarked = false,
                    onBookmark = {},
                    onCopy = { copies++; copySucceeds },
                    onShare = {},
                )
            }
        }
    }

    private fun SemanticsNodeInteraction.live() =
        fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion)

    @Test
    fun theCopiedLabelIsAPoliteLiveRegion() = runComposeUiTest {
        val copy = getString(Res.string.quran_action_copy)
        val copied = getString(Res.string.quran_action_copied)
        setContent { Row() }
        mainClock.autoAdvance = false
        onNodeWithText(copy).performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertEquals(1, copies)
        assertEquals(LiveRegionMode.Polite, onNodeWithText(copied).live())
    }

    @Test
    fun theCopyLabelAtRestIsNotLiveAndTheRegionEndsWithTheFeedback() = runComposeUiTest {
        val copy = getString(Res.string.quran_action_copy)
        val copied = getString(Res.string.quran_action_copied)
        setContent { Row() }
        mainClock.autoAdvance = false
        assertNull(onNodeWithText(copy).live(), "an idle row announces nothing")
        onNodeWithText(copy).performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        onNodeWithText(copied).assertExists()
        mainClock.advanceTimeBy(1_600L)
        assertNull(onNodeWithText(copy).live(), "the label back to Copy is not announced")
    }

    @Test
    fun aCopyThatDidNotHappenAnnouncesNothing() = runComposeUiTest {
        val copy = getString(Res.string.quran_action_copy)
        setContent { Row(copySucceeds = false) }
        mainClock.autoAdvance = false
        onNodeWithText(copy).performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()
        assertEquals(1, copies)
        assertNull(onNodeWithText(copy).live())
    }
}
