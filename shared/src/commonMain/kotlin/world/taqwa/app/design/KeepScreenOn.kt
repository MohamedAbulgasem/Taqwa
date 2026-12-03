package world.taqwa.app.design

import androidx.compose.runtime.Composable

/**
 * Holds the display awake for as long as the calling composition is on screen, and hands the
 * timer back on the way out. Called only where the screen is looked at for minutes without a
 * touch: the tasbeeh, counted in a pocket-free hand (the count blanking out mid-set is the
 * failure this prevents), the adhkar session, the Qibla screen while its compass is being
 * calibrated or has been given up on, and the Quran reader, in either view, while a recitation
 * plays on it and for a few seconds after it stops, letting go after 30 minutes without a touch
 * (KeepReaderAwake). No screen that does not call this is affected.
 *
 * Holds are counted ([ScreenOnHolds]), per activity window on Android and for the whole app on
 * iOS, so holds that overlap, in whichever order they end, keep the display held until the last
 * has gone and then put back what the first one found. A hold alone sets the flag and puts back
 * what it found, as it always has. On Android the flag is the window's, not the view's: a view's
 * flag could stick on for good after the app came back to the front (the Android actual says
 * how).
 */
@Composable
expect fun KeepScreenOn()
