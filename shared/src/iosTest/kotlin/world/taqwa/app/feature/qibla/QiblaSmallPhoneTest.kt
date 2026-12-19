package world.taqwa.app.feature.qibla

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.TaqwaThemeBody
import world.taqwa.app.feature.prayer.assertWhole
import world.taqwa.app.feature.prayer.inLanguage
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.i18n.createPlatformFormat
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Turn
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_bearing
import world.taqwa.app.resources.qibla_best_effort_calibration
import world.taqwa.app.resources.qibla_best_effort_interference
import world.taqwa.app.resources.qibla_calibration_help
import world.taqwa.app.resources.qibla_interference_help
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * H3-3: on a 360 × 640 phone, 360 × 568 once Android's status and navigation bars are taken, the
 * dial kept its full 312 dp, its 210 dp reserve did not count the help under it, and the help's
 * last lines ran off the screen in low accuracy and best effort. The dial now gives the help the
 * room it needs; where everything fits today, as on a 412 × 915 phone, nothing moves.
 *
 * Sizes are what the screen is given. The test window is 1024 × 768 at density 1, so a phone
 * taller than that is laid out at its own height from the window's top, past its foot.
 */
@OptIn(ExperimentalTestApi::class)
class QiblaSmallPhoneTest {

    private val format = createPlatformFormat()
    private val km = 4_790.4

