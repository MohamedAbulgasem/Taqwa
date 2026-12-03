package world.taqwa.app.recitation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Al-Fatiha as a clock: seven ayahs of a second each with the reciter's 300 ms between them. */
class SurahTimelineTest {

    private val fatiha = RecitationQueue(1, (1..7).toList(), gapMs = 300L)
    private val timeline = SurahTimeline.of(fatiha) { 1_000L }

    @Test
    fun `the surah is every ayah plus every gap`() {
        assertEquals(13, timeline.size)
        assertEquals(7_000L + 6 * 300L, timeline.totalMs)
    }

    @Test
    fun `each item starts where the ones before it end`() {
        assertEquals(0L, timeline.startOf(0))
        assertEquals(1_000L, timeline.startOf(1))
        assertEquals(1_300L, timeline.startOf(2))
        assertEquals(7_800L, timeline.startOf(12))
        assertEquals(300L, timeline.durationOf(1))
        assertEquals(1_000L, timeline.durationOf(12))
    }

    @Test
    fun `elapsed is the item's start plus the position inside it held inside the slot`() {
        assertEquals(1_450L, timeline.elapsed(2, 150L))
        // A platform that reports a few frames past the estimate does not reach the next ayah.
        assertEquals(2_300L, timeline.elapsed(2, 1_400L))
        assertEquals(1_000L, timeline.elapsed(1, -20L))
        // The gap counts: the clock keeps moving through the reciter's silence.
        assertEquals(1_150L, timeline.elapsed(1, 150L))
    }

    @Test
    fun `a surah time finds the item whose slot holds it`() {
        assertEquals(0, timeline.indexAt(0L))
        assertEquals(0, timeline.indexAt(999L))
        assertEquals(1, timeline.indexAt(1_000L))
        assertEquals(1, timeline.indexAt(1_299L))
        assertEquals(2, timeline.indexAt(1_300L))
        assertEquals(12, timeline.indexAt(8_799L))
        assertEquals(12, timeline.indexAt(8_800L))
        assertEquals(12, timeline.indexAt(99_999L))
        assertEquals(0, timeline.indexAt(-5L))
    }

    @Test
    fun `a seek snaps to the ayah and from inside a gap to the ayah the gap leads into`() {
        assertEquals(2, timeline.snapToAyah(1_450L, fatiha::isGap))
        assertEquals(2, timeline.snapToAyah(1_100L, fatiha::isGap))
        assertEquals(12, timeline.snapToAyah(8_799L, fatiha::isGap))
        assertEquals(0, timeline.snapToAyah(0L, fatiha::isGap))
    }

    @Test
    fun `a constant bit-rate file's length is its bytes over its rate`() {
        // Alafasy's first ayah: 49,513 bytes less a 407-byte ID3 tag at 64 kbps; measured 6.113 s.
        assertEquals(6_138L, SurahTimeline.estimateMs(49_106L, 64))
        // Minshawi's, 128 kbps, no tag; measured 4.971 s.
        assertEquals(4_971L, SurahTimeline.estimateMs(79_540L, 128))
        assertEquals(0L, SurahTimeline.estimateMs(1_000L, 0))
        assertEquals(0L, SurahTimeline.estimateMs(-1L, 64))
    }

    @Test
    fun `a measured position is scaled into the slot the clock gave the item`() {
        // Estimated 1,000 ms, measured 1,250: four fifths through the real ayah is four fifths
        // through the slot, and the end of the real ayah is the end of the slot.
        assertEquals(800L, SurahTimeline.fitToSlot(1_000L, 1_250L, 1_000L))
        assertEquals(1_000L, SurahTimeline.fitToSlot(1_250L, 1_250L, 1_000L))
        // A slot longer than the measured item stretches the same way.
        assertEquals(1_500L, SurahTimeline.fitToSlot(750L, 1_000L, 2_000L))
        // Nothing to scale by: the position stands.
        assertEquals(400L, SurahTimeline.fitToSlot(400L, 0L, 1_000L))
        assertEquals(400L, SurahTimeline.fitToSlot(400L, 1_000L, 0L))
        assertEquals(400L, SurahTimeline.fitToSlot(400L, 1_000L, 1_000L))
    }

