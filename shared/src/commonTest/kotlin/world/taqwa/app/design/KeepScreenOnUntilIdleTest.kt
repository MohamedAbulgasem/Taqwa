package world.taqwa.app.design

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import world.taqwa.app.feature.recitation.AWAKE_WITHOUT_TOUCH_MS
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tasbeeh and the Adhkar holding the display until 30 minutes pass without a touch, the reader's
 * rule without the voice (recitation spec §20.1): [ScreenOnUntilIdle], the clock its 30 minutes are
 * counted on, here on a clock the test moves by hand; and what [HoldUntilIdle] runs while a screen
 * is on (the countdown, the restart each time the app comes to the front, the display held on the
 * holder's word), on the test scheduler's clock, so nothing waits. The composable itself, composed,
 * is HoldUntilIdleTest's, in iosTest: the Android build of the Compose runtime traces through
 * android.os.Trace, which the Android host tests do not have.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeepScreenOnUntilIdleTest {

    private val minute = 60_000L
    private var now = 0L

    private fun awake() = ScreenOnUntilIdle { now }

    @BeforeTest
    fun mainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    // ── The rule ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the limit is the reader's 30 minutes`() {
        assertEquals(30 * minute, SCREEN_ON_WITHOUT_TOUCH_MS)
        assertEquals(AWAKE_WITHOUT_TOUCH_MS, SCREEN_ON_WITHOUT_TOUCH_MS)
    }

    @Test
    fun `it holds from the start until 30 minutes have passed`() {
        val awake = awake()
        assertTrue(awake.held)
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS, awake.left())

        now = SCREEN_ON_WITHOUT_TOUCH_MS - 1
        awake.recheck()
        assertTrue(awake.held)

        now = SCREEN_ON_WITHOUT_TOUCH_MS
        awake.recheck()
        assertFalse(awake.held)
    }

    @Test
    fun `a touch at 29 minutes holds to 59`() {
        val awake = awake()
        now = 29 * minute
        awake.touched()

        now = 30 * minute
        awake.recheck()
        assertTrue(awake.held)
        assertEquals(29 * minute, awake.left())

        now = 59 * minute - 1
        awake.recheck()
        assertTrue(awake.held)
        now = 59 * minute
        awake.recheck()
        assertFalse(awake.held)
    }

    @Test
    fun `a touch after the limit holds the display again for a fresh 30 minutes`() {
        val awake = awake()
        now = SCREEN_ON_WITHOUT_TOUCH_MS
        awake.recheck()
        assertFalse(awake.held)

        now = 45 * minute
        awake.touched()
        assertTrue(awake.held)
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS, awake.left())
    }

    @Test
    fun `the app back in front starts the 30 minutes again`() {
        val awake = awake()
        now = 20 * minute
        awake.inFront()
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS, awake.left())

        now = 40 * minute
        awake.recheck()
        assertTrue(awake.held, "let go at the old end")
        now = 50 * minute
        awake.recheck()
        assertFalse(awake.held)
    }

    @Test
    fun `the app back in front after the limit holds the display again`() {
        val awake = awake()
        now = 50 * minute
        awake.recheck()
        assertFalse(awake.held)

        awake.inFront()
        assertTrue(awake.held)
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS, awake.left())
    }

    // ── On screen ───────────────────────────────────────────────────────────────────────

    /** The app's lifecycle as Compose Multiplatform has it on iOS: STARTED in front, RESUMED active. */
    private class Phone : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    /**
     * Tasbeeh or the Adhkar on screen, as [HoldUntilIdle] runs it, on the test scheduler's clock.
     * The two effects ([ScreenOnUntilIdle.countDown], [ScreenOnUntilIdle.followFront]) are
     * launched as the screen comes on and cancelled as it goes, as Compose launches and cancels
     * them; the display is held while the screen is on and the holder holds, which is what
     * HoldUntilIdle composes KeepScreenOn on. A write the holder takes outside the effects (a
     * touch, the app in front) is handed on by hand here, as the app's own snapshot manager hands
     * it on there.
     */
    private class Screen(private val test: TestScope, private val phone: Phone = Phone()) {
        val awake = ScreenOnUntilIdle { test.testScheduler.currentTime }
        private var on = true
        private val effects = listOf(
            test.backgroundScope.launch { awake.countDown() },
            test.backgroundScope.launch { awake.followFront(phone.lifecycle) },
        )

        init {
            test.runCurrent()
        }

        /** Whether KeepScreenOn is composed: the display held. */
        val display: Boolean get() = on && awake.held

        fun touch() = handOn { awake.touched() }

        /** Back to the Prayer screen: the screen and its two effects go. */
        fun leave() {
            on = false
            effects.forEach { it.cancel() }
            test.runCurrent()
        }

        /** The phone moved to [state]: CREATED is the app in the background, STARTED back in front. */
        fun goTo(state: Lifecycle.State) = handOn { phone.registry.currentState = state }

        /** The clock moved on to [ms] after the test began, with everything due by then run. */
        fun at(ms: Long) {
            test.advanceTimeBy(ms - test.testScheduler.currentTime)
            test.runCurrent()
        }

        /**
         * repeatOnLifecycle launches its block on the caller's dispatcher, so the block runs first,
         * and what it wrote is handed on after.
         */
        private fun handOn(write: () -> Unit) {
            write()
            test.runCurrent()
            Snapshot.sendApplyNotifications()
            test.runCurrent()
        }
    }

    @Test
    fun `the screen holds the display from the moment it comes on`() = runTest {
        val screen = Screen(this)
        assertTrue(screen.display)
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS, screen.awake.left())
    }

    @Test
    fun `30 minutes untouched on screen let go and a touch holds again`() = runTest {
        val screen = Screen(this)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS - 1)
        assertTrue(screen.display)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS)
        assertFalse(screen.display)

        screen.at(45 * minute)
        screen.touch()
        assertTrue(screen.display)
        screen.at(45 * minute + SCREEN_ON_WITHOUT_TOUCH_MS - 1)
        assertTrue(screen.display)
        screen.at(45 * minute + SCREEN_ON_WITHOUT_TOUCH_MS)
        assertFalse(screen.display)
    }

    /** Touched at 29 minutes: the first end, at 30, finds the hold a minute old and waits on to 59. */
    @Test
    fun `a touch at 29 minutes on screen holds to 59`() = runTest {
        val screen = Screen(this)
        screen.at(29 * minute)
        screen.touch()
        screen.at(30 * minute)
        assertTrue(screen.display, "let go at the old end")
        screen.at(59 * minute - 1)
        assertTrue(screen.display)
        screen.at(59 * minute)
        assertFalse(screen.display)
    }

    /**
     * Control Center pulled down at 20 minutes (RESUMED to STARTED and back) leaves the app in
     * front and starts nothing, so the hold lets go at 30; locked at 35 (CREATED) and unlocked onto
     * the screen at 40 (STARTED), the 30 minutes start again.
     */
    @Test
    fun `only a return from the background starts the 30 minutes again`() = runTest {
        val screen = Screen(this)
        screen.at(20 * minute)
        screen.goTo(Lifecycle.State.STARTED)
        screen.goTo(Lifecycle.State.RESUMED)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS)
        assertFalse(screen.display, "Control Center started the 30 minutes again")

        screen.at(35 * minute)
        screen.goTo(Lifecycle.State.CREATED)
        screen.at(40 * minute)
        screen.goTo(Lifecycle.State.STARTED)
        assertTrue(screen.display)
        screen.at(40 * minute + SCREEN_ON_WITHOUT_TOUCH_MS - 1)
        assertTrue(screen.display)
        screen.at(40 * minute + SCREEN_ON_WITHOUT_TOUCH_MS)
        assertFalse(screen.display)
    }

    /** Unlocked at 20 minutes, with 10 of the first 30 left: the end moves to 50. */
    @Test
    fun `a return to the front with 10 minutes left moves the end to a fresh 30`() = runTest {
        val screen = Screen(this)
        screen.at(15 * minute)
        screen.goTo(Lifecycle.State.CREATED)
        screen.at(20 * minute)
        screen.goTo(Lifecycle.State.STARTED)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS)
        assertTrue(screen.display, "let go at the old end")
        screen.at(50 * minute - 1)
        assertTrue(screen.display)
        screen.at(50 * minute)
        assertFalse(screen.display)
    }

    /**
     * Back to the Prayer screen at 10 minutes: the display goes at once, and the two effects go
     * with the screen, so the app coming back to the front afterwards starts no 30 minutes.
     */
    @Test
    fun `leaving lets go at once`() = runTest {
        val screen = Screen(this)
        screen.at(10 * minute)
        assertTrue(screen.display)

        screen.leave()
        assertFalse(screen.display)

        screen.at(15 * minute)
        screen.goTo(Lifecycle.State.CREATED)
        screen.goTo(Lifecycle.State.STARTED)
        assertEquals(SCREEN_ON_WITHOUT_TOUCH_MS - 15 * minute, screen.awake.left(), "the app in front reached a screen that was gone")
    }
}
