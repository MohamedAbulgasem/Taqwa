package world.taqwa.app.feature.recitation

import androidx.compose.ui.unit.dp
import world.taqwa.app.recitation.Reciter
import kotlin.test.Test
import kotlin.math.roundToInt
import kotlin.test.assertEquals

/**
 * The room the reading screens keep under the player bar once its text can grow (accessibility
 * round 2, spec §3): the bar's design height at the default text size whatever was measured, and
 * above it the bar's measured height where the bar has grown: where it is taller, in whole pixels,
 * than its rows drawn at their design heights, each rounded on its own.
 */
class BarClearanceTest {

    private val reciter = Reciter(
        id = "ar.alafasy",
        nameEn = "Mishary Rashid Alafasy",
        nameAr = "مشاري راشد العفاسي",
        style = "murattal",
        kbps = 64,
        gapMs = 300,
        hue = "amber",
        release = "audio-ar.alafasy-v1",
        totalBytes = 1L,
    )

    private val bar = BarState(reciter, surah = 2, ayah = 255, ayahCount = 286, fraction = 0.1f, playing = true, buffering = false)
    private val waiting = bar.copy(incoming = IncomingDownload(surah = 3, reciter = reciter, fraction = 0.38f))

    @Test
    fun noBarKeepsNoRoomWhateverWasMeasured() {
        assertEquals(0.dp, barClearance(null, 120.dp, 2f, 1f))
        assertEquals(0.dp, barClearance(null, 120.dp, 1f, 1f))
    }

    @Test
    fun atTheDefaultSizeTheRoomIsTheDesignHeightWhateverWasMeasured() {
        // At density 2.75 the rows round one by one to 3 + 72 + 154 = 229 px, 83.27 dp, where 83 dp
        // rounds to 228: the measurement would move the reader's clearance by a pixel.
        assertEquals(83.dp, barClearance(bar, 83.27.dp, 1f, 2.75f))
        assertEquals(83.dp, barClearance(bar, 131.dp, 1f, 1f))
        assertEquals(83.dp, barClearance(bar, 80.dp, 1f, 1f))
        // Before the bar's first measurement.
        assertEquals(83.dp, barClearance(bar, 0.dp, 1f, 1f))
        assertEquals(109.dp, barClearance(waiting, 109.4.dp, 1f, 1f))
        assertEquals(109.dp, barClearance(waiting, 0.dp, 1f, 1f))
    }

    @Test
    fun belowTheDefaultSizeTooTheRoomIsTheDesignHeight() {
        assertEquals(83.dp, barClearance(bar, 90.dp, 0.85f, 1f))
    }

    @Test
    fun aboveTheDefaultSizeTheRoomIsTheLargerOfTheTwo() {
        assertEquals(131.dp, barClearance(bar, 131.dp, 1.3f, 1f))
        assertEquals(83.dp, barClearance(bar, 80.dp, 1.3f, 1f))
        assertEquals(83.dp, barClearance(bar, 0.dp, 1.3f, 1f))
        assertEquals(157.dp, barClearance(waiting, 157.dp, 2f, 1f))
        assertEquals(109.dp, barClearance(waiting, 100.dp, 2f, 1f))
    }

    @Test
    fun aboveTheDefaultSizeABarThatOnlyRoundedUpKeepsTheDesignHeight() {
        // At density 2.75 the rows round one by one to 3 + 72 + 154 = 229 px (83.27 dp) where 83 dp is
        // 228.25: the bar has not grown, so from 101 % to its first cut the screens keep 83 dp as at 100 %.
        assertEquals(83.dp, barClearance(bar, (229f / 2.75f).dp, 1.15f, 2.75f))
        // With the strip at 2.625 (420 dpi): 3 + 66 + 3 + 68 + 147 = 287 px (109.33 dp) against 286.125.
        assertEquals(109.dp, barClearance(waiting, (287f / 2.625f).dp, 1.15f, 2.625f))
        // And at the other densities where the rows' rounding adds up past the design height's.
        for (density in listOf(1.5f, 1.75f, 2.5f, 2.8125f, 3.75f)) {
            for (state in listOf(bar, waiting)) {
                val rows = playerBarRows(state).sumOf { (it.value * density).roundToInt() }
                assertEquals(playerBarHeight(state), barClearance(state, (rows / density).dp, 1.3f, density), "at density $density")
            }
        }
    }

    @Test
    fun aboveTheDefaultSizeABarAPixelTallerThanItsRowsHasGrown() {
        val grown = (230f / 2.75f).dp
        assertEquals(grown, barClearance(bar, grown, 1.15f, 2.75f))
        val grownWithStrip = (288f / 2.625f).dp
        assertEquals(grownWithStrip, barClearance(waiting, grownWithStrip, 1.15f, 2.625f))
    }

    @Test
    fun theBarsRowsAddUpToItsDesignHeight() {
        assertEquals(listOf(1.dp, 26.dp, 56.dp), playerBarRows(bar))
        assertEquals(listOf(1.dp, 25.dp, 1.dp, 26.dp, 56.dp), playerBarRows(waiting))
        for (state in listOf(bar, waiting)) {
            assertEquals(playerBarHeight(state), playerBarRows(state).fold(0.dp) { sum, row -> sum + row })
        }
    }

    @Test
    fun theScreensSpaceFollowsTheClearanceWhileTheBarIsShown() {
        assertEquals(131.dp, playerBarSpace(bar, onQuranTab = true, measured = 131.dp, fontScale = 1.3f, density = 2.75f))
        assertEquals(83.dp, playerBarSpace(bar, onQuranTab = true, measured = 131.dp, fontScale = 1f))
        assertEquals(0.dp, playerBarSpace(bar, onQuranTab = false, measured = 131.dp, fontScale = 1.3f))
        assertEquals(0.dp, playerBarSpace(null, onQuranTab = true, measured = 131.dp, fontScale = 1.3f))
    }
}
