package world.taqwa.app.feature.qibla

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Turn
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_a11y_turn_left
import world.taqwa.app.resources.qibla_a11y_turn_right
import world.taqwa.app.resources.qibla_bearing
import world.taqwa.app.resources.qibla_best_effort_calibration
import world.taqwa.app.resources.qibla_best_effort_title
import world.taqwa.app.resources.qibla_calibration_help
import world.taqwa.app.resources.qibla_facing_qibla
import world.taqwa.app.resources.qibla_hold_flat
import world.taqwa.app.resources.qibla_interference_title
import world.taqwa.app.resources.qibla_needs_calibrating
import world.taqwa.app.resources.qibla_no_sensor_body
import world.taqwa.app.resources.qibla_no_sensor_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a screen reader hears on the Qibla screen (accessibility round 2, spec §2): while the compass
 * searches, the dial says which way to turn; the subtitle says "Facing qibla" and the accuracy titles
 * as they come. Both are live regions, and each is one node that the screen keeps across every
 * change of state, so a change is a change of its words and not a new node (Android sends its events
 * only to nodes that were there before, `…DelegateCompat.android.kt:2518`). Above the default text
 * size the column scrolls, so the help below the dial can be reached; at the default size it has no
 * scroll and sits where it did.
 *
 * Expected words come from the resources and digits from the scene's own format: the simulator's
 * language decides them.
 */
@OptIn(ExperimentalTestApi::class)
class QiblaSemanticsTest {

    private val format = createPlatformFormat()
    private val km = 4_790.4

