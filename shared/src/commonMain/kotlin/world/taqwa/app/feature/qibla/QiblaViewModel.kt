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
     *
     * [trusted] false is the look before the compass has vouched for a reading since the screen
     * came to the front (spec §4.3, 19 December 2026): no needle, nothing that turns with the
     * bearing, no turn told, and [headingDegrees] 0.0 means nothing. The gate starts at Good, so
     * without this a phone that opens Qibla still uncalibrated would point, tick and say "Facing
     * qibla" on headings its own platform calls low.
     */
    data class Searching(
        val headingDegrees: Double,
        val bearingDegrees: Double,
        val distanceKm: Double,
        val guidance: Guidance? = null,
        val trusted: Boolean = true,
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

    /** Every state before the compass vouches for a reading: searching, with nothing that points. */
    private val untrusted = QiblaUiState.Searching(0.0, bearing, distance, trusted = false)

    private val _state = MutableStateFlow<QiblaUiState>(
        when {
            nearKaaba -> QiblaUiState.NearKaaba
            compassSource.hasSensor() -> untrusted
            else -> QiblaUiState.NoSensor(bearing, distance)
        },
    )
    val state: StateFlow<QiblaUiState> = _state.asStateFlow()

    private var wasAligned = false

    /** Whether a reading not marked low has come since the last (re)entry. */
    private var trusted = false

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
     * So is trust (spec §4.3, 19 December 2026): each (re)entry starts at the untrusted searching
     * look, and stays there until a reading comes that the platform does not mark low. Until then
     * nothing points, ticks, aligns or tells a turn, whatever the gate says, and that first good
     * reading is taken as it is, the filter reset before it, so the needle does not sweep in from
     * the untrusted headings. After it, the gate's own rules hold: one low sample does not take an
     * aligned needle away.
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
        trusted = false
        _state.value = untrusted
        compassSource.readings.collect { reading ->
            val accuracy = gate.update(reading.timestampMillis, reading.isLowAccuracy, reading.lowReason)
            // The first reading the compass vouches for is taken as it is: a filter still holding
            // the untrusted headings before it would sweep from them to it, across the qibla, and
            // tick on the way.
            if (!trusted && !reading.isLowAccuracy) {
                trusted = true
                filter.reset()
            }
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

                CompassAccuracyState.Good -> when {
                    // The gate starts at Good and calls a run of low readings low only after a
                    // second of them, so until the compass vouches for one, Good is no direction.
                    !trusted -> {
                        wasAligned = false
                        guidance.update(reading.timestampMillis, null)
                        untrusted
                    }

                    // In within 5°, out only beyond 7° (QiblaMath decides; this only remembers).
                    QiblaMath.isAligned(smoothed, bearing, wasAligned) -> {
                        // One tick on entry, never once per frame while already aligned.
                        if (!wasAligned) haptics.tick()
                        wasAligned = true
                        guidance.update(reading.timestampMillis, null)
                        QiblaUiState.Aligned(smoothed, bearing, distance)
                    }

                    else -> {
                        wasAligned = false
                        val turn = guidance.update(reading.timestampMillis, QiblaMath.angleDelta(smoothed, bearing))
                        QiblaUiState.Searching(smoothed, bearing, distance, turn)
                    }
                }
            }
        }
    }
}
