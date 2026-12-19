package world.taqwa.app.recitation

import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Which starts [RecitationService] answers by stopping, quietly, instead of handing them to Media3
 * (see its `onStartCommand`). Every action here is a `const`, inlined at compile time, so no
 * Android class is loaded.
 */
class QuietStopTest {

    @Test
    fun `a media button with nothing to play stops quietly`() {
        // A headset's or a car's Play after Android ended Taqwa: the service was started in the
        // foreground for it, and its player is the empty one onCreate built.
        assertTrue(quietStopFor(Intent.ACTION_MEDIA_BUTTON, itemCount = 0))
    }

    // The two cases below are guards: they pin what goes on to Media3, and passed against the stub.
    @Test
    fun `a media button with a surah loaded goes to Media3`() {
        // The notification's own Play and Pause, and a press while a surah is paused.
        assertFalse(quietStopFor(Intent.ACTION_MEDIA_BUTTON, itemCount = 13))
    }

    @Test
    fun `any other start goes to Media3`() {
        // A sticky restart, a bind's action and the notification's custom commands.
        assertFalse(quietStopFor(null, itemCount = 0))
        assertFalse(quietStopFor("androidx.media3.session.MediaSessionService", itemCount = 0))
        assertFalse(quietStopFor("androidx.media3.session.CUSTOM_NOTIFICATION_ACTION", itemCount = 0))
    }
}