    private fun ComposeUiTest.scene(state: QiblaUiState, width: Float, height: Float, fontScale: Float = 1f) {
        setContent {
            val window = LocalDensity.current
            // Not TaqwaTheme: its system bars' effect does not survive the simulator's test process.
            TaqwaThemeBody(dark = false) {
                CompositionLocalProvider(
                    LocalPlatformFormat provides format,
                    LocalDensity provides Density(window.density, fontScale),
                ) {
                    Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)) {
                        Box(Modifier.size(width.dp, height.dp)) { QiblaScreen(state, onBack = {}) }
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun words(resource: StringResource) = runBlocking { getString(resource) }

    /** The dial: the live node with no text of its own (the subtitle is the live node with text). */
    private val dial = SemanticsMatcher("the dial") {
        it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite &&
            it.config.getOrNull(SemanticsProperties.Text) == null
    }

    private fun drawn(text: String) = hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        onNode(drawn(text), useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private val searching = QiblaUiState.Searching(88.0, 118.0, km, Guidance(Turn.RIGHT, 30))
    private val lowCalibration = QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.CALIBRATION)
    private val lowInterference = QiblaUiState.LowAccuracy(118.0, km, CompassLowReason.INTERFERENCE)
    // With the line a separate compass reads under the bearing (spec §10), as best effort has it
    // wherever the model gives a compass a north to read: one line more above the help.
    private val bestCalibration = QiblaUiState.BestEffort(118.0, km, CompassLowReason.CALIBRATION, compassBearingDegrees = 116.8)
    private val bestInterference = QiblaUiState.BestEffort(118.0, km, CompassLowReason.INTERFERENCE, compassBearingDegrees = 116.8)

    /** The help under the dial in a state that has one. */
    private fun helpOf(state: QiblaUiState): StringResource = when (state) {
        lowCalibration -> Res.string.qibla_calibration_help
        lowInterference -> Res.string.qibla_interference_help
        bestCalibration -> Res.string.qibla_best_effort_calibration
        bestInterference -> Res.string.qibla_best_effort_interference
        else -> error("no help in $state")
    }

    private fun name(state: QiblaUiState) = when (state) {
        searching -> "Searching"
        lowCalibration -> "Low, calibration"
        lowInterference -> "Low, interference"
        bestCalibration -> "BestEffort, calibration"
        bestInterference -> "BestEffort, interference"
        else -> state.toString()
    }

    /**
     * The brief's case, English and French, and the other eight languages with them: in low
     * accuracy and in best effort, for either reason, the help is whole and on the screen, at the
     * default text size, where the column does not scroll. Whole as [assertWhole] judges it: not
     * drawn exactly as tall as it was allowed (the layout a plain text's semantics answer with is laid
     * out again, and reads a cut in Arabic-script lines where there is none). The dial gives the help
     * what it needs and no more, so where it is under 312 dp the help ends at the screen's foot, and
     * it stays over 200 dp, far from the 120 dp it never goes below.
     */
    @Test
    fun onAShortPhoneTheHelpIsWholeAtTheDefaultSize() {
        val failures = mutableListOf<String>()
        val states = listOf(lowCalibration, lowInterference, bestCalibration, bestInterference)
        for (tag in listOf("en", "fr", "ar", "tr", "id", "ur", "bn", "fa", "ms", "hi")) for (state in states) inLanguage(tag) {
            val help = words(helpOf(state))
            runComposeUiTest {
                scene(state, width = 360f, height = 568f)
                val what = "$tag, ${name(state)}"
                val box = onNode(drawn(help), useUnmergedTree = true).getUnclippedBoundsInRoot()
                val dialBox = onNode(dial, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val layout = layoutOf(help)
                val shape = "dial ${dialBox.top.value}..${dialBox.bottom.value}, help ${box.top.value}..${box.bottom.value}, " +
                    "${layout.lineCount} lines, ${layout.size.height} of ${layout.layoutInput.constraints.maxHeight} allowed"
                try {
                    assertWhole(help)
                } catch (e: AssertionError) {
                    failures += "$what: ${e.message} ($shape)"
                }
                if (box.bottom.value > 568.5f) failures += "$what: the help runs off the screen ($shape)"
                val diameter = dialBox.bottom.value - dialBox.top.value
                if (diameter < 311.5f && abs(box.bottom.value - 568f) > 1f) failures += "$what: the dial shrank more than the help needs ($shape)"
                if (diameter < 200f) failures += "$what: the dial is $diameter dp ($shape)"
                if (box.bottom.value <= 568.5f) onNode(drawn(help), useUnmergedTree = true).assertIsDisplayed()
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** Where a state is: its dial's top and size, and the top and bottom of the text under it. */
    private class Pin(val tag: String, val width: Float, val height: Float, val state: QiblaUiState, val dialTop: Float, val dialSize: Float, val top: Float, val bottom: Float)

    /**
     * Where everything fits today nothing moves: on a 412 × 915 phone in every state that draws the
     * dial, and on the 360 × 568 phone while the compass searches (its readout is short enough).
     * Pinned to numbers read on the code before the change, in this class's red run (WP28's
     * evidence, red-3-ios-screen.log). Best effort's four were read again with the compass line
     * under its bearing (spec §10; WP46's evidence, red-2c-ios-pins-pair.log): its readout is 15 dp
     * taller and the column centred, so the dial rises 7 or 8 dp and the help falls by the rest.
     */
    @Test
    fun whereItFitsTodayNothingMoves() {
        val pins = listOf(
            Pin("en", 412f, 915f, searching, 302f, 312f, 638f, 698f),
            Pin("en", 412f, 915f, lowCalibration, 284f, 312f, 668f, 738f),
            Pin("en", 412f, 915f, lowInterference, 314f, 312f, 638f, 708f),
            Pin("en", 412f, 915f, bestCalibration, 252f, 312f, 701f, 771f),
            Pin("en", 412f, 915f, bestInterference, 239f, 312f, 688f, 783f),
            Pin("fr", 412f, 915f, searching, 302f, 312f, 638f, 698f),
            Pin("fr", 412f, 915f, lowCalibration, 272f, 312f, 656f, 751f),
            Pin("fr", 412f, 915f, lowInterference, 302f, 312f, 626f, 721f),
            Pin("fr", 412f, 915f, bestCalibration, 239f, 312f, 688f, 783f),
            Pin("fr", 412f, 915f, bestInterference, 239f, 312f, 688f, 783f),
            Pin("en", 360f, 568f, searching, 128f, 312f, 464f, 524f),
            Pin("fr", 360f, 568f, searching, 128f, 312f, 464f, 524f),
        )
        val failures = mutableListOf<String>()
        for (pin in pins) inLanguage(pin.tag) {
            val text = if (pin.state == searching) {
                runBlocking { getString(Res.string.qibla_bearing, format.localizedDigits(118)) }
            } else {
                words(helpOf(pin.state))
            }
            runComposeUiTest {
                scene(pin.state, pin.width, pin.height)
                val what = "${pin.tag} at ${pin.width.toInt()} × ${pin.height.toInt()}, ${name(pin.state)}"
                val dialBox = onNode(dial, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val box = onNode(drawn(text), useUnmergedTree = true).getUnclippedBoundsInRoot()
                val seen = listOf(dialBox.top.value, dialBox.bottom.value - dialBox.top.value, box.top.value, box.bottom.value)
                val pinned = listOf(pin.dialTop, pin.dialSize, pin.top, pin.bottom)
                if (seen.zip(pinned).any { (s, p) -> !(abs(s - p) <= 0.5f) }) failures += "$what: dial top, dial size, text top, text bottom are $seen, not $pinned"
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
