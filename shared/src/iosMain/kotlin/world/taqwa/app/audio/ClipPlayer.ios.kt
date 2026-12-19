package world.taqwa.app.audio

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.create
import platform.darwin.NSObject
import platform.darwin.NSObjectProtocol

/**
 * `AVAudioPlayer` straight from the bytes — no temp file, since the initialiser takes `NSData`.
 *
 * The session is claimed as `.playback`, like the adhan audition, so a preview is heard on a phone
 * whose ring switch is set to silent. It is handed back at the end of the clip — but **only when
 * recitation is not on it**: the session is process-wide state, recitation may be playing through
 * `RecitationPlayer`'s own `AVPlayer`, and deactivating at the end of a fifteen-second clip would
 * silence the surah. Whoever is still playing keeps it. When nobody is, holding an active
 * `.playback` session with nothing playing keeps other apps' audio ducked for no reason.
 *
 * A clip that cannot be played — empty, not audio, or refused by the session — ends at once:
 * `onEnd` is called, so a caller waiting for the end is not left waiting in silence.
 *
 * While a clip plays, the phone taking the sound from it stops it (WP39): an interruption beginning
 * (a call, Siri, an alarm) or the headphones coming out. `AVAudioPlayer`, unlike recitation's
 * `AVPlayer`, does not pause itself for either, so a clip went on through the loudspeaker after an
 * unplug. The recitation starting to sound stops it too ([IosAudioSession.recitationSounds]), so
 * two voices never play at once. Each of those is reported through `onInterrupted`, never `onEnd`,
 * so the recitation the clip paused is not given back; the two-argument `play` reports them
 * through `onEnd`.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class ClipPlayer internal constructor(
    /**
     * The sound for a clip's bytes, or null when they are not audio: `AVAudioPlayer` in the app,
     * and a stand-in in the tests, because the simulator's test process cannot sound anything
     * (`AVAudioPlayer.play()` answers false there, measured for WP39).
     */
    private val load: (NSData) -> ClipSound?,
) {

    actual constructor() : this(::audioPlayerSound)

    private var sound: ClipSound? = null

    /** The observers of the clip now playing, gone with it: see [watch]. */
    private val watchers = mutableListOf<NSObjectProtocol>()

    /** How the clip now playing is cut short, also in [IosAudioSession.clipPlaying]'s slot. */
    private var cutShort: (() -> Unit)? = null

    actual fun play(bytes: ByteArray, onEnd: () -> Unit) = play(bytes, onEnd, onEnd)

    actual fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit) {
        if (bytes.isEmpty()) {
            // Nothing to play is an end like any other to whoever is waiting for one.
            stop()
            onEnd()
            return
        }
        // Not `stop()`: that hands the session back, and the next three lines claim it again.
        unwatch()
        sound?.stop()
        sound = null
        val data = bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, null)
        session.setActive(true, null)
        val started = load(data)
        if (started == null) {
            releaseSession()
            onEnd()
            return
        }
        sound = started
        val sounding = started.start {
            // Only the clip still in the player: a stopped one has already been let go of.
            if (sound !== started) return@start
            unwatch()
            sound = null
            // Before `onEnd`, which may start the next clip and claim the session again.
            releaseSession()
            onEnd()
        }
        if (!sounding) {
            // The session refused it (an interruption, say): no end is coming.
            sound = null
            releaseSession()
            onEnd()
            return
        }
        watch(started, onInterrupted)
    }

    actual fun stop() {
        unwatch()
        sound?.stop()
        sound = null
        releaseSession()
    }

    /**
     * While [started] plays, an interruption beginning, the old route going away (headphones
     * pulled out, the reason recitation pauses for too) or the recitation starting to sound stops
     * it and calls [onInterrupted]. The notifications come on the main queue, where the clip is
     * played and stopped.
     */
    private fun watch(started: ClipSound, onInterrupted: () -> Unit) {
        val cut = {
            // Only the clip still playing: one stopped or played out has been let go of.
            if (sound === started) {
                stop()
                onInterrupted()
            }
        }
        cutShort = cut
        IosAudioSession.clipPlaying = cut
        val centre = NSNotificationCenter.defaultCenter
        watchers += centre.addObserverForName(
            name = AVAudioSessionInterruptionNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { notification: NSNotification? ->
            val type = (notification?.userInfo?.get(AVAudioSessionInterruptionTypeKey) as? NSNumber)
                ?.unsignedLongValue
            if (type == AVAudioSessionInterruptionTypeBegan) cut()
        }
        watchers += centre.addObserverForName(
            name = AVAudioSessionRouteChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { notification: NSNotification? ->
            val reason = (notification?.userInfo?.get(AVAudioSessionRouteChangeReasonKey) as? NSNumber)
                ?.unsignedLongValue
            if (reason == AVAudioSessionRouteChangeReasonOldDeviceUnavailable) cut()
        }
    }

    private fun unwatch() {
        val centre = NSNotificationCenter.defaultCenter
        watchers.forEach { centre.removeObserver(it) }
        watchers.clear()
        // Only its own: the slot may hold a clip that another player has started since.
        if (IosAudioSession.clipPlaying === cutShort) IosAudioSession.clipPlaying = null
        cutShort = null
    }

    /**
     * `NotifyOthersOnDeactivation` so whatever was ducked or stopped for the clip is told it may
     * resume; skipped entirely while recitation holds the session, for the reason above.
     */
    private fun releaseSession() {
        if (IosAudioSession.recitationHoldsSession) return
        AVAudioSession.sharedInstance().setActive(
            false,
            withOptions = AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation,
            error = null,
        )
    }
}

/** What [ClipPlayer] asks of the sound under a clip. */
internal interface ClipSound {

    /**
     * Starts the sound; false when it cannot start. [onFinish] is called once, on the main
     * thread, if it plays to its end, and never after [stop].
     */
    fun start(onFinish: () -> Unit): Boolean

    fun stop()
}

/**
 * The initialiser answers nil for bytes that are not audio, and Kotlin/Native turns that nil into
 * a NullPointerException (measured on the simulator, `ClipPlayerTest`): it is the end of a clip
 * that never began.
 */
@OptIn(ExperimentalForeignApi::class)
private fun audioPlayerSound(data: NSData): ClipSound? {
    val player = try {
        AVAudioPlayer(data = data, error = null)
    } catch (_: NullPointerException) {
        null
    } ?: return null
    return AudioPlayerSound(player)
}

@OptIn(ExperimentalForeignApi::class)
private class AudioPlayerSound(private val player: AVAudioPlayer) : ClipSound {

    /** `AVAudioPlayer.delegate` is weak, like every Cocoa delegate: held here or the end of the
     * clip is never heard of. */
    private var delegate: NSObject? = null

    override fun start(onFinish: () -> Unit): Boolean {
        val ended = object : NSObject(), AVAudioPlayerDelegateProtocol {
            override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
                // Not after a stop, which has let go of this delegate.
                if (this@AudioPlayerSound.delegate !== this) return
                this@AudioPlayerSound.delegate = null
                onFinish()
            }
        }
        delegate = ended
        player.setDelegate(ended)
        player.prepareToPlay()
        if (player.play()) return true
        delegate = null
        return false
    }

    override fun stop() {
        player.stop()
        delegate = null
    }
}
