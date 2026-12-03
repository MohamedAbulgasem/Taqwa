package world.taqwa.app.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/**
 * The flag is set on the activity's window, not on the view. A view's keepScreenOn can stick:
 * when the activity comes back to the front from the launcher, the recent apps or a
 * notification, Android's ActivityThread hands the window manager the view root's own window
 * attributes, which carry the view's flag, and the view root then records that flag as one the
 * app set on the window itself. Clearing the view's flag after that leaves the window's set, and
 * the display never sleeps while the app is in front until its process ends. A window flag the
 * app clears is cleared: clearFlags sends the window's own attributes, without the flag, and they
 * replace what the view root recorded.
 *
 * What was there before is put back rather than cleared: the host may have set the flag for its
 * own reasons — a video surface, a kiosk mode, a debug toggle — and leaving the counter is no
 * reason to turn that off. On a window nobody else asked to keep awake the previous value is
 * false anyway.
 *
 * Holds are counted per window ([ScreenOnHolds]): the reader's hold and another screen's can
 * overlap on the one flag, and only the last to go puts back what the first one found. A sheet's
 * own view leads back to the same activity, so it holds the same window. A view with no activity
 * behind it (a preview) holds nothing.
 */
@Composable
actual fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window ?: return@DisposableEffect onDispose {}
        val holds = holdsByWindow.getOrPut(window) { ScreenOnHolds() }
        holds.take(window.attributes.flags and FLAG_KEEP_SCREEN_ON != 0)
        window.addFlags(FLAG_KEEP_SCREEN_ON)
        onDispose {
            holds.give()?.let { found -> if (!found) window.clearFlags(FLAG_KEEP_SCREEN_ON) }
        }
    }
}

/**
 * The count for each window. Weak, so a window let go of with its activity is not kept; the
 * count holds nothing of its window, which would keep the entry for good. Read and written only
 * by the effect above, on the main thread.
 */
private val holdsByWindow = WeakHashMap<Window, ScreenOnHolds>()

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
