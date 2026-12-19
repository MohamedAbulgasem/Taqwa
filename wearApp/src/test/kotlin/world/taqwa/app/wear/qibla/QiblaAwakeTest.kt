package world.taqwa.app.wear.qibla

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import world.taqwa.app.qibla.CompassLowReason
import world.taqwa.app.qibla.DialState
import world.taqwa.app.qibla.Guidance
import world.taqwa.app.qibla.Turn

/**
 * When the Qibla page holds the watch's display awake (H1-2): a pure function of the dial's state
 * and whether the page is active, the phone's rule (`QiblaUiState.keepsScreenOn`, which
 * `QiblaViewModelTest` holds) with the page's own way of leaving. Best effort comes 20 s into a low
 * compass, past a 15 s screen timeout, so a watch left untouched near metal went to ambient before
 * the bearing came.
 */
class QiblaAwakeTest {

    @Test
    fun onlyACompassBeingCalibratedOrGivenUpOnHoldsTheScreenOn() {
        CompassLowReason.entries.forEach { reason ->
            assertTrue(keepsScreenOn(DialState.Low(reason), active = true), "low, $reason")
            assertTrue(keepsScreenOn(DialState.BestEffort(reason), active = true), "best effort, $reason")
        }
        // A compass that points is glanced at, and keeps the watch's own timeout.
        assertFalse(keepsScreenOn(DialState.Searching(340.0, Guidance(Turn.RIGHT, 45)), active = true), "searching")
        assertFalse(keepsScreenOn(DialState.Searching(Double.NaN, guidance = null), active = true), "before the first reading")
        assertFalse(keepsScreenOn(DialState.Aligned(23.0), active = true), "facing the qibla")
        assertFalse(keepsScreenOn(DialState.NoSensor, active = true), "no compass")
    }

    @Test
    fun aPageThatIsLeftLetsTheScreenSleepWhateverItsLastState() {
        // Away from the page (another page in front, or the activity paused) the compass is not
        // heard, and the dial keeps its last state until the page comes back and resets it.
        CompassLowReason.entries.forEach { reason ->
            assertFalse(keepsScreenOn(DialState.Low(reason), active = false), "low, $reason")
            assertFalse(keepsScreenOn(DialState.BestEffort(reason), active = false), "best effort, $reason")
        }
    }
}
