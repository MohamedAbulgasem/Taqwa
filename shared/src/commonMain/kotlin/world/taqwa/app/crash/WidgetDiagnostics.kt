package world.taqwa.app.crash

import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the phone says about Taqwa's widgets, for the support email (1.8.0, after the blank widget
 * on an Infinix phone, whose report could not say which launcher drew nothing, at what size, or
 * whether Glance had failed). One line, no longer than the notification lines' longest, as the
 * owner asked: the placed widgets, then the home screen app, then the last error Glance caught.
 *
 * Device facts only, as [NotificationState] says: nothing that identifies a person, none of the
 * person's own Taqwa settings (not the widget background, not Show sunrise), and no moment finer
 * than the hour. A null fact prints nothing.
 */
data class WidgetState(
    /** Each placed Taqwa widget, in the platform's fixed order; empty when it looked and found none. */
    val widgets: List<PlacedWidget>,
    /** The home screen app's package (Android); null where it could not be read, or on iPhone. */
    val home: String? = null,
    /** The last error Glance caught while drawing a Taqwa widget (Android). */
    val lastError: RecordedWidgetError? = null,
)

/**
 * One placed widget: its short English [name], the cell the launcher gives it in portrait in dp
 * (Android), the [card] a prayer widget draws in that cell (Android), and its [family] (iPhone).
 */
data class PlacedWidget(
    val name: String,
    val widthDp: Int? = null,
    val heightDp: Int? = null,
    val card: WidgetCard? = null,
    val family: String? = null,
)

/**
 * The Android prayer widget's four cards, by the word the line gives each. The two-column card
 * says nothing of its rows: six rows are drawn only with Show sunrise on, a setting of the
 * person's own.
 */
enum class WidgetCard(val word: String) {
    TWO_COLUMN("2col"),
    STACKED("stack"),
    SINGLE_CELL("cell"),
    STRIP("strip"),
}

/** The last error Glance caught drawing a widget: when, and its class's simple name, never its message. */
data class RecordedWidgetError(val at: Instant, val className: String? = null)

/** Read from the platform when the email is written; null where it cannot tell which widgets are placed. */
expect suspend fun widgetState(): WidgetState?

/**
 * The widget line for the email from [read] ([widgetState] in the app), or none at all where the read
 * failed, could not tell, or took longer than [WidgetDiagnostics.READ_MILLIS]: the email is then
 * exactly what it was without it. The read is passed in, never a default: with the platform's read as
 * a default value here and in [reportMailBody] the JVM backend stopped with an internal error ("has no
 * continuation", AddContinuationLowering).
 */
suspend fun widgetDiagnosticsOrNone(
    now: Instant = Clock.System.now(),
    read: suspend () -> WidgetState?,
): List<String> = try {
    withTimeoutOrNull(WidgetDiagnostics.READ_MILLIS) { read() }?.let { listOf(WidgetDiagnostics.line(it, now)) } ?: emptyList()
} catch (e: CancellationException) {
    // The screen went away while the read waited: no email is opened, so no line either.
    throw e
} catch (_: Throwable) {
    emptyList()
}

object WidgetDiagnostics {
    /** The notification lines' longest (NotificationDiagnosticsTest), which the owner made this line's bound. */
    const val MAX_LENGTH = 85

    /** How long the email waits for the read; WidgetKit answers asynchronously, Android at once. */
    const val READ_MILLIS = 1_000L

    /**
     * The least room the home screen app keeps, its ellipsis included, before a widget after the first
     * is counted rather than listed: "…nexuslauncher", the part of Pixel's that names it.
     */
    private const val HOME_FLOOR = 14

    /**
     * One `key: value` line, as the notification lines are:
     *
     * `widgets: prayer 396x252 2col, next 190x251 stack, home: com.miui.home, error: 2 d ago`
     *
     * Each widget is its name, then on Android its portrait cell in dp and a prayer widget's card,
     * on iPhone its family; `none` where the platform looked and found no widget. Then the home
     * screen app, then the last error Glance caught, to the hour, as the notification lines' times.
     *
     * Never longer than [MAX_LENGTH]. What gives way first is the error's class, shown only where the
     * whole line fits with it; then the home app, cut from its front so the end that names it stays
     * ("…nexuslauncher", a dot after the ellipsis left out), down to [HOME_FLOOR]; only then are the
     * widgets after the first counted, "+2", a widget whole or counted and never cut. The first widget
     * and the error's moment always stay: a widget that breaks notes its error again at every redraw,
     * so "under 1 h ago" is the usual moment when one is reported, and the line still names a widget.
     */
    fun line(state: WidgetState, now: Instant): String {
        val entries = state.widgets.map(::entry)
        val moment = state.lastError?.let { "error: ${NotificationDiagnostics.ago(it.at, now)}" }
        val withClass = state.lastError?.className?.let { compose(entries, entries.size, state.home, "$moment ($it)") }
        if (withClass != null && withClass.length <= MAX_LENGTH) return withClass
        // Every widget, then fewer, the first always; then, for lengths no real phone gives, none listed.
        for (shown in (entries.size downTo 1) + 0) {
            val whole = compose(entries, shown, state.home, moment)
            if (whole.length <= MAX_LENGTH) return whole
            val home = state.home ?: continue
            val room = MAX_LENGTH - (whole.length - home.length)
            if (room >= HOME_FLOOR) return compose(entries, shown, cutFront(home, room), moment)
        }
        return compose(entries, 0, null, moment)
    }

    /** The line with the first [shown] of [entries] listed and the rest counted, then [home] and [error] where given. */
    private fun compose(entries: List<String>, shown: Int, home: String?, error: String?): String {
        val list = if (entries.isEmpty()) {
            "none"
        } else {
            val rest = entries.size - shown
            (entries.take(shown) + listOfNotNull(if (rest > 0) "+$rest" else null)).joinToString(", ")
        }
        return "widgets: " + listOfNotNull(list, home?.let { "home: $it" }, error).joinToString(", ")
    }

    /** [home]'s last characters after an ellipsis, [room] in all, a dot that would follow the ellipsis left out. */
    private fun cutFront(home: String, room: Int): String = "…" + home.takeLast(room - 1).removePrefix(".")

    private fun entry(widget: PlacedWidget): String = listOfNotNull(
        widget.name,
        if (widget.widthDp != null && widget.heightDp != null) "${widget.widthDp}x${widget.heightDp}" else null,
        widget.card?.word,
        widget.family,
    ).joinToString(" ")

    /**
     * The cell, in dp, that the launcher gives a widget in portrait, from its options: the narrowest
     * of [sizes] (`OPTION_APPWIDGET_SIZES`, from Android 12), the tallest of those, as a phone's
     * portrait cell is narrower and taller than its landscape one; without them, [minWidth] by
     * [maxHeight], which Glance takes for portrait. Null where the launcher gave neither.
     */
    fun portraitSize(sizes: List<Pair<Float, Float>>, minWidth: Int, maxHeight: Int): Pair<Float, Float>? =
        sizes.filter { (w, h) -> w > 0f && h > 0f }.minWithOrNull(compareBy<Pair<Float, Float>> { it.first }.thenByDescending { it.second })
            ?: if (minWidth > 0 && maxHeight > 0) minWidth.toFloat() to maxHeight.toFloat() else null
}
