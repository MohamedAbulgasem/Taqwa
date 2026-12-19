package world.taqwa.app.audio

import kotlin.concurrent.Volatile

/**
 * Who is holding the process-wide `AVAudioSession`.
 *
 * There is one session for the whole app: recitation's `AVPlayer`, the adhan audition and the
 * reciter clip all activate the same shared instance. So a short player that deactivates it when
 * its own clip ends silences whatever else is playing — a user auditioning a notification sound
 * while a surah plays had the surah cut dead. The short players ask here first and leave the
 * session alone while recitation holds it; recitation hands it back itself in `stop()`.
 *
 * A flag rather than a look at `RecitationPlayer.state`: `:audio` is below `:recitation` and must
 * not depend on it, and this is the whole of what the short players need to know.
 */
internal object IosAudioSession {

    @Volatile
    var recitationHoldsSession: Boolean = false

    /**
     * The clip playing now, as the way to stop it (WP39): one slot, which [ClipPlayer] fills while
     * a clip sounds and empties when it ends or is stopped. Main thread only, like the players.
     */
    var clipPlaying: (() -> Unit)? = null

    /**
     * Recitation is starting to sound. A Play from the lock screen or an AirPod goes straight to
     * its player, past the controller that paused the surah for a clip, so the clip playing, if
     * any, stops here and reports itself cut short: two voices never play at once.
     */
    fun recitationSounds() {
        clipPlaying?.invoke()
    }
}
