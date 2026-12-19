package world.taqwa.app.feature.qibla

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.CompassReading
import world.taqwa.app.qibla.CompassSource
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.qibla.HeadingFilter
import world.taqwa.app.qibla.QiblaMath
import world.taqwa.app.qibla.Turn
import world.taqwa.app.qibla.WorldMagneticModel
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeCompassSource(private val sensorPresent: Boolean = true) : CompassSource {
    val readingsFlow = MutableSharedFlow<CompassReading>(replay = 0, extraBufferCapacity = 8)
    override val readings = readingsFlow
    override fun hasSensor() = sensorPresent
    var lastLocation: GeoLocation? = null
    override fun updateLocation(location: GeoLocation?) { lastLocation = location }
}

private class FakeHaptics : Haptics {
    var tickCount = 0
    override fun tick() { tickCount++ }
    // The compass uses none of the tasbeeh's three; they are here only to satisfy the interface.
    override fun count() = Unit
    override fun partComplete() = Unit
    override fun setComplete() = Unit
}

class QiblaViewModelTest {

    private val london = GeoLocation(51.5074, -0.1278, "Europe/London", "London", "GB")
    private val bearing = QiblaMath.bearing(london)

    /**
     * UNDISPATCHED: the collector subscribes synchronously, before this returns, rather than on
     * the next dispatcher tick. A hot fake source cannot emit into a subscriber that has not
     * attached yet, and the real one registers its sensors the moment the screen appears.
     */
    private fun CoroutineScope.startCollecting(vm: QiblaViewModel) =
        launch(start = CoroutineStart.UNDISPATCHED) { vm.collectWhileActive() }

    /** A good reading at [at] ms on the platform's monotonic clock. */
    private fun good(heading: Double, at: Long) =
        CompassReading(heading, timestampMillis = at, isLowAccuracy = false)

    private fun low(at: Long, reason: CompassLowReason) =
        CompassReading(0.0, timestampMillis = at, isLowAccuracy = true, lowReason = reason)

    /** A low reading facing [heading]: a compass the platform does not vouch for can say anything. */
    private fun lowFacing(heading: Double, at: Long) =
        CompassReading(heading, timestampMillis = at, isLowAccuracy = true, lowReason = CompassLowReason.CALIBRATION)

    /** The look before the compass has vouched for a reading: searching, with no turn and nothing that points. */
    private fun assertUntrusted(state: QiblaUiState, what: String) {
        val searching = assertIs<QiblaUiState.Searching>(state, what)
        assertFalse(searching.trusted, "$what: trusted")
        assertNull(searching.guidance, "$what: a turn is told")
    }

    /** A good reading [offset] degrees clockwise of the qibla (negative: anticlockwise). */
    private fun goodAt(offset: Double, at: Long) = good((bearing + offset + 360.0) % 360.0, at)

    /**
     * The pointing state for the reading [offset] degrees off the qibla. The heading identifies
     * the reading, so this can neither pass on the initial `Searching(0.0)` or on the reading
     * before, nor hang waiting for a state type that has already come and gone. Needs a filter
     * that does not smooth, so the heading on screen is the one emitted.
     */
    private suspend fun QiblaViewModel.stateAt(offset: Double): QiblaUiState {
        val heading = (bearing + offset + 360.0) % 360.0
        return state.first {
            val shown = when (it) {
                is QiblaUiState.Aligned -> it.headingDegrees
                is QiblaUiState.Searching -> it.headingDegrees
                else -> return@first false
            }
            abs(QiblaMath.angleDelta(shown, heading)) < 1e-6
        }
    }

    @Test
    fun withNoSensorTheStateIsNoSensorAndNothingIsCollected() = runTest {
        val source = FakeCompassSource(sensorPresent = false)
        val vm = QiblaViewModel(london, source, FakeHaptics())
        // The screen tells the reader to use "the bearing below", so the state has to carry it:
        // both numbers are arithmetic on the location and are as right on a phone with no
        // magnetometer as on any other.
        val state = vm.state.first() as QiblaUiState.NoSensor
        assertEquals(bearing, state.bearingDegrees, absoluteTolerance = 1e-9)
        assertEquals(QiblaMath.distanceKm(london), state.distanceKm, absoluteTolerance = 1e-9)
        // Nothing is asked of a sensor that is not there.
        assertEquals(null, source.lastLocation)
    }

