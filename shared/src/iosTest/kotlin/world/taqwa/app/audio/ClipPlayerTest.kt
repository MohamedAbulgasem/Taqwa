package world.taqwa.app.audio

import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonNewDeviceAvailable
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The end of a clip that cannot be played. `ClipPort`'s callers (the picker's audition, the
 * adhkar's first-run clips) mark themselves as playing and wait for [ClipPlayer.play]'s `onEnd`;
 * a player that swallowed a failure and never called it left them waiting in silence.
 */
class ClipPlayerTest {

    @Test
    fun `a clip whose bytes are not audio ends at once`() {
        var ended = 0

        ClipPlayer().play(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)) { ended++ }

        assertEquals(1, ended)
    }

    @Test
    fun `an empty clip ends at once`() {
        var ended = 0

        ClipPlayer().play(ByteArray(0)) { ended++ }

        assertEquals(1, ended)
    }

    // ── WP39: the phone cutting a clip short ────────────────────────────────────────────────
    //
    // A call or Siri beginning, or the headphones coming out, must stop a clip and say so through
    // onInterrupted alone: its end would give back the recitation the clip paused. The clips
    // below play through a stand-in sound, because nothing sounds in the simulator's test process
    // (`AVAudioPlayer.play()` answers false there). The system's notifications are posted by hand
    // on the main thread, where the player's observers run at once.

    @Test
    fun `an interruption beginning stops a clip and reports it cut short`() {
        val sound = SoundingClip()
        var interrupted = 0
        var ended = 0
        ClipPlayer(load = { sound }).play(CLIP, onInterrupted = { interrupted++ }, onEnd = { ended++ })

        post(AVAudioSessionInterruptionNotification, AVAudioSessionInterruptionTypeKey, AVAudioSessionInterruptionTypeBegan)

        assertEquals(1, interrupted)
        assertEquals(0, ended)
        assertEquals(1, sound.stops)
    }

    @Test
    fun `headphones pulled out stop a clip and report it cut short`() {
        val sound = SoundingClip()
        var interrupted = 0
        var ended = 0
        ClipPlayer(load = { sound }).play(CLIP, onInterrupted = { interrupted++ }, onEnd = { ended++ })

        post(
            AVAudioSessionRouteChangeNotification,
            AVAudioSessionRouteChangeReasonKey,
            AVAudioSessionRouteChangeReasonOldDeviceUnavailable,
        )

        assertEquals(1, interrupted)
        assertEquals(0, ended)
        assertEquals(1, sound.stops)
    }

    @Test
    fun `a clip that has played out hears no interruption`() {
        val sound = SoundingClip()
        var interrupted = 0
        var ended = 0
        ClipPlayer(load = { sound }).play(CLIP, onInterrupted = { interrupted++ }, onEnd = { ended++ })
        sound.playOut()

        post(AVAudioSessionInterruptionNotification, AVAudioSessionInterruptionTypeKey, AVAudioSessionInterruptionTypeBegan)
        post(
            AVAudioSessionRouteChangeNotification,
            AVAudioSessionRouteChangeReasonKey,
            AVAudioSessionRouteChangeReasonOldDeviceUnavailable,
        )

        assertEquals(0, interrupted)
        assertEquals(1, ended)
    }

    @Test
    fun `a clip the app stopped hears no interruption`() {
        val sound = SoundingClip()
        var interrupted = 0
        var ended = 0
        val player = ClipPlayer(load = { sound })
        player.play(CLIP, onInterrupted = { interrupted++ }, onEnd = { ended++ })
        player.stop()

        post(AVAudioSessionInterruptionNotification, AVAudioSessionInterruptionTypeKey, AVAudioSessionInterruptionTypeBegan)

        assertEquals(0, interrupted)
        assertEquals(0, ended)
    }

    @Test
    fun `headphones plugged in leave a clip playing`() {
        val sound = SoundingClip()
        var interrupted = 0
        var ended = 0
        val player = ClipPlayer(load = { sound })
        player.play(CLIP, onInterrupted = { interrupted++ }, onEnd = { ended++ })

        post(
            AVAudioSessionRouteChangeNotification,
            AVAudioSessionRouteChangeReasonKey,
            AVAudioSessionRouteChangeReasonNewDeviceAvailable,
        )

        assertEquals(0, interrupted)
        assertEquals(0, ended)
        assertEquals(0, sound.stops)
        player.stop()
    }

    /** A clip that sounds until it is stopped or [playOut] plays it to its end. */
    private class SoundingClip : ClipSound {
        var stops = 0
        private var finish: (() -> Unit)? = null

        override fun start(onFinish: () -> Unit): Boolean {
            finish = onFinish
            return true
        }

        override fun stop() {
            stops++
        }

        fun playOut() {
            finish?.invoke()
        }
    }

    private fun post(name: String?, key: String?, value: ULong) {
        NSNotificationCenter.defaultCenter.postNotificationName(
            name ?: error("no notification name"),
            `object` = AVAudioSession.sharedInstance(),
            userInfo = mapOf(key to NSNumber(unsignedLong = value)),
        )
    }

    private companion object {
        /** Any bytes: the stand-in sound does not read them. */
        val CLIP = byteArrayOf(1)
    }
}
