package world.taqwa.app.feature.recitation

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
import world.taqwa.app.design.KeepScreenOn
import kotlin.time.TimeSource

/**
 * How long the reader keeps the display awake with nothing touching it while the voice goes: 30
 * minutes (spec §20.1). The recitation plays on surah after surah to An-Nas, so without a limit a
 * phone left on a table or in a pocket would stay lit for hours.
 */
const val AWAKE_WITHOUT_TOUCH_MS = 30 * 60_000L

/**
 * How long the reader goes on holding the display once the voice stops: 5 seconds (spec §20.1).
 * Both players report the move from one surah into the next as the voice stopping, for the
 * breath between them ([SURAH_BREATH_MS]) and then the next surah's load, which on the iPhone
 * first splits that whole surah into a file per ayah, a visible pause for Al-Baqarah. Five
 * seconds covers both, so the move into the next surah does not let the display go, and a pause
 * lets it go 5 seconds later. A next surah that has to be fetched first, or a load that takes
 * longer still, lets go until the voice plays again, which holds it again inside the 30 minutes.
 */
const val AWAKE_AFTER_VOICE_MS = 5_000L

/**
 * The rule (spec §20.1): the reader holds the display while the voice is going ([live], the
 * player bar playing) or stopped less than [AWAKE_AFTER_VOICE_MS] ago ([sinceVoiceMs], null when
 * it has not gone at all), until [sinceTouchMs] reaches 30 minutes, which the grace never
 * stretches. [sinceTouchMs] counts from the last touch on the reader, the reader coming on screen
 * or the app coming to the front, whichever came last ([ReaderAwake]).
 */
fun holdsAwake(live: Boolean, sinceVoiceMs: Long?, sinceTouchMs: Long): Boolean =
    (live || (sinceVoiceMs != null && sinceVoiceMs < AWAKE_AFTER_VOICE_MS)) &&
        sinceTouchMs < AWAKE_WITHOUT_TOUCH_MS

/**
 * Whether the reader holds the display, and the clock its 30 minutes are counted on (spec §20.1).
 *
 * The clock starts again at a touch on the reader ([touched]), when the reader comes on screen
 * from a screen that is not a reader ([update]; one reader replacing another is not that), and
 * when the app comes back to the front with the reader on screen ([inFront]). The voice going
 * live is never a start: not after a pause, not into the next surah, and not when a headset, the
 * lock screen or the notification resumes it. A voice resumed that way, with the app in front
 * and the reader untouched for 30 minutes, holds the display only from the next touch; until
 * then the phone's own timeout applies, as it always has.
 *
 * The voice moving on to the next surah replaces the translation reader with a new one, so this
 * is held by the app, above the reading screens (App.kt), as the reading sheet is, and the 30
 * minutes go on counting across it. Touches are read on the app's main window ([readerTouches]),
 * so the player bar, drawn over the reader from outside it, is touched as part of it. The
 * reader's sheets (its reading settings, the downloads, the reciter picker) are windows of their
 * own, so touches inside them are not counted; the touch that opened each was, and the time spent
 * in one is the phone's own timer's, which the touches there reset.
 *
 * [now] is the time in milliseconds on a clock that only goes forwards. Tests pass their own.
 */
@Stable
class ReaderAwake(private val now: () -> Long) {

    /**
     * Whether the display is held right now, with the screen as this holder last heard of it:
     * what [KeepReaderAwake] composes [KeepScreenOn] on, the reader on screen ([holdsDisplay]).
     */
    var held: Boolean by mutableStateOf(false)
        private set

    private var reading = false
    private var live = false
    private var since = now()

    /**
     * When the voice stopped, while it is stopped. Null while it goes, and until it has first
     * gone, so a reader opened with nothing playing holds nothing.
     */
    private var voiceEnded: Long? = null

    /**
     * What is on screen and what the voice is doing, told each time either changes. [reading] is a
     * reader on screen, in either view, on any surah; [live] is the player bar playing, which is
     * what the reader's own [QuranRecitation.live] is.
     */
    fun update(reading: Boolean, live: Boolean) {
        if (reading && !this.reading) since = now()
        if (live) voiceEnded = null else if (this.live) voiceEnded = now()
        this.reading = reading
        this.live = live
        recheck()
    }

    /** A touch on the reader: the clock starts again, and a display let go is held again. */
    fun touched() {
        if (!reading) return
        since = now()
        if (!held) recheck()
    }

    /**
     * The app back in front with the reader on screen: the clock starts again, so a phone
     * unlocked onto the reader holds the display for 30 more minutes, however long it was away.
     */
    fun inFront() {
        if (!reading) return
        since = now()
        recheck()
    }

    /**
     * How long until the hold lets go if nothing touches the reader before then: the end of the
     * 30 minutes, or, with the voice stopped, the end of its grace if that comes first.
     */
    fun left(): Long {
        val untouched = AWAKE_WITHOUT_TOUCH_MS - (now() - since)
        if (live) return untouched
        val grace = voiceEnded?.let { AWAKE_AFTER_VOICE_MS - (now() - it) } ?: 0L
        return minOf(untouched, grace)
    }