    @Test
    fun `a measured length far from the slot is a lying header and is not believed`() {
        // Al-Ajmi's Bismillah: 2,457 ms of sound under a header claiming 39,236. The position
        // stands, and elapsed clamps it into the slot rather than crawling through it.
        assertEquals(1_000L, SurahTimeline.fitToSlot(1_000L, 39_236L, 2_457L))
        assertEquals(1_000L, SurahTimeline.fitToSlot(1_000L, 1_000L, 2_001L))
        // Twice either way is still believed.
        assertEquals(500L, SurahTimeline.fitToSlot(1_000L, 2_000L, 1_000L))
    }

    @Test
    fun `no ayah gets a slot shorter than a quarter of a second`() {
        val floored = SurahTimeline.of(fatiha) { n -> if (n == 3) 0L else 1_000L }
        assertEquals(SurahTimeline.MIN_AYAH_MS, floored.durationOf(4))
        assertEquals(4, floored.indexAt(floored.startOf(4)))
        // Gaps keep their own length; only ayahs are floored.
        assertEquals(300L, floored.durationOf(1))
    }

    @Test
    fun `a queue without gaps is only its ayahs`() {
        val plain = SurahTimeline.of(RecitationQueue(112, (1..4).toList(), gapMs = 0L)) { n -> n * 300L }
        assertEquals(4, plain.size)
        assertEquals(3_000L, plain.totalMs)
        assertEquals(900L, plain.startOf(2))
    }

    private val spoken = RecitationQueue(1, (1..2).toList(), gapMs = 300L, spoken = setOf(1))

    @Test
    fun `a translation takes the slot it is given and the breath its length`() {
        val clock = SurahTimeline.of(spoken, { 1_000L }) { 5_000L }
        // [ayah 1000][breath 400][speech 5000][gap 300][ayah 1000]
        assertEquals(7_700L, clock.totalMs)
        assertEquals(1_400L, clock.startOf(2))
        assertEquals(6_400L, clock.startOf(3))
    }

    @Test
    fun `without speech lengths a translation slot is empty`() {
        val clock = SurahTimeline.of(spoken) { 1_000L }
        assertEquals(0L, clock.durationOf(2))
        assertEquals(2_700L, clock.totalMs)
    }

    @Test
    fun `a seek inside a translation lands on the next ayah`() {
        val clock = SurahTimeline.of(spoken, { 1_000L }) { 5_000L }
        assertEquals(4, clock.snapToAyah(3_000L) { !spoken.isAyah(it) })
        assertEquals(4, clock.snapToAyah(1_200L) { !spoken.isAyah(it) })
    }

    @Test
    fun `a seek inside the last translation goes back to its ayah`() {
        val last = RecitationQueue(1, (1..2).toList(), gapMs = 300L, spoken = setOf(2))
        val clock = SurahTimeline.of(last, { 1_000L }) { 5_000L }
        // [ayah1 0-1000][gap 1000-1300][ayah2 1300-2300][breath 2300-2700][speech 2700-7700]
        assertEquals(2, clock.snapToAyah(5_000L) { !last.isAyah(it) })
    }

    // A screen reader's swipe on the bar's seek line (accessibility round 2, spec §3). The clock is
    // ayahs of 41 s a second apart, so one starts every 42 s and they straddle every minute's edge.
    private fun spaced(ayahs: Int) = SurahTimeline(List(ayahs * 2 - 1) { if (it % 2 == 0) 41_000L else 1_000L })
    private val gap: (Int) -> Boolean = { it % 2 == 1 }