    @Test
    fun aFarOffHeadingIsSearching() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics())
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(0.0, at = 0))
        assertTrue(vm.state.first { it is QiblaUiState.Searching } is QiblaUiState.Searching)
    }

    @Test
    fun aHeadingWithinFiveDegreesIsAlignedAndTicksExactlyOnce() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(bearing, at = 0))
        vm.state.first { it is QiblaUiState.Aligned }
        source.readingsFlow.emit(good(bearing, at = 20))
        vm.state.first { it is QiblaUiState.Aligned }
        assertEquals(1, haptics.tickCount)
    }

    @Test
    fun leavingAlignmentAndReturningTicksAgain() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(bearing, at = 0))
        vm.state.first { it is QiblaUiState.Aligned }
        source.readingsFlow.emit(good((bearing + 90.0) % 360.0, at = 20))
        vm.state.first { it is QiblaUiState.Searching }
        source.readingsFlow.emit(good(bearing, at = 40))
        vm.state.first { it is QiblaUiState.Aligned }
        assertEquals(2, haptics.tickCount)
    }

    // --- Hysteresis: aligned is entered within 5 degrees and left only beyond 7, so a phone
    // resting near the edge neither flickers the rim nor buzzes on every wobble of the sensor.

    @Test
    fun aHeadingRestingOnTheFiveDegreeEdgeTicksOnceAndStaysAligned() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        var at = 0L
        source.readingsFlow.emit(goodAt(4.0, at))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(4.0))
        repeat(10) {
            listOf(5.5, 4.5).forEach { offset ->
                at += 20
                source.readingsFlow.emit(goodAt(offset, at))
                assertIs<QiblaUiState.Aligned>(vm.stateAt(offset), "at $offset degrees, $at ms")
            }
        }
        at += 20
        source.readingsFlow.emit(goodAt(6.5, at))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(6.5))
        assertEquals(1, haptics.tickCount)
    }

    @Test
    fun anAlignedHeadingLeavesOnlyBeyondSevenDegreesAndReturnsOnlyInsideFive() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(goodAt(-4.0, at = 0))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(-4.0))
        assertEquals(1, haptics.tickCount)
        source.readingsFlow.emit(goodAt(-6.9, at = 20))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(-6.9))
        source.readingsFlow.emit(goodAt(-7.5, at = 40))
        assertIs<QiblaUiState.Searching>(vm.stateAt(-7.5))
        // Out again, so it takes 5 degrees to come back in, not 7.
        source.readingsFlow.emit(goodAt(-6.0, at = 60))
        assertIs<QiblaUiState.Searching>(vm.stateAt(-6.0))
        source.readingsFlow.emit(goodAt(-4.5, at = 80))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(-4.5))
        assertEquals(2, haptics.tickCount)
    }

    @Test
    fun aSpellOfLowAccuracyForgetsTheAlignment() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(goodAt(4.0, at = 0))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(4.0))
        source.readingsFlow.emit(goodAt(6.0, at = 20))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(6.0))
        source.readingsFlow.emit(low(at = 40, reason = CompassLowReason.CALIBRATION))
        source.readingsFlow.emit(low(at = 1_040, reason = CompassLowReason.CALIBRATION))
        vm.state.first { it is QiblaUiState.LowAccuracy }
        // The gate needs 1 500 ms of good samples before it trusts the compass again; the first
        // of these two is still LowAccuracy, the second is the dial's first reading back.
        source.readingsFlow.emit(goodAt(6.0, at = 1_100))
        source.readingsFlow.emit(goodAt(6.0, at = 2_600))
        // 6 degrees would hold an aligned dial, but the dial came back from not knowing, so it
        // has to come within 5 again, and tick again when it does.
        assertIs<QiblaUiState.Searching>(vm.stateAt(6.0))
        assertEquals(1, haptics.tickCount)
    }

    // --- The display. A figure of eight is seconds without a touch, and best effort comes 20 s
    // in, past a 15 s screen timeout; a compass that points is glanced at.

    @Test
    fun onlyACompassBeingCalibratedOrGivenUpOnHoldsTheScreenOn() {
        val d = QiblaMath.distanceKm(london)
        assertFalse(QiblaUiState.NoSensor(bearing, d).keepsScreenOn)
        assertFalse(QiblaUiState.Searching(0.0, bearing, d).keepsScreenOn)
        assertFalse(QiblaUiState.Aligned(bearing, bearing, d).keepsScreenOn)
        CompassLowReason.entries.forEach { reason ->
            assertTrue(QiblaUiState.LowAccuracy(bearing, d, reason).keepsScreenOn, "low, $reason")
            assertTrue(QiblaUiState.BestEffort(bearing, d, reason).keepsScreenOn, "best effort, $reason")
        }
    }

    // --- The gate, as the screen sees it. One untrustworthy sample used to flip the whole screen;
    // at SENSOR_DELAY_GAME that is up to a hundred flips a second.

    @Test
    fun oneLowSampleDoesNotTakeTheNeedleAwayFromAnAlignedScreen() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(bearing, at = 0))
        vm.state.first { it is QiblaUiState.Aligned }
        source.readingsFlow.emit(low(at = 20, reason = CompassLowReason.CALIBRATION))
        source.readingsFlow.emit(good(bearing, at = 40))
        assertTrue(vm.state.first { it is QiblaUiState.Aligned } is QiblaUiState.Aligned)
    }

    @Test
    fun aSecondOfLowSamplesAsksForTheFigureOfEightAndNeverTicks() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(low(at = 0, reason = CompassLowReason.CALIBRATION))
        source.readingsFlow.emit(low(at = 1_000, reason = CompassLowReason.CALIBRATION))
        val state = vm.state.first { it is QiblaUiState.LowAccuracy } as QiblaUiState.LowAccuracy
        assertEquals(CompassLowReason.CALIBRATION, state.reason)
        assertEquals(bearing, state.bearingDegrees, absoluteTolerance = 1e-9)
        assertEquals(0, haptics.tickCount)
    }

    @Test
    fun anImplausibleFieldAsksForSomethingElseEntirely() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics())
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(low(at = 0, reason = CompassLowReason.INTERFERENCE))
        source.readingsFlow.emit(low(at = 1_000, reason = CompassLowReason.INTERFERENCE))
        val state = vm.state.first { it is QiblaUiState.LowAccuracy } as QiblaUiState.LowAccuracy
        assertEquals(CompassLowReason.INTERFERENCE, state.reason)
    }

    @Test
    fun twentySecondsOfALowCompassFallsThroughToTheNumbersThatNeedNoSensor() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics())
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(low(at = 0, reason = CompassLowReason.INTERFERENCE))
        source.readingsFlow.emit(low(at = 20_000, reason = CompassLowReason.INTERFERENCE))
        val state = vm.state.first { it is QiblaUiState.BestEffort } as QiblaUiState.BestEffort
        assertEquals(CompassLowReason.INTERFERENCE, state.reason)
        // The two things that are still exactly right, and the reason this state exists.
        assertEquals(bearing, state.bearingDegrees, absoluteTolerance = 1e-9)
        assertEquals(QiblaMath.distanceKm(london), state.distanceKm, absoluteTolerance = 1e-9)
    }

    @Test
    fun aCompassThatComesGoodAgainGetsItsNeedleBack() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics(), filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(low(at = 0, reason = CompassLowReason.CALIBRATION))
        source.readingsFlow.emit(low(at = 20_000, reason = CompassLowReason.CALIBRATION))
        vm.state.first { it is QiblaUiState.BestEffort }
        source.readingsFlow.emit(good(bearing, at = 21_000))
        source.readingsFlow.emit(good(bearing, at = 22_600))
        assertTrue(vm.state.first { it is QiblaUiState.Aligned } is QiblaUiState.Aligned)
    }

    // --- The first second (qibla-phone-2). The gate starts at Good on every (re)entry and calls a
    // run of low readings low only after a second of them, so until the compass vouches for one
    // reading nothing may point, tick, light "Facing qibla" or tell a turn.

    @Test
    fun theScreenOpensWithNoNeedle() {
        // Before any reading there is no heading. The first state used to be Searching at 0,
        // a needle drawn as if the phone faced north.
        assertUntrusted(QiblaViewModel(london, FakeCompassSource(), FakeHaptics()).state.value, "before any reading")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun lowReadingsAtTheQiblaBeforeAGoodOneNeverTickOrAlign() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        // A compass that wants calibrating, held facing the qibla, every 100 ms for 900 ms: inside the
        // second the gate takes to call the run low.
        for (at in 0L..900L step 100) {
            source.readingsFlow.emit(lowFacing(bearing, at))
            runCurrent()
            assertUntrusted(vm.state.value, "a low reading at $at ms")
        }
        assertEquals(0, haptics.tickCount)
        // The first reading the compass vouches for, at the qibla: facing it, with one tick.
        source.readingsFlow.emit(good(bearing, at = 1_000))
        runCurrent()
        assertIs<QiblaUiState.Aligned>(vm.state.value)
        assertEquals(1, haptics.tickCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aReturnToTheFrontStartsUntrustedAgain() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(london, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        val first = backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(bearing, at = 0))
        source.readingsFlow.emit(good(bearing, at = 20))
        runCurrent()
        assertIs<QiblaUiState.Aligned>(vm.state.value)
        assertEquals(1, haptics.tickCount)
        first.cancel()
        // Back on screen the heading from before is stale, and the gate is Good again: nothing
        // points until the compass vouches for a reading again, even one at the qibla.
        backgroundScope.startCollecting(vm)
        runCurrent()
        assertUntrusted(vm.state.value, "back on screen, before a reading")
        source.readingsFlow.emit(lowFacing(bearing, at = 5_000))
        runCurrent()
        assertUntrusted(vm.state.value, "a low reading at the qibla")
        assertEquals(1, haptics.tickCount)
    }

    /**
     * Hunt 5's case (candidates-7.md, note 1), in London (119°): low readings at 200° for 600 ms,
     * then good ones at 60°. A filter still holding the 200° sweeps down to 60° across the qibla
     * and ticks at 800 ms, trusted flag or not. The first heading the compass vouches for is taken
     * as it is, so the needle starts at 60° and nothing crosses the qibla.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theFirstTrustedHeadingIsTakenAsItIs() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        // The default filter: the sweep is its smoothing's.
        val vm = QiblaViewModel(london, source, haptics)
        backgroundScope.startCollecting(vm)
        for (at in 0L until 600L step 50) {
            source.readingsFlow.emit(lowFacing(200.0, at))
            runCurrent()
            assertUntrusted(vm.state.value, "a low reading at $at ms")
        }
        val shown = (600L..1_600L step 50).associateWith { at ->
            source.readingsFlow.emit(good(60.0, at))
            runCurrent()
            vm.state.value
        }
        val facing = shown.filterValues { it is QiblaUiState.Aligned }.keys
        assertTrue(facing.isEmpty(), "facing the qibla on the way, at $facing ms, after ${haptics.tickCount} ticks")
        assertEquals(0, haptics.tickCount)
        val first = assertIs<QiblaUiState.Searching>(shown.getValue(600L), "the first good reading")
        assertTrue(first.trusted, "the first good reading is trusted")
        assertEquals(60.0, first.headingDegrees, absoluteTolerance = 1e-9)
    }

    // --- The figure a separate compass reads (qibla-phone-1). Where the phone has no compass, or
    // gave up on its own, the screen sends the reader to another one with a bearing from true north,
    // and a magnetic compass reads from magnetic north: 27° apart in Cape Town.

    private val capeTown = GeoLocation(-33.9249, 18.4241, "Africa/Johannesburg", "Cape Town", "ZA")
    private val today = LocalDate(2026, 12, 19)

    /** The model's own figure: the bearing at [place], less the declination there on [today]. */
    private fun onACompass(place: GeoLocation): Double {
        val declination = WorldMagneticModel.declinationDegrees(
            place.latitude,
            place.longitude,
            0.0,
            WorldMagneticModel.decimalYear(today),
        )
        return (QiblaMath.bearing(place) - declination + 360.0) % 360.0
    }

    private fun noSensorAt(place: GeoLocation) = assertIs<QiblaUiState.NoSensor>(
        QiblaViewModel(place, FakeCompassSource(sensorPresent = false), FakeHaptics(), today = today).state.value,
    )

    @Test
    fun withNoCompassCapeTownIsToldWhatACompassReads() {
        // The qibla at 23° from true north, and magnetic north 27° west of it: 50 on a compass.
        val state = noSensorAt(capeTown)
        assertEquals(23, state.bearingDegrees.toInt())
        val figure = assertNotNull(state.compassBearingDegrees, "the compass figure")
        assertEquals(onACompass(capeTown), figure, absoluteTolerance = 1e-9)
        assertEquals(50, figure.toInt())
    }

    @Test
    fun withNoCompassLondonIsToldWhatACompassReads() {
        // 118.99° from true north and 1.24° of east declination: 117.75 on a compass. Shown whole,
        // as the bearing is shown (118), that is 117.
        val state = noSensorAt(london)
        assertEquals(118, state.bearingDegrees.toInt())
        val figure = assertNotNull(state.compassBearingDegrees, "the compass figure")
        assertEquals(onACompass(london), figure, absoluteTolerance = 1e-9)
        assertEquals(117, figure.toInt())
    }

    @Test
    fun bestEffortCarriesTheCompassFigure() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(capeTown, source, FakeHaptics(), today = today)
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(low(at = 0, reason = CompassLowReason.INTERFERENCE))
        source.readingsFlow.emit(low(at = 20_000, reason = CompassLowReason.INTERFERENCE))
        val state = vm.state.first { it is QiblaUiState.BestEffort } as QiblaUiState.BestEffort
        val figure = assertNotNull(state.compassBearingDegrees, "the compass figure")
        assertEquals(onACompass(capeTown), figure, absoluteTolerance = 1e-9)
        assertEquals(50, figure.toInt())
    }

    @Test
    fun whereACompassHasNoNorthToReadThereIsNoFigure() {
        // 89° N, 121° W: a horizontal field of about 1,580 nT, under the 2,000 nT the model's makers
        // call its blackout zone, where a compass is unreliable. 80° N, 96° W is about 2,290 nT.
        assertNull(noSensorAt(GeoLocation(89.0, -121.0, "America/Edmonton")).compassBearingDegrees)
        assertNotNull(noSensorAt(GeoLocation(80.0, -96.0, "America/Edmonton")).compassBearingDegrees)
    }

    // --- The turn a screen reader is told (accessibility round 2, spec §2): :watchcore's
    // QiblaGuidance and its tracker, which both watches use, on the readings' own monotonic clock.

    /** The turn the searching state gives for the reading [offset] degrees off the qibla. */
    private suspend fun QiblaViewModel.guidanceAt(offset: Double): Guidance? =
        assertIs<QiblaUiState.Searching>(stateAt(offset), "at $offset degrees").guidance

    @Test
    fun aSearchingDialSaysWhichWayToTurnInStepsThatHoldAgainstAWobble() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics(), filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        // Pointing 31 degrees anticlockwise of the qibla: turn right, about 30.
        source.readingsFlow.emit(goodAt(-31.0, at = 0))
        assertEquals(Guidance(Turn.RIGHT, 30), vm.guidanceAt(-31.0))
        // A wobble inside the step's margin says nothing new, nor does a new step inside 1 500 ms.
        source.readingsFlow.emit(goodAt(-27.0, at = 100))
        assertEquals(Guidance(Turn.RIGHT, 30), vm.guidanceAt(-27.0))
        source.readingsFlow.emit(goodAt(-46.0, at = 500))
        assertEquals(Guidance(Turn.RIGHT, 30), vm.guidanceAt(-46.0))
        source.readingsFlow.emit(goodAt(-46.5, at = 1_600))
        assertEquals(Guidance(Turn.RIGHT, 45), vm.guidanceAt(-46.5))
        // Facing it: aligned, with no turn to give.
        source.readingsFlow.emit(goodAt(-2.0, at = 1_700))
        assertIs<QiblaUiState.Aligned>(vm.stateAt(-2.0))
        // Out the other side 100 ms later: the turn is told afresh, at once.
        source.readingsFlow.emit(goodAt(40.0, at = 1_800))
        assertEquals(Guidance(Turn.LEFT, 45), vm.guidanceAt(40.0))
    }

    @Test
    fun theTurnIsToldAfreshWhenTheScreenComesBack() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(london, source, FakeHaptics(), filter = HeadingFilter(smoothing = 1.0))
        // Before the first reading there is no direction to give.
        assertNull(assertIs<QiblaUiState.Searching>(vm.state.value).guidance)
        val first = backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(goodAt(40.0, at = 0))
        assertEquals(Guidance(Turn.LEFT, 45), vm.guidanceAt(40.0))
        first.cancel()
        // Back on screen 200 ms later, pointing the other way: inside the 1 500 ms that hold a turn,
        // but a screen that comes back judges what it reads now, as the filter and the gate do.
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(goodAt(-31.0, at = 200))
        assertEquals(Guidance(Turn.RIGHT, 30), vm.guidanceAt(-31.0))
    }

    // --- Near the Kaaba (H3-1). The place the app holds can be kilometres from the phone, and this
    // close that turns the bearing anywhere: Makkah's city point gives 172.9° where the Clock
    // Tower's is about 358°. So nothing points there: no needle, no tick, never "Facing qibla".

    /** Makkah's own city point, the one choosing Makkah in the city search gives, 0.46 km out. */
    private val makkah = GeoLocation(21.42664, 39.82563, "Asia/Riyadh", "Makkah", "SA")

    @Test
    fun nearTheKaabaTheStateIsNearKaabaAndTheCompassIsNeverListenedTo() = runTest {
        val source = FakeCompassSource()
        val vm = QiblaViewModel(makkah, source, FakeHaptics())
        assertEquals(QiblaUiState.NearKaaba, vm.state.value)
        val collecting = backgroundScope.startCollecting(vm)
        // Nothing subscribes to the readings, so no sensor is registered for the screen.
        assertEquals(0, source.readingsFlow.subscriptionCount.value)
        assertTrue(collecting.isCompleted)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun nearTheKaabaFacingTheBearingNeverAlignsOrTicks() = runTest {
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(makkah, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        backgroundScope.startCollecting(vm)
        // The city point's bearing, which turns a pilgrim at the Clock Tower away from the Kaaba,
        // and around it.
        val cityPoints = QiblaMath.bearing(makkah)
        listOf(cityPoints, cityPoints + 2.0, cityPoints - 3.0, cityPoints).forEachIndexed { i, heading ->
            source.readingsFlow.emit(good(heading, at = i * 20L))
            runCurrent()
            assertEquals(QiblaUiState.NearKaaba, vm.state.value, "after reading $i")
        }
        assertEquals(0, haptics.tickCount)
    }

    @Test
    fun nearTheKaabaAPhoneWithNoCompassIsToldTheSame() {
        val source = FakeCompassSource(sensorPresent = false)
        assertEquals(QiblaUiState.NearKaaba, QiblaViewModel(makkah, source, FakeHaptics()).state.value)
    }

    @Test
    fun nearTheKaabaThePhoneKeepsItsOwnScreenTimeout() {
        assertFalse(QiblaUiState.NearKaaba.keepsScreenOn)
    }

    @Test
    fun justBeyondTheNearKaabaThresholdTheCompassAlignsAndTicksAsBefore() = runTest {
        val outside = GeoLocation(21.8766, 39.8262, "Asia/Riyadh", "50.5 km north", "SA")
        val source = FakeCompassSource()
        val haptics = FakeHaptics()
        val vm = QiblaViewModel(outside, source, haptics, filter = HeadingFilter(smoothing = 1.0))
        assertIs<QiblaUiState.Searching>(vm.state.value)
        backgroundScope.startCollecting(vm)
        source.readingsFlow.emit(good(QiblaMath.bearing(outside), at = 0))
        vm.state.first { it is QiblaUiState.Aligned }
        assertEquals(1, haptics.tickCount)
    }
}
