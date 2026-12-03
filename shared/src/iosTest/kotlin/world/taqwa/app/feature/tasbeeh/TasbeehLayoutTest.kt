package world.taqwa.app.feature.tasbeeh

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.tasbeeh.Dhikr
import world.taqwa.app.tasbeeh.DhikrPart
import world.taqwa.app.tasbeeh.TasbeehPreset
import world.taqwa.app.tasbeeh.TasbeehState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tasbeeh at the default text size, laid out as it was before accessibility round 2 gave it
 * words (spec §1, "Why the default UI cannot change"): every control a finger can reach (the back
 * chevron, the plus, the counting surface, the chips on screen and Reset) has the bounds it had,
 * upright and sideways, at the first set's start and on a phrase of the reader's own in its third
 * round. The numbers were read from the screen as it was before its words were added, in English,
 * in the simulator harness's own window (density 1, 768 tall, so the upright scene is 400 × 768 and
 * the chips off its end are where the row has scrolled them). And the iOS announcer is the 1 dp
 * corner it is meant to be, in the page's own colour. (Every pixel of these scenes, in English and
 * Arabic, light and dark, was compared before and after the words were added, and none moved.)
 */
@OptIn(ExperimentalTestApi::class)
class TasbeehLayoutTest {

    private val custom = TasbeehPreset("custom-1", listOf(DhikrPart(Dhikr("custom-1", "My phrase"), 33)), custom = true)
    private val customRound3 = TasbeehUiState(preset = custom, state = TasbeehState("custom-1", 12, 3), custom = listOf(custom))

    private fun ComposeUiTest.scene(state: TasbeehUiState, width: Dp, height: Dp) {
        val format = createPlatformFormat()
        setContent {
            val density = LocalDensity.current
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(density.density, 1f),
                ) {
                    Box(Modifier.size(width, height)) {
                        TasbeehContent(
                            state = state,
                            onBack = {},
                            onTap = {},
                            onSelect = {},
                            onReset = {},
                            onAddCustom = { _, _ -> },
                            onUpdateCustom = { _, _, _ -> },
                            onRemoveCustom = {},
                            onLeave = {},
                        )
                    }
                }
            }
        }
        waitForIdle()
    }

    /** Every reachable control's bounds, top to bottom and then start to end. */
    private fun ComposeUiTest.controls(): List<DpRect> {
        val all = onAllNodes(hasClickAction())
        return all.fetchSemanticsNodes().indices.map { all[it].getUnclippedBoundsInRoot() }
            .sortedWith(compareBy<DpRect>({ it.top.value }, { it.left.value }))
    }

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = DpRect(left.dp, top.dp, right.dp, bottom.dp)

    /** Compose's own tolerance for a bounds assertion: half a dp, under a pixel at any density. */
    private fun assertSame(expected: List<DpRect>, actual: List<DpRect>, scene: String) {
        val shown = actual.joinToString(",\n") { "rect(${it.left.value}f, ${it.top.value}f, ${it.right.value}f, ${it.bottom.value}f)" }
        assertEquals(expected.size, actual.size, "$scene: controls\n$shown")
        for (i in expected.indices) {
            val e = expected[i]
            val a = actual[i]
            val same = listOf(e.left to a.left, e.top to a.top, e.right to a.right, e.bottom to a.bottom)
                .all { (x, y) -> abs(x.value - y.value) <= 0.5f }
            assertTrue(same, "$scene: control $i is at $a, not $e\n$shown")
        }
    }

    private val uprightStart = listOf(
        rect(8f, 8f, 52f, 52f),
        rect(348f, 8f, 392f, 52f),
        rect(0f, 52f, 400f, 662f),
        rect(16f, 662f, 123f, 706f),
        rect(131f, 662f, 243f, 706f),
        rect(251f, 662f, 370f, 706f),
        rect(378f, 662f, 490f, 706f),
        rect(0f, 712f, 400f, 760f),
    )
    private val uprightCustom = listOf(
        rect(8f, 8f, 52f, 52f),
        rect(348f, 8f, 392f, 52f),
        rect(0f, 52f, 400f, 662f),
        rect(-61f, 662f, 65f, 706f),
        rect(73f, 662f, 279f, 706f),
        rect(287f, 662f, 384f, 706f),
        rect(0f, 712f, 400f, 760f),
    )
    private val sidewaysStart = listOf(
        rect(8f, 8f, 52f, 52f),
        rect(748f, 8f, 792f, 52f),
        rect(0f, 52f, 580f, 400f),
        rect(588f, 60f, 695f, 104f),
        rect(588f, 112f, 700f, 156f),
        rect(588f, 164f, 707f, 208f),
        rect(588f, 216f, 700f, 260f),
        rect(588f, 268f, 712f, 312f),
        rect(588f, 320f, 714f, 364f),
        rect(580f, 344f, 800f, 392f),
    )
    private val sidewaysCustom = listOf(
        rect(8f, 8f, 52f, 52f),
        rect(748f, 8f, 792f, 52f),
        rect(588f, 26f, 707f, 70f),
        rect(0f, 52f, 580f, 400f),
        rect(588f, 78f, 700f, 122f),
        rect(588f, 130f, 712f, 174f),
        rect(588f, 182f, 714f, 226f),
        rect(588f, 234f, 792f, 278f),
        rect(588f, 286f, 685f, 330f),
        rect(580f, 344f, 800f, 392f),
    )

    @Test
    fun uprightAtTheStartEveryControlKeepsItsPlace() = inLanguage("en") {
        runComposeUiTest {
            scene(TasbeehUiState(), 400.dp, 800.dp)
            assertSame(uprightStart, controls(), "upright at the start")
        }
    }

    @Test
    fun uprightOnAPhraseOfTheReadersOwnEveryControlKeepsItsPlace() = inLanguage("en") {
        runComposeUiTest {
            scene(customRound3, 400.dp, 800.dp)
            assertSame(uprightCustom, controls(), "upright on a phrase of the reader's own")
        }
    }

    @Test
    fun sidewaysAtTheStartEveryControlKeepsItsPlace() = inLanguage("en") {
        runComposeUiTest {
            scene(TasbeehUiState(), 800.dp, 400.dp)
            assertSame(sidewaysStart, controls(), "sideways at the start")
        }
    }

    @Test
    fun sidewaysOnAPhraseOfTheReadersOwnEveryControlKeepsItsPlace() = inLanguage("en") {
        runComposeUiTest {
            scene(customRound3, 800.dp, 400.dp)
            assertSame(sidewaysCustom, controls(), "sideways on a phrase of the reader's own")
        }
    }

    @Test
    fun theAnnouncerIsAOneDpCorner() = inLanguage("en") {
        runComposeUiTest {
            scene(TasbeehUiState(), 400.dp, 800.dp)
            // The scene's own corner: the test window is shorter than the 800 dp asked for, and
            // the screen fills what it is given.
            val screen = onRoot().getUnclippedBoundsInRoot()
            val live = onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            val corner = DpRect(screen.right - 1.dp, screen.bottom - 1.dp, screen.right, screen.bottom)
            assertSame(listOf(corner), listOf(live.getUnclippedBoundsInRoot()), "the announcer")
            // It draws nothing: the corner is the page's own colour.
            val pixels = live.captureToImage().toPixelMap()
            for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
                assertEquals(LightColors.background, pixels[x, y], "the announcer's pixel at $x, $y")
            }
        }
    }
}