    @Test
    fun `a step forward lands on the first ayah that starts in the minute asked for`() {
        val clock = spaced(100)
        // From 12:05 to minute 13: the ayah at 13:18 (19 × 42 s), item 38. snapToAyah(13:00) would
        // have landed on the one that began at 12:36.
        assertEquals(38, clock.minuteStep(725_000, 13, forward = true, isGap = gap))
        assertEquals(36, clock.snapToAyah(780_000, gap))
    }

    @Test
    fun `a step back lands on the first ayah that starts inside the minute asked for`() =
        // From 12:05 to minute 11: the ayah at 11:12 (16 × 42 s), item 32.
        assertEquals(32, spaced(100).minuteStep(725_000, 11, forward = false, isGap = gap))

    @Test
    fun `an ayah longer than a minute is stepped over whole`() {
        // 0:00 a 30 s ayah, 0:30 a gap, 0:31 a 150 s ayah, 3:01 a gap, 3:02 a 30 s ayah.
        val clock = SurahTimeline(listOf(30_000L, 1_000L, 150_000L, 1_000L, 30_000L))
        val gaps: (Int) -> Boolean = { it % 2 == 1 }
        assertEquals(4, clock.minuteStep(40_000, 1, forward = true, isGap = gaps))
        // Back from 3:10 to minute 2, which the long ayah holds whole: the last ayah that starts before it.
        assertEquals(2, clock.minuteStep(190_000, 2, forward = false, isGap = gaps))
    }

    @Test
    fun `a step never lands on a gap even one that starts on the minute`() {
        val clock = SurahTimeline(listOf(60_000L, 3_000L, 40_000L))
        assertEquals(2, clock.minuteStep(10_000, 1, forward = true, isGap = { it == 1 }))
    }

    @Test
    fun `a step never lands on a translation`() {
        // Ayah 1 runs past the minute's edge, so its breath and its translation both start inside
        // minute 1; the step goes past them to ayah 2.
        val queue = RecitationQueue(1, (1..3).toList(), gapMs = 300L, spoken = setOf(1, 2, 3))
        val clock = SurahTimeline.of(queue, { 61_000L }) { 30_000L }
        val translation = (0 until clock.size).first { queue.isSpeech(it) }
        assertTrue(clock.startOf(translation) in 60_000L until 120_000L)
        assertEquals(queue.indexOfAyah(2), clock.minuteStep(30_000, 1, forward = true) { !queue.isAyah(it) })
    }

    @Test
    fun `at the last ayah a step forward is nothing`() =
        assertNull(spaced(3).minuteStep(100_000, 2, forward = true, isGap = gap))

    // The bar's state and the player's race: the voice can already stand at or past the minute a
    // swipe asks for. A step still moves the way the swipe went, never onto where the voice is.

    @Test
    fun `a step forward from an ayah's own start in the minute asked for goes past it`() {
        // At 13:18, the start of item 38, asked for minute 13: the next ayah, 14:00 (item 40).
        assertEquals(40, spaced(100).minuteStep(798_000, 13, forward = true, isGap = gap))
    }

    @Test
    fun `a step forward asked for a minute the voice has passed lands after the voice`() {
        // At 14:10, asked for minute 13: the first ayah after 14:10 is 14:42 (item 42), not 13:18.
        assertEquals(42, spaced(100).minuteStep(850_000, 13, forward = true, isGap = gap))
    }

    @Test
    fun `a step back from an ayah's own start in the minute asked for lands before it`() {
        // At 13:18, the start of item 38 and the only ayah to start in minute 13: the last ayah
        // before the minute, 12:36 (item 36), not the ayah the voice stands at.
        assertEquals(36, spaced(100).minuteStep(798_000, 13, forward = false, isGap = gap))
    }

    @Test
    fun `a step back asked for a minute after the voice lands before the voice`() {
        // At 11:40, asked for minute 13: the last ayah before 11:40 is 11:12 (item 32), not 12:36.
        assertEquals(32, spaced(100).minuteStep(700_000, 13, forward = false, isGap = gap))
    }
}
