package world.taqwa.app.widget

import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Set from Swift at launch (`iOSApp.swift`), next to the widget-refresh hook.
 *
 * `WidgetCenter.getCurrentConfigurations` is Swift-only and asynchronous, so the hook takes a
 * completion rather than returning: Swift calls it back with every widget WidgetKit reports as
 * placed, each as its kind, a space and its family ("TaqwaHomeWidget systemMedium"), or with null
 * when WidgetKit failed. Which widget each kind is, is decided here rather than in Swift, so that
 * it can be tested; the family is for the support email's widget line (`WidgetState.ios.kt`). Null
 * until the app has launched — widget extensions never set it.
 */
var iosWidgetPlacementHook: ((completion: (widgets: List<String>?) -> Unit) -> Unit)? = null

/** Long enough for a WidgetKit round trip, short enough that a screen never waits on it. */
private const val PLACEMENT_TIMEOUT_MILLIS = 2_000L

/**
 * The widgets that [widgets], as `WidgetConfiguration` kinds in `iosApp/TaqwaWidget` each followed by
 * its family, mean. Each kind is one widget: the Lock Screen widget is its own kind,
 * `TaqwaLockScreenWidget`, and the prayer widget on the Home Screen is `TaqwaHomeWidget` alone.
 * Folding the two together once made a Lock Screen widget read as the prayer widget "On your Home
 * Screen".
 */
private fun placementOf(widgets: List<String>): WidgetPlacement {
    val kinds = widgets.map { it.substringBefore(' ') }
    return WidgetPlacement(
        prayer = "TaqwaHomeWidget" in kinds,
        ayah = "TaqwaAyahWidget" in kinds,
        lockScreen = "TaqwaLockScreenWidget" in kinds,
    )
}

/**
 * Bridges the Swift callback into a suspend call.
 *
 * Every way of not getting an answer — no hook, a throw out of the hook, WidgetKit's failure, or
 * WidgetKit never calling back — lands on null, which the Widgets screen and the Settings root
 * read as "cannot tell": no status, no count and no offer, rather than one they cannot stand
 * behind.
 */
actual fun createWidgetPlacementSource(): WidgetPlacementSource = object : WidgetPlacementSource {
    override suspend fun current(): WidgetPlacement? = placedWidgets(PLACEMENT_TIMEOUT_MILLIS)?.let(::placementOf)
}

/**
 * Every widget WidgetKit reports as placed, as the hook hands it over, or null where it cannot tell
 * within [timeoutMillis]: the Widgets screens wait two seconds, the support email one.
 */
internal suspend fun placedWidgets(timeoutMillis: Long): List<String>? {
    val hook = iosWidgetPlacementHook ?: return null
    return withTimeoutOrNull(timeoutMillis) {
        suspendCancellableCoroutine { continuation ->
            // WidgetKit's completion handlers are not contractually single-shot, and a second
            // `resume` on the same continuation throws. The flag makes a repeated callback a
            // no-op instead; `isActive` covers the race with the timeout cancelling us.
            var answered = false
            fun answer(widgets: List<String>?) {
                if (answered) return
                answered = true
                if (continuation.isActive) continuation.resume(widgets)
            }
            val completion: (List<String>?) -> Unit = { widgets -> answer(widgets) }
            runCatching { hook(completion) }.onFailure { answer(null) }
        }
    }
}
