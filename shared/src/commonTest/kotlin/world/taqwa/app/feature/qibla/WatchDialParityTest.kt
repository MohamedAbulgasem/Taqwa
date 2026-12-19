package world.taqwa.app.feature.qibla

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.qibla.CompassAccuracyRules
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.CompassReading
import world.taqwa.app.qibla.CompassSource
import world.taqwa.app.qibla.DialState
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.qibla.IphoneCapeTownSession
import world.taqwa.app.qibla.QiblaMath
import world.taqwa.app.qibla.WatchQibla
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The guard that says when the phone's Qibla and the watch's part. Each sequence goes through the
 * phone's [QiblaViewModel], as Dev 1's B20, B40 and B41 left it, and through [WatchQibla] on the
 * phone's own bearing, both with their default filter and gate. After every reading the two show
 * the same kind of state with the same heading (the view model's LowAccuracy is the dial's Low),
 * the same reason when the compass is not trusted, the same turn for a screen reader while it
 * searches (accessibility round 2, spec §2), and the view model has ticked once for every buzz of
 * the dial.
 */
class WatchDialParityTest {

    private val capeTown = GeoLocation(-33.9249, 18.4241, "Africa/Johannesburg", "Cape Town", "ZA")
    private val bearing = QiblaMath.bearing(capeTown)

    private class FakeCompassSource : CompassSource {
        val readingsFlow = MutableSharedFlow<CompassReading>(replay = 0, extraBufferCapacity = 8)
        override val readings = readingsFlow
        override fun hasSensor() = true
        override fun updateLocation(location: GeoLocation?) = Unit
    }

    private class FakeHaptics : Haptics {
        var tickCount = 0
        override fun tick() { tickCount++ }
        override fun count() = Unit
        override fun partComplete() = Unit
        override fun setComplete() = Unit
    }

    /** What a dial shows, in terms both sides have: the kind, the heading, the reason, and the turn. */
    private data class Shown(
        val kind: String,
        val heading: Double? = null,
        val reason: CompassLowReason? = null,
        val turn: Guidance? = null,
    )

    private fun QiblaUiState.shown(): Shown = when (this) {
        is QiblaUiState.NoSensor -> Shown("NoSensor")
        // Before the compass vouches for a reading the phone points at nothing, and its heading
        // means nothing: the watch draws that as searching at NaN.
        is QiblaUiState.Searching ->
            Shown("Searching", heading = if (trusted) headingDegrees else Double.NaN, turn = guidance)
        is QiblaUiState.Aligned -> Shown("Aligned", heading = headingDegrees)
        is QiblaUiState.LowAccuracy -> Shown("Low", reason = reason)
        is QiblaUiState.BestEffort -> Shown("BestEffort", reason = reason)
        // The watch has no place, so no near-Kaaba state; Cape Town's run never reaches it.
        QiblaUiState.NearKaaba -> Shown("NearKaaba")
    }

    private fun DialState.shown(): Shown = when (this) {
        DialState.NoSensor -> Shown("NoSensor")
        is DialState.Searching -> Shown("Searching", heading = heading, turn = guidance)
        is DialState.Aligned -> Shown("Aligned", heading = heading)
        is DialState.Low -> Shown("Low", reason = reason)
        is DialState.BestEffort -> Shown("BestEffort", reason = reason)
    }

