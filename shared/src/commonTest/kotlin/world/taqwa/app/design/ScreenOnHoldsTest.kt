package world.taqwa.app.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [ScreenOnHolds], the count behind [KeepScreenOn]: holds that overlap, in whichever order they
 * end, leave the flag set until the last has gone and then put back what the first one found. A
 * hold alone does what it always did. The flag itself is the platform's (an activity window's
 * FLAG_KEEP_SCREEN_ON, the app's idleTimerDisabled), so here it is a plain variable, read and written as the actuals
 * read and write theirs.
 */
class ScreenOnHoldsTest {

    private val holds = ScreenOnHolds()
    private var flag = false
    private val putBack = mutableListOf<Boolean>()

    /** One [KeepScreenOn] on screen: its effect begins the hold, and its dispose ends it. */
    private inner class Hold {
        init {
            holds.take(flag)
            flag = true
        }

        fun end() {
            holds.give()?.let {
                flag = it
                putBack += it
            }
        }
    }

    @Test
    fun `a hold alone sets the flag and puts back the false it found`() {
        val hold = Hold()
        assertTrue(flag)
        hold.end()
        assertFalse(flag)
    }

    /** The host set the flag for its own reasons (a video surface, a debug toggle): it stays set. */
    @Test
    fun `a hold alone puts back the true it found`() {
        flag = true
        Hold().end()
        assertTrue(flag)
    }

    /**
     * The case the count is for: the reader's hold, then the tasbeeh's, and the reader's ends
     * first. The tasbeeh's hold found the flag the reader's had set; when each hold put back what
     * it found, the reader's let go under the tasbeeh, and the tasbeeh's then set the flag for
     * good, on every screen.
     */
    @Test
    fun `two holds ending in the order they began keep the flag until the last and put back what the first found`() {
        val first = Hold()
        val second = Hold()
        first.end()
        assertTrue(flag, "let go while a hold was left")
        second.end()
        assertFalse(flag)
        assertEquals(listOf(false), putBack)
    }

    @Test
    fun `two holds ending in the reverse of the order they began keep the flag until the last and put back what the first found`() {
        val first = Hold()
        val second = Hold()
        second.end()
        assertTrue(flag, "let go while a hold was left")
        first.end()
        assertFalse(flag)
        assertEquals(listOf(false), putBack)
    }

    @Test
    fun `overlapping holds over a flag the host had set put that back`() {
        flag = true
        val first = Hold()
        val second = Hold()
        first.end()
        second.end()
        assertTrue(flag)
    }

    @Test
    fun `holds coming and going while another is left never let go`() {
        val first = Hold()
        val second = Hold()
        first.end()
        val third = Hold()
        third.end()
        assertTrue(flag, "let go while a hold was left")
        assertEquals(emptyList(), putBack)
        second.end()
        assertFalse(flag)
        assertEquals(listOf(false), putBack)
    }

    @Test
    fun `a hold after the last one ended finds the flag afresh`() {
        Hold().end()
        flag = true
        Hold().end()
        assertTrue(flag)
        assertEquals(listOf(false, true), putBack)
    }

    @Test
    fun `an end with no hold left is ignored`() {
        assertNull(holds.give())
        holds.take(false)
        assertEquals(false, holds.give())
        assertNull(holds.give())
        holds.take(true)
        assertEquals(true, holds.give())
    }
}
