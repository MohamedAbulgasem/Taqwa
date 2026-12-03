package world.taqwa.app.design

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Android's two contrast settings: the contrast level (`UiModeManager.getContrast`, API 34), of
 * which only High counts ([isHighContrastLevel]), and high-contrast text
 * (`AccessibilityManager.isHighContrastTextEnabled`, API 36). Both API levels were read from the
 * SDK's own android.jar files: `getContrast` is in android-34's and not android-32's,
 * `isHighContrastTextEnabled` in android-36's and not android-35's. Each is kept current by its
 * own listener on the main executor, removed when the theme leaves.
 */
@Composable
actual fun rememberPhoneHighContrast(): State<Boolean> {
    val context = LocalContext.current
    val on = remember(context) { mutableStateOf(readPhoneHighContrast(context)) }
    DisposableEffect(context) {
        val undo = mutableListOf<() -> Unit>()
        val update = { on.value = readPhoneHighContrast(context) }
        if (Build.VERSION.SDK_INT >= 34) undo += ContrastLevelApi34.listen(context, update)
        if (Build.VERSION.SDK_INT >= 36) undo += HighContrastTextApi36.listen(context, update)
        // Read again once the listeners are in place: a change between the first read and this
        // effect would otherwise go unseen until the next one.
        update()
        onDispose { undo.forEach { it() } }
    }
    return on
}

/**
 * Whether a contrast value from `UiModeManager.getContrast` (-1..1) is the High level. Settings
 * offers Standard 0, Medium 0.5 and High 1, and the system reads any value as the nearest of the
 * three (`UiModeManager.ContrastUtils.toContrastLevel`, a tie going to the lower), so High is
 * anything above 0.75. Medium keeps the theme's own palette: the owner's answer of 26 November.
 */
internal fun isHighContrastLevel(contrast: Float): Boolean = contrast > 0.75f

/**
 * The phone's two contrast settings read once, now: what [rememberPhoneHighContrast] keeps current
 * for the app, and what the home-screen widgets read at each redraw to choose their own palette
 * (`WidgetPalette`, spec §6), so the app and its widgets follow the one rule.
 */
fun readPhoneHighContrast(context: Context): Boolean {
    val level = Build.VERSION.SDK_INT >= 34 && isHighContrastLevel(ContrastLevelApi34.contrast(context))
    val text = Build.VERSION.SDK_INT >= 36 && HighContrastTextApi36.enabled(context)
    return level || text
}

@RequiresApi(34)
private object ContrastLevelApi34 {
    fun contrast(context: Context): Float =
        context.getSystemService(UiModeManager::class.java)?.contrast ?: 0f

    fun listen(context: Context, update: () -> Unit): () -> Unit {
        val manager = context.getSystemService(UiModeManager::class.java) ?: return {}
        val listener = UiModeManager.ContrastChangeListener { update() }
        manager.addContrastChangeListener(context.mainExecutor, listener)
        return { manager.removeContrastChangeListener(listener) }
    }
}

@RequiresApi(36)
private object HighContrastTextApi36 {
    fun enabled(context: Context): Boolean =
        context.getSystemService(AccessibilityManager::class.java)?.isHighContrastTextEnabled == true

    fun listen(context: Context, update: () -> Unit): () -> Unit {
        val manager = context.getSystemService(AccessibilityManager::class.java) ?: return {}
        val listener = AccessibilityManager.HighContrastTextStateChangeListener { update() }
        manager.addHighContrastTextStateChangeListener(context.mainExecutor, listener)
        return { manager.removeHighContrastTextStateChangeListener(listener) }
    }
}
