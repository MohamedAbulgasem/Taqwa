package world.taqwa.app.crash

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import world.taqwa.app.widget.KeyValueStore

/**
 * The note of the last error Glance caught drawing a widget, and the order an `onCompositionError`
 * override keeps through [WidgetErrorLog.noteThenShow]: the note first, then Glance's own error
 * card, which a note that fails never costs.
 */
class WidgetErrorLogTest {
    private class MemoryStore : KeyValueStore {
        val values = mutableMapOf<String, String>()
        override fun putString(key: String, value: String) {
            values[key] = value
        }
        override fun getString(key: String): String? = values[key]
    }

    private val at = Instant.parse("2026-11-29T18:00:00Z")
    private val store = MemoryStore()

    @Test
    fun nothingNotedIsNoError() {
        assertNull(WidgetErrorLog.last(store))
    }

    @Test
    fun theLastErrorIsItsMomentAndItsClass() {
        WidgetErrorLog.record(store, at, "IllegalStateException")
        assertEquals(RecordedWidgetError(at, "IllegalStateException"), WidgetErrorLog.last(store))
    }

    @Test
    fun aLaterErrorReplacesTheEarlierOne() {
        WidgetErrorLog.record(store, at - 3.days, "IllegalStateException")
        WidgetErrorLog.record(store, at, "OutOfMemoryError")
        assertEquals(RecordedWidgetError(at, "OutOfMemoryError"), WidgetErrorLog.last(store))
        assertEquals(setOf(WidgetErrorLog.KEY), store.values.keys)
    }

    @Test
    fun anErrorWithoutAClassNameIsStillAnError() {
        // An anonymous class has an empty simple name.
        WidgetErrorLog.record(store, at, "")
        assertEquals(RecordedWidgetError(at, null), WidgetErrorLog.last(store))
        WidgetErrorLog.record(store, at, null)
        assertEquals(RecordedWidgetError(at, null), WidgetErrorLog.last(store))
    }

    @Test
    fun aNoteThatCannotBeReadIsNoError() {
        for (garbage in listOf("", "soon", "12x IllegalStateException", " IllegalStateException")) {
            store.values[WidgetErrorLog.KEY] = garbage
            assertNull(WidgetErrorLog.last(store), garbage)
        }
    }

    @Test
    fun aNoteFromBeforeThisBuildIsNoError() {
        // The error an older build caught is not this build's: read against the moment this build was
        // installed or last updated, a note from before it is no error, so it does not stay in every
        // email for ever.
        WidgetErrorLog.record(store, at - 400.days, "IllegalStateException")
        assertNull(WidgetErrorLog.last(store, since = at - 3.days))
        // One from this build, the update's own moment included, is kept.
        assertEquals(RecordedWidgetError(at - 400.days, "IllegalStateException"), WidgetErrorLog.last(store, since = at - 400.days))
        WidgetErrorLog.record(store, at, "OutOfMemoryError")
        assertEquals(RecordedWidgetError(at, "OutOfMemoryError"), WidgetErrorLog.last(store, since = at - 3.days))
        // Where the update's moment could not be read, the note is kept as it was.
        assertEquals(RecordedWidgetError(at, "OutOfMemoryError"), WidgetErrorLog.last(store, since = null))
    }

    @Test
    fun glancesErrorCardIsShownAfterTheNote() {
        val calls = mutableListOf<String>()
        WidgetErrorLog.noteThenShow({ calls += "note" }) { calls += "error card" }
        assertEquals(listOf("note", "error card"), calls)
    }

    @Test
    fun aNoteThatFailsStillShowsGlancesErrorCard() {
        val calls = mutableListOf<String>()
        WidgetErrorLog.noteThenShow({ error("the preference file could not be written") }) { calls += "error card" }
        assertEquals(listOf("error card"), calls)
    }

    @Test
    fun anErrorCardThatThrowsIsGlancesOwnAndPassesThrough() {
        // Glance rethrows where it has no error layout to show; the override must not swallow that.
        assertFailsWith<IllegalStateException> {
            WidgetErrorLog.noteThenShow({}) { throw IllegalStateException("no error layout") }
        }
    }
}