    private fun ComposeUiTest.scene(state: () -> QiblaUiState, width: Float = 400f, height: Float = 800f, fontScale: Float = 1f) {
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system bars' effect does not survive the simulator's test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(window.density, fontScale),
                ) {
                    Box(Modifier.size(width.dp, height.dp)) { QiblaScreen(state(), onBack = {}) }
                }
            }
        }
        waitForIdle()
    }

    private fun words(resource: StringResource) = runBlocking { getString(resource) }

    private fun right(degrees: Int) = runBlocking { getPluralString(Res.plurals.qibla_a11y_turn_right, degrees, format.localizedDigits(degrees)) }

    private fun left(degrees: Int) = runBlocking { getPluralString(Res.plurals.qibla_a11y_turn_left, degrees, format.localizedDigits(degrees)) }

    private val live = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    /** The dial: the live node with no text of its own (the subtitle is the live node with text). */
    private val dial = SemanticsMatcher("the dial") {
        it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite &&
            it.config.getOrNull(SemanticsProperties.Text) == null
    }

    private fun ComposeUiTest.dialNode(): SemanticsNode = onNode(dial, useUnmergedTree = true).fetchSemanticsNode()

    private fun ComposeUiTest.subtitleNode(text: String): SemanticsNode =
        onNode(hasText(text) and live, useUnmergedTree = true).fetchSemanticsNode()

    /** Every turn either way, at every step the guidance can take. */
    private val everyTurn by lazy { (15..180 step 15).flatMap { listOf(right(it), left(it)) } }

    private fun ComposeUiTest.assertNoTurnIsSaid(what: String) {
        val said = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
            .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.ContentDescription] }
        assertTrue(said.none { it in everyTurn }, "$what: a turn is said: $said")
    }

    @Test
    fun whileItSearchesTheDialSaysWhichWayToTurn() = runComposeUiTest {
        var state by mutableStateOf<QiblaUiState>(QiblaUiState.Searching(88.0, 118.0, km, Guidance(Turn.RIGHT, 30)))
        scene({ state })
        assertEquals(listOf(right(30)), dialNode().config.getOrNull(SemanticsProperties.ContentDescription))
        onNode(hasContentDescription(right(30)), useUnmergedTree = true).assert(live)

        // Arabic's few (105) is the plural's own: whatever the language, its words are the plural's.
        state = QiblaUiState.Searching(223.0, 118.0, km, Guidance(Turn.LEFT, 105))
        waitForIdle()
        assertEquals(listOf(left(105)), dialNode().config.getOrNull(SemanticsProperties.ContentDescription))

        // Before the first reading, and while the heading is no number, there is no turn to give.
        state = QiblaUiState.Searching(0.0, 118.0, km, guidance = null)
        waitForIdle()
        assertNull(dialNode().config.getOrNull(SemanticsProperties.ContentDescription))
        assertNoTurnIsSaid("searching with no guidance")
    }

    /**
     * The subtitle and the dial are each one node, kept across every change between the states that
     * draw the dial, and only their words change: the subtitle's text, and the dial's description,
     * which only a searching dial has.
     */
    @Test
    fun theSubtitleAndTheDialAreEachOneLiveNodeThatOnlyChangesItsWords() = runComposeUiTest {
        val searching = QiblaUiState.Searching(88.0, 118.0, km, Guidance(Turn.RIGHT, 30))
        val walk = listOf(
            searching to Res.string.qibla_hold_flat,
            QiblaUiState.Aligned(117.0, 118.0, km) to Res.string.qibla_facing_qibla,
            QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.CALIBRATION) to Res.string.qibla_needs_calibrating,
            QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.INTERFERENCE) to Res.string.qibla_interference_title,
            QiblaUiState.BestEffort(118.0, km, CompassLowReason.CALIBRATION) to Res.string.qibla_best_effort_title,
            QiblaUiState.Searching(160.0, 118.0, km, Guidance(Turn.LEFT, 45)) to Res.string.qibla_hold_flat,
            QiblaUiState.Aligned(119.0, 118.0, km) to Res.string.qibla_facing_qibla,
        )
        var state by mutableStateOf<QiblaUiState>(searching)
        scene({ state })
        val subtitleIds = mutableListOf<Int>()
        val dialIds = mutableListOf<Int>()
        for ((next, subtitle) in walk) {
            state = next
            waitForIdle()
            val what = next::class.simpleName ?: "a state"
            subtitleIds += subtitleNode(words(subtitle)).id
            val node = dialNode()
            dialIds += node.id
            if (next is QiblaUiState.Searching) {
                val turn = next.guidance!!
                val expected = if (turn.turn == Turn.RIGHT) right(turn.degrees) else left(turn.degrees)
                assertEquals(listOf(expected), node.config.getOrNull(SemanticsProperties.ContentDescription), what)
            } else {
                assertNull(node.config.getOrNull(SemanticsProperties.ContentDescription), "$what: the dial still speaks")
                assertNoTurnIsSaid(what)
            }
        }
        assertEquals(1, subtitleIds.toSet().size, "the subtitle is a new node on a change: $subtitleIds")
        assertEquals(1, dialIds.toSet().size, "the dial is a new node on a change: $dialIds")
    }

    /** A phone with no compass draws no dial, so there is no turn to give; its subtitle is live too. */
    @Test
    fun withNoSensorTheSubtitleIsLiveAndThereIsNoDial() = runComposeUiTest {
        scene({ QiblaUiState.NoSensor(118.0, km) })
        subtitleNode(words(Res.string.qibla_no_sensor_title))
        assertEquals(0, onAllNodes(dial, useUnmergedTree = true).fetchSemanticsNodes().size)
        assertNoTurnIsSaid("no sensor")
    }

    // --- Large text ------------------------------------------------------------------------------

    private fun ComposeUiTest.scrollNodes() =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange), useUnmergedTree = true).fetchSemanticsNodes()

    private fun drawn(text: String) = hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun ComposeUiTest.top(text: String) = onNode(drawn(text), useUnmergedTree = true).getUnclippedBoundsInRoot().top.value

    private fun ComposeUiTest.bottom(text: String) = onNode(drawn(text), useUnmergedTree = true).getUnclippedBoundsInRoot().bottom.value

    private fun near(expected: Float, actual: Float, what: String, slack: Float = 0.5f) =
        assertTrue(kotlin.math.abs(expected - actual) <= slack, "$what is at $actual, not $expected")

    /**
     * At twice the size on a 360 × 640 phone the help under the dial runs past the screen's foot
     * today; now the column scrolls to it. The dial keeps today's size rule (312 dp there).
     */
    @Test
    fun atTwiceTheSizeTheHelpScrollsIntoReach() {
        val cases = listOf(
            QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.CALIBRATION) to Res.string.qibla_calibration_help,
            QiblaUiState.BestEffort(118.0, km, CompassLowReason.CALIBRATION) to Res.string.qibla_best_effort_calibration,
        )
        for ((state, help) in cases) runComposeUiTest {
            scene({ state }, width = 360f, height = 640f, fontScale = 2f)
            onNode(drawn(words(help)), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            assertTrue(bottom(words(help)) <= 640.5f, "${state::class.simpleName}: the help ends at ${bottom(words(help))}")
            assertEquals(1, scrollNodes().size, "${state::class.simpleName}: one scroll")
            val dialBox = onNode(dial, useUnmergedTree = true).getUnclippedBoundsInRoot()
            near(312f, (dialBox.right - dialBox.left).value, "${state::class.simpleName}: the dial's width")
        }
    }

    /** A state's place on a 400 × 800 phone: the dial's top (none without a sensor), and one text's top and bottom. */
    private class Pin(val tag: String, val fontScale: Float, val state: QiblaUiState, val dialTop: Float?, val text: Int, val top: Float, val bottom: Float)

    /**
     * Where its content fits, the column is where it was: at the default size it is today's column,
     * with no scroll, and at 115 % the scroll's column centres it exactly as today's did. The dial's
     * top and a text below it are pinned to numbers read on the code before the change (task notes,
     * Taqwa-work/a11y-round-2/task9, layout-before.txt). The dial had no node of its own then, so its
     * top is read off the text under it: 24 dp above the readout, and 12 + 45 + 15 dp above the help
     * in low accuracy, which the column's own spacing holds exactly ([dialToText]).
     *
     * An Arabic pin may be a pixel out. An Arabic line's height moves by a pixel with the test
     * classes that ran before it in the same process (the face the simulator falls back to for the
     * Arabic letters is shared by every class), and the centred column moves with it: in the whole
     * suite "ar at 1.15x, Searching" put the readout at 565 and "BestEffort" the dial at 183, a pixel
     * from the pins, where the same test run alone is on them. Every Latin pin keeps half a pixel,
     * and the dial's distance to the text under it keeps half a pixel in both languages, since no
     * Arabic line lies between the two.
     */
    @Test
    fun whereItsContentFitsTheColumnIsWhereItWas() {
        val searching = QiblaUiState.Searching(88.0, 118.0, km, Guidance(Turn.RIGHT, 30))
        val low = QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.CALIBRATION)
        val best = QiblaUiState.BestEffort(118.0, km, CompassLowReason.CALIBRATION)
        val none = QiblaUiState.NoSensor(118.0, km)
        val (bearing, help, caveat, body) = listOf(0, 1, 2, 3)
        // The dial's top to the text under it, where only the column's spacing lies between them:
        // 312 dp of dial and 24 to the readout; 312, 12, 45 and 15 to the help.
        val dialToText = mapOf(searching to 336f, low to 384f)
        val pins = listOf(
            Pin("en", 1f, searching, 228f, bearing, 564f, 624f),
            Pin("en", 1f, low, 211f, help, 595f, 665f),
            Pin("en", 1f, best, 186f, caveat, 620f, 690f),
            Pin("en", 1f, none, null, body, 365f, 403f),
            Pin("en", 1.15f, searching, 226f, bearing, 562f, 631f),
            Pin("en", 1.15f, low, 196f, help, 580f, 687f),
            Pin("en", 1.15f, best, 165f, caveat, 611f, 718f),
            Pin("en", 1.15f, none, null, body, 349f, 415f),
            Pin("ar", 1f, searching, 230f, bearing, 566f, 619f),
            Pin("ar", 1f, low, 210f, help, 594f, 661f),
            Pin("ar", 1f, best, 201f, caveat, 626f, 669f),
            Pin("ar", 1.15f, searching, 228f, bearing, 564f, 625f),
            Pin("ar", 1.15f, low, 208f, help, 592f, 669f),
            Pin("ar", 1.15f, best, 182f, caveat, 618f, 695f),
        )
        val failures = mutableListOf<String>()
        for (pin in pins) inLanguage(pin.tag) {
            val text = runBlocking {
                when (pin.text) {
                    bearing -> getString(Res.string.qibla_bearing, format.localizedDigits(118))
                    help -> getString(Res.string.qibla_calibration_help)
                    caveat -> getString(Res.string.qibla_best_effort_calibration)
                    else -> getString(Res.string.qibla_no_sensor_body)
                }
            }
            runComposeUiTest {
                scene({ pin.state }, fontScale = pin.fontScale)
                val what = "${pin.tag} at ${pin.fontScale}x, ${pin.state::class.simpleName}"
                val slack = if (pin.tag == "ar") 1f else 0.5f
                try {
                    near(pin.top, top(text), "$what: the text's top", slack)
                    near(pin.bottom, bottom(text), "$what: the text's bottom", slack)
                    if (pin.dialTop != null) {
                        val dialBox = onNode(dial, useUnmergedTree = true).getUnclippedBoundsInRoot()
                        near(pin.dialTop, dialBox.top.value, "$what: the dial's top", slack)
                        near(312f, (dialBox.bottom - dialBox.top).value, "$what: the dial's size")
                        dialToText[pin.state]?.let { gap -> near(gap, top(text) - dialBox.top.value, "$what: the dial's top to the text's") }
                    }
                    assertEquals(if (pin.fontScale == 1f) 0 else 1, scrollNodes().size, "$what: scrolls")
                } catch (e: AssertionError) {
                    failures += "$what: ${e.message}"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
