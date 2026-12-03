package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIApplication

/**
 * `idleTimerDisabled` is application-wide, so it must be put back on dispose — leaving it set
 * would keep every other screen awake too, and drain the battery of a reader who has long since
 * moved on from the counter.
 *
 * Put back, not cleared: being application-wide cuts both ways, and forcing it false on the way
 * out would cancel whatever else had asked for it while the counter happened to be open.
 *
 * Holds are counted for the whole app ([ScreenOnHolds]), as the flag is the application's: the
 * reader's hold and another screen's can overlap, and only the last to go puts back what the
 * first one found.
 */
@Composable
actual fun KeepScreenOn() {
    DisposableEffect(Unit) {
        holds.take(UIApplication.sharedApplication.idleTimerDisabled)
        UIApplication.sharedApplication.idleTimerDisabled = true
        onDispose { holds.give()?.let { UIApplication.sharedApplication.idleTimerDisabled = it } }
    }
}

/** The app's one count, for its one flag; used only by the effect above, on the main thread. */
private val holds = ScreenOnHolds()
