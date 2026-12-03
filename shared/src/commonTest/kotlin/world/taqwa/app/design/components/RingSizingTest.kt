package world.taqwa.app.design.components

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * How big a ring is for the lines inside it (accessibility round 2, spec §7, "The two rings"): its
 * base at the default text size whatever the text; above it, still its base while every line's own
 * box lies inside the stroke, and past that just big enough, never past the room its caller gives.
 */
class RingSizingTest {
    private val inside = 1f - 18f / 196f

    // Lines from the block's centre, in dp: a label above, the number across the middle, a caption below.
    private fun lines(numberWidth: Float) = listOf(
        RingLine(100f, -43f, -28f),
        RingLine(numberWidth, -28f, 21f),
        RingLine(90f, 21f, 43f),
    )

    @Test
    fun atTheDefaultSizeTheRingIsItsBaseWhateverTheText() =
        assertEquals(196f, ringDiameter(196f, lines(400f), 1f, 400f))

    @Test
    fun eachLineIsMeasuredAtItsOwnHeightNotTheBlocksCorners() =
        // The block's box is 160 × 86: its corners, hypot(80, 43) = 90.8, are outside the 89 dp
        // inside, but no line is: the widest line's corner is hypot(80, 28) = 84.8.
        assertEquals(196f, ringDiameter(196f, lines(160f), 1.2f, 400f))

    @Test
    fun whereTodaysTextIsInsideTheStrokeTheRingStays() {
        // Measured on today's code (LargeTextComponentsTest's notes): the Prayer ring's three lines in
        // English at 1.15 ("MAGHRIB IN", "10:00:00", "12:58 PM"), and the tasbeeh's in English at 1.3
        // ("ROUND 10", "100", "of 100"), each inside the 89 dp inside of a 196 dp ring.
        assertEquals(196f, ringDiameter(196f, PRAYER_EN_AT_1_15, 1.15f, 400f))
        assertEquals(196f, ringDiameter(196f, TASBEEH_EN_AT_1_3, 1.3f, 400f))
    }

    @Test
    fun whereTodaysTextCrossesTheStrokeTheRingGrows() {
        // Measured on today's code: the Arabic countdown at 1.15 is 175 dp wide, its corner 92 dp from
        // the centre; the English tasbeeh's round and count at 1.5 reach 96.
        assertEquals(2f * hypot(87.5f, 27f) / inside, ringDiameter(196f, PRAYER_AR_AT_1_15, 1.15f, 400f), 0.01f)
        assertEquals(2f * hypot(76f, 59f) / inside, ringDiameter(196f, TASBEEH_EN_AT_1_5, 1.5f, 400f), 0.01f)
    }

    @Test
    fun aLineThatCrossesTheStrokeGrowsTheRingJustEnough() =
        assertEquals(2f * hypot(110f, 28f) / inside, ringDiameter(196f, lines(220f), 2f, 400f), 0.01f)

    @Test
    fun theRingNeverPassesTheRoomItsCallerGives() =
        assertEquals(230f, ringDiameter(196f, lines(300f), 2f, 230f))

    @Test
    fun aCallerWhoseRoomIsItsBaseGetsItsBase() =
        assertEquals(150f, ringDiameter(150f, lines(300f), 2f, 150f))

    @Test
    fun aRoomBelowTheBaseNeverShrinksTheRing() =
        assertEquals(196f, ringDiameter(196f, lines(300f), 2f, 120f))

    @Test
    fun noLinesNeedNoMoreThanTheBase() =
        assertEquals(196f, ringDiameter(196f, emptyList(), 2f, 400f))

    private companion object {
        val PRAYER_EN_AT_1_15 = listOf(RingLine(89f, -46f, -29f), RingLine(165f, -29f, 25f), RingLine(63f, 25f, 46f))
        val TASBEEH_EN_AT_1_3 = listOf(RingLine(87f, -71f, -51f), RingLine(132f, -51f, 48f), RingLine(47f, 48f, 71f))
        val PRAYER_AR_AT_1_15 = listOf(RingLine(91f, -43f, -27f), RingLine(175f, -27f, 24f), RingLine(48f, 24f, 44f))
        val TASBEEH_EN_AT_1_5 = listOf(RingLine(100f, -82f, -59f), RingLine(152f, -59f, 56f), RingLine(54f, 56f, 83f))
    }
}
