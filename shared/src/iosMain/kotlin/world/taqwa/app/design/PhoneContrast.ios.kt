package world.taqwa.app.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityDarkerSystemColorsEnabled
import platform.UIKit.UIAccessibilityDarkerSystemColorsStatusDidChangeNotification

/**
 * Settings › Accessibility › Display & Text Size › Increase Contrast, kept current by its status
 * notification, on the pattern of [rememberVoiceOverRunning].
 */
@Composable
actual fun rememberPhoneHighContrast(): State<Boolean> {
    val on = remember { mutableStateOf(UIAccessibilityDarkerSystemColorsEnabled()) }
    DisposableEffect(Unit) {
        val centre = NSNotificationCenter.defaultCenter
        val observer = centre.addObserverForName(
            name = UIAccessibilityDarkerSystemColorsStatusDidChangeNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _: NSNotification? -> on.value = UIAccessibilityDarkerSystemColorsEnabled() }
        // Read again once the observer is in place: a toggle between the first read and this
        // effect would otherwise go unseen until the next one.
        on.value = UIAccessibilityDarkerSystemColorsEnabled()
        onDispose { centre.removeObserver(observer) }
    }
    return on
}
