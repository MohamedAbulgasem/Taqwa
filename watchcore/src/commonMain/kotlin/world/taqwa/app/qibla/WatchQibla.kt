package world.taqwa.app.qibla

/** What the watch's Qibla dial shows. */
sealed interface DialState {
    /** No magnetometer: the bearing and the distance, with no needle, as the phone shows them. */
    data object NoSensor : DialState

    /**
     * A trusted heading away from the bearing, and the turn a screen reader is told, if any. At NaN
     * with no turn it is also the dial before the compass has given a reading it trusts, as the Wear
     * page draws it before its first reading: no needle, and nothing to tell.
     */
    data class Searching(val heading: Double, val guidance: Guidance?) : DialState

    /** A trusted heading facing the bearing: the rim lights. */
    data class Aligned(val heading: Double) : DialState

    /** The compass can probably be fixed: no needle, and the fix that suits [reason]. */
    data class Low(val reason: CompassLowReason) : DialState

    /** The compass has been low too long to ask again: the bearing and the distance, no needle. */
    data class BestEffort(val reason: CompassLowReason) : DialState
}

/** One reading's answer: the state to draw, and whether the watch buzzes for it. */
data class DialStep(val state: DialState, val buzz: Boolean)

/**
 * The watch's Qibla dial over the feed's bearing: the phone's `QiblaViewModel.collectWhileActive`
 * body, restated over a bearing, so the watch judges its compass with the phone's own rules.
 * `WatchDialParityTest` in `:shared` fails the day the two part.
 *
 * - The gate first, then the filter on every sample: a filter fed only the samples the gate trusts
 *   would jump when it reopens, having missed everything in between.
 * - Nothing points until the compass vouches for a reading ([trusted]), as on the phone (its
 *   `QiblaUiState.Searching.trusted`). The gate starts at Good and calls a run of low readings low
 *   only after a second of them, so until a reading not marked low comes, Good is Searching at NaN
 *   with no turn and no buzz. That first trusted reading resets the filter before it is fed, so it
 *   is taken as it is, and the needle does not sweep in from the untrusted headings across the
 *   bearing. After it the gate's own rules hold: a wobble of low samples keeps the needle.
 * - BestEffort and Low clear the alignment.
 * - Good is Aligned while [QiblaAngles.isAligned] holds with the last step's answer as its memory
 *   (B40: in within 5°, out only beyond 7°), and buzzes only on entry. Otherwise it is Searching,
 *   with the turn from the smoothed heading to the bearing.
 * - Every state but Searching gives the guidance null, so the turn is told afresh when the dial
 *   searches again.
 * - A trusted NaN heading is Searching at NaN with no turn, as the phone shows Searching at NaN.
 *   The filter keeps it, as the phone's does, until [reset].
 *
 * Time is the readings' own monotonic clock ([CompassReading.timestampMillis]).
 * [DialState.NoSensor] is the screen's to choose, before any reading: this never answers it.
 */
class WatchQibla(
    private val bearing: Double,
    private val filter: HeadingFilter = HeadingFilter(),
    private val gate: CompassAccuracyGate = CompassAccuracyGate(),
    private val guidance: QiblaGuidanceTracker = QiblaGuidanceTracker(),
) {
    private var wasAligned = false

    /**
     * Whether a reading not marked low has come since the dial was made or last [reset]: until one
     * does, nothing points.
     */
    var trusted = false
        private set

    /**
     * Forgets the heading, the gate's runs, the guidance, the alignment and the trust. Called on
     * every entry to the page, as the phone resets on every `collectWhileActive`: after a spell away
     * the last heading is stale, and a compass mid-calibration is judged on what it does now.
     */
    fun reset() {
        filter.reset()
        gate.reset()
        guidance.reset()
        wasAligned = false
        trusted = false
    }

    fun onReading(reading: CompassReading): DialStep {
        val accuracy = gate.update(reading.timestampMillis, reading.isLowAccuracy, reading.lowReason)
        // The first reading the compass vouches for is taken as it is: a filter still holding the
        // untrusted headings before it would sweep from them to it, across the bearing, and buzz on
        // the way.
        if (!trusted && !reading.isLowAccuracy) {
            trusted = true
            filter.reset()
        }
        val smoothed = filter.update(reading.trueHeadingDegrees)
        return when (accuracy) {
            is CompassAccuracyState.BestEffort -> notPointing(reading, DialState.BestEffort(accuracy.reason))
            is CompassAccuracyState.Low -> notPointing(reading, DialState.Low(accuracy.reason))
            CompassAccuracyState.Good -> when {
                // The gate starts at Good and calls a run of low readings low only after a second
                // of them, so until the compass vouches for one, Good is no direction.
                !trusted -> notPointing(reading, NO_TRUSTED_HEADING)
                QiblaAngles.isAligned(smoothed, bearing, wasAligned) -> {
                    val buzz = !wasAligned
                    wasAligned = true
                    guidance.update(reading.timestampMillis, null)
                    DialStep(DialState.Aligned(smoothed), buzz)
                }
                else -> {
                    wasAligned = false
                    val turn = guidance.update(reading.timestampMillis, QiblaAngles.angleDelta(smoothed, bearing))
                    DialStep(DialState.Searching(smoothed, turn), buzz = false)
                }
            }
        }
    }

    private fun notPointing(reading: CompassReading, state: DialState): DialStep {
        wasAligned = false
        guidance.update(reading.timestampMillis, null)
        return DialStep(state, buzz = false)
    }
}

/** The dial before the compass vouches for a reading: no heading and no turn, as the Wear page opens on it. */
private val NO_TRUSTED_HEADING = DialState.Searching(Double.NaN, guidance = null)
