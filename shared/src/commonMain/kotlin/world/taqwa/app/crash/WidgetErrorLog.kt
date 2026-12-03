package world.taqwa.app.crash

import kotlin.time.Instant
import world.taqwa.app.widget.KeyValueStore

/**
 * The last error Glance caught while drawing a Taqwa widget, for the support email's widget line
 * ([WidgetDiagnostics]). Glance catches every error in a widget's composition, logs it and draws
 * its own error card; none of it reaches the crash handler, so without this note "no crash
 * report" said nothing about the widgets either way.
 *
 * One value, overwritten in place: the moment and the class's simple name, never the message,
 * which could carry the text the widget was drawing.
 */
object WidgetErrorLog {
    internal const val KEY = "widget_error"

    fun record(store: KeyValueStore, at: Instant, className: String?) =
        store.putString(KEY, "${at.toEpochMilliseconds()} ${className.orEmpty()}")

    /**
     * The last error noted, or null. A note from before [since], the moment this build was installed or
     * last updated, is no error: the one an older build caught would otherwise stay in every email for
     * ever. Null [since] (the moment could not be read) keeps every note.
     */
    fun last(store: KeyValueStore, since: Instant? = null): RecordedWidgetError? {
        val note = store.getString(KEY) ?: return null
        val millis = note.substringBefore(' ').toLongOrNull()?.takeIf { it > 0L } ?: return null
        val at = Instant.fromEpochMilliseconds(millis)
        if (since != null && at < since) return null
        val className = note.substringAfter(' ', missingDelimiterValue = "").ifBlank { null }
        return RecordedWidgetError(at, className)
    }

    /**
     * Glance's own error card, still shown: [note] the error, and whatever that costs, then
     * [showErrorCard] (the `super` call). A note that cannot be written never costs the card.
     */
    inline fun noteThenShow(note: () -> Unit, showErrorCard: () -> Unit) {
        runCatching(note)
        showErrorCard()
    }
}