    /**
     * Asks the rule again: at the end of a countdown, the hold lets go unless the 30 minutes were
     * started again since, and with the voice stopped once its grace is over.
     */
    fun recheck() {
        val at = now()
        held = reading && holdsAwake(live, voiceEnded?.let { at - it }, at - since)
    }

    /**
     * Whether the display is held, with [reading] as the composition has it: what
     * [KeepReaderAwake] composes [KeepScreenOn] on. The screen is asked here as well as in the
     * holder, so the hold goes in the very frame the reader does: the holder hears of it only
     * when the effect runs, after that frame, and on Android a return to the front reaches the
     * holder before the composition has caught up with the screen. The voice is not asked here:
     * the grace after it is the holder's, and asking it here would let go at every surah's breath.
     */
    internal fun holdsDisplay(reading: Boolean): Boolean = reading && held

    /**
     * [KeepReaderAwake]'s countdown effect, run afresh each time the screen or the voice changes:
     * tells the holder, then counts down for as long as a reader is on screen, the grace after a
     * pause included, since nothing else lets the hold go once the grace is over.
     */
    internal suspend fun follow(reading: Boolean, live: Boolean) {
        update(reading, live)
        if (reading) countDown()
    }

    /**
     * [inFront] each time the app comes to the front, the first time included: every entry into
     * [Lifecycle.State.STARTED]. On iOS STARTED is the app in front and RESUMED the app active
     * (ReturnsToFront.kt), so Control Center, Notification Center and a system alert, which leave
     * it in front, start nothing; on Android it is the phone unlocked onto the app, or the app
     * brought back from the home screen or the recent apps. An effect of its own, never inside
     * [follow]'s: repeatOnLifecycle runs its block at once when the app is already in front, so
     * there it would start the 30 minutes again at every pause, play and breath between surahs.
     */
    internal suspend fun followFront(lifecycle: Lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { inFront() }
    }

    /**
     * Counts down to the hold's end ([left]) while the display is held, and once it has let go
     * waits for what holds it again: a touch, the app back in front. Run for as long as a reader
     * is on screen ([follow]). The end is asked again when it comes rather than trusted, because a
     * touch moves it back without telling the countdown.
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
}

/** A [ReaderAwake] on the monotonic clock, which no change to the phone's time can move. */
@Composable
fun rememberReaderAwake(): ReaderAwake = remember {
    val start = TimeSource.Monotonic.markNow()
    ReaderAwake { start.elapsedNow().inWholeMilliseconds }
}

/**
 * Holds the display while [awake] says so, and counts its 30 minutes down. Composed once, by the
 * app, above the reading screens ([ReaderAwake]): [reading] is true while a reader is on screen,
 * in either view, and [live] is the player bar playing, as the reader's [QuranRecitation] is
 * given it.
 *
 * Two effects: the countdown ([ReaderAwake.follow]), run afresh each time the screen or the voice
 * changes, and the restart each time the app comes to the front ([ReaderAwake.followFront]), run
 * once for as long as this is composed. The hold is composed on [ReaderAwake.holdsDisplay]: the
 * screen as this frame has it, so leaving the reader lets go in that frame, grace or not, and the
 * holder's own state, so the grace after the voice bridges the breath between surahs.
 */
@Composable
fun KeepReaderAwake(awake: ReaderAwake, reading: Boolean, live: Boolean) {
    LaunchedEffect(awake, reading, live) { awake.follow(reading, live) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(awake, lifecycleOwner) { awake.followFront(lifecycleOwner.lifecycle) }
    if (awake.holdsDisplay(reading)) KeepScreenOn()
}

/**
 * Tells [awake] of every touch on what this modifies: the app's whole main window (App.kt), so
 * the player bar, which is drawn over the reader from outside it, is touched as part of the
 * reader. The reader's sheets (its reading settings, the downloads, the reciter picker) are a
 * window of their own on Android and a layer of their own on iOS, so touches inside them never
 * pass through here; the touch on the reader, its header or the bar that opened each one does,
 * and the time spent in a sheet is the phone's own timer's, which the touches there reset.
 *
 * Read on the way down ([PointerEventPass.Initial]), before anything underneath has seen it, and
 * never consumed, so every scroll, tap and long press, the "Back to ayah" pill and the follow
 * grace ([FOLLOW_GRACE_MS]) behave exactly as they did; nothing is added to the semantics, so
 * TalkBack and VoiceOver read and act as they did. A finger down, moving or lifting counts, and a
 * mouse wheel; a pointer only hovering does not, because the page following the voice under a
 * resting mouse sends hover moves with no hand on the phone at all.
 *
 * A screen reader's gestures are not touches on the window: TalkBack's explore by touch arrives
 * as hover, and its double tap and swipes, like every VoiceOver gesture, act on the semantics.
 * For those users the 30 minutes run from the reader coming on screen, the app coming to the
 * front or a touch that does arrive, such as TalkBack's two-finger scroll; after that the phone's
 * own timeout applies, as it always has, and their gestures reset it.
 */
fun Modifier.readerTouches(awake: ReaderAwake): Modifier = pointerInput(awake) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Scroll || event.changes.any { it.pressed || it.previousPressed }) {
                awake.touched()
            }
        }
    }
}
