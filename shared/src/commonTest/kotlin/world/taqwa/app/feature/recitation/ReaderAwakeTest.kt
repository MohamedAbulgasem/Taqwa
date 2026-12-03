package world.taqwa.app.feature.recitation

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The reader keeping the display awake while the voice goes (spec §20.1): [holdsAwake], the rule
 * itself; [ReaderAwake], the clock its 30 minutes are counted on, here on a clock the test moves
 * by hand; and what [KeepReaderAwake] runs at the app's root (the countdown effect, the display
 * the composition decides, the restart each time the app comes to the front), on the test
 * scheduler's clock, so nothing waits.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderAwakeTest {

    private val second = 1_000L
    private val minute = 60_000L
    private var now = 0L

    private fun awake() = ReaderAwake { now }

    @BeforeTest
    fun mainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun resetMainDispatcher() = Dispatchers.resetMain()

    /**
     * [KeepReaderAwake] as Compose runs it at the app's root, on the test scheduler's clock. The
     * countdown effect ([ReaderAwake.follow]) is launched afresh, the run before it cancelled,
     * each time what is on screen or the voice changes, and only then. The display is what the
     * composition decides ([ReaderAwake.holdsDisplay]), with the screen as the composition has
     * it. A write the holder takes outside the effect (a touch, the app in front) is handed on by
     * hand here, as the app's own snapshot manager hands it on there.
     */
    private class Root(private val test: TestScope) {
        val awake = ReaderAwake { test.testScheduler.currentTime }
        private var reading = false
        private var live = false
        private var effect: Job? = null

        /** Whether [KeepScreenOn][world.taqwa.app.design.KeepScreenOn] is composed: the display held. */
        val display: Boolean get() = awake.holdsDisplay(reading)

        /** What is on screen and what the voice is doing, as the composition passes them on. */
        fun show(reading: Boolean = this.reading, live: Boolean = this.live) {
            if (effect != null && reading == this.reading && live == this.live) return
            this.reading = reading
            this.live = live
            effect?.cancel()
            effect = test.backgroundScope.launch { awake.follow(reading, live) }
            test.runCurrent()
        }

        fun touch() = handOn { awake.touched() }

        fun inFront() = handOn { awake.inFront() }

        /** The clock moved on to [ms] after the test began, with everything due by then run. */
        fun at(ms: Long) {
            test.advanceTimeBy(ms - test.testScheduler.currentTime)
            test.runCurrent()
        }

        private fun handOn(write: () -> Unit) {
            write()
            Snapshot.sendApplyNotifications()
            test.runCurrent()
        }
    }

    /** The app's lifecycle as Compose Multiplatform has it on iOS: STARTED in front, RESUMED active. */
    private class Phone : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    /**
     * [phone] moved to [state]. repeatOnLifecycle launches its block on the caller's dispatcher, so
     * the block runs first, and what it wrote is handed on after.
     */
    private fun TestScope.goTo(phone: Phone, state: Lifecycle.State) {
        phone.registry.currentState = state
        runCurrent()
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    // ── The rule ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the limit is 30 minutes`() {
        assertEquals(30 * minute, AWAKE_WITHOUT_TOUCH_MS)
    }

    @Test
    fun `the grace after the voice is 5 seconds and outlasts the breath between surahs`() {
        assertEquals(5 * second, AWAKE_AFTER_VOICE_MS)
        assertTrue(AWAKE_AFTER_VOICE_MS > SURAH_BREATH_MS)
    }

    @Test
    fun `nothing is held while the voice has not gone or stopped the grace ago`() {
        assertFalse(holdsAwake(live = false, sinceVoiceMs = null, sinceTouchMs = 0L))
        assertFalse(holdsAwake(live = false, sinceVoiceMs = AWAKE_AFTER_VOICE_MS, sinceTouchMs = 0L))
        assertFalse(holdsAwake(live = false, sinceVoiceMs = 10 * minute, sinceTouchMs = 10 * minute))
    }

    @Test
    fun `the voice stopped less than the grace ago still holds`() {
        assertTrue(holdsAwake(live = false, sinceVoiceMs = 0L, sinceTouchMs = 0L))
        assertTrue(holdsAwake(live = false, sinceVoiceMs = AWAKE_AFTER_VOICE_MS - 1, sinceTouchMs = 0L))
    }

    @Test
    fun `the voice going and a touch just now hold the display`() {
        assertTrue(holdsAwake(live = true, sinceVoiceMs = null, sinceTouchMs = 0L))
    }

    @Test
    fun `one millisecond under 30 minutes still holds`() {
        assertTrue(holdsAwake(live = true, sinceVoiceMs = null, sinceTouchMs = AWAKE_WITHOUT_TOUCH_MS - 1))
    }

    @Test
    fun `exactly 30 minutes without a touch lets go and the grace never stretches them`() {
        assertFalse(holdsAwake(live = true, sinceVoiceMs = null, sinceTouchMs = AWAKE_WITHOUT_TOUCH_MS))
        assertFalse(holdsAwake(live = false, sinceVoiceMs = 0L, sinceTouchMs = AWAKE_WITHOUT_TOUCH_MS))
    }

    // ── The holder ──────────────────────────────────────────────────────────────────────

    @Test
    fun `the reader on screen with the voice going holds until 30 minutes have passed`() {
        val awake = awake()
        awake.update(reading = true, live = true)
        assertTrue(awake.held)
        assertEquals(AWAKE_WITHOUT_TOUCH_MS, awake.left())

        now = AWAKE_WITHOUT_TOUCH_MS - 1
        awake.recheck()
        assertTrue(awake.held)

        now = AWAKE_WITHOUT_TOUCH_MS
        awake.recheck()
        assertFalse(awake.held)
    }

    @Test
    fun `a touch after the limit holds the display again`() {
        val awake = awake()
        awake.update(reading = true, live = true)
        now = AWAKE_WITHOUT_TOUCH_MS
        awake.recheck()
        assertFalse(awake.held)

        now = 45 * minute
        awake.touched()
        assertTrue(awake.held)
        assertEquals(AWAKE_WITHOUT_TOUCH_MS, awake.left())

        now = 45 * minute + AWAKE_WITHOUT_TOUCH_MS - 1
        awake.recheck()
        assertTrue(awake.held)

        now = 45 * minute + AWAKE_WITHOUT_TOUCH_MS
        awake.recheck()
        assertFalse(awake.held)
    }

    @Test
    fun `a touch before the limit moves its end back`() {
        val awake = awake()
        awake.update(reading = true, live = true)
        now = 29 * minute
        awake.touched()

        now = AWAKE_WITHOUT_TOUCH_MS
        awake.recheck()
        assertTrue(awake.held)
        assertEquals(29 * minute, awake.left())
    }

    /** The end is the earlier of the two: the grace after the voice, or the 30 minutes. */
    @Test
    fun `with the voice stopped the hold ends at the grace or the 30 minutes whichever comes first`() {
        val awake = awake()
        awake.update(reading = true, live = true)

        now = 10 * minute
        awake.update(reading = true, live = false)
        assertEquals(AWAKE_AFTER_VOICE_MS, awake.left())

        now = AWAKE_WITHOUT_TOUCH_MS - 2 * second
        awake.update(reading = true, live = true)
        awake.update(reading = true, live = false)
        assertEquals(2 * second, awake.left())
    }

    @Test
    fun `nothing is held off the reader however it is touched or brought to the front`() {
        val awake = awake()
        awake.update(reading = false, live = true)
        awake.touched()
        awake.inFront()
        assertFalse(awake.held)
    }

    @Test
    fun `leaving the reader lets go with the voice still going`() {
        val awake = awake()
        awake.update(reading = true, live = true)
        assertTrue(awake.held)

        awake.update(reading = false, live = true)
        assertFalse(awake.held)
    }

    /**
     * The composition asks the screen itself, so the hold goes in the very frame the reader does,
     * before the effect tells the holder; and it does not ask the voice, so the grace after the
     * voice reaches the display.
     */
    @Test
    fun `the display follows the grace and lets go in the very frame the reader goes`() {
        val awake = awake()
        awake.update(reading = true, live = true)
        assertTrue(awake.holdsDisplay(reading = true))
        assertFalse(awake.holdsDisplay(reading = false))

        now = 10 * minute
        awake.update(reading = true, live = false)
        assertTrue(awake.holdsDisplay(reading = true))
        assertFalse(awake.holdsDisplay(reading = false))
    }

    // ── The voice ───────────────────────────────────────────────────────────────────────

    /** Paused at 20 minutes and played again at 25 from a headset: the 30 minutes run from the start. */
    @Test
    fun `the voice going live again does not start the 30 minutes again`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(20 * minute)
        root.show(live = false)
        root.at(25 * minute)
        root.show(live = true)
        assertTrue(root.display)

        root.at(AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    /**
     * Al-Ikhlas plays out at 20 minutes and Al-Falaq follows after the one-second breath, which
     * both players report as the voice stopped: the display is held all through it, and the 30
     * minutes go on from the start.
     */
    @Test
    fun `the breath between surahs neither lets go nor starts the 30 minutes again`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(20 * minute)
        root.show(live = false)
        assertTrue(root.display, "let go as the surah ended")
        root.at(20 * minute + SURAH_BREATH_MS - 1)
        assertTrue(root.display, "let go in the breath")
        root.at(20 * minute + SURAH_BREATH_MS)
        root.show(live = true)
        assertTrue(root.display, "let go as the next surah began")

        root.at(AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    @Test
    fun `a pause lets go when the grace ends`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(10 * minute)
        root.show(live = false)
        root.at(10 * minute + AWAKE_AFTER_VOICE_MS - 1)
        assertTrue(root.display)
        root.at(10 * minute + AWAKE_AFTER_VOICE_MS)
        assertFalse(root.display)
    }

    @Test
    fun `a pause near the end of the 30 minutes lets go at the 30 minutes`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(AWAKE_WITHOUT_TOUCH_MS - 2 * second)
        root.show(live = false)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display, "the grace stretched the 30 minutes")
    }

    /**
     * The next surah was not on the phone and takes two minutes to fetch: the hold lapses after
     * the grace, comes back when the voice does, and still lets go 30 minutes after the start.
     */
    @Test
    fun `a fetch longer than the grace lets go and the next surah holds again`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(10 * minute)
        root.show(live = false)
        root.at(10 * minute + AWAKE_AFTER_VOICE_MS)
        assertFalse(root.display)

        root.at(12 * minute)
        root.show(live = true)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    @Test
    fun `leaving the reader in the grace lets go at once`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(10 * minute)
        root.show(live = false)
        assertTrue(root.display)
        root.at(10 * minute + second)
        root.show(reading = false)
        assertFalse(root.display)
        assertFalse(root.awake.held)
    }

    @Test
    fun `a reader opened with nothing playing holds nothing`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = false)
        assertFalse(root.display)

        root.at(second)
        root.touch()
        assertFalse(root.display)
    }

    @Test
    fun `a touch while paused holds nothing once the grace is over`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(10 * minute)
        root.show(live = false)
        // A touch inside the grace does not stretch it.
        root.at(10 * minute + second)
        root.touch()
        root.at(10 * minute + AWAKE_AFTER_VOICE_MS)
        assertFalse(root.display)

        root.touch()
        assertFalse(root.display)
        root.at(11 * minute)
        root.touch()
        assertFalse(root.display)
    }

    /**
     * The cost the rule accepts: paused at 20 minutes and resumed at 40 from a headset, with the
     * app in front and the reader untouched, the display is held only from the next touch.
     */
    @Test
    fun `a play after the 30 minutes holds nothing until a touch`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(20 * minute)
        root.show(live = false)
        root.at(40 * minute)
        root.show(live = true)
        assertFalse(root.display)

        root.at(41 * minute)
        root.touch()
        assertTrue(root.display)
        root.at(41 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(41 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    // ── The screen ──────────────────────────────────────────────────────────────────────

    /** Fifty minutes on the surah list with the voice going, then a surah opened. */
    @Test
    fun `the reader coming on screen starts the 30 minutes`() = runTest {
        val root = Root(this)
        root.show(reading = false, live = true)
        assertFalse(root.display)

        root.at(50 * minute)
        root.show(reading = true)
        assertTrue(root.display)
        root.at(50 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(50 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    /** Let go at 30 minutes, back to the surah list at 35, and a surah opened again at 36. */
    @Test
    fun `the reader coming back on screen holds again for a fresh 30 minutes`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)

        root.at(35 * minute)
        root.show(reading = false)
        root.at(36 * minute)
        root.show(reading = true)
        assertTrue(root.display)
        root.at(36 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(36 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    // ── Touches ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `the countdown lets go at 30 minutes and counts again from the touch that holds it again`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)

        root.at(45 * minute)
        root.touch()
        assertTrue(root.display)
        root.at(45 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(45 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    /** Touched at 20 minutes: the first end, at 30, finds the hold 10 minutes old and waits on. */
    @Test
    fun `a touch during the countdown moves its end back`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(20 * minute)
        root.touch()
        root.at(20 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(20 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    // ── The app back in front ───────────────────────────────────────────────────────────

    /**
     * Al-Kahf on the reader, the phone locked and pocketed with the voice going: the hold lets
     * go at 30 minutes while it is away. Unlocked at 40 onto the reader, it holds for a fresh 30,
     * and the countdown, which was waiting for something to hold it again, lets go at 70.
     */
    @Test
    fun `the app back in front on the reader starts the 30 minutes again`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)

        root.at(40 * minute)
        root.inFront()
        assertTrue(root.display)
        assertEquals(AWAKE_WITHOUT_TOUCH_MS, root.awake.left())
        root.at(40 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(40 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    /** Unlocked at 20 minutes, with 10 of the old 30 left: the end moves to 50. */
    @Test
    fun `the app back in front with 10 minutes left moves the end to a fresh 30`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)

        root.at(20 * minute)
        root.inFront()
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertTrue(root.display, "let go at the old end")
        root.at(20 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(20 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }

    @Test
    fun `the app back in front off the reader holds nothing`() = runTest {
        val root = Root(this)
        root.show(reading = false, live = true)

        root.at(40 * minute)
        root.inFront()
        assertFalse(root.display)
        assertFalse(root.awake.held)
    }

    /**
     * Paused at 10 minutes and the phone locked; unlocked onto the reader at 40, and played from
     * the headset at 45 with nothing touched: held, and counted from the unlock.
     */
    @Test
    fun `the app back in front with the voice paused holds from the next play`() = runTest {
        val root = Root(this)
        root.show(reading = true, live = true)
        root.at(10 * minute)
        root.show(live = false)

        root.at(40 * minute)
        root.inFront()
        assertFalse(root.display)

        root.at(45 * minute)
        root.show(live = true)
        assertTrue(root.display)
        assertEquals(25 * minute, root.awake.left())
        root.at(70 * minute - 1)
        assertTrue(root.display)
        root.at(70 * minute)
        assertFalse(root.display)
    }

    /**
     * The real wiring ([ReaderAwake.followFront]) on the lifecycle: Control Center pulled down
     * at 20 minutes (RESUMED to STARTED and back) leaves the app in front and starts nothing, so
     * the hold lets go at 30; locked at 35 (CREATED) and unlocked onto the reader at 40
     * (STARTED), the 30 minutes start again.
     */
    @Test
    fun `only a return from the background starts the 30 minutes again`() = runTest {
        val phone = Phone()
        goTo(phone, Lifecycle.State.RESUMED)
        val root = Root(this)
        backgroundScope.launch { root.awake.followFront(phone.lifecycle) }
        runCurrent()
        root.show(reading = true, live = true)

        root.at(20 * minute)
        goTo(phone, Lifecycle.State.STARTED)
        goTo(phone, Lifecycle.State.RESUMED)
        root.at(AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display, "Control Center started the 30 minutes again")

        root.at(35 * minute)
        goTo(phone, Lifecycle.State.CREATED)
        root.at(40 * minute)
        goTo(phone, Lifecycle.State.STARTED)
        assertTrue(root.display)
        root.at(40 * minute + AWAKE_WITHOUT_TOUCH_MS - 1)
        assertTrue(root.display)
        root.at(40 * minute + AWAKE_WITHOUT_TOUCH_MS)
        assertFalse(root.display)
    }
}
