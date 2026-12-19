package world.taqwa.app.audio

import android.media.AudioManager
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The decision a playing clip makes when the phone changes the audio focus under it. */
class ClipFocusTest {

    @Test
    fun `losing the focus for good stops the clip`() {
        assertTrue(clipStopsOnFocusChange(AudioManager.AUDIOFOCUS_LOSS))
    }

    @Test
    fun `losing the focus for a while stops the clip`() {
        assertTrue(clipStopsOnFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT))
    }

    // The two cases below are guards: they pin the decision and passed against the stub.
    @Test
    fun `a notification asking us to duck does not stop a short clip`() {
        assertFalse(clipStopsOnFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK))
    }

    @Test
    fun `being given the focus stops nothing`() {
        assertFalse(clipStopsOnFocusChange(AudioManager.AUDIOFOCUS_GAIN))
    }
}
