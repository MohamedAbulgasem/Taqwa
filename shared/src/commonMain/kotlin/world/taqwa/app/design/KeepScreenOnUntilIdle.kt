package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.TimeSource

/**
 * How long Tasbeeh and the Adhkar keep the display on with nothing touching them: 30 minutes, the
 * reader's limit (recitation spec §20.1, AWAKE_WITHOUT_TOUCH_MS in ReaderAwake.kt). A set counted
 * or read with the phone in the hand can go minutes without a touch, which is why they hold the
 * display at all; with no limit, a phone put down on either (on a table, in a bag) stayed lit until
 * it was picked up or its battery ran out.
 */
const val SCREEN_ON_WITHOUT_TOUCH_MS = 30 * 60_000L

/**
 * Whether a screen that holds the display until it is left untouched still holds it, and the
 * clock its 30 minutes ([SCREEN_ON_WITHOUT_TOUCH_MS]) are counted on: the reader's rule
 * (ReaderAwake), without the voice. Made by the screen as it comes on ([keepScreenOnUntilIdle]), so
 * it holds from the start, and gone with it, so leaving the screen lets go in that frame.
 *
 * The clock starts again at a touch on the screen or a count ([touched]), and when the app comes
 * back to the front with the screen on it ([inFront]). After 30 minutes with none of those the hold
 * lets go and the phone's own timeout applies, as on every other screen; the next touch or count
 * holds it again. Nothing is different in the first 30 minutes, and a reader who keeps counting
 * never sees the hold go.
 *
 * [now] is the time in milliseconds on a clock that only goes forwards. Tests pass their own.
 */
@Stable
class ScreenOnUntilIdle(private val now: () -> Long) {

    /** Whether the display is held right now: what [keepScreenOnUntilIdle] composes [KeepScreenOn] on. */
    var held: Boolean by mutableStateOf(true)
        private set

    private var since = now()

    /**
     * A touch on the screen, or a count: the clock starts again, and a display let go is held
     * again. A touch on a held display writes no state, so the flood of a finger's moves costs
     * nothing; the countdown finds the later start when it comes to its end.
     */
    fun touched() {
        since = now()
        if (!held) recheck()
    }

    /**
     * The app back in front with the screen on it: the clock starts again, so a phone unlocked
     * onto the counter holds the display for 30 more minutes, however long it was away.
     */
    fun inFront() {
        since = now()
        recheck()
    }

    /** How long until the hold lets go if nothing touches the screen before then. */
    fun left(): Long = SCREEN_ON_WITHOUT_TOUCH_MS - (now() - since)

    /** Asks the rule again: held while the last start is less than 30 minutes old. */
    fun recheck() {
        held = now() - since < SCREEN_ON_WITHOUT_TOUCH_MS
    }

    /**
     * Counts down to the hold's end ([left]) while the display is held, and once it has let go
     * waits for what holds it again: a touch, a count, the app back in front. Run for as long as
     * the screen is on ([HoldUntilIdle]). The end is asked again when it comes rather than
     * trusted, because a touch moves it back without telling the countdown.
     */
    internal suspend fun countDown() {
        while (true) {
            if (held) {
                delay(left())
                recheck()
            } else {
                snapshotFlow { held }.first { it }
            }
        }
    }

    /**
     * [inFront] each time the app comes to the front, the first time included: every entry into
     * [Lifecycle.State.STARTED]. On iOS STARTED is the app in front and RESUMED the app active
     * (ReturnsToFront.kt), so Control Center, Notification Center and a system alert, which leave
     * it in front, start nothing; on Android it is the phone unlocked onto the app, or the app
     * brought back from the home screen or the recent apps.
     */
    internal suspend fun followFront(lifecycle: Lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { inFront() }
    }
}

/**
 * Holds the display while the calling screen is on, until 30 minutes pass without a touch or a
 * count ([ScreenOnUntilIdle]), and gives back the holder, whose [ScreenOnUntilIdle.touched] the
 * screen is to call at each: [screenOnTouches] on its root, and a call with every count, which a
 * screen reader's double tap makes without a touch on the window. Called where KeepScreenOn was,
 * outside what the iOS UI tests compose, since KeepScreenOn cannot run there: TasbeehScreen around
 * TasbeehContent, and AdhkarRoute around AdhkarScreen. The clock is the monotonic one, which no
 * change to the phone's time can move.
 */
@Composable
fun keepScreenOnUntilIdle(): ScreenOnUntilIdle {
    val awake = remember {
        val start = TimeSource.Monotonic.markNow()
        ScreenOnUntilIdle { start.elapsedNow().inWholeMilliseconds }
    }
    HoldUntilIdle(awake) { KeepScreenOn() }
    return awake
}

/**
 * The hold as a screen composes it: [hold] while [awake] says so, which in the app is
 * KeepScreenOn and under test a stand-in. Two effects, each run once for as long as the screen is
 * on: the countdown ([ScreenOnUntilIdle.countDown]), and the restart each time the app comes to the
 * front ([ScreenOnUntilIdle.followFront]), in an effect of its own, since repeatOnLifecycle runs its
 * block at once when the app is already in front. Its own restartable scope, so the hold going or
 * coming back recomposes this alone, never the screen.
 */
@Composable
internal fun HoldUntilIdle(awake: ScreenOnUntilIdle, hold: @Composable () -> Unit) {
    LaunchedEffect(awake) { awake.countDown() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(awake, lifecycleOwner) { awake.followFront(lifecycleOwner.lifecycle) }
    if (awake.held) hold()
}

/**
 * Calls [onTouch] at every touch on what this modifies, for the display's 30 minutes
 * ([ScreenOnUntilIdle.touched]): on a screen's root, every touch on the screen. The reader's rule
 * (readerTouches in ReaderAwake.kt): read on the way down ([PointerEventPass.Initial]), before
 * anything underneath has seen it, and never consumed, so every tap, swipe and long press behaves
 * exactly as it did, and nothing is added to the semantics, so TalkBack and VoiceOver read and act
 * as they did. A finger, pen or mouse button down, moving or lifting counts, and a mouse wheel; a
 * pointer only hovering does not. A sheet is a window of its own on Android and a layer of its own
 * on iOS, so touches inside one do not pass through here; the touch that opened it did.
 *
 * A screen reader's gestures are not touches on the window: TalkBack's explore by touch arrives as
 * hover, and its double tap and swipes, like every VoiceOver gesture, act on the semantics. So a
 * screen that counts also calls [onTouch] with each count; its other gestures reset the phone's
 * own timeout once the 30 minutes are over.
 */
fun Modifier.screenOnTouches(onTouch: () -> Unit): Modifier = pointerInput(onTouch) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Scroll || event.changes.any { it.pressed || it.previousPressed }) {
                onTouch()
            }
        }
    }
}
