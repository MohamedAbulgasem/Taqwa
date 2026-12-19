package world.taqwa.app.audio

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
import platform.AVFAudio.setActive
import platform.Foundation.NSData
import platform.Foundation.create
import platform.darwin.NSObject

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
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class ClipPlayer actual constructor() {

    private var player: AVAudioPlayer? = null

    /** `AVAudioPlayer.delegate` is weak, like every Cocoa delegate: held here or the end of the
     * clip is never heard of. */
    private var delegate: NSObject? = null

    actual fun play(bytes: ByteArray, onEnd: () -> Unit) = play(bytes, onEnd, onEnd)

    /** Nothing here watches for the phone cutting a clip short: [onInterrupted] is never called. */
    actual fun play(
        bytes: ByteArray,
        @Suppress("UNUSED_PARAMETER") onInterrupted: () -> Unit,
        onEnd: () -> Unit,
    ) {
        if (bytes.isEmpty()) {
            // Nothing to play is an end like any other to whoever is waiting for one.
            stop()
            onEnd()
            return
        }
        // Not `stop()`: that hands the session back, and the next three lines claim it again.
        player?.stop()
        player = null
        delegate = null
        val data = bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
        }
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, null)
        session.setActive(true, null)
        // The initialiser answers nil for bytes that are not audio, and Kotlin/Native turns that
        // nil into a NullPointerException (measured on the simulator, `ClipPlayerTest`): it is the
        // end of a clip that never began.
        val started = try {
            AVAudioPlayer(data = data, error = null)
        } catch (_: NullPointerException) {
            null
        }
        if (started == null) {
            releaseSession()
            onEnd()
            return
        }
        val ended = object : NSObject(), AVAudioPlayerDelegateProtocol {
            override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) {
                // Only the clip still in the player: a stopped one has already been let go of.
                if (this@ClipPlayer.player !== player) return
                this@ClipPlayer.player = null
                delegate = null
                // Before `onEnd`, which may start the next clip and claim the session again.
                releaseSession()
                onEnd()
            }
        }
        delegate = ended
        started.setDelegate(ended)
        player = started
        started.prepareToPlay()
        if (!started.play()) {
            // The session refused it (an interruption, say): no delegate call is coming.
            player = null
            delegate = null
            releaseSession()
            onEnd()
        }
    }

    actual fun stop() {
        player?.stop()
        player = null
        delegate = null
        releaseSession()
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
