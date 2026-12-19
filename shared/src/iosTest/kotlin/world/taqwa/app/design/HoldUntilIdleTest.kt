package world.taqwa.app.design

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [HoldUntilIdle] composed, as Tasbeeh and the Adhkar compose it, in a composition of its own on
 * the test scheduler's clock: the hold is there from the first frame, goes after 30 minutes
 * without a touch, comes back with the next one, and goes in the very frame the screen does. The
 * hold is a stand-in that counts itself: KeepScreenOn reaches for the application, which the
 * simulator test process does not have. iOS only because the Android build of the Compose runtime
 * traces through android.os.Trace, which the Android host tests do not have; the rule and its
 * effects are KeepScreenOnUntilIdleTest's, in common code.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HoldUntilIdleTest {

    private val minute = 60_000L

    @BeforeTest
    fun mainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    /** The app's lifecycle as Compose Multiplatform has it on iOS: STARTED in front, RESUMED active. */
    private class Phone : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    /** A composition that makes no nodes: the hold is effects only. */
    private object Nodeless : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    /**
     * The screen composed with [HoldUntilIdle] under [phone]'s lifecycle. [holds] counts the
     * stand-in for KeepScreenOn while it is composed: the display held. A write the holder takes
     * outside the composition (a touch, the countdown's end, the app in front) is handed on by
     * hand, and a frame sent, as the app's own snapshot manager and display hand them on there.
     */
    private class Screen(private val test: TestScope, private val phone: Phone = Phone()) {
        val awake = ScreenOnUntilIdle { test.testScheduler.currentTime }
        var holds = 0
            private set

        private var shown by mutableStateOf(true)
        private val clock = BroadcastFrameClock()
        private val recomposer = Recomposer(test.backgroundScope.coroutineContext)
        private val composition = Composition(Nodeless, recomposer)

        init {
            test.backgroundScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
            test.runCurrent()
            composition.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides phone) {
                    if (shown) HoldUntilIdle(awake) { Hold() }
                }
            }
            settle()
        }

        @Composable
        private fun Hold() {
            DisposableEffect(Unit) {
                holds++
                onDispose { holds-- }
            }
        }

        fun touch() {
            awake.touched()
            settle()
        }

        /** Back to the Prayer screen. */
        fun leave() {
            shown = false
            settle()
        }

        fun goTo(state: Lifecycle.State) {
            phone.registry.currentState = state
            settle()
        }

        /** The clock moved on to [ms] after the test began, with everything due by then run. */
        fun at(ms: Long) {
            test.advanceTimeBy(ms - test.testScheduler.currentTime)
            settle()
        }

        fun close() {
            composition.dispose()
            recomposer.cancel()
            test.runCurrent()
        }

        private fun settle() {
            repeat(2) {
                test.runCurrent()
                Snapshot.sendApplyNotifications()
                test.runCurrent()
                clock.sendFrame(test.testScheduler.currentTime * 1_000_000)
                test.runCurrent()
            }
        }
    }

    @Test
    fun theHoldIsComposedFromTheFirstFrameAndGoesAfter30MinutesUntouched() = runTest {
        val screen = Screen(this)
        assertEquals(1, screen.holds)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS - 1)
        assertEquals(1, screen.holds)
        screen.at(SCREEN_ON_WITHOUT_TOUCH_MS)
        assertEquals(0, screen.holds)
        screen.close()
    }

    @Test
    fun aTouchAfterTheHoldWentBringsItBackForAFresh30Minutes() = runTest {
        val screen = Screen(this)
        screen.at(45 * minute)
        assertEquals(0, screen.holds)
        screen.touch()
        assertEquals(1, screen.holds)
        screen.at(45 * minute + SCREEN_ON_WITHOUT_TOUCH_MS - 1)
        assertEquals(1, screen.holds)
        screen.at(45 * minute + SCREEN_ON_WITHOUT_TOUCH_MS)
        assertEquals(0, screen.holds)
        screen.close()
    }

    /** Locked at 35 minutes, with the hold already gone, and unlocked onto the screen at 40. */
    @Test
    fun theAppBackInFrontBringsTheHoldBack() = runTest {
        val screen = Screen(this)
        screen.at(35 * minute)
        assertEquals(0, screen.holds)
        screen.goTo(Lifecycle.State.CREATED)
        screen.at(40 * minute)
        screen.goTo(Lifecycle.State.STARTED)
        assertEquals(1, screen.holds)
        screen.close()
    }

    @Test
    fun leavingTakesTheHoldInThatFrame() = runTest {
        val screen = Screen(this)
        screen.at(10 * minute)
        assertEquals(1, screen.holds)
        screen.leave()
        assertEquals(0, screen.holds)
        screen.close()
    }
}
