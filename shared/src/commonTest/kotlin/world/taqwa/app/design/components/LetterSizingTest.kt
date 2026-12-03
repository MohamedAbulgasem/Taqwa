package world.taqwa.app.design.components

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A letter drawn inside a drawing sized in dp (accessibility round 2, spec §7, "Letters inside
 * drawings"): today's letter at the default text size, growing exactly as today until its ink would
 * leave the drawing, and never smaller than today's 100 % letter.
 */
class LetterSizingTest {
    @Test
    fun atTheDefaultSizeTheLetterIsTodays() =
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 20.dp, cap = 24.dp))

    @Test
    fun belowTheCapItGrowsExactlyAsToday() =
        assertEquals(23.dp, drawnLetterSize(nominal = 20.dp, scaled = 23.dp, cap = 24.dp))

    @Test
    fun pastTheCapItStopsWhereItsInkWouldLeaveTheDrawing() =
        assertEquals(24.dp, drawnLetterSize(nominal = 20.dp, scaled = 40.dp, cap = 24.dp))

    @Test
    fun aDrawingTooSmallForTodaysLetterKeepsTodaysLetter() {
        // Today's 100 % letter already leaves it: never smaller than that, and no larger.
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 20.dp, cap = 16.dp))
        assertEquals(20.dp, drawnLetterSize(nominal = 20.dp, scaled = 30.dp, cap = 16.dp))
    }

    @Test
    fun theMonogramsCapIsAboveTodaysHalfTheDisc() =
        // Characterized on the ink (LargeTextComponentsTest's notes): today's letter, half the disc,
        // already fits every disc, so the cap only ever stops a letter that has grown.
        assertTrue(MONOGRAM_LETTER_CAP > 0.5f, "the cap is $MONOGRAM_LETTER_CAP of the disc")
}
