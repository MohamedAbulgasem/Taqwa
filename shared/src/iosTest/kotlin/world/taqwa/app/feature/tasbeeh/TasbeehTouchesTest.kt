package world.taqwa.app.feature.tasbeeh

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.tasbeeh_title
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.DhikrPart
import world.taqwa.app.tasbeeh.TasbeehPreset
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tasbeeh tells the display's hold (keepScreenOnUntilIdle, WP50) of every touch on the screen and
 * of every count, through onTouched: the 30 minutes start again at each. A touch is read on its
 * way down and taken from nothing, so a tap still counts; and a screen reader's count, which comes
 * as the surface's action and never as a touch on the window, is told all the same.
 */
@OptIn(ExperimentalTestApi::class)
class TasbeehTouchesTest {

    private val format = createPlatformFormat()

    private val phrase = "My phrase"
    private val custom = TasbeehPreset("custom-1", listOf(DhikrPart(Dhikr("custom-1", phrase), 33)), custom = true)
    private val state = TasbeehUiState(preset = custom, state = TasbeehState("custom-1", 12, 1), custom = listOf(custom))

    private class Calls {
        var taps = 0
        var touches = 0
    }

    @Composable
    private fun Scene(calls: Calls) {
        // Not TaqwaTheme: it installs the system bars' effect, which the simulator test process
        // cannot compose. The body provides everything the screen reads from the theme.
        TaqwaThemeBody(dark = false) {
            CompositionLocalProvider(LocalPlatformFormat provides format) {
                Box(Modifier.size(400.dp, 800.dp)) {
                    TasbeehContent(
                        state = state,
                        onBack = {},
                        onTap = { calls.taps++ },
                        onSelect = {},
                        onReset = {},
                        onAddCustom = { _, _ -> },
                        onUpdateCustom = { _, _, _ -> },
                        onRemoveCustom = {},
                        onLeave = {},
                        onTouched = { calls.touches++ },
                    )
                }
            }
        }
    }

    /** The counting surface: the one node with a click action and a state. */
    private fun ComposeUiTest.surface(): SemanticsNodeInteraction =
        onNode(hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))

    @Test
    fun aTapOnTheCounterCountsAndIsATouch() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(calls) }
        surface().performClick()
        assertEquals(1, calls.taps, "counts")
        assertTrue(calls.touches > 0, "not a touch")
    }

    /** VoiceOver's double tap, or TalkBack's, runs the surface's action: no finger reaches the window. */
    @Test
    fun aScreenReadersCountIsATouch() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(calls) }
        surface().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, calls.taps, "counts")
        assertEquals(1, calls.touches, "touches")
    }

    /** The name over the counter is not part of the counting surface, but a touch there is a touch. */
    @Test
    fun aTouchOffTheCounterIsATouchAndCountsNothing() = runComposeUiTest {
        val calls = Calls()
        setContent { Scene(calls) }
        onNodeWithText(getString(Res.string.tasbeeh_title)).performTouchInput {
            down(center)
            up()
        }
        assertEquals(0, calls.taps, "counts")
        assertTrue(calls.touches > 0, "not a touch")
    }
}
