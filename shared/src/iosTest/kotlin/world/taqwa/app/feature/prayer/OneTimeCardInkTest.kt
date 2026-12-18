package world.taqwa.app.feature.prayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.DarkColors
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.prayer_about_these_times
import world.taqwa.app.resources.prayer_card_ok
import world.taqwa.app.resources.prayer_match_my_mosque
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The one-time cards' ink (accessibility round 3, item 8.3e, Mohamed's yes of 18 Dec 2026): in light
 * the action ("Match my mosque", "About these times") is the deeper amber the watch card's action
 * is, 4.5 : 1 or better on the card, where the accent is 3.4 : 1; OK stays the quiet grey. Dark's
 * amber already reads, and stays.
 */
@OptIn(ExperimentalTestApi::class)
class OneTimeCardInkTest {

    @Composable
    private fun Scene(dark: Boolean, content: @Composable () -> Unit) {
        // Not TaqwaTheme: its system-bar effect crashes the simulator test process.
        TaqwaThemeBody(dark = dark) {
            Box(Modifier.testTag(SCENE).width(360.dp).background(LocalTaqwaColors.current.background)) { content() }
        }
    }

    private fun ComposeUiTest.show(card: OneTimeCard, dark: Boolean) {
        setContent { Scene(dark) { OneTimeCardView(card, onAction = {}, onOk = {}, horizontalPadding = 0.dp) } }
        waitForIdle()
    }

    /** Every colour drawn inside [node]'s box, but the card's own [surface]. */
    private fun ComposeUiTest.inks(node: SemanticsNodeInteraction, surface: Color): Set<Color> {
        val map = onNodeWithTag(SCENE).captureToImage().toPixelMap()
        val scene = onNodeWithTag(SCENE).fetchSemanticsNode().boundsInRoot
        val box = node.fetchSemanticsNode().boundsInRoot
        val inks = mutableSetOf<Color>()
        val ys = (box.top - scene.top).toInt().coerceAtLeast(0) until (box.bottom - scene.top).toInt().coerceAtMost(map.height)
        val xs = (box.left - scene.left).toInt().coerceAtLeast(0) until (box.right - scene.left).toInt().coerceAtMost(map.width)
        for (y in ys) for (x in xs) {
            val c = map[x, y]
            if (c != surface) inks += c
        }
        return inks
    }

    private suspend fun actionOf(card: OneTimeCard) = getString(
        when (card) {
            OneTimeCard.CAUTIOUS -> Res.string.prayer_match_my_mosque
            OneTimeCard.SUNNI -> Res.string.prayer_about_these_times
        },
    )

    @Test
    fun inLightTheActionIsTheDeeperAmberAndOkStaysQuiet() {
        for (card in OneTimeCard.entries) runComposeUiTest {
            show(card, dark = false)
            val action = inks(onNodeWithText(actionOf(card)), LightColors.surface)
            assertTrue(LightColors.accentText in action, "$card: the action has none of the deeper amber")
            assertFalse(LightColors.accent in action, "$card: the action is drawn in the accent")
            val ok = inks(onNodeWithText(getString(Res.string.prayer_card_ok)), LightColors.surface)
            assertTrue(LightColors.textSecondary in ok, "$card: OK is not the secondary grey")
            assertFalse(LightColors.accentText in ok, "$card: OK is drawn in amber")
        }
    }

    /** A guard, not a change: dark's accent and its amber words are one colour, so dark looks as it did. */
    @Test
    fun inDarkTheActionKeepsItsAmber() {
        for (card in OneTimeCard.entries) runComposeUiTest {
            show(card, dark = true)
            val action = inks(onNodeWithText(actionOf(card)), DarkColors.surface)
            assertTrue(DarkColors.accent in action, "$card: the action is not the dark accent")
        }
    }

    private companion object {
        const val SCENE = "scene"
    }
}
