package world.taqwa.app.feature.onboarding

import androidx.compose.foundation.ScrollState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * When an onboarding page shows its scroll cue (accessibility round 3, item 8.2): at a larger text
 * size, while the copy has more below. The cue on the real page, its place, its words (none) and a
 * drag through it are the iOS OnboardingPageScrollTest.
 */
class OnboardingScrollCueTest {

    @Test
    fun `at a larger text size the cue shows while there is more below`() {
        assertTrue(showsScrollCue(fontScale = 1.3f, canScrollForward = true, maxValue = 400))
        assertTrue(showsScrollCue(fontScale = 3.1f, canScrollForward = true, maxValue = 400))
        assertFalse(showsScrollCue(fontScale = 1.3f, canScrollForward = false, maxValue = 400))
        assertFalse(showsScrollCue(fontScale = 2f, canScrollForward = false, maxValue = 0))
    }

    @Test
    fun `at the default text size and below there is none so the page stays as it was`() {
        for (fontScale in listOf(1f, 0.85f)) {
            assertFalse(showsScrollCue(fontScale = fontScale, canScrollForward = true, maxValue = 400), "at $fontScale")
        }
    }

    @Test
    fun `there is none before the scroll is first measured so a page that fits never flashes one`() {
        // A scroll state before its first measure: its end is not known yet, and it says it can go on.
        val fresh = ScrollState(initial = 0)
        assertTrue(fresh.canScrollForward)
        assertFalse(showsScrollCue(fontScale = 2f, canScrollForward = fresh.canScrollForward, maxValue = fresh.maxValue))
        assertFalse(showsScrollCue(fontScale = 2f, canScrollForward = true, maxValue = Int.MAX_VALUE))
    }
}
