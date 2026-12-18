package world.taqwa.app.feature.qibla

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import world.taqwa.app.domain.GeoLocation
import world.taqwa.app.qibla.CompassAccuracyGate
import world.taqwa.app.qibla.CompassAccuracyState
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.CompassSource
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Haptics
import world.taqwa.app.qibla.HeadingFilter
import world.taqwa.app.qibla.QiblaGuidanceTracker
import world.taqwa.app.qibla.QiblaMath

sealed interface QiblaUiState {
    /**
     * There is no compass to read: a phone with no magnetometer, and every iOS simulator. The
     * bearing and the distance are arithmetic on the location, exactly as right here as anywhere,
     * and the copy sends the reader to them ("the bearing below"), so the state carries both.
     */
    data class NoSensor(val bearingDegrees: Double, val distanceKm: Double) : QiblaUiState
    /**
     * A trusted heading away from the qibla. [guidance] is the turn a screen reader is told
     * (accessibility round 2, spec §2), null before the first reading and while there is no
     * direction to give.
     */
    data class Searching(
        val headingDegrees: Double,
        val bearingDegrees: Double,
        val distanceKm: Double,
        val guidance: Guidance? = null,
    ) : QiblaUiState
    data class Aligned(val headingDegrees: Double, val bearingDegrees: Double, val distanceKm: Double) : QiblaUiState

    /** The compass can probably be fixed: ask for the fix that suits [reason]. */
    data class LowAccuracy(
        val bearingDegrees: Double,
        val distanceKm: Double,
        val reason: CompassLowReason,
    ) : QiblaUiState

    /**
     * The compass has been untrustworthy long enough that asking again would be a lie. The
     * bearing and the distance are still exactly right — they are computed from the location, not
     * measured — so they are shown, under a caveat, with no needle.
     */
    data class BestEffort(
        val bearingDegrees: Double,
        val distanceKm: Double,
        val reason: CompassLowReason,
    ) : QiblaUiState

    /**
     * Within [QiblaMath.NEAR_KAABA_KM] of the Kaaba (H3-1). The place the app holds can be
     * kilometres from the phone, and this close that turns the bearing anywhere: Makkah's city point
     * points 172.9° where the Clock Tower's bearing is about 358°. So nothing here points, and no
     * number is shown: one line says to face the Kaaba itself.
     */
    data object NearKaaba : QiblaUiState
}

/**
 * Whether the display should stay awake on this state: only while the compass is being calibrated
 * or has been given up on (the owner's decision, 17 October 2026). A figure of eight is seconds
 * with the phone in the hand and no touch, and best effort only arrives 20 s in, past a 15 s screen
 * timeout, so the screen slept before either could finish. A compass that points is glanced at,
 * and keeps the phone's own timeout.
 */
internal val QiblaUiState.keepsScreenOn: Boolean
    get() = this is QiblaUiState.LowAccuracy || this is QiblaUiState.BestEffort

class QiblaViewModel(
    location: GeoLocation,
    private val compassSource: CompassSource,
    private val haptics: Haptics,
    private val filter: HeadingFilter = HeadingFilter(),
    private val gate: CompassAccuracyGate = CompassAccuracyGate(),
    private val guidance: QiblaGuidanceTracker = QiblaGuidanceTracker(),
) {
    private val bearing = QiblaMath.bearing(location)
    private val distance = QiblaMath.distanceKm(location)

    /** Near the Kaaba nothing points (H3-1): the state never leaves [QiblaUiState.NearKaaba]. */
    private val nearKaaba = QiblaMath.isNearKaaba(location)

    private val _state = MutableStateFlow<QiblaUiState>(
        when {
            nearKaaba -> QiblaUiState.NearKaaba
            compassSource.hasSensor() -> QiblaUiState.Searching(0.0, bearing, distance)
            else -> QiblaUiState.NoSensor(bearing, distance)
        },
    )
    val state: StateFlow<QiblaUiState> = _state.asStateFlow()

    private var wasAligned = false

    init {
        if (compassSource.hasSensor()) compassSource.updateLocation(location)
    }

    /**
     * Collects headings until the calling coroutine is cancelled. No owned scope and no `launch`
     * of its own: the caller (`repeatOnLifecycle(STARTED) { … }` in `App.kt`) is what ties the
     * sensors to the screen actually being on screen, not merely composed — a plain
     * `LaunchedEffect` kept the magnetometer registered at `SENSOR_DELAY_GAME` behind the lock
     * screen, because Android stops an activity without destroying it and the composable stayed
     * composed. The same reasoning, and the same shape, as `PrayerViewModel.tickWhileActive`.
     *
     * The filter, the gate and the guidance are reset on every (re)entry: after a spell in the
     * background the last heading is stale, and a device that was mid-calibration should be judged
     * on what it does now, not on what it was doing when the screen went away.
     *
     * A searching state carries the turn a screen reader is told (accessibility round 2, spec §2),
     * from :watchcore's [QiblaGuidanceTracker] on the readings' own monotonic clock, as both watches
     * have it (`WatchQibla`): it changes only past a step's margin and at most every 1.5 s, and every
     * other state clears it, so the turn is told afresh when the dial searches again.
     *
     * Near the Kaaba it returns at once, as with no sensor: no reading could make the bearing true,
     * so none is asked for, and nothing ticks, aligns or tells a turn.
     */
    suspend fun collectWhileActive() {
        if (nearKaaba || !compassSource.hasSensor()) return
        filter.reset()
        gate.reset()
        guidance.reset()
        wasAligned = false
        compassSource.readings.collect { reading ->
            val accuracy = gate.update(reading.timestampMillis, reading.isLowAccuracy, reading.lowReason)
            // Smoothed regardless: a filter fed only the samples we trust would jump when the
            // gate reopens, having missed everything in between.
            val smoothed = filter.update(reading.trueHeadingDegrees)
            _state.value = when (accuracy) {
                is CompassAccuracyState.BestEffort -> {
                    wasAligned = false
                    guidance.update(reading.timestampMillis, null)
                    QiblaUiState.BestEffort(bearing, distance, accuracy.reason)
                }

                is CompassAccuracyState.Low -> {
                    wasAligned = false
                    guidance.update(reading.timestampMillis, null)
                    QiblaUiState.LowAccuracy(bearing, distance, accuracy.reason)
                }

                CompassAccuracyState.Good ->
                    // In within 5°, out only beyond 7° (QiblaMath decides; this only remembers).
                    if (QiblaMath.isAligned(smoothed, bearing, wasAligned)) {
                        // One tick on entry, never once per frame while already aligned.
                        if (!wasAligned) haptics.tick()
                        wasAligned = true
                        guidance.update(reading.timestampMillis, null)
                        QiblaUiState.Aligned(smoothed, bearing, distance)
                    } else {
                        wasAligned = false
                        val turn = guidance.update(reading.timestampMillis, QiblaMath.angleDelta(smoothed, bearing))
                        QiblaUiState.Searching(smoothed, bearing, distance, turn)
                    }
            }
        }
    }
}