    /** Feeds [readings] to both, one at a time, holds them equal after each, and answers what was
     * shown and how many times the dial buzzed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun TestScope.replay(readings: List<CompassReading>): Pair<List<Shown>, Int> {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(capeTown, source, haptics)
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { vm.collectWhileActive() }
        val dial = WatchQibla(bearing)
        var buzzes = 0
        val shown = readings.mapIndexed { i, reading ->
            source.readingsFlow.emit(reading)
            runCurrent()
            val step = dial.onReading(reading)
            if (step.buzz) buzzes++
            val phone = vm.state.value.shown()
            assertEquals(phone, step.state.shown(), "reading $i at ${reading.timestampMillis} ms")
            assertEquals(haptics.tickCount, buzzes, "ticks after reading $i at ${reading.timestampMillis} ms")
            phone
        }
        return shown to buzzes
    }

    @Test
    fun aRecordedIphoneSessionShowsTheSameOnBoth() = runTest {
        // Turned into readings as IphoneSessionReplayTest turns them, and as the iPhone's source does.
        val readings = IphoneCapeTownSession.samples.map { (timestamp, accuracy, heading) ->
            CompassReading(
                trueHeadingDegrees = heading,
                timestampMillis = timestamp,
                isLowAccuracy = CompassAccuracyRules.iosSampleIsLow(heading, accuracy),
                lowReason = CompassLowReason.CALIBRATION,
            )
        }
        val (shown, buzzes) = replay(readings)
        // Not a vacuous agreement: the session turns through the bearing and away from it again.
        val kinds = shown.map { it.kind }.toSet()
        assertTrue("Aligned" in kinds && "Searching" in kinds, "kinds $kinds")
        assertTrue(buzzes >= 1)
    }

    @Test
    fun aScriptedRunThroughEveryStateShowsTheSameOnBoth() = runTest {
        var at = 0L
        fun run(millis: Long, reading: (Long) -> CompassReading) =
            List((millis / 50).toInt()) { reading(at).also { at += 50 } }
        fun good(heading: Double) = { t: Long -> CompassReading(heading, t, isLowAccuracy = false) }
        fun low(reason: CompassLowReason) =
            { t: Long -> CompassReading(bearing, t, isLowAccuracy = true, lowReason = reason) }

        val readings = run(1_000, good(200.0)) + // searching
            run(2_000, good(bearing)) + // aligned, the first buzz
            run(2_000, good(300.0)) + // searching again
            run(2_000, good(bearing)) + // aligned again, the second
            run(1_200, low(CompassLowReason.CALIBRATION)) + // low after a second
            run(2_000, good(bearing)) + // trusted after 1.5 s, aligned, the third
            run(21_000, low(CompassLowReason.INTERFERENCE)) + // low, then best effort at 20 s
            run(3_000, good(bearing)) // good again after 1.5 s, the fourth
        val (shown, buzzes) = replay(readings)
        assertEquals(setOf("Searching", "Aligned", "Low", "BestEffort"), shown.map { it.kind }.toSet())
        // Not a vacuous agreement on the turn either: both searches tell one.
        assertTrue(shown.any { it.kind == "Searching" && it.turn != null })
        assertTrue(Shown("Low", reason = CompassLowReason.CALIBRATION) in shown)
        assertTrue(Shown("BestEffort", reason = CompassLowReason.INTERFERENCE) in shown)
        assertEquals(4, buzzes)
    }

    @Test
    fun aHeadingThatIsNotANumberShowsTheSameOnBoth() = runTest {
        // One NaN from a sensor that misbehaves, between two seconds facing the bearing. Both
        // filters keep it, so both search at NaN from then on, and neither throws.
        val readings = List(41) { i ->
            CompassReading(if (i == 20) Double.NaN else bearing, i * 50L, isLowAccuracy = false)
        }
        val (shown, buzzes) = replay(readings)
        assertEquals("Aligned", shown[19].kind)
        assertEquals(Shown("Searching", heading = Double.NaN), shown.last())
        assertEquals(1, buzzes)
    }

    @Test
    fun aSecondOfLowReadingsAtTheBearingPointsNeitherUntilBothAreLow() = runTest {
        // A compass marked low from the first reading, held facing the qibla. The gate starts at
        // Good and calls the run low only a second in, so until then neither side points, ticks or
        // buzzes, and then both ask for calibration.
        val readings = List(21) { i ->
            CompassReading(bearing, i * 50L, isLowAccuracy = true, lowReason = CompassLowReason.CALIBRATION)
        }
        val (shown, buzzes) = replay(readings)
        shown.dropLast(1).forEach { assertEquals(Shown("Searching", heading = Double.NaN), it) }
        assertEquals(Shown("Low", reason = CompassLowReason.CALIBRATION), shown.last())
        assertEquals(0, buzzes)
    }

    @Test
    fun bothTakeTheFirstTrustedHeadingAsItIs() = runTest {
        // Hunt 5's case (candidates-7.md, note 1) on Cape Town's bearing: low readings at 300° for
        // 600 ms, then good ones at 60°. Both start again from the first heading the compass vouches
        // for, so neither sweeps through the qibla on the way to 60°, and neither ticks or buzzes.
        val readings = List(12) { i ->
            CompassReading(300.0, i * 50L, isLowAccuracy = true, lowReason = CompassLowReason.CALIBRATION)
        } + List(21) { i -> CompassReading(60.0, 600L + i * 50L, isLowAccuracy = false) }
        val (shown, buzzes) = replay(readings)
        shown.take(12).forEach { assertEquals(Shown("Searching", heading = Double.NaN), it) }
        assertEquals(60.0, shown[12].heading, "the first good reading")
        assertTrue(shown.none { it.kind == "Aligned" }, "facing the qibla on the way")
        assertEquals(0, buzzes)
    }
}
