package world.taqwa.app.feature.qibla

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import org.jetbrains.compose.resources.getString
import world.taqwa.app.design.LightColors
import world.taqwa.app.design.LocalTaqwaColors
import world.taqwa.app.i18n.EnglishPlatformFormat
import world.taqwa.app.i18n.LocalPlatformFormat
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.resources.Res
import world.taqwa.app.resources.qibla_bearing
import world.taqwa.app.resources.qibla_compass_bearing
import world.taqwa.app.resources.qibla_distance
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Qibla screen in the states the compass cannot be trusted in. Words come from the resources,
 * in whatever language the simulator runs; digits from the English format the scene is given.
 */
@OptIn(ExperimentalTestApi::class)
class QiblaScreenTest {

    /** Not TaqwaTheme: its system-bar and keep-screen-on effects crash the simulator test process. */
    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        CompositionLocalProvider(
            LocalTaqwaColors provides LightColors,
            LocalPlatformFormat provides EnglishPlatformFormat,
            content = content,
        )
    }

    /**
     * "Use a physical compass together with the bearing below", in all seven languages, and under
     * the bearing what that compass reads for it (spec §10): London's 119.4° from true north is
     * 118.2 on a magnetic compass, shown whole as the bearing is.
     */
    @Test
    fun theNoSensorScreenShowsTheBearingAndDistanceItSendsTheReaderTo() = runComposeUiTest {
        setContent { Themed { QiblaScreen(QiblaUiState.NoSensor(119.4, 4_790.4, compassBearingDegrees = 118.2), onBack = {}) } }
        onNodeWithText(getString(Res.string.qibla_bearing, "119")).assertIsDisplayed()
        onNodeWithText(getString(Res.string.qibla_compass_bearing, "118")).assertIsDisplayed()
        onNodeWithText(
            getString(Res.string.qibla_distance, localizedGroupedKm(4_790.4, EnglishPlatformFormat)),
        ).assertIsDisplayed()
    }

    /**
     * Low accuracy has no heading the app trusts, so nothing on screen may point anywhere (spec
     * §4.3). The screen shows no readout, no marker and no cardinals, and its dial sits at heading
     * 0, so the bearing could only move a needle: two bearings half a turn apart must draw the
     * same pixels.
     */
    @Test
    fun theLowAccuracyScreenDrawsNothingThatTurnsWithTheBearing() = runComposeUiTest {
        var state by mutableStateOf<QiblaUiState>(
            QiblaUiState.LowAccuracy(30.0, 4_790.4, CompassLowReason.CALIBRATION),
        )
        setContent { Themed { QiblaScreen(state, onBack = {}) } }
        val one = onRoot().captureToImage().toPixelMap()
        state = QiblaUiState.LowAccuracy(210.0, 4_790.4, CompassLowReason.CALIBRATION)
        waitForIdle()
        val other = onRoot().captureToImage().toPixelMap()
        assertEquals(
            0,
            one.buffer.indices.count { one.buffer[it] != other.buffer[it] },
            "pixels that move with the bearing",
        )
    }

    /**
     * Best effort sends the reader to a separate compass too, so it gives the figure one reads
     * (spec §10), under the bearing. Where the model gives a compass no north to read there is no
     * figure, and no line: not one that starts "On a compass" and ends in nothing.
     */
    @Test
    fun theBestEffortScreenGivesTheCompassFigureWhereThereIsOne() = runComposeUiTest {
        var state by mutableStateOf<QiblaUiState>(
            QiblaUiState.BestEffort(23.4, 9_000.0, CompassLowReason.INTERFERENCE, compassBearingDegrees = 50.2),
        )
        setContent { Themed { QiblaScreen(state, onBack = {}) } }
        onNodeWithText(getString(Res.string.qibla_bearing, "23")).assertIsDisplayed()
        onNodeWithText(getString(Res.string.qibla_compass_bearing, "50")).assertIsDisplayed()
        val words = getString(Res.string.qibla_compass_bearing, "50").substringBefore("50").trim()
        state = QiblaUiState.BestEffort(23.4, 9_000.0, CompassLowReason.INTERFERENCE, compassBearingDegrees = null)
        waitForIdle()
        onNodeWithText(getString(Res.string.qibla_bearing, "23")).assertIsDisplayed()
        onAllNodes(hasText(words, substring = true)).assertCountEquals(0)
    }

    /** The dial: the live node with no text of its own (the subtitle is the live node with text). */
    private val dial = SemanticsMatcher("the dial") {
        it.config.getOrNull(SemanticsProperties.LiveRegion) == LiveRegionMode.Polite &&
            it.config.getOrNull(SemanticsProperties.Text) == null
    }

    private fun ComposeUiTest.dialPixels(): PixelMap = onNode(dial, useUnmergedTree = true).captureToImage().toPixelMap()

    private fun differing(one: PixelMap, other: PixelMap) = one.buffer.indices.count { one.buffer[it] != other.buffer[it] }

    /** How many colours are drawn in a small square where a dial facing north draws its N. */
    private fun coloursWhereNorthIs(map: PixelMap): Int {
        val radius = minOf(map.width, map.height) / 2f
        val x = (map.width / 2f).roundToInt()
        val y = (map.height / 2f - radius * LabelR).roundToInt()
        val half = maxOf(2, (radius * 0.03f).roundToInt())
        return (x - half..x + half).flatMap { i -> (y - half..y + half).map { j -> map[i, j] } }.toSet().size
    }

    /**
     * Until the compass vouches for a reading, a searching dial draws nothing that points
     * (qibla-phone-2): no needle and no Kaaba marker, which turn with the bearing, and no compass
     * letters, which turn with the heading, as the Galaxy watch's dial draws before its first
     * heading. Two bearings half a turn apart, and two headings, draw the same dial, as
     * [theLowAccuracyScreenDrawsNothingThatTurnsWithTheBearing] checks for low accuracy, and where a
     * dial facing north draws its N this one draws nothing. Trusted, the same two bearings move the
     * needle, and the N is there, so neither check passes on a dial that draws nothing at all.
     */
    @Test
    fun anUntrustedSearchingDrawsNothingThatTurnsWithTheBearing() = runComposeUiTest {
        var state by mutableStateOf<QiblaUiState>(QiblaUiState.Searching(0.0, 30.0, 4_790.4, trusted = false))
        setContent { Themed { QiblaScreen(state, onBack = {}) } }
        val untrusted = dialPixels()
        state = QiblaUiState.Searching(0.0, 210.0, 4_790.4, trusted = false)
        waitForIdle()
        assertEquals(0, differing(untrusted, dialPixels()), "untrusted: pixels that move with the bearing")
        state = QiblaUiState.Searching(90.0, 30.0, 4_790.4, trusted = false)
        waitForIdle()
        assertEquals(0, differing(untrusted, dialPixels()), "untrusted: pixels that move with the heading")
        assertEquals(1, coloursWhereNorthIs(untrusted), "untrusted: colours where a dial facing north draws N")

        state = QiblaUiState.Searching(0.0, 30.0, 4_790.4)
        waitForIdle()
        val trusted = dialPixels()
        state = QiblaUiState.Searching(0.0, 210.0, 4_790.4)
        waitForIdle()
        assertTrue(differing(trusted, dialPixels()) > 0, "trusted: no pixel moves with the bearing")
        assertTrue(coloursWhereNorthIs(trusted) > 1, "trusted: nothing drawn where N is")
    }
}
