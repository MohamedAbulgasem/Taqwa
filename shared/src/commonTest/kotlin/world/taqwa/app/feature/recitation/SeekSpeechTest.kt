package world.taqwa.app.feature.recitation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The bar's seek line as a screen reader hears and moves it (accessibility round 2, spec §3): whole
 * minutes, so it changes once a minute, and a swipe of either bridge's size read as one minute.
 */
class SeekSpeechTest {
    private val minute = 60_000L

    @Test fun elapsedTruncatesAndTheTotalRoundsUp() =
        assertEquals(SeekMinutes(12, 126), SeekSpeech.minutes(12 * minute + 59_000, 125 * minute + 30_000))

    @Test fun aSurahUnderAMinuteIsOneMinuteLongWithNoSteps() {
        val at = SeekSpeech.minutes(20_000, 40_000)
        assertEquals(SeekMinutes(0, 1), at)
        assertEquals(0, at.steps)
    }

    @Test fun oneAndroidSwipeIsOneMinute() {
        // The delegate steps by range / (steps + 1) (ui-android 1.12.1, :1518-1522): 126 / 126.
        val at = SeekMinutes(12, 126)
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(at.elapsed + at.total.toFloat() / (at.steps + 1), at))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(at.elapsed - at.total.toFloat() / (at.steps + 1), at))
    }

    @Test fun oneIosSwipeIsOneMinuteThoughItIsLonger() {
        // CMP 1.12.1 on iOS steps by range / steps (Accessibility.ios.kt:286-292): 126 / 125 = 1.008, so
        // a swipe down from 12 asks for 10.992, which a truncation would read as minute 10.
        val at = SeekMinutes(12, 126)
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(at.elapsed + at.total.toFloat() / at.steps, at))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(at.elapsed - at.total.toFloat() / at.steps, at))
        // A three-minute surah: 3 / 2 = 1.5, which a rounding would read as two minutes.
        val short = SeekMinutes(0, 3)
        assertEquals(SeekStep(1, forward = true), SeekSpeech.step(short.elapsed + short.total.toFloat() / short.steps, short))
    }

    @Test fun anInfiniteTargetIsOneMinuteInItsDirection() {
        // At steps = 0 CMP's iOS increment divides by zero: the swipe arrives as ±∞.
        assertEquals(SeekStep(13, forward = true), SeekSpeech.step(Float.POSITIVE_INFINITY, SeekMinutes(12, 126)))
        assertEquals(SeekStep(11, forward = false), SeekSpeech.step(Float.NEGATIVE_INFINITY, SeekMinutes(12, 126)))
    }

    @Test fun aTargetFarAwayIsThatMinute() =
        assertEquals(SeekStep(50, forward = true), SeekSpeech.step(50f, SeekMinutes(12, 126)))

    @Test fun noStepLeavesTheSurah() {
        assertNull(SeekSpeech.step(Float.POSITIVE_INFINITY, SeekMinutes(0, 1)))
        assertNull(SeekSpeech.step(126f, SeekMinutes(125, 126)))
        assertNull(SeekSpeech.step(-1f, SeekMinutes(0, 126)))
        // iOS's 2 / 1 on a two-minute surah: held to its last minute.
        assertEquals(SeekStep(1, forward = true), SeekSpeech.step(2f, SeekMinutes(0, 2)))
    }

    @Test fun atTheSurahsVeryEndASwipeUpIsNoStepAndNeverOneBack() {
        // A surah of exactly 126 minutes, held at its end: the elapsed minute is the total, one past
        // the last minute a swipe can ask for. Held there, a swipe up must not turn into a step back
        // that still says it goes forward.
        val end = SeekSpeech.minutes(126 * minute, 126 * minute)
        assertEquals(SeekMinutes(126, 126), end)
        assertNull(SeekSpeech.step(127f, end))
        assertNull(SeekSpeech.step(Float.POSITIVE_INFINITY, end))
        assertEquals(SeekStep(125, forward = false), SeekSpeech.step(125f, end))
    }

    @Test fun notANumberOrTheSameMinuteIsNoStep() {
        assertNull(SeekSpeech.step(Float.NaN, SeekMinutes(1, 2)))
        assertNull(SeekSpeech.step(12f, SeekMinutes(12, 126)))
    }
}
