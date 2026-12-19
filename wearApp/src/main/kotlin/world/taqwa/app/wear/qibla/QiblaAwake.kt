package world.taqwa.app.wear.qibla

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import world.taqwa.app.qibla.DialState

/**
 * Whether the Qibla page holds the watch's display awake (H1-2): only while it is [active] (the
 * page in front, the activity resumed) and its compass is being calibrated or has been given up
 * on, the phone's rule (`QiblaUiState.keepsScreenOn`, the owner's decision of 17 October 2026).
 *
 * Best effort comes only after 20 s of a low compass (`CompassAccuracyGate`), past a 15 s screen
 * timeout, so a watch left untouched near metal went to ambient before the bearing was offered. On
 * the Wear OS 6 emulator the page went on behind the ambient screen, so the bearing was seen only
 * by waking the watch within the minute; then the watch went back to its face, and the next look at
 * Qibla reset its gate and started the wait again. A compass that points is glanced at, and keeps
 * the watch's own timeout. A page that is left lets go at once: while it is not active its dial
 * keeps its last state, held or not.
 */
internal fun keepsScreenOn(state: DialState, active: Boolean): Boolean =
    active && (state is DialState.Low || state is DialState.BestEffort)

/**
 * Holds the display awake for as long as it is composed, and puts back what it found on the way
 * out: the phone's `KeepScreenOn` (shared's design package), for the watch's one holder, the Qibla
 * page. The flag is the activity window's, not the view's: a view's keepScreenOn can stick on after
 * the activity comes back to the front, and the display then never sleeps while the app is in
 * front (the phone's KDoc says how). One holder needs no count; the phone's `ScreenOnHolds` counts
 * holds that overlap, which a second holder here would need. A view with no activity behind it
 * holds nothing.
 */
@Composable
internal fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window ?: return@DisposableEffect onDispose {}
        val found = window.attributes.flags and FLAG_KEEP_SCREEN_ON != 0
        window.addFlags(FLAG_KEEP_SCREEN_ON)
        onDispose { if (!found) window.clearFlags(FLAG_KEEP_SCREEN_ON) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
