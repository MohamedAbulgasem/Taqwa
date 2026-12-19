package world.taqwa.app.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import world.taqwa.app.settings.appContext
import java.io.File

/**
 * `MediaPlayer` over a temp file. `setDataSource` takes a path, a `Uri` or a
 * `MediaDataSource` — the last is API 23+ and would be the tidy answer, but it needs a subclass
 * per call and the file is a hundred kilobytes that the cache directory reclaims on its own, so
 * the temp file wins on plainness.
 *
 * One file per player instance, overwritten each preview: two previews cannot overlap ([play]
 * stops the last one first), so there is never a second reader of it. A clip that cannot be
 * written or prepared ends at once — [onEnd] is called and the `MediaPlayer` released — rather
 * than leaving a caller waiting for an end that is never coming.
 *
 * A clip holds the audio focus (`AUDIOFOCUS_GAIN_TRANSIENT`, speech) while it plays, so music in
 * another app gives way to it, and lets go of it when the clip ends or is stopped. It also gives
 * way itself: another app's sound taking the focus (or the recitation's own player taking it),
 * or the headphones coming out (`ACTION_AUDIO_BECOMING_NOISY`), stops it, and so does the focus
 * being refused at the start (a call is on). Each of those is reported through `onInterrupted`,
 * never `onEnd`, so the recitation the clip paused is not given back into the room (WP39). The
 * two-argument `play` reports them through `onEnd`, as a clip that cannot play is, so no caller
 * of it waits for a silent clip.
 */
actual class ClipPlayer actual constructor() {

    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiver: BroadcastReceiver? = null
    private val main = Handler(Looper.getMainLooper())
    private val file: File by lazy { File(appContext.cacheDir, "recitation-preview.mp3") }

    private val audioManager: AudioManager? by lazy {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    actual fun play(bytes: ByteArray, onEnd: () -> Unit) = play(bytes, onEnd, onEnd)

    actual fun play(bytes: ByteArray, onInterrupted: () -> Unit, onEnd: () -> Unit) {
        stop()
        val path = runCatching {
            file.writeBytes(bytes)
            file.absolutePath
        }.getOrNull()
        // Built outside the `try` below so that a failure past it can release what it built: the
        // `MediaPlayer` holds a native player that nothing else will ever free.
        val started = if (path != null) runCatching { MediaPlayer() }.getOrNull() else null
        if (path == null || started == null) {
            // Nothing could be played, which is an end like any other to whoever is waiting.
            onEnd()
            return
        }
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        // The clip that is cut short is the one this callback was made for, not whichever one is
        // in the player when it fires.
        val interrupt = {
            if (player === started) {
                stop()
                onInterrupted()
            }
        }
        try {
            started.apply {
                setAudioAttributes(attributes)
                setDataSource(path)
                setOnCompletionListener {
                    if (player !== it) return@setOnCompletionListener
                    // The ClipPlayer's own stop(): inside `apply` a bare stop() is MediaPlayer's,
                    // which would leave the focus and the unplug receiver held.
                    this@ClipPlayer.stop()
                    onEnd()
                }
                prepare()
            }
        } catch (_: Exception) {
            // Nothing was asked of the phone yet, so no other app was paused for it.
            runCatching { started.release() }
            onEnd()
            return
        }
        // The focus is asked for once the clip is known to play, so a clip that cannot be prepared
        // never makes another app pause and resume for nothing.
        if (!takeFocus(attributes) { change -> if (clipStopsOnFocusChange(change)) interrupt() }) {
            // Refused: a call, say. Nothing sounds, and nothing paused for it is given back.
            runCatching { started.release() }
            onInterrupted()
            return
        }
        player = started
        listenForUnplug { interrupt() }
        try {
            started.start()
        } catch (_: Exception) {
            stop()
            onEnd()
        }
    }

    actual fun stop() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        letGoOfAudio()
    }

    /** Asks for the focus for as long as one clip plays; true when it was given. */
    private fun takeFocus(attributes: AudioAttributes, onChange: (Int) -> Unit): Boolean {
        val manager = audioManager ?: return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(onChange, main)
            .build()
        val granted = runCatching { manager.requestAudioFocus(request) }.getOrNull() ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted) focusRequest = request
        return granted
    }

    /** Headphones pulled out: Android broadcasts it so that a player can fall silent, not go loud. */
    private fun listenForUnplug(onUnplug: () -> Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onUnplug()
            }
        }
        val registered = runCatching {
            val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            // A protected system broadcast, so NOT_EXPORTED is correct, as for the widgets' unlock receiver.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                appContext.registerReceiver(receiver, filter)
            }
        }.isSuccess
        if (registered) noisyReceiver = receiver
    }

    /** Hands the focus back and stops listening for the unplug; safe to call when holding neither. */
    private fun letGoOfAudio() {
        focusRequest?.let { request -> runCatching { audioManager?.abandonAudioFocusRequest(request) } }
        focusRequest = null
        noisyReceiver?.let { receiver -> runCatching { appContext.unregisterReceiver(receiver) } }
        noisyReceiver = null
    }
}
