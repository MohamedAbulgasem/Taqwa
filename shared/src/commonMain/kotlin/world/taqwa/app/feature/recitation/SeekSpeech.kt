package world.taqwa.app.feature.recitation

import kotlin.math.abs
import kotlin.math.floor

/**
 * The seek line as a screen reader hears and moves it (accessibility round 2, spec §3): in whole
 * minutes, so its state changes once a minute rather than with every tick of the recitation, and
 * one swipe is one minute on both bridges.
 */
internal data class SeekMinutes(val elapsed: Int, val total: Int) {
    /** Android steps by range / (steps + 1), exactly a minute; iOS by range / steps, a little more. */
    val steps: Int get() = (total - 1).coerceAtLeast(0)
}

/** A swipe on the seek line: the minute of the surah it asks for, and which way it went. */
internal data class SeekStep(val minute: Int, val forward: Boolean)

internal object SeekSpeech {
    private const val MINUTE_MS = 60_000L

    fun minutes(positionMs: Long, durationMs: Long): SeekMinutes {
        val total = ((durationMs + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(1L).toInt()
        val elapsed = (positionMs.coerceAtLeast(0L) / MINUTE_MS).toInt().coerceAtMost(total)
        return SeekMinutes(elapsed, total)
    }

    /**
     * The minute a bridge's target asks for, or null for no step. Every swipe is read as a whole
     * number of minutes, at least one, in its direction: Android's is exactly one, iOS's a little
     * more (126 / 125) or, on a short surah, half as much again (3 / 2), and a non-finite target is
     * CMP's iOS increment at steps = 0, a division by zero (Accessibility.ios.kt:286-292). The minute
     * is held inside the surah (0 to its last minute, [SeekMinutes.steps]), and a step the hold
     * brings back to the current minute or past it is no step, so none jumps to the end, and at the
     * very end of a surah of whole minutes a swipe up cannot become a step back. Where the voice
     * lands in that minute is the player's ([world.taqwa.app.recitation.SurahTimeline.minuteStep]),
     * not this.
     */
    fun step(target: Float, at: SeekMinutes): SeekStep? {
        if (target.isNaN()) return null
        val delta = target - at.elapsed
        if (delta == 0f) return null
        val forward = delta > 0f
        val distance = if (delta.isInfinite()) 1 else maxOf(1, floor(abs(delta)).toInt())
        val minute = (at.elapsed + if (forward) distance else -distance).coerceIn(0, at.steps)
        val moves = if (forward) minute > at.elapsed else minute < at.elapsed
        return if (moves) SeekStep(minute, forward) else null
    }
}
